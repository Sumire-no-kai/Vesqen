import {createHmac} from 'node:crypto';
const now = Date.parse('2026-12-10T00:00:00Z');
const secret = 'whsec_fixture';

const session = (id, extra = {}) => ({
  id, object:'checkout.session', mode:'payment', payment_status:'paid', payment_intent:`pi_${id.slice(8)}`,
  payment_link:'plink_vesqen', livemode:false, customer_details:{address:{country:'AU'}, email:'buyer@example.com', name:'Private Buyer'},
  ...extra,
});


function event(type, object, {at = now, key = secret, livemode = false, created = Math.floor(at / 1000)} = {}) {
  const payload = JSON.stringify({type, livemode, created, data:{object}});
  const t = Math.floor(at / 1000);
  const signature = createHmac('sha256', key).update(`${t}.${payload}`).digest('hex');
  return new Request('https://example.invalid/v1/stripe/webhook', {method:'POST', body:payload,
    headers:{'stripe-signature':`t=${t},v1=${signature}`}});
}

const lookup = id => new Request(`https://example.invalid/v1/activation?session=${id}`);

export {now, secret, session, event, lookup};
