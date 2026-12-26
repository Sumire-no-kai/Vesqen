import {CLAIM_MS, mailQuotaSql, recipient, sendFirstEmail} from './purchase-email.js';
import {emailLocale, purchaseMessage} from './purchase-message.js';
import {InvalidRequest, readBoundedText} from './validation.js';
import {codeFingerprint, deriveCode, displayCode, randomLicenseId} from './purchase-code.js';
import {salesUnavailable} from './sales-regions.js';
import {languagePath} from './app-links.js';
import {blockedCheckout, eligibleCheckout, refundBlockedPurchase, retrieveCheckout, SESSION_ID,
  stripeId, stripeModeMatches, validPaymentIntent, validRefund} from './stripe-purchases.js';

const SIGNATURE_TOLERANCE_SECONDS = 300;
const SERVICE_UNAVAILABLE = {error:'SERVICE_UNAVAILABLE'};

function reply(status, value, extra = {}) {
  return new Response(JSON.stringify(value), {
    status, headers:{'content-type':'application/json; charset=utf-8','cache-control':'no-store','x-content-type-options':'nosniff', ...extra},
  });
}

export const isActivationPath = path => ['/v1/stripe/webhook', '/v1/activation', '/v1/buy'].includes(path);

export async function handleActivation(request, env, now, fetcher, ctx) {
  const url = new URL(request.url);
  const cors = url.pathname === '/v1/activation' && env.ACTIVATION_ORIGIN
    ? {'access-control-allow-origin':env.ACTIVATION_ORIGIN, vary:'origin'} : {};
  try {
    if (url.pathname === '/v1/buy') {
      if (request.method !== 'GET') return reply(405, {error:'METHOD_NOT_ALLOWED'});
      return buyRedirect(request, url, env);
    }
    if (env.ACTIVATION_INGEST !== 'open') return reply(503, {error:'SERVICE_PAUSED'}, cors);
    if (url.pathname === '/v1/stripe/webhook') {
      if (request.method !== 'POST') return reply(405, {error:'METHOD_NOT_ALLOWED'});
      return await webhook(request, env, now, fetcher, ctx);
    }
    if (request.method !== 'GET') return reply(405, {error:'METHOD_NOT_ALLOWED'}, cors);
    return await activationPage(url, env, now, fetcher, cors, ctx);
  } catch (error) {
    if (error instanceof InvalidRequest) return reply(error.status, {error:'INVALID_REQUEST'}, cors);
    return reply(503, SERVICE_UNAVAILABLE, cors);
  }
}

function buyRedirect(request, url, env) {
  const lang = url.searchParams.get('lang');
  const closed = env.SALES_OPEN !== 'open' || env.ACTIVATION_INGEST !== 'open';
  let location;
  if (closed || salesUnavailable(request.headers.get('CF-IPCountry'))) {
    location = new URL(languagePath(lang) + '/pro/', env.ACTIVATION_ORIGIN);
    location.search = closed ? 'sales=closed' : 'region=unavailable';
  } else {
    location = new URL(env.STRIPE_PAYMENT_LINK_URL);
    location.searchParams.set('locale', lang === 'zh-hant' ? 'zh-TW' : ['zh', 'ja'].includes(lang) ? lang : 'en');
  }
  if (location.protocol !== 'https:' || location.username || location.password)
    return reply(503, SERVICE_UNAVAILABLE);
  return new Response(null, {status:302, headers:{location:location.href, 'cache-control':'no-store', vary:'CF-IPCountry'}});
}

function revoked(purchase, cors) {
  return reply(410, {error:purchase.revoke_reason === 'region' ? 'REGION_UNAVAILABLE' : 'REVOKED'}, cors);
}

async function activationPage(url, env, now, fetcher, cors, ctx) {
  const session = url.searchParams.get('session');
  if ([...url.searchParams.keys()].length !== 1 || !SESSION_ID.test(session ?? ''))
    return reply(400, {error:'INVALID_REQUEST'}, cors);
  if (!(await env.ACTIVATION_LIMITER.limit({key:'activation'})).success) return reply(429, {error:'RATE_LIMITED'}, cors);

  let purchase = await purchaseFor(env, session);
  if (!purchase) {
    const checkout = await retrieveCheckout(env, fetcher, session);
    if (checkout?.id !== session || !eligibleCheckout(checkout, env)) return reply(404, {error:'NOT_FOUND'}, cors);
    if (checkout.payment_status !== 'paid') return reply(409, {error:'NOT_PAID'}, cors);
    purchase = await fulfill(env, checkout, now, fetcher, ctx);
    if (!purchase) return reply(404, {error:'NOT_FOUND'}, cors);
  }
  if (purchase.revoked_at !== null) return revoked(purchase, cors);

  const code = await deriveCode(env.CODE_KEY, purchase.id, purchase.code_generation);
  const fingerprint = await codeFingerprint(code);
  const current = await purchaseFor(env, session);
  if (current?.revoked_at != null) return revoked(current, cors);
  if (current?.code_fingerprint !== fingerprint) return reply(503, SERVICE_UNAVAILABLE, cors);
  return reply(200, {code:displayCode(code), emailStatus:current.email_status ?? 'skipped'}, cors);
}

async function webhook(request, env, now, fetcher, ctx) {
  if (!env.STRIPE_WEBHOOK_SECRET) return reply(503, SERVICE_UNAVAILABLE);
  const payload = await readBoundedText(request.body, 262144);
  if (!(await signed(payload, request.headers.get('stripe-signature'), env.STRIPE_WEBHOOK_SECRET, now)))
    return reply(400, {error:'INVALID_SIGNATURE'});
  let event;
  try { event = JSON.parse(payload); }
  catch (error) {
    if (error instanceof SyntaxError) return reply(400, {error:'INVALID_REQUEST'});
    throw error;
  }
  const object = event?.data?.object ?? {};
  switch (event?.type) {
    case 'checkout.session.completed':
    case 'checkout.session.async_payment_succeeded':
      if (eligibleCheckout(object, env) && object.payment_status === 'paid') await fulfill(env, object, now, fetcher, ctx);
      break;
    case 'refund.updated':
    case 'refund.failed':
      if (stripeModeMatches(event.livemode, env.STRIPE_MODE) && validRefund(object)) {
        await updateRegionRefund(env, object, event.created ?? 0);
      }
      break;
    case 'charge.refunded':
      if (stripeModeMatches(event.livemode, env.STRIPE_MODE) && object.refunded === true)
        await revokePayment(env, stripeId(object.payment_intent), 'refund', now);
      break;
    case 'charge.dispute.created':
      if (stripeModeMatches(event.livemode, env.STRIPE_MODE))
        await revokePayment(env, stripeId(object.payment_intent), 'dispute', now);
      break;
    default:
      break;
  }
  return reply(200, {received:true});
}

async function purchaseFor(env, session) {
  const {results} = await env.DB.prepare('SELECT * FROM purchases WHERE checkout_session=?').bind(session).all();
  return results[0] ?? null;
}

async function paymentRevocation(env, paymentIntent) {
  const {results} = await env.DB.prepare('SELECT revoke_reason FROM activation_payment_revocations WHERE payment_intent=?')
    .bind(paymentIntent).all();
  return results[0]?.revoke_reason;
}

async function fulfill(env, checkout, now, fetcher, ctx) {
  const paymentIntent = stripeId(checkout.payment_intent);
  if (!validPaymentIntent(paymentIntent)) throw new Error('invalid_payment_intent');

  let purchase = await purchaseFor(env, checkout.id);
  if (purchase && purchase.payment_intent !== paymentIntent) return null;
  if (purchase?.revoke_reason === 'region') return finishRegionRefund(env, purchase, now, fetcher);
  if (purchase?.revoked_at != null) return purchase;

  const earlierRevocation = await paymentRevocation(env, paymentIntent);
  // A new paid order must go through the region check unless it is already reversed.
  const blocked = !earlierRevocation && await blockedCheckout(checkout, paymentIntent, env, fetcher);
  if (blocked && purchase) {
    await env.DB.prepare(`UPDATE purchases SET revoked_at=?, revoke_reason='region'
      WHERE id=? AND revoked_at IS NULL`).bind(now, purchase.id).run();
    purchase = await purchaseFor(env, checkout.id);
  }
  if (!purchase) purchase = await insertPurchase(env, checkout, paymentIntent, now, blocked, earlierRevocation, fetcher, ctx);
  if (purchase?.revoke_reason === 'region') return finishRegionRefund(env, purchase, now, fetcher);
  return purchase;
}

async function insertPurchase(env, checkout, paymentIntent, now, blocked, earlierRevocation, fetcher, ctx) {
  const checkoutId = checkout.id;
  const to = recipient(env, checkout);
  const id = randomLicenseId();
  for (let generation = 0; generation < 32; generation++) {
    const code = blocked || earlierRevocation ? null : await deriveCode(env.CODE_KEY, id, generation);
    const fingerprint = code && await codeFingerprint(code);
    // Read the prior revocation inside the write, including refunds that raced the Stripe lookup.
    const {results} = await env.DB.prepare(`WITH claim AS MATERIALIZED (
        SELECT revoked_at, revoke_reason, CASE
          WHEN revoked_at IS NOT NULL OR ?5 THEN NULL
          WHEN ?8 AND ${mailQuotaSql} THEN 'sending' ELSE 'skipped' END AS status
        FROM (SELECT 1) LEFT JOIN activation_payment_revocations ON payment_intent=?4
      ) INSERT INTO purchases
      (id,checkout_session,payment_intent,created_at,revoked_at,revoke_reason,code_fingerprint,code_generation,
       email_status,email_attempts,email_last_attempt_at,email_next_at,email_generation)
      SELECT ?1,?3,?4,?2,COALESCE(revoked_at,CASE WHEN ?5 THEN ?2 END),
        COALESCE(revoke_reason,CASE WHEN ?5 THEN 'region' END),
        CASE WHEN revoked_at IS NULL THEN ?6 END,?7,status,status IS 'sending',
        CASE WHEN status='sending' THEN ?2 END,CASE WHEN status='sending' THEN ?2+?9 END,
        CASE WHEN status='sending' THEN ?7 END
      FROM claim WHERE true ON CONFLICT DO NOTHING RETURNING *`)
      .bind(id, now, checkoutId, paymentIntent, Number(blocked), fingerprint, generation, Number(!!to),
        CLAIM_MS).all();
    if (results.length) {
      const purchase = results[0];
      if (purchase.email_status === 'sending') {
        const message = purchaseMessage(emailLocale(checkout.locale), code);
        ctx.waitUntil(sendFirstEmail(env, fetcher, purchase, to, message));
      }
      return purchase;
    }
    const existing = await purchaseFor(env, checkoutId);
    if (existing) {
      if (existing.payment_intent !== paymentIntent) return null;
      // A concurrent request may have had less complete country information.
      if (blocked && existing.revoked_at === null) {
        await env.DB.prepare(`UPDATE purchases SET revoked_at=?, revoke_reason='region'
          WHERE id=? AND revoked_at IS NULL`).bind(now, existing.id).run();
        return purchaseFor(env, checkoutId);
      }
      return existing;
    }
    const duplicate = await env.DB.prepare('SELECT id FROM purchases WHERE payment_intent=?').bind(paymentIntent).all();
    if (duplicate.results.length) return null;
  }
  throw new Error('purchase_id_or_code_collision');
}

async function finishRegionRefund(env, purchase, now, fetcher) {
  if (purchase.region_refund_id !== null) return purchase;
  const reason = await paymentRevocation(env, purchase.payment_intent);
  // A full charge notice can race a lost POST response. Replay only with the same
  // idempotency key. Never initiate a refund for a dispute or an unconfirmed legacy submission.
  if (reason === 'refund' || (!reason && purchase.region_refund_submitted_at === null)) {
    const refund = await refundBlockedPurchase(env, fetcher, purchase.payment_intent);
    // Only the Stripe response identifies our refund. Consume an early event
    // for that exact ID and discard other events for the payment atomically.
    await env.DB.batch([
      env.DB.prepare(`UPDATE purchases SET region_refund_submitted_at=COALESCE(region_refund_submitted_at,?1),
        region_refund_id=?2,
        region_refund_status=?3 WHERE id=?4 AND revoke_reason='region' AND region_refund_id IS NULL`)
        .bind(now, refund.id, refund.status, purchase.id),
      env.DB.prepare(`UPDATE purchases AS p SET region_refund_status=e.region_refund_status,
        region_refund_event_at=e.region_refund_event_at FROM early_region_refunds AS e
        WHERE p.id=?1 AND p.region_refund_id=e.refund_id AND p.payment_intent=e.payment_intent
          AND p.region_refund_status NOT IN ('failed','canceled')
          AND (p.region_refund_status<>'succeeded' OR e.region_refund_status IN ('failed','canceled'))`)
        .bind(purchase.id),
      env.DB.prepare('DELETE FROM early_region_refunds WHERE payment_intent=?').bind(purchase.payment_intent),
    ]);
  }
  return purchase;
}

// A failure can follow success. Neither a duplicate nor a delayed in-progress
// update can reverse a terminal outcome. Stripe event times order interim states.
const refundCanAdvance = `region_refund_status NOT IN ('failed','canceled') AND
  (?1 IN ('failed','canceled') OR (region_refund_status<>'succeeded' AND
    (?1='succeeded' OR region_refund_event_at IS NULL OR ?2>=region_refund_event_at)))`;

async function updateRegionRefund(env, refund, eventAt) {
  const values = [refund.status, eventAt, refund.id, stripeId(refund.payment_intent)];
  await env.DB.batch([
    env.DB.prepare(`UPDATE purchases SET region_refund_status=?1, region_refund_event_at=?2
      WHERE revoke_reason='region' AND region_refund_id=?3 AND (?4='' OR payment_intent=?4)
        AND ${refundCanAdvance}`).bind(...values),
    env.DB.prepare(`INSERT INTO early_region_refunds
        (refund_id,payment_intent,region_refund_status,region_refund_event_at)
      SELECT ?3,?4,?1,?2 FROM purchases WHERE payment_intent=?4 AND revoke_reason='region'
        AND region_refund_id IS NULL
      ON CONFLICT(refund_id) DO UPDATE SET region_refund_status=?1,region_refund_event_at=?2
        WHERE payment_intent=?4 AND ${refundCanAdvance}`).bind(...values),
  ]);
}

async function revokePayment(env, paymentIntent, reason, now) {
  if (!validPaymentIntent(paymentIntent)) return;
  await env.DB.batch([
    env.DB.prepare(`INSERT INTO activation_payment_revocations(payment_intent, revoked_at, revoke_reason)
      VALUES(?, ?, ?) ON CONFLICT(payment_intent) DO NOTHING`).bind(paymentIntent, now, reason),
    env.DB.prepare(`UPDATE purchases SET (revoked_at, revoke_reason) =
      (SELECT revoked_at, revoke_reason FROM activation_payment_revocations WHERE payment_intent=?1)
      WHERE payment_intent=?1 AND revoked_at IS NULL`).bind(paymentIntent),
  ]);
}

/** Stripe-Signature: `t=<seconds>,v1=<hex HMAC-SHA256 of "t.payload">`, possibly several v1. */
async function signed(payload, header, secret, now) {
  if (!header) return false;
  const fields = header.split(',').map(part => part.split('='));
  const timestamp = Number(fields.find(([name]) => name === 't')?.[1]);
  const candidates = fields
    .filter(([name, value]) => name === 'v1' && typeof value === 'string')
    .map(([, value]) => value);
  if (!Number.isInteger(timestamp) || Math.abs(now / 1000 - timestamp) > SIGNATURE_TOLERANCE_SECONDS || !candidates.length) return false;
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), {name:'HMAC', hash:'SHA-256'}, false, ['sign']);
  const mac = new Uint8Array(await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(`${timestamp}.${payload}`)));
  const expected = [...mac].map(byte => byte.toString(16).padStart(2, '0')).join('');
  return candidates.some(candidate => sameText(candidate, expected));
}

function sameText(a, b) {
  if (a.length !== b.length) return false;
  let difference = 0;
  for (let i = 0; i < a.length; i++) difference |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return difference === 0;
}
