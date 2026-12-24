import {pendingRegionRefundsSql} from '../scripts/licenses.js';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHmac} from 'node:crypto';
import {readFileSync} from 'node:fs';
import {DatabaseSync} from 'node:sqlite';
import {handle} from '../src/worker.js';
import {codeFingerprint, deriveCode} from '../src/purchase-code.js';
import {salesUnavailable} from '../src/sales-regions.js';
import {environment} from './database.js';

const now = Date.parse('2026-12-10T00:00:00Z');
const secret = 'whsec_fixture';
const codeKey = 'AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=';
const code = n => `CODE${String(n).padStart(3, '0')}`.padEnd(117, '0');
const session = (id, extra = {}) => ({
  id, object:'checkout.session', mode:'payment', payment_status:'paid', payment_intent:`pi_${id.slice(8)}`,
  payment_link:'plink_vesqen', livemode:false, customer_details:{address:{country:'AU'}, email:'buyer@example.com', name:'Private Buyer'},
  ...extra,
});

function setup({ingest = 'open', stripe = {}, cards = {}, refund = init => Response.json({id:'re_' + init.body.get('payment_intent'),status:'succeeded'})} = {}) {
  const env = {...environment(), ACTIVATION_INGEST:ingest, ACTIVATION_ORIGIN:'https://vesqen.sumirenokai.com',
    STRIPE_WEBHOOK_SECRET:secret, STRIPE_SECRET_KEY:'rk_test_fixture', STRIPE_MODE:'test',
    STRIPE_PAYMENT_LINK:'plink_vesqen', STRIPE_PAYMENT_LINK_URL:'https://buy.stripe.com/test_checkout',
    SALES_OPEN:'open', CODE_KEY:codeKey};
  env.ACTIVATION_LIMITER = {limit:async argument => {env.calls.push(argument); return {success:true};}};
  const requests = [];
  const fetcher = async (url, init) => {
    const {pathname, searchParams} = new URL(url);
    const id = pathname.split('/').pop();
    requests.push({pathname, ...init});
    if (pathname === '/v1/refunds') return refund(init, searchParams);
    if (pathname.startsWith('/v1/payment_intents/')) {
      assert.equal(searchParams.get('expand[0]'), 'payment_method');
      return Response.json({id, livemode:false, payment_method:cards[id] ?? null});
    }
    return id in stripe ? Response.json(stripe[id]) : Response.json({}, {status:404});
  };
  return {env, requests, fetcher, deliver:(request, at = now) => handle(request, env, at, fetcher)};
}

function event(type, object, {at = now, key = secret, livemode = false, created = Math.floor(at / 1000)} = {}) {
  const payload = JSON.stringify({type, livemode, created, data:{object}});
  const t = Math.floor(at / 1000);
  const signature = createHmac('sha256', key).update(`${t}.${payload}`).digest('hex');
  return new Request('https://example.invalid/v1/stripe/webhook', {method:'POST', body:payload,
    headers:{'stripe-signature':`t=${t},v1=${signature}`}});
}

const lookup = id => new Request(`https://example.invalid/v1/activation?session=${id}`);
const purchases = env => env.DB.rows('SELECT * FROM purchases ORDER BY checkout_session');

test('parallel Stripe events and the success page share a purchase and a stable code', async t => {
  const order = session('cs_test_paidpaidpaid', {amount_total:123, currency:'jpy'});
  const {env, deliver, requests} = setup({stripe:{[order.id]:order}}); t.after(() => env.DB.close());
  const responses = await Promise.all([
    deliver(event('checkout.session.completed', order)),
    deliver(event('checkout.session.async_payment_succeeded', order)),
    deliver(lookup(order.id)),
  ]);
  assert.deepEqual(responses.map(response => response.status), [200, 200, 200]);
  const {code: displayed} = await responses[2].json();
  assert.match(displayed, /^([0-9A-HJKMNP-TV-Z]{4}-){3}[0-9A-HJKMNP-TV-Z]{4}$/);
  const [purchase] = purchases(env);
  assert.equal(purchases(env).length, 1);
  assert.match(purchase.id, /^[a-f0-9]{24}$/);
  assert.equal(purchase.code_fingerprint, await codeFingerprint(displayed.replaceAll('-', '')));
  assert.equal(purchase.created_at, now);
  assert.doesNotMatch(JSON.stringify(purchase), /buyer|private|country|AAAAAA/i);
  assert.ok(!JSON.stringify(purchase).includes(displayed));
  const beforeRefresh = requests.length;
  const refresh = await deliver(lookup(order.id));
  assert.deepEqual(await refresh.json(), {code:displayed, emailStatus:'skipped'});
  assert.equal(refresh.headers.get('access-control-allow-origin'), env.ACTIVATION_ORIGIN);
  assert.equal(refresh.headers.get('cache-control'), 'no-store');
  assert.equal(requests.length, beforeRefresh);
  assert.equal(requests[0].headers.Authorization, 'Bearer rk_test_fixture');
  assert.deepEqual(env.calls, [{key:'activation'}, {key:'activation'}]);
  const duplicate = session('cs_test_secondsecond', {payment_intent:order.payment_intent});
  await deliver(event('checkout.session.completed', duplicate));
  assert.equal(purchases(env).length, 1);
});

test('checkout lookup distinguishes pending, missing and mismatched sessions', async t => {
  const pending = session('cs_test_pendingpending', {payment_status:'unpaid'});
  const {env, deliver} = setup({stripe:{[pending.id]:pending, cs_test_mismatchxxxx:pending}});
  t.after(() => env.DB.close());
  assert.equal((await deliver(event('checkout.session.completed', pending))).status, 200);
  assert.deepEqual(await (await deliver(lookup(pending.id))).json(), {error:'NOT_PAID'});
  assert.equal((await deliver(lookup(pending.id))).status, 409);
  assert.equal((await deliver(lookup('cs_test_unknownunknown'))).status, 404);
  assert.equal((await deliver(lookup('cs_test_mismatchxxxx'))).status, 404);
  assert.equal(purchases(env).length, 0);
});

test('forged, stale and unsigned Stripe events cannot change purchases', async t => {
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  const order = session('cs_test_aaaaaaaaaaaa');
  for (const options of [{key:'wrong'}, {at:now - 600000}, {at:now + 600000}])
    assert.equal((await deliver(event('checkout.session.completed', order, options))).status, 400);
  const unsigned = new Request('https://example.invalid/v1/stripe/webhook', {method:'POST', body:'{}'});
  assert.equal((await deliver(unsigned)).status, 400);
  assert.equal(purchases(env).length, 0);
});

test('full refunds and disputes revoke purchases, partial and wrong-mode events leave them active', async t => {
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  const orders = ['aaaaaaaaaaaa', 'bbbbbbbbbbbb', 'cccccccccccc'].map(id => session(`cs_test_${id}`));
  for (const order of orders) assert.equal((await deliver(event('checkout.session.completed', order))).status, 200);
  const refund = (order, refunded, options) =>
    deliver(event('charge.refunded', {payment_intent:order.payment_intent, refunded}, options));
  const dispute = order => deliver(event('charge.dispute.created', {payment_intent:order.payment_intent}));
  await refund(orders[0], true);
  await refund(orders[1], false);
  await refund(orders[1], true, {livemode:true});
  await dispute(orders[2]);
  await dispute(orders[0]);
  assert.deepEqual(purchases(env).map(row => row.revoke_reason), ['refund', null, 'dispute']);
  assert.equal((await deliver(lookup(orders[0].id))).status, 410);
  assert.equal((await deliver(lookup(orders[1].id))).status, 200);
});

test('earlier full refunds and disputes block both fulfillment paths without a code', async t => {
  const order = session('cs_test_revokedorder');
  for (const type of ['charge.refunded', 'charge.dispute.created']) {
    const {env, deliver, requests} = setup({stripe:{[order.id]:order}}); t.after(() => env.DB.close());
    await deliver(event(type, {payment_intent:order.payment_intent, refunded:true}));
    if (type === 'charge.refunded') await deliver(event('checkout.session.async_payment_succeeded', order));
    assert.equal((await deliver(lookup(order.id))).status, 410);
    assert.deepEqual(await (await deliver(lookup(order.id))).json(), {error:'REVOKED'});
    if (type === 'charge.dispute.created') await deliver(event('checkout.session.completed', order));
    assert.equal(purchases(env).length, 1);
    assert.equal(purchases(env)[0].code_fingerprint, null);
    assert.ok(requests.every(request => request.pathname.startsWith('/v1/checkout/sessions/')));
  }
});

test('earlier payment revocations win even when they arrive during the card lookup', async t => {
  const order = session('cs_test_racingrefund');
  const {env, fetcher, deliver} = setup(); t.after(() => env.DB.close());
  const racingFetch = async (...args) => {
    await deliver(event('charge.refunded', {payment_intent:order.payment_intent, refunded:true}));
    return fetcher(...args);
  };
  assert.equal((await handle(event('checkout.session.completed', order), env, now, racingFetch)).status, 200);
  assert.equal(purchases(env)[0].code_fingerprint, null);
  assert.equal(purchases(env)[0].revoke_reason, 'refund');
});

test('a paid session without a PaymentIntent is retriable and cannot create a purchase', async t => {
  const order = session('cs_test_nointentorder', {payment_intent:null});
  const {env, deliver} = setup({stripe:{[order.id]:order}}); t.after(() => env.DB.close());
  assert.equal((await deliver(event('checkout.session.completed', order))).status, 503);
  assert.equal((await deliver(lookup(order.id))).status, 503);
  assert.equal(purchases(env).length, 0);
});

test('the legacy table is retained without serving or importing its inventory', async t => {
  const order = session('cs_test_legacyorder');
  const {env, deliver} = setup({stripe:{[order.id]:order}}); t.after(() => env.DB.close());
  env.DB.prepare('INSERT INTO activation_codes(key_id,serial,code,order_id,assigned_at) VALUES(1,1,?,?,?)')
    .bind(code(1), order.id, now).run();
  const page = await deliver(lookup(order.id));
  assert.equal(page.status, 200);
  assert.notEqual((await page.json()).code, code(1));
  assert.equal(env.DB.rows('SELECT COUNT(*) AS count FROM activation_codes')[0].count, 1);
});

test('a forced code fingerprint collision advances the generation', async t => {
  const purchaseId = 'ef'.repeat(12);
  const mock = t.mock.method(crypto, 'getRandomValues', bytes => bytes.fill(0xef));
  const first = await codeFingerprint(await deriveCode(codeKey, purchaseId, 0));
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  env.DB.prepare(`INSERT INTO purchases(id,checkout_session,payment_intent,code_fingerprint,created_at)
    VALUES(?,?,?,?,?)`).bind('aa'.repeat(12), 'cs_test_otherotherxx', 'pi_otherotherxx', first, now).run();
  const order = session('cs_test_collisionxxx');
  assert.equal((await deliver(event('checkout.session.completed', order))).status, 200);
  const [purchase] = purchases(env);
  assert.equal(mock.mock.callCount(), 1);
  assert.equal(purchase.id, purchaseId);
  assert.equal(purchase.code_generation, 1);
  assert.equal(purchase.code_fingerprint, await codeFingerprint(await deriveCode(codeKey, purchaseId, 1)));
});

test('sales region policy covers the EU, separately coded territories, EEA and UK', () => {
  for (const country of 'AT BE BG CY CZ DE DK EE ES FI FR GR HR HU IE IT LT LU LV MT NL PL PT RO SE SI SK AX GF GP MQ RE YT MF IS LI NO GB'.split(' '))
    assert.ok(salesUnavailable(country), country);
  for (const country of ['AU', 'US', 'JP', 'CH', 'XX', 'T1', '', null])
    assert.equal(salesUnavailable(country), false, country);
});

test('buy redirects by country, allows unknown or Tor, and never caches the answer', async t => {
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  const unavailable = env.ACTIVATION_ORIGIN + '/pro/?region=unavailable';
  const stripe = env.STRIPE_PAYMENT_LINK_URL + '?locale=en';
  for (const [country, target] of [['DE', unavailable], ['gb', unavailable],
    ['AU', stripe], ['XX', stripe], ['T1', stripe], [null, stripe]]) {
    const headers = country ? {'CF-IPCountry':country} : {};
    const response = await deliver(new Request('https://example.invalid/v1/buy', {headers}));
    assert.equal(response.status, 302);
    assert.equal(response.headers.get('location'), target);
    assert.equal(response.headers.get('cache-control'), 'no-store');
  }
  env.STRIPE_PAYMENT_LINK_URL = 'http://example.invalid';
  assert.equal((await deliver(new Request('https://example.invalid/v1/buy'))).status, 503);
});

test('a blocked billing or card country triggers an idempotent full refund across both fulfillment paths', async t => {
  const bill = session('cs_test_blockedbilling', {customer_details:{address:{country:'DE'}}});
  const card = session('cs_test_blockedcard');
  const {env, deliver, requests} = setup({stripe:{[bill.id]:bill}, cards:{[card.payment_intent]:{card:{country:'GB'}}}});
  t.after(() => env.DB.close());
  assert.equal((await deliver(lookup(bill.id))).status, 410);
  assert.deepEqual(await (await deliver(lookup(bill.id))).json(), {error:'REGION_UNAVAILABLE'});
  assert.equal((await deliver(event('checkout.session.async_payment_succeeded', card))).status, 200);
  assert.equal((await deliver(event('checkout.session.completed', card))).status, 200);
  assert.equal((await deliver(lookup(card.id))).status, 410);
  assert.ok(purchases(env).every(row => row.revoke_reason === 'region' && row.code_fingerprint === null));
  const refunds = requests.filter(request => request.pathname === '/v1/refunds');
  assert.deepEqual(refunds.map(request => request.body.toString()),
    [`payment_intent=${bill.payment_intent}`, `payment_intent=${card.payment_intent}`]);
  assert.deepEqual(refunds.map(request => request.headers['idempotency-key']),
    [`vesqen-region-v1-${bill.payment_intent}`, `vesqen-region-v1-${card.payment_intent}`]);
  assert.equal(requests.filter(request => request.pathname.startsWith('/v1/payment_intents/')).length, 1);
});

test('region revocation survives a refund error and retries with the same key', async t => {
  const order = session('cs_test_refundretry', {customer_details:{address:{country:'NO'}}});
  let started = 0;
  const {env, deliver, requests} = setup({refund:() => ++started === 1
    ? Response.json({error:{message:'private data'}}, {status:502}) : Response.json({id:'re_retry',status:'pending'})});
  t.after(() => env.DB.close());
  const notify = () => deliver(event('checkout.session.completed', order));
  const failed = await notify();
  assert.equal(failed.status, 503);
  assert.deepEqual(await failed.json(), {error:'SERVICE_UNAVAILABLE'});
  assert.equal((await deliver(lookup(order.id))).status, 410);
  assert.equal((await notify()).status, 200);
  assert.equal((await notify()).status, 200);
  assert.equal(started, 2);
  assert.equal(requests[0].headers['idempotency-key'], requests[1].headers['idempotency-key']);
  assert.equal(purchases(env)[0].region_refund_submitted_at, now);
});

test('the migration preserves payment revocations without turning leaked codes into revoked payments', t => {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  const apply = name => db.exec(readFileSync(new URL(`../migrations/${name}`, import.meta.url), 'utf8'));
  apply('0003_activation.sql');
  const insert = db.prepare(`INSERT INTO activation_codes
    (key_id, serial, code, payment_intent, revoked_at, revoke_reason) VALUES (1, ?, ?, ?, ?, ?)`);
  insert.run(1, code(1), 'pi_existingrefund', now, 'refund');
  insert.run(2, code(2), 'pi_existingrefund', now + 1000, 'dispute');
  insert.run(3, code(3), 'pi_leakedcodeonly', now, 'leak');
  insert.run(4, code(4), 'pi_existingrefund', null, null);
  db.prepare('UPDATE activation_codes SET order_id=?, assigned_at=? WHERE serial=4')
    .run('cs_test_legacyduplicate', now + 2000);

  apply('0004_activation_payment_revocations.sql');
  assert.deepEqual(db.prepare('SELECT * FROM activation_payment_revocations').all().map(row => ({...row})), [
    {payment_intent:'pi_existingrefund', revoked_at:now, revoke_reason:'refund'},
  ]);
  assert.equal(db.prepare('SELECT revoke_reason FROM activation_codes WHERE serial=3').get().revoke_reason, 'leak');
  assert.deepEqual({...db.prepare('SELECT revoked_at, revoke_reason FROM activation_codes WHERE serial=4').get()}, {
    revoked_at:now, revoke_reason:'refund',
  });
});

test('buy localizes both closed states and preserves configured Stripe parameters', async t => {
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  env.STRIPE_PAYMENT_LINK_URL += '?source=site&locale=fr';
  for (const [lang, path, locale] of [['en','','en'], ['ja','/ja','ja'], ['zh','/zh','zh'],
    ['zh-hant','/zh-hant','zh-TW'], ['constructor','','en'], ['it','','en']]) {
    const buy = async country => {
      const response = await deliver(new Request('https://example.invalid/v1/buy?lang=' + lang,
        {headers:{'CF-IPCountry':country}}));
      assert.equal(response.status, 302);
      assert.equal(response.headers.get('cache-control'), 'no-store');
      return response.headers.get('location');
    };
    env.SALES_OPEN = 'open';
    assert.equal(await buy('AU'), 'https://buy.stripe.com/test_checkout?source=site&locale=' + locale);
    assert.equal(await buy('GB'), env.ACTIVATION_ORIGIN + path + '/pro/?region=unavailable');
    for (const value of ['closed', undefined, 'typo']) {
      env.SALES_OPEN = value;
      assert.equal(await buy('GB'), env.ACTIVATION_ORIGIN + path + '/pro/?sales=closed');
      assert.equal(await buy('AU'), env.ACTIVATION_ORIGIN + path + '/pro/?sales=closed');
    }
  }
  env.ACTIVATION_ORIGIN = 'http://example.invalid';
  assert.equal((await deliver(new Request('https://example.invalid/v1/buy'))).status, 503);
});

test('a sales pause preserves fulfillment and an ingestion pause never sends buyers to checkout', async t => {
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  const buy = () => deliver(new Request('https://example.invalid/v1/buy'));
  const order = session('cs_test_aaaaaaaaaaaa');
  env.SALES_OPEN = 'closed';
  assert.equal((await deliver(event('checkout.session.completed', order))).status, 200);
  const response = await deliver(lookup(order.id));
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('access-control-allow-origin'), env.ACTIVATION_ORIGIN);
  assert.equal((await response.json()).emailStatus, 'skipped');
  env.ACTIVATION_INGEST = 'closed';
  assert.equal((await buy()).headers.get('location'), env.ACTIVATION_ORIGIN + '/pro/?sales=closed');
  env.SALES_OPEN = 'open';
  assert.equal((await buy()).headers.get('location'), env.ACTIVATION_ORIGIN + '/pro/?sales=closed');
  const paused = await deliver(lookup(order.id));
  assert.equal(paused.status, 503);
  assert.deepEqual(await paused.json(), {error:'SERVICE_PAUSED'});
  assert.equal(paused.headers.get('access-control-allow-origin'), env.ACTIVATION_ORIGIN);
});

test('ingestion is closed by default and validation precedes Stripe or D1 access', async t => {
  for (const ingest of [undefined, 'closed', 'typo']) {
    const env = {ACTIVATION_INGEST:ingest, SALES_OPEN:'open'};
    for (const request of [event('checkout.session.completed', session('cs_test_aaaaaaaaaaaa')),
      lookup('cs_test_aaaaaaaaaaaa'), new Request('https://example.invalid/v1/buy')])
      assert.equal((await handle(request, env, now)).status, 503);
  }
  const {env, deliver} = setup(); t.after(() => env.DB.close());
  assert.equal((await deliver(lookup('not-a-session'))).status, 400);
  assert.equal((await deliver(new Request('https://example.invalid/v1/activation?session=cs_test_aaaaaaaaaaaa&x=1'))).status, 400);
  assert.equal((await deliver(new Request('https://example.invalid/v1/stripe/webhook'))).status, 405);
  assert.deepEqual(env.calls, []);
  env.ACTIVATION_LIMITER = {limit:async () => ({success:false})};
  assert.equal((await deliver(lookup('cs_test_aaaaaaaaaaaa'))).status, 429);
});

test('the API host verifies the activation link and sends browsers on to the website', async () => {
  const env = {DB:null}; // Neither answer touches storage, and both work while sales are closed.
  const links = await handle(new Request('https://example.invalid/.well-known/assetlinks.json'), env, now);
  assert.equal(links.status, 200);
  assert.equal(links.headers.get('content-type'), 'application/json');
  const [statement] = await links.json();
  assert.deepEqual(statement.relation, ['delegate_permission/common.handle_all_urls']);
  assert.equal(statement.target.package_name, 'io.github.sumirenokai.vesqen');
  // The application signing certificate of docs/release-keys/vesqen-app-signing-v1-cert.pem.
  assert.deepEqual(statement.target.sha256_cert_fingerprints,
    ['74:3E:96:FC:B7:1D:C5:81:88:49:68:19:A0:01:A2:7C:D8:8D:90:91:62:C5:AE:92:9C:87:BF:A2:9A:B8:62:93']);
  const english = await handle(new Request('https://example.invalid/activate', {headers:{'accept-language':'en-AU,en;q=0.9'}}), env, now);
  assert.equal(english.status, 302);
  assert.equal(english.headers.get('location'), 'https://vesqen.sumirenokai.com/activate/');
  const chinese = await handle(new Request('https://example.invalid/activate/', {headers:{'accept-language':'zh-CN,zh;q=0.9,en;q=0.8'}}), env, now);
  assert.equal(chinese.headers.get('location'), 'https://vesqen.sumirenokai.com/zh/activate/');
  assert.equal((await handle(new Request('https://example.invalid/activate', {method:'POST'}), env, now)).status, 405);
});

test('activation fallback matches the website language without consuming the code fragment', async () => {
  for (const [header, path] of [['zh-TW','/zh-hant'], ['zh-Hant-HK','/zh-hant'], ['zh-MO','/zh-hant'],
    ['zh-Hans-TW','/zh'], ['zh-CN','/zh'], ['ja-JP','/ja'], ['en-US',''], ['', ''],
    ['fr,ja;q=0.7,zh;q=0.4','/ja'], ['ja;q=0,zh-HK;q=0.6','/zh-hant'], ['en,ja','']]) {
    const request = new Request('https://example.invalid/activate', {headers:{'accept-language':header}});
    const response = await handle(request, {}, now);
    assert.equal(response.headers.get('location'), 'https://vesqen.sumirenokai.com' + path + '/activate/', header);
    assert.equal(response.headers.get('vary'), 'accept-language');
  }
});

const restricted = session('cs_test_restrictedregion', {customer_details:{address:{country:'DE'}}});
const regionRefund = {id:'re_1234567890', payment_intent:restricted.payment_intent, status:'pending'};
const checkoutEvent = () => event('checkout.session.completed', restricted);

for (const status of ['pending','requires_action','succeeded','failed','canceled']) {
  test('region refund state is retained without another POST: ' + status, async t => {
    const {env, deliver, requests} = setup({refund:() => Response.json({...regionRefund,status})});
    t.after(() => env.DB.close());
    assert.equal((await deliver(checkoutEvent())).status, 200);
    assert.equal((await deliver(checkoutEvent())).status, 200);
    assert.equal(requests.length, 1);
    assert.equal(purchases(env)[0].region_refund_status, status);
    const review = env.DB.rows(pendingRegionRefundsSql());
    assert.deepEqual(review.map(r => [r.region_refund_id,r.region_refund_status]),
      status === 'succeeded' ? [] : [[regionRefund.id,status]]);
    assert.equal((await deliver(lookup(restricted.id))).status, 410);
  });
}

test('refund events survive an early charge notice, duplicates and stale status updates', async t => {
  const {env, deliver, requests} = setup({refund:async () => {
    await deliver(event('charge.refunded', {payment_intent:restricted.payment_intent,refunded:true}));
    await deliver(event('refund.failed', {...regionRefund,status:'failed'}));
    return Response.json(regionRefund);
  }});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 200);
  assert.equal(purchases(env)[0].region_refund_status, 'failed');
  for (const type of ['refund.failed','refund.updated','refund.updated'])
    assert.equal((await deliver(event(type, {...regionRefund,status:type==='refund.failed'?'failed':'pending'}))).status, 200);
  await deliver(checkoutEvent());
  assert.equal(requests.length, 1);
  assert.equal(env.DB.rows(pendingRegionRefundsSql())[0].region_refund_status, 'failed');
});

test('only matching mode and refund ID may resolve or reopen a region refund', async t => {
  const {env, deliver} = setup({refund:() => Response.json(regionRefund)});
  t.after(() => env.DB.close());
  await deliver(checkoutEvent());
  const success = {...regionRefund,status:'succeeded'};
  await deliver(event('refund.updated', success, {livemode:true}));
  await deliver(event('refund.updated', {...success,id:'re_other'}));
  assert.equal(purchases(env)[0].region_refund_status, 'pending');
  await deliver(event('refund.updated', success));
  await deliver(event('refund.updated', regionRefund));
  assert.equal(env.DB.rows(pendingRegionRefundsSql()).length, 0);
  await deliver(event('refund.failed', {...regionRefund,status:'failed'}));
  assert.equal(env.DB.rows(pendingRegionRefundsSql())[0].region_refund_status, 'failed');
});

test('an already refunded charge requires a confirmed Stripe refund lookup', async t => {
  const {env, deliver, requests} = setup({refund:(init, params) => {
    if (init.method === 'POST') return Response.json({error:{code:'charge_already_refunded'}},{status:400});
    assert.equal(params.get('payment_intent'), restricted.payment_intent);
    return Response.json({data:[regionRefund],has_more:false});
  }});
  t.after(() => env.DB.close());
  await deliver(checkoutEvent());
  assert.deepEqual(requests.map(r => r.method), ['POST','GET']);
  assert.equal(env.DB.rows(pendingRegionRefundsSql())[0].region_refund_id, regionRefund.id);
});

test('a dispute never hides a pending refund and event timestamps order interim changes', async t => {
  const {env, deliver, requests} = setup({refund:() => Response.json(regionRefund)});
  t.after(() => env.DB.close());
  await deliver(checkoutEvent());
  await deliver(event('charge.dispute.created', {payment_intent:restricted.payment_intent}));
  await deliver(event('refund.updated', {...regionRefund,status:'requires_action'}, {created:200}));
  await deliver(event('refund.updated', regionRefund, {created:100}));
  await deliver(checkoutEvent());
  const review = env.DB.rows(pendingRegionRefundsSql());
  assert.deepEqual(review.map(r => [r.region_refund_status,r.payment_revocation_reason]), [['requires_action','dispute']]);
  assert.equal(requests.length, 1);
  assert.equal((await deliver(lookup(restricted.id))).status, 410);
});

test('an ambiguous already-refunded response remains visible for manual review', async t => {
  const {env, deliver} = setup({refund:init => init.method === 'POST'
    ? Response.json({error:{code:'charge_already_refunded'}},{status:400})
    : Response.json({data:[regionRefund,{...regionRefund,id:'re_other'}],has_more:false})});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 503);
  const review = env.DB.rows(pendingRegionRefundsSql());
  assert.equal(review.length, 1);
  assert.equal(review[0].region_refund_status, null);
  assert.equal((await deliver(lookup(restricted.id))).status, 410);
});

test('an unrelated refund on the same payment cannot bind before the POST returns', async t => {
  const {env, deliver} = setup({refund:async () => {
    await deliver(event('refund.updated', {...regionRefund,id:'re_partial',status:'succeeded'}));
    await deliver(event('refund.failed', {...regionRefund,status:'failed'}));
    return Response.json(regionRefund);
  }});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 200);
  assert.deepEqual(env.DB.rows('SELECT * FROM early_region_refunds'), []);
  const review = env.DB.rows(pendingRegionRefundsSql());
  assert.deepEqual(review.map(row => [row.region_refund_id,row.region_refund_status]), [[regionRefund.id,'failed']]);
});

test('migration 0006 keeps submitted purchases without a confirmed refund in the review list', t => {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  const apply = name => db.exec(readFileSync(new URL(`../migrations/${name}`, import.meta.url), 'utf8'));
  apply('0003_activation.sql');
  apply('0004_activation_payment_revocations.sql');
  apply('0005_purchases_and_activations.sql');
  db.prepare(`INSERT INTO purchases
    (id,checkout_session,payment_intent,created_at,revoked_at,revoke_reason,region_refund_submitted_at)
    VALUES(?,?,?,?,?,'region',?)`).run('ab'.repeat(12),restricted.id,restricted.payment_intent,now,now,now);
  apply('0006_region_refunds.sql');
  const [legacy] = db.prepare(pendingRegionRefundsSql()).all();
  assert.equal(legacy.payment_intent, restricted.payment_intent);
  assert.equal(legacy.region_refund_id, null);
  assert.equal(legacy.region_refund_status, null);
});

test('opaque refund IDs survive submission, updates and failure notifications', async t => {
  const refund = {...regionRefund, id:'pyr_1234567890'};
  const {env, deliver} = setup({refund:() => Response.json(refund)});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 200);
  assert.equal(purchases(env)[0].region_refund_id, refund.id);
  assert.equal(purchases(env)[0].region_refund_status, 'pending');
  await deliver(event('refund.updated', {...refund,status:'succeeded'}));
  assert.deepEqual(env.DB.rows(pendingRegionRefundsSql()), []);
  await deliver(event('refund.failed', {...refund,status:'failed'}));
  const review = env.DB.rows(pendingRegionRefundsSql());
  assert.deepEqual(review.map(row => [row.region_refund_id,row.region_refund_status]), [[refund.id,'failed']]);
});

test('empty, non-string and oversized refund IDs cannot confirm a refund', async t => {
  for (const id of ['', '  ', null, 123, 're_' + 'x'.repeat(253)]) {
    const {env, deliver} = setup({refund:() => Response.json({...regionRefund,id,status:'succeeded'})});
    t.after(() => env.DB.close());
    assert.equal((await deliver(checkoutEvent())).status, 503);
    assert.equal(env.DB.rows(pendingRegionRefundsSql())[0].region_refund_id, null);
  }
});

test('a full charge notice after a timeout lets checkout recover the same refund and early success', async t => {
  const stripeRefunds = new Map();
  const {env, deliver, requests} = setup({refund:init => {
    const key = init.headers['idempotency-key'];
    if (!stripeRefunds.has(key)) {
      stripeRefunds.set(key, regionRefund);
      throw new DOMException('Timed out after submission', 'TimeoutError');
    }
    return Response.json(stripeRefunds.get(key));
  }});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 503);
  assert.equal((await deliver(event('charge.refunded', {payment_intent:restricted.payment_intent,refunded:true}))).status, 200);
  assert.equal((await deliver(event('refund.updated', {...regionRefund,status:'succeeded'}))).status, 200);
  assert.equal(env.DB.rows('SELECT * FROM early_region_refunds').length, 1);
  assert.equal((await deliver(checkoutEvent())).status, 200);
  assert.deepEqual(env.DB.rows(pendingRegionRefundsSql()), []);
  assert.deepEqual(env.DB.rows('SELECT * FROM early_region_refunds'), []);
  assert.equal(purchases(env)[0].region_refund_id, regionRefund.id);
  assert.equal(purchases(env)[0].region_refund_status, 'succeeded');
  await deliver(checkoutEvent());
  assert.equal(requests.length, 2);
  assert.equal(requests[0].headers['idempotency-key'], requests[1].headers['idempotency-key']);
  assert.equal(stripeRefunds.size, 1);
  assert.equal((await deliver(lookup(restricted.id))).status, 410);
});

test('a dispute after a timeout prevents another refund submission', async t => {
  const {env, deliver, requests} = setup({refund:() => { throw new DOMException('Timed out', 'TimeoutError'); }});
  t.after(() => env.DB.close());
  assert.equal((await deliver(checkoutEvent())).status, 503);
  await deliver(event('charge.dispute.created', {payment_intent:restricted.payment_intent}));
  assert.equal((await deliver(checkoutEvent())).status, 200);
  assert.equal(requests.length, 1);
  assert.equal(env.DB.rows(pendingRegionRefundsSql())[0].payment_revocation_reason, 'dispute');
});

test('a legacy submission needs a full charge notice to recover a missing refund ID', async t => {
  const {env, deliver, requests} = setup({refund:() => Response.json(regionRefund)});
  t.after(() => env.DB.close());
  const submitted = now - 60000;
  env.DB.db.prepare(`INSERT INTO purchases
    (id,checkout_session,payment_intent,created_at,revoked_at,revoke_reason,region_refund_submitted_at)
    VALUES(?,?,?,?,?,'region',?)`).run('ab'.repeat(12),restricted.id,restricted.payment_intent,submitted,submitted,submitted);
  await deliver(checkoutEvent());
  assert.equal(requests.length, 0);
  await deliver(event('charge.refunded', {payment_intent:restricted.payment_intent,refunded:true}));
  await deliver(event('refund.updated', {...regionRefund,status:'succeeded'}));
  await deliver(checkoutEvent());
  assert.equal(requests.length, 1);
  assert.equal(purchases(env)[0].region_refund_submitted_at, submitted);
  assert.equal(purchases(env)[0].region_refund_id, regionRefund.id);
  assert.deepEqual(env.DB.rows(pendingRegionRefundsSql()), []);
});
