import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createTestHarness} from 'wrangler';
import {ping} from './fixtures.js';
import {readFileSync} from 'node:fs';
import {codeKey, installation, paidPurchase, proof, purchaseId, signatureValid, signingEnv} from './license-fixtures.js';
const sampleText=readFileSync(new URL('../../../contracts/device-report/sample-report.json',import.meta.url),'utf8');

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
