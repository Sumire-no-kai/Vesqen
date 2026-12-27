import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createTestHarness} from 'wrangler';
import {ping} from './fixtures.js';
import {readFileSync,readdirSync} from 'node:fs';
import {codeKey, installation, paidPurchase, proof, purchaseId, signatureValid, signingEnv} from './license-fixtures.js';
const sampleText=readFileSync(new URL('../../../contracts/device-report/sample-report.json',import.meta.url),'utf8');

test('parallel branches cannot share a D1 migration number',()=>{
  const names=readdirSync(new URL('../migrations/',import.meta.url)).filter(name=>name.endsWith('.sql'));
  const numbers=new Map();
  for (const name of names) {
    const number=name.split('_',1)[0];
    assert.match(number,/^[0-9]+$/);
    const previous=numbers.get(Number(number));
    assert.equal(previous,undefined,`Conflicting migration numbers in ${previous} and ${name}. Check applied history before renumbering a draft.`);
    numbers.set(Number(number),name);
  }
});

test('real local Worker and D1 apply migrations accept reports and roll back quota failures', {timeout:30000}, async t=>{
  const server=createTestHarness({workers:[{configPath:'wrangler.jsonc'}, {configPath:'../signer/wrangler.jsonc'}]});
  t.after(()=>server.close());
  await server.listen();
  const worker=server.getWorker();
  await worker.applyD1Migrations('DB');
  const env=await worker.getEnv();
  const post=body=>({method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(body)});
  const usage=await worker.fetch('/v1/usage',post(ping()));
  assert.equal(usage.status,200,await usage.text());
  assert.equal((await env.DB.prepare('SELECT requests FROM daily_totals').first()).requests,1);
  const accepted=await worker.fetch('/v1/reports',{method:'POST',headers:{'content-type':'application/json'},body:sampleText});
  assert.equal(accepted.status,201,await accepted.text());
  assert.equal((await env.DB.prepare('SELECT COUNT(*) AS n FROM reports').first()).n,1);
  assert.equal((await env.DB.prepare('SELECT document FROM reports').first()).document,sampleText);
  const invalid=JSON.parse(sampleText);
  delete invalid.chainEvidence;
  assert.equal((await worker.fetch('/v1/reports',post(invalid))).status,400);
  assert.equal((await env.DB.prepare('SELECT COUNT(*) AS n FROM reports').first()).n,1);
  await env.DB.prepare('UPDATE daily_totals SET requests=10000').run();
  assert.equal((await worker.fetch('/v1/usage',post(ping()))).status,429);
  assert.equal((await env.DB.prepare('SELECT SUM(count) AS n FROM daily_dimensions').first()).n,7);
  await env.DB.prepare('UPDATE reports SET expires_at=0').run();
  await worker.scheduled({cron:'0 * * * *'});
  assert.equal((await env.DB.prepare('SELECT COUNT(*) AS n FROM reports').first()).n,0);
});

test('local D1 never exceeds three concurrent redemptions through the bound signer', {timeout:30000}, async t => {
  const server = createTestHarness({workers:[
    {configPath:'wrangler.jsonc', vars:{ACTIVATION_INGEST:'open'}, secrets:{CODE_KEY:codeKey}},
    {configPath:'../signer/wrangler.jsonc', vars:{LICENSE_KEY_ID:signingEnv.LICENSE_KEY_ID},
      secrets:{LICENSE_SIGNING_KEY:signingEnv.LICENSE_SIGNING_KEY}},
  ]});
  t.after(() => server.close());
  await server.listen();
  const worker = server.getWorker();
  await worker.applyD1Migrations('DB');
  const env = await worker.getEnv();
  const at = Date.now();
  // A failed signing attempt from another installation must not block the third buyer slot.
  const code = await paidPurchase(env.DB, purchaseId, at - 3600000);
  await env.DB.prepare('INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at) VALUES(?,?,?,?)')
    .bind('ab'.repeat(12), purchaseId, installation().fingerprint, at - 15 * 60 * 1000).run();
  const response = await Promise.all(Array.from({length:10}, () =>
    worker.fetch('/v1/licenses/redeem', {method:'POST', headers:{'content-type':'application/json'},
      body:JSON.stringify(proof(code, installation(), at))})));
  assert.equal(response.filter(candidate => candidate.status === 200).length, 3,
    JSON.stringify(response.map(candidate => candidate.status)));
  for (const blocked of response.filter(candidate => !candidate.ok)) {
    assert.ok([429, 503].includes(blocked.status));
    assert.deepEqual(await blocked.json(), blocked.status === 429
      ? {error:'ACTIVATION_LIMIT', remaining:0}
      : {error:'SERVICE_UNAVAILABLE'});
  }
  const success = await response.find(candidate => candidate.ok).json();
  const binary = Buffer.from(success.license, 'base64url');
  assert.ok(signatureValid('vesqen.license.v1\n', binary.subarray(0, 61), binary.subarray(61)));
  assert.equal((await env.DB.prepare('SELECT count(*) AS n FROM activations').first()).n, 3);
  await env.DB.prepare('UPDATE activations SET revoked_at=?').bind(at).run();
  const list = await worker.fetch('/v1/licenses/revocations');
  assert.equal(list.status, 200);
  const {payload, signature} = await list.json();
  const raw = Buffer.from(payload, 'base64');
  assert.equal(JSON.parse(raw).licenses.length, 3);
  assert.ok(signatureValid('vesqen.revocations.v1\n', raw, Buffer.from(signature, 'base64')));

  // A cache hit serves the original signed bytes even after a new revocation in D1.
  await env.DB.prepare("UPDATE purchases SET revoked_at=?,revoke_reason='manual'").bind(at).run();
  const cached = await worker.fetch('/v1/licenses/revocations', {headers:{'cache-control':'no-cache'}});
  assert.equal(cached.status, 200);
  assert.deepEqual(await cached.json(), {payload, signature, keyId:42});
});

test('local D1 claims only one purchase email, even on concurrent recovery', {timeout:30000}, async t => {
  const {handle} = await import('../src/worker.js');
  const {retryEmails} = await import('../src/purchase-email.js');
  const {event, lookup, secret, session} = await import('./checkout-fixtures.js');
  const server = createTestHarness({workers:[{configPath:'wrangler.jsonc'}, {configPath:'../signer/wrangler.jsonc'}]});
  t.after(() => server.close());
  await server.listen();
  const worker = server.getWorker();
  await worker.applyD1Migrations('DB');
  const {DB} = await worker.getEnv();
  const order = session('cs_test_realdbfixture');
  const env = {DB, CODE_KEY:codeKey, STRIPE_MODE:'test', STRIPE_PAYMENT_LINK:order.payment_link,
    STRIPE_WEBHOOK_SECRET:secret, STRIPE_SECRET_KEY:'fixture', ACTIVATION_INGEST:'open',
    CODE_MAIL_FROM:'test@example.org',CODE_MAIL_REPLY_TO:'reply@example.org',RESEND_API_KEY:'fixture',
    ACTIVATION_LIMITER:{limit:async()=>({success:true})}};
  const jobs=[], mail=[];
  const fetcher = async (url,init) => {
    if (url.includes('/checkout/sessions/')) return Response.json(order);
    if (url.includes('/payment_intents/')) return Response.json({id:order.payment_intent,livemode:false});
    mail.push(init.body);
    return Response.json({}, {status:mail.length===1 ? 503 : 200});
  };
  const at = Date.now()-3600001;
  const responses=await Promise.all([event('checkout.session.completed',order,{at}),lookup(order.id)]
    .map(request=>handle(request,env,at,fetcher,{waitUntil:job=>jobs.push(job)})));
  assert.deepEqual(responses.map(r=>r.status),[200,200]);
  await Promise.all(jobs);
  assert.equal(mail.length,1);
  await Promise.all([retryEmails(env,fetcher),retryEmails(env,fetcher)]);
  assert.equal(mail.length,2);
  assert.equal(mail[0],mail[1]);
  assert.equal((await DB.prepare('SELECT email_status FROM purchases').first()).email_status,'sent');
});
