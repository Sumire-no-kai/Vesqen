import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {retryEmails} from '../src/purchase-email.js';
import worker, {handle} from '../src/worker.js';
import {environment} from './database.js';
import {now, secret, session, event, lookup} from './checkout-fixtures.js';
import {codeKey, paidPurchase, purchaseId} from './license-fixtures.js';
import * as admin from '../scripts/licenses.js';

const minute = 60000, hour = 60 * minute, day = 24 * hour;
const order = session('cs_test_emailorder123');
const config = {CODE_MAIL_FROM:'Vesqen <no-reply@example.org>', CODE_MAIL_REPLY_TO:'help@example.org', RESEND_API_KEY:'fixture-key'};
const accepted = () => Response.json({id:'accepted'});
const failure = (status, name) => Response.json({name, message:'private upstream data'}, {status});
function fixture(t, send = accepted) {
  const env = {...environment(), ...config, ACTIVATION_INGEST:'open', ACTIVATION_LIMITER:{limit:async () => ({success:true})},
    CODE_KEY:codeKey, STRIPE_MODE:'test', STRIPE_WEBHOOK_SECRET:secret, STRIPE_SECRET_KEY:'test', STRIPE_PAYMENT_LINK:order.payment_link};
  t.after(() => env.DB.close());
  const mail = [], jobs = [], sessions = new Map([[order.id, order]]);
  const fetcher = async (url, init) => {
    const {pathname} = new URL(url);
    if (url === 'https://api.resend.com/emails') {
      mail.push(init);
      return send(init, mail.length);
    }
    if (pathname === '/v1/refunds') return Response.json({id:'re_refund',status:'succeeded'});
    if (pathname.startsWith('/v1/payment_intents/')) return Response.json({id:pathname.split('/').pop(),livemode:false});
    return Response.json(sessions.get(pathname.split('/').pop()) ?? null);
  };
  const ctx = {waitUntil(job) { jobs.push(job); }};
  const deliver = (request, at = now) => handle(request, env, at, fetcher, ctx);
  const pay = (checkout = order, at = now, type = 'checkout.session.completed') => {
    sessions.set(checkout.id, checkout);
    return deliver(event(type, checkout, {at}), at);
  };
  const page = async (checkout = order) => (await deliver(lookup(checkout.id))).json();
  const finish = () => Promise.all(jobs.splice(0));
  const rows = () => env.DB.rows('SELECT * FROM purchases');
  const tick = async at => {
    const clock = t.mock.method(Date, 'now', () => at);
    const network = t.mock.method(globalThis, 'fetch', fetcher);
    try { await worker.scheduled({}, env); }
    finally { network.mock.restore(); clock.mock.restore(); }
  };
  return {env, mail, jobs, sessions, deliver, pay, page, finish, rows, tick, fetcher};
}

for (const first of ['webhook','page','concurrent']) test(`one email when ${first} wins, without waiting for Resend`, {timeout:3000}, async t => {
  const gate = Promise.withResolvers();
  const f = fixture(t, () => gate.promise);
  if (first === 'webhook') assert.equal((await f.pay()).status, 200);
  if (first === 'page') assert.equal((await f.page()).emailStatus, 'sending');
  const [page, a, b] = await Promise.all([f.page(), f.pay(), f.pay(order, now, 'checkout.session.async_payment_succeeded')]);
  assert.deepEqual([a.status, b.status, page.emailStatus, f.jobs.length], [200, 200, 'sending', 1]);
  const [row] = f.rows();
  assert.deepEqual([row.email_attempts,row.email_last_attempt_at,row.email_next_at], [1,now,now+10*minute]);
  gate.resolve(accepted()); await f.finish();
  await f.pay({...order,payment_status:'unpaid'});
  await f.pay(); await f.finish();
  assert.deepEqual(await f.page(), {...page,emailStatus:'sent'});
  assert.equal(f.mail.length, 1);
  const init = f.mail[0], headers = new Headers(init.headers);
  assert.equal(init.method, 'POST');
  assert.equal(init.redirect, 'manual');
  assert.ok(headers.get('user-agent'));
  assert.equal(headers.get('idempotency-key'), `purchase-email/${row.id}/0`);
  assert.ok(init.signal instanceof AbortSignal);
  assert.equal(JSON.parse(init.body).to, order.customer_details.email);
  assert.equal(JSON.stringify(f.rows()).includes(page.code.replaceAll('-','')), false);
  assert.doesNotMatch(JSON.stringify(f.rows()), /buyer|fixture-key|example\.org/);
});

test('missing email or configuration skips only the email', async t => {
  for (const key of [...Object.keys(config),'email']) {
    const f = fixture(t);
    if (key !== 'email') f.env[key] = ' ';
    assert.equal((await f.pay(key === 'email' ? {...order,customer_details:{}} : order)).status, 200);
    assert.equal((await f.page()).emailStatus, 'skipped');
    assert.equal(f.rows()[0].email_attempts, 0);
    assert.equal(f.jobs.length, 0);
  }
});

test('checkout locale selects both approved formats and the production activation host', async t => {
  for (const [locale, subject] of [[null,'Your purchase of Vesqen Pro features'],['fr','Your purchase of Vesqen Pro features'],
    ['zh-HK','Vesqen 進階功能購買憑證'],['zh-TW','Vesqen 進階功能購買憑證'],['zh-CN','Vesqen 高级功能购买凭证'],['ja-JP','Vesqen Pro 機能の購入確認']]) {
    const f = fixture(t); await f.pay({...order,locale}); await f.finish();
    assert.equal(f.mail.length, 1);
    const body = JSON.parse(f.mail[0].body), {code} = await f.page();
    assert.equal(body.subject, subject);
    assert.deepEqual(Object.keys(body).sort(), ['from','html','reply_to','subject','text','to']);
    assert.equal(body.from, config.CODE_MAIL_FROM); assert.equal(body.reply_to, config.CODE_MAIL_REPLY_TO);
    for (const content of [body.html,body.text]) {
      assert.ok(content.includes(code));
      assert.ok(content.includes('https://vesqen-api.sumirenokai.com/activate#' + code.replaceAll('-','')));
      assert.doesNotMatch(content, /<img|{{/);
    }
  }
});

for (const [status, name, result, retry] of [
  [429,'daily_quota_exceeded','skipped',false], [429,'monthly_quota_exceeded','skipped',false],
  [422,'validation_error','failed',false], [401,'invalid_api_key','failed',false], [403,'restricted_api_key','failed',false],
  [409,'invalid_idempotent_request','failed',false], [429,'rate_limit_exceeded','failed',true],
  [409,'concurrent_idempotent_requests','failed',true], [502,'bad_gateway','failed',true],
  [0,'network','failed',true], [0,'TimeoutError','failed',true],
]) test(`Resend ${name} has a bounded, private outcome`, async t => {
  const messages = [];
  for (const method of ['log','warn','error']) t.mock.method(console,method,(...args) => messages.push(args));
  const f = fixture(t, () => {
    if (!status) throw new DOMException('private upstream data',name);
    return failure(status,name);
  });
  assert.equal((await f.pay()).status,200); await f.finish();
  const page = await f.page();
  assert.equal(page.emailStatus,result);
  assert.equal(f.rows()[0].email_next_at != null,retry);
  await f.tick(now+hour);
  assert.equal(f.mail.length,retry ? 2 : 1);
  assert.doesNotMatch(JSON.stringify([messages,f.rows(),page]), /private upstream data|buyer|fixture-key|example\.org/);
  assert.ok(!JSON.stringify(messages).includes(page.code));
});

test('at most three identical attempts, including overlapping hourly triggers', async t => {
  const f = fixture(t, () => failure(503,'server_error'));
  await f.pay({...order,locale:'ja'}); await f.finish();
  assert.match(JSON.parse(f.mail[0].body).subject,/購入確認/);
  // The privacy policy lists what the record keeps about the email; its language is not in it.
  assert.deepEqual(Object.keys(f.rows()[0]).filter(name => name.startsWith('email_')),
    ['email_status','email_attempts','email_last_attempt_at','email_next_at','email_generation']);
  const clock = t.mock.method(Date, 'now', () => now+hour);
  await Promise.all([retryEmails(f.env, f.fetcher),retryEmails(f.env, f.fetcher)]);
  clock.mock.restore();
  await f.tick(now+2*hour); await f.tick(now+3*hour);
  assert.equal(f.mail.length,3);
  assert.equal(new Set(f.mail.map(r => r.body)).size,1);
  assert.equal(new Set(f.mail.map(r => new Headers(r.headers).get('idempotency-key'))).size,1);
  assert.equal(f.rows()[0].email_attempts,3);
  assert.equal(f.rows()[0].email_next_at,null);
  assert.equal((await f.page()).emailStatus,'failed');
});

test('a failure just before the hour is retried by the next hourly run', async t => {
  const f = fixture(t, (_, n) => n < 3 ? failure(429,'rate_limit_exceeded') : accepted());
  await f.pay(order, now-10*minute); await f.finish();
  await f.tick(now); assert.equal(f.mail.length,2);
  // The scheduler does not start on the same millisecond every hour.
  await f.tick(now+hour-1); assert.equal(f.mail.length,3);
  assert.equal((await f.page()).emailStatus,'sent');
});

test('abandoned claims recover at ten minutes and a late result cannot undo success', async t => {
  const gate = Promise.withResolvers(), started = Promise.withResolvers();
  const f = fixture(t, (_, n) => { started.resolve(); return n === 1 ? gate.promise : accepted(); });
  await f.pay(); assert.equal(f.jobs.length,1);
  await started.promise;
  await f.tick(now+10*minute-1); assert.equal(f.mail.length,1);
  await f.tick(now+10*minute); assert.equal(f.mail.length,2);
  gate.resolve(failure(503,'server_error')); await f.finish();
  assert.equal((await f.page()).emailStatus,'sent');
  assert.equal(f.rows()[0].email_attempts,2);
});

test('a sales pause still honors a refund while the receipt email is in flight', async t => {
  const started = Promise.withResolvers();
  const gate = Promise.withResolvers();
  const f = fixture(t, () => { started.resolve(); return gate.promise; });
  f.env.SALES_OPEN = 'closed';
  f.env.ACTIVATION_ORIGIN = 'https://example.invalid';
  const purchase = await f.page();
  assert.equal(purchase.emailStatus, 'sending');
  assert.ok(purchase.code);
  await started.promise;
  const refund = await f.deliver(event('charge.refunded', {payment_intent:order.payment_intent, refunded:true}));
  assert.equal(refund.status, 200);
  gate.resolve(accepted());
  await f.finish();
  const recheck = await f.deliver(lookup(order.id), now + 6000);
  assert.equal(recheck.status, 410);
  assert.deepEqual(await recheck.json(), {error:'REVOKED'});
  await f.tick(now + 15 * minute);
  assert.equal(f.mail.length, 1);
  assert.equal(f.rows()[0].revoke_reason, 'refund');
});

test('closed ingestion and the 23 hour deadline forbid further sends', async t => {
  const f = fixture(t, () => failure(503,'server_error'));
  await f.pay(); await f.finish(); f.env.ACTIVATION_INGEST = 'closed';
  await f.tick(now+hour); f.env.ACTIVATION_INGEST = 'open'; await f.tick(now+23*hour);
  assert.equal(f.mail.length,1); assert.equal(f.rows()[0].email_next_at,null);
  assert.equal(f.rows()[0].email_status,'failed');
});

test('no message for refunds, disputes or region blocks', async t => {
  for (const reason of ['charge.refunded','charge.dispute.created','region']) {
    const f = fixture(t);
    if (reason !== 'region') await f.deliver(event(reason,{payment_intent:order.payment_intent,refunded:true}));
    await f.pay(reason === 'region' ? {...order,customer_details:{...order.customer_details,address:{country:'DE'}}} : order);
    await f.finish();
    assert.equal(f.rows()[0].email_status,null);
    assert.equal(f.jobs.length,0);
  }
});

test('revocation or code rotation just after insertion cancels the old message', async t => {
  for (const update of ["revoked_at=1,revoke_reason='manual'",'code_generation=code_generation+1']) {
    const f = fixture(t);
    f.env.DB.db.exec(`CREATE TRIGGER change_purchase AFTER INSERT ON purchases BEGIN UPDATE purchases SET ${update} WHERE id=NEW.id; END;`);
    await f.pay(); await f.finish(); await f.tick(now+hour);
    assert.equal(f.mail.length,0);
    assert.notEqual(f.rows()[0].email_status,'sending');
  }
});

function seed(db, count, at) {
  const insert = db.db.prepare(`INSERT INTO purchases(id, checkout_session, payment_intent, code_fingerprint,
    created_at,email_status,email_attempts,email_last_attempt_at) VALUES(?,?,?,?,?,'sent',1,?)`);
  for (let i=1; i<=count; i++) {
    const n=i.toString(16), when=at-Math.floor((i-1)/50)*day;
    insert.run(n.padStart(24,'0'),'cs_test_seed'+n,'pi_seed'+n,n.padStart(64,'0'),when,when);
  }
}

for (const period of ['day','month']) test(`parallel claims share the last UTC ${period} slot and reset at midnight`, async t => {
  const f = fixture(t);
  const midnight = Date.UTC(2027,0,1);
  seed(f.env.DB,period==='day' ? 49 : 1499,period==='day' ? midnight-1 : midnight-day-1);
  const purchase = (i, at) => f.pay(session('cs_test_parallelorder'+i),at);
  const results = await Promise.all(Array.from({length:8}, (_,i) => purchase(i,midnight-1)));
  assert.ok(results.every(r => r.status===200));
  await f.finish(); assert.equal(f.mail.length,1);
  assert.equal(f.rows().filter(row => row.email_status==='skipped').length,7);
  await purchase(8,midnight); await f.finish(); assert.equal(f.mail.length,2);
});

test('a retry needs quota, current permission and a matching Checkout Session', async t => {
  for (const condition of ['limit','rotated','revoked','recipient missing','mismatched payment']) {
    const f = fixture(t, () => failure(502,'upstream'));
    await f.pay(); await f.finish();
    if (condition==='limit') seed(f.env.DB,50,now);
    if (condition==='rotated') f.env.DB.db.exec('UPDATE purchases SET code_generation=1');
    if (condition==='revoked') f.env.DB.db.exec("UPDATE purchases SET revoked_at=1,revoke_reason='manual'");
    if (condition==='recipient missing') f.sessions.set(order.id,{...order,customer_details:{}});
    if (condition==='mismatched payment') f.sessions.set(order.id,{...order,payment_intent:'pi_otherpayment'});
    await f.tick(now+hour);
    assert.equal(f.mail.length,1);
    if (condition!=='revoked') assert.equal(f.rows().find(row=>row.checkout_session===order.id).email_next_at,null);
  }
});

test('hourly retries are sequential and limited to 20', async t => {
  let busy=0, peak=0;
  const f=fixture(t,async (_,n) => {
    if (n<=21) return failure(503,'server_error');
    peak=Math.max(peak,++busy); await new Promise(resolve=>setImmediate(resolve)); busy--;
    return accepted();
  });
  for (let i=0;i<21;i++) await f.pay(session('cs_test_hourlybatch'+i));
  await f.finish(); await f.tick(now+hour);
  assert.equal(f.mail.length,41); assert.equal(peak,1);
  await f.tick(now+2*hour); assert.equal(f.mail.length,42);
});

test('0007 preserves fulfilled purchases as skipped without backfilling mail', async t => {
  const f=fixture(t), db=f.env.DB;
  db.db.exec('DROP TABLE activations; DROP TABLE purchases');
  const apply = name => db.db.exec(readFileSync(new URL('../migrations/'+name,import.meta.url),'utf8'));
  apply('0005_purchases_and_activations.sql');
  db.db.exec('DROP TABLE IF EXISTS early_region_refunds');
  apply('0006_region_refunds.sql');
  await paidPurchase(db); apply('0007_purchase_email.sql');
  assert.equal((await f.page({id:'cs_test_'+purchaseId})).emailStatus,'skipped');
  await f.tick(now+hour); assert.equal(f.mail.length,0);
});

test('show and manual delivery use the stored generation, fingerprint and activation window', async t => {
  const f=fixture(t), db=f.env.DB;
  await f.pay(); await f.finish();
  const [row]=f.rows(), query=sql=>db.rows(sql);
  const show=()=>query(admin.purchaseStatusSql('payment_intent',order.payment_intent));
  const [detail]=show();
  assert.deepEqual([detail.email_status,detail.email_attempts,detail.email_last_attempt_at],['sent',1,now]);
  assert.throws(()=>admin.purchaseStatusSql('payment_intent',"pi_invalid'"));
  for (const selector of [{session:order.id},{purchase:row.id}])
    assert.equal(await admin.currentCode(selector,codeKey,query),(await f.page()).code);
  const rotated=await admin.rotateCode(row.id,codeKey,query); query(rotated.sql);
  assert.equal(await admin.currentCode({purchase:row.id},codeKey,query),rotated.code);
  await assert.rejects(admin.currentCode({purchase:row.id},Buffer.alloc(32,9).toString('base64'),query),/does not match/);
  for (const [i, age] of [0,minute,15*minute,365*day+1,0].entries()) {
    db.db.prepare('INSERT INTO activations VALUES(?,?,?,?,?,?)')
      .run(String(i).repeat(24),row.id,String(i).repeat(64),now-age,i===4 ? now : null,i===1||i===2?null:'signed');
  }
  assert.deepEqual(admin.activationSummary(show(),now),{used:2,remaining:1});
  db.db.exec(`UPDATE purchases SET activation_count_from=${now}`);
  assert.deepEqual(admin.activationSummary(show(),now),{used:1,remaining:2});
  db.db.exec(admin.mutationSql('revoke',row.id));
  await assert.rejects(admin.currentCode({purchase:row.id},codeKey,query));
});

test('pending-emails omits active retries, recent sends, accepted and revoked purchases', async t => {
  const f=fixture(t),db=f.env.DB;
  for (const [i,status] of ['skipped','failed','failed','sending','sending','sent','skipped',null].entries()) {
    const id=String(i).repeat(24);
    await paidPurchase(db,id,now-2*day);
    db.db.prepare('UPDATE purchases SET email_status=?,email_next_at=?,email_last_attempt_at=? WHERE id=?')
      .run(status,i===2?now+hour:null,i===3?now-day-1:now,id);
    if (i===6) db.db.exec(admin.mutationSql('revoke',id));
  }
  assert.deepEqual(db.rows(admin.pendingEmailsSql(now)).map(r=>r.purchase_id[0]).sort(),['0','1','3','7']);
});

for (const failed of ['cleanup','snapshot','email']) test(`scheduled ${failed} failure leaves both other jobs running`, async t => {
  const f=fixture(t,(_,n)=>n===1?failure(503,'upstream'):accepted());
  await f.pay(); await f.finish();
  const db=f.env.DB;
  db.db.exec("INSERT INTO daily_totals VALUES('2000-01-01',1,0,0,0)");
  f.env.DOWNLOAD_COUNTS_REPO='owner/repo';
  if (failed==='cleanup') db.db.exec('DROP TABLE activations');
  if (failed==='email') db.db.exec('DROP TABLE activations; DROP TABLE purchases; CREATE TABLE activations(signed_license,revoked_at,created_at)');
  t.mock.method(Date,'now',()=>now+hour);
  t.mock.method(globalThis,'fetch',(url,init)=>url.includes('api.github.com')
    ? Response.json([{tag_name:'v1.0.0',draft:false,assets:[{name:'app.apk',download_count:5}]}],{status:failed==='snapshot'?503:200})
    : f.fetcher(url,init));
  await assert.rejects(worker.scheduled({},f.env));
  if (failed!=='cleanup') assert.equal(db.rows('SELECT * FROM daily_totals').length,0);
  if (failed!=='snapshot') assert.equal(db.rows('SELECT * FROM daily_downloads').length,1);
  if (failed!=='email') assert.equal(f.mail.length,2);
});

test('an unreadable or oversized client error never discloses provider content or schedules another send', async t => {
  const f = fixture(t, () => failure(422, 'x'.repeat(9000)));
  await f.pay(); await f.finish();
  const body = await f.page();
  assert.equal(body.emailStatus,'failed');
  assert.deepEqual(Object.keys(body).sort(),['code','emailStatus']);
  assert.equal(f.rows()[0].email_next_at,null);
});

test('a checkout retrieval outage consumes an attempt and never sends to a missing recipient', async t => {
  const f = fixture(t, () => failure(503,'upstream'));
  await f.pay(); await f.finish();
  t.mock.method(Date,'now',()=>now+hour);
  await retryEmails(f.env, async () => { throw new TypeError('offline'); });
  assert.equal(f.rows()[0].email_next_at,now+hour+10*minute);
  assert.equal(f.rows()[0].email_attempts,2);
  assert.equal(f.mail.length,1);
});

test('an interrupted last attempt is terminal', async t => {
  const f=fixture(t,()=>failure(503,'upstream'));
  await f.pay(); await f.finish();
  f.env.DB.db.exec("UPDATE purchases SET email_status='sending',email_attempts=3");
  await f.tick(now+hour);
  assert.equal(f.mail.length,1);
  assert.equal(f.rows()[0].email_status,'failed');
  assert.equal(f.rows()[0].email_next_at,null);
});
