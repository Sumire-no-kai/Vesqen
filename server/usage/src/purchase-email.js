import {readBoundedText} from './validation.js';
import {deriveCode, codeFingerprint} from './purchase-code.js';
import {emailLocale, purchaseMessage} from './purchase-message.js';
import {eligibleCheckout, retrieveCheckout, stripeId} from './stripe-purchases.js';

const MAX_AGE = 23 * 3600000;
const MAX_ATTEMPTS = 3;
// A claim or failure this old is due again. The hourly job starts at slightly different moments,
// so a full hour here would often miss the next run.
export const CLAIM_MS = 10 * 60000;

// Both writes bind ?1 to the purchase and ?2 to the claim time. Exclude this purchase
// when reclaiming an interrupted send that still holds its original quota slot.
export const mailQuotaSql = `(SELECT COUNT(*) FROM purchases WHERE email_status IN ('sending','sent')
  AND id<>?1 AND email_last_attempt_at>=unixepoch(?2/1000,'unixepoch','start of day')*1000
  AND email_last_attempt_at<unixepoch(?2/1000,'unixepoch','start of day','+1 day')*1000)<50
  AND (SELECT COUNT(*) FROM purchases WHERE email_status IN ('sending','sent')
  AND id<>?1 AND email_last_attempt_at>=unixepoch(?2/1000,'unixepoch','start of month')*1000
  AND email_last_attempt_at<unixepoch(?2/1000,'unixepoch','start of month','+1 month')*1000)<1500`;

export function recipient(env, checkout) {
  if (![env.CODE_MAIL_FROM,env.CODE_MAIL_REPLY_TO,env.RESEND_API_KEY].every(s => typeof s === 'string' && s.trim())) return null;
  const address = checkout?.customer_details?.email;
  return typeof address === 'string' && /^[^\s@,<>;]+@[^\s@,<>;]+$/.test(address) ? address : null;
}

async function send(env, fetcher, purchase, to, message) {
  const body = JSON.stringify({from:env.CODE_MAIL_FROM,to,reply_to:env.CODE_MAIL_REPLY_TO,...message});
  try {
    const response = await fetcher('https://api.resend.com/emails', {
      method:'POST', redirect:'manual', signal:AbortSignal.timeout(10000), body,
      headers:{Authorization:`Bearer ${env.RESEND_API_KEY}`,'content-type':'application/json','User-Agent':'vesqen-api',
        'Idempotency-Key':`purchase-email/${purchase.id}/${purchase.email_generation}`},
    });
    if (response.ok || response.status>=500) {
      if (response.body) void response.body.cancel().catch(() => {});
      return response.ok ? 'sent' : 'retry';
    }
    let name;
    try { name = JSON.parse(await readBoundedText(response.body,8192,10000))?.name; }
    catch { return 'failed'; } // Unknown client errors must not trigger a second send.
    if (name==='daily_quota_exceeded' || name==='monthly_quota_exceeded') return 'skipped';
    if (name==='rate_limit_exceeded' || name==='concurrent_idempotent_requests') return 'retry';
    return 'failed';
  } catch {
    // Do not expose provider errors, which may contain the destination or request body.
    return 'retry';
  }
}

async function finish(env, purchase, outcome) {
  const next = purchase.email_last_attempt_at + CLAIM_MS;
  const retry = outcome==='retry' && purchase.email_attempts<MAX_ATTEMPTS && next<purchase.created_at+MAX_AGE;
  // A late response cannot overwrite a newer attempt.
  await env.DB.prepare(`UPDATE purchases SET email_status=?,email_next_at=?
    WHERE id=? AND email_status='sending' AND email_attempts=?`)
    .bind(outcome==='retry' ? 'failed' : outcome, retry ? next : null, purchase.id, purchase.email_attempts).run();
}

export async function sendFirstEmail(env, fetcher, purchase, to, message) {
  const {results} = await env.DB.prepare(`SELECT id FROM purchases WHERE id=? AND revoked_at IS NULL
    AND code_generation=email_generation AND code_fingerprint=? AND email_status='sending' AND email_attempts=1`)
    .bind(purchase.id,purchase.code_fingerprint).all();
  const outcome = results.length ? await send(env,fetcher,purchase,to,message) : 'skipped';
  await finish(env,purchase,outcome);
}

async function retryOne(env, fetcher, purchase) {
  let to, locale, message, outcome;
  if (Date.now() >= purchase.created_at+MAX_AGE || purchase.email_attempts>=MAX_ATTEMPTS) outcome = 'failed';
  else if (purchase.code_generation !== purchase.email_generation) outcome = 'skipped';
  else {
    try {
      const checkout = await retrieveCheckout(env,fetcher,purchase.checkout_session);
      if (!eligibleCheckout(checkout,env) || checkout.id!==purchase.checkout_session ||
          checkout.payment_status!=='paid' || stripeId(checkout.payment_intent)!==purchase.payment_intent) outcome = 'failed';
      else {
        to = recipient(env,checkout);
        if (!to) outcome = 'skipped';
        locale = emailLocale(checkout.locale);
      }
    } catch { outcome = 'retry'; }
    if (to) {
      const code = await deriveCode(env.CODE_KEY,purchase.id,purchase.email_generation);
      if (await codeFingerprint(code)!==purchase.code_fingerprint) outcome = 'failed';
      message = purchaseMessage(locale,code);
    }
  }
  // Read Stripe first, then recheck the record and claim in the same write immediately before sending.
  const now = Date.now();
  if (now >= purchase.created_at+MAX_AGE) outcome = 'failed';
  const {results} = await env.DB.prepare(`WITH claim AS MATERIALIZED (
    SELECT CASE WHEN code_generation<>email_generation OR code_fingerprint<>?3 THEN 'skipped'
      WHEN ?4 IS NOT NULL THEN ?4 WHEN ${mailQuotaSql} THEN 'sending' ELSE 'skipped' END AS status
    FROM purchases WHERE id=?1 AND revoked_at IS NULL AND email_attempts=?5 AND email_next_at<=?2
  ) UPDATE purchases SET email_status=CASE WHEN status='retry' THEN 'failed' ELSE status END,
    email_attempts=email_attempts+(status IN ('sending','retry')),
    email_last_attempt_at=CASE WHEN status IN ('sending','retry') THEN ?2 ELSE email_last_attempt_at END,
    email_next_at=CASE WHEN status='sending' THEN ?2+?6
      WHEN status='retry' AND email_attempts+1<?7 AND ?2+?6<created_at+?8 THEN ?2+?6 END
    FROM claim WHERE id=?1 RETURNING *`)
    .bind(purchase.id,now,purchase.code_fingerprint,outcome ?? null,purchase.email_attempts,
      CLAIM_MS,MAX_ATTEMPTS,MAX_AGE).all();
  const claimed = results[0];
  if (claimed?.email_status==='sending') await finish(env,claimed,await send(env,fetcher,claimed,to,message));
}

export async function retryEmails(env, fetcher = fetch) {
  if (env.ACTIVATION_INGEST!=='open') return;
  const {results} = await env.DB.prepare(`SELECT * FROM purchases WHERE email_next_at<=? AND revoked_at IS NULL
    ORDER BY email_next_at,id LIMIT 20`).bind(Date.now()).all();
  for (const purchase of results) await retryOne(env,fetcher,purchase);
}
