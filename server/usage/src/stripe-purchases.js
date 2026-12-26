import {readBoundedText} from './validation.js';
import {salesUnavailable} from './sales-regions.js';

export const SESSION_ID = /^cs_(?:test|live)_[A-Za-z0-9]{10,200}$/;
export const PAYMENT_INTENT = /^pi_[A-Za-z0-9]{10,200}$/;
const PAYMENT_LINK = /^plink_[A-Za-z0-9_]+$/;

export function stripeId(value) {
  return typeof value === 'string' ? value : typeof value?.id === 'string' ? value.id : '';
}

export const validPaymentIntent = value => typeof value === 'string' && PAYMENT_INTENT.test(value);

export function stripeModeMatches(livemode, mode) {
  return (mode === 'live' && livemode === true) || (mode === 'test' && livemode === false);
}

export function eligibleCheckout(session, env) {
  return typeof session?.id === 'string' && SESSION_ID.test(session.id) && session.mode === 'payment' &&
    session.id.startsWith(`cs_${env.STRIPE_MODE}_`) && stripeModeMatches(session.livemode, env.STRIPE_MODE) &&
    typeof env.STRIPE_PAYMENT_LINK === 'string' && PAYMENT_LINK.test(env.STRIPE_PAYMENT_LINK) &&
    stripeId(session.payment_link) === env.STRIPE_PAYMENT_LINK;
}

async function stripeFetch(env, fetcher, path, {method = 'GET', headers = {}, body} = {}) {
  if (!env.STRIPE_SECRET_KEY) throw new Error('stripe_secret_missing');
  return fetcher(`https://api.stripe.com/v1/${path}`, {
    method, body, redirect:'manual', signal:AbortSignal.timeout(10000),
    headers:{Authorization:`Bearer ${env.STRIPE_SECRET_KEY}`, ...headers},
  });
}

async function stripeJson(response) {
  return JSON.parse(await readBoundedText(response.body, 262144, 10000));
}

export async function retrieveCheckout(env, fetcher, id) {
  const response = await stripeFetch(env, fetcher, `checkout/sessions/${id}`);
  if (response.status === 404) return null;
  if (!response.ok) throw new Error('stripe_checkout_unavailable');
  return stripeJson(response);
}

function cardCountry(intent) {
  return intent?.latest_charge?.payment_method_details?.card?.country ?? intent?.payment_method?.card?.country;
}

export async function blockedCheckout(session, paymentIntent, env, fetcher) {
  if (salesUnavailable(session.customer_details?.address?.country)) return true;
  const knownCardCountry = cardCountry(session.payment_intent);
  if (typeof knownCardCountry === 'string' && /^[A-Z]{2}$/.test(knownCardCountry)) return salesUnavailable(knownCardCountry);

  const expand = new URLSearchParams({'expand[0]':'payment_method'});
  const response = await stripeFetch(env, fetcher, `payment_intents/${paymentIntent}?${expand}`);
  if (!response.ok) throw new Error('stripe_payment_intent_unavailable');
  const intent = await stripeJson(response);
  if (intent?.id !== paymentIntent || !stripeModeMatches(intent.livemode, env.STRIPE_MODE))
    throw new Error('stripe_payment_intent_mismatch');
  // An available PaymentIntent can lack the card country, particularly with Managed Payments.
  return salesUnavailable(cardCountry(intent));
}

export async function refundBlockedPurchase(env, fetcher, paymentIntent) {
  const response = await stripeFetch(env, fetcher, 'refunds', {
    method:'POST', body:new URLSearchParams({payment_intent:paymentIntent}),
    headers:{'idempotency-key':`vesqen-region-v1-${paymentIntent}`, 'content-type':'application/x-www-form-urlencoded'},
  });
  let result = await stripeJson(response);
  if (response.status === 400 && result?.error?.code === 'charge_already_refunded') {
    // Multiple partial refunds cannot safely be represented as one successful full refund.
    const query = new URLSearchParams({payment_intent:paymentIntent, limit:'2'});
    const lookup = await stripeFetch(env, fetcher, `refunds?${query}`);
    if (!lookup.ok) throw new Error('stripe_refund_lookup_unavailable');
    const list = await stripeJson(lookup);
    if (list?.has_more !== false || !Array.isArray(list.data) || list.data.length !== 1 ||
        stripeId(list.data[0]?.payment_intent) !== paymentIntent) throw new Error('stripe_refund_ambiguous');
    result = list.data[0];
  } else if (!response.ok) {
    throw new Error('stripe_refund_unavailable');
  }
  if (!validRefund(result) || (result.payment_intent != null && stripeId(result.payment_intent) !== paymentIntent))
    throw new Error('stripe_refund_mismatch');
  return result;
}

export function validRefund(refund) {
  return typeof refund?.id === 'string' && refund.id.length <= 255 && refund.id.trim().length > 0 &&
    ['succeeded', 'pending', 'requires_action', 'failed', 'canceled'].includes(refund.status);
}
