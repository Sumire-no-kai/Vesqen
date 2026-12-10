import assert from 'node:assert/strict';
import {createHmac} from 'node:crypto';
import {test} from 'node:test';
import {handle} from '../src/worker.js';
import {environment} from './database.js';

const now = Date.parse('2026-12-10T00:00:00Z');
const intendedLink = 'plink_vesqen';
const secret = 'whsec_fixture';
const checkout = {
  id:'cs_test_productfixture', mode:'payment', payment_status:'paid', payment_intent:'pi_productfixture',
  payment_link:intendedLink, livemode:false, customer_details:{address:{country:'AU'}},
};

for (const [label, changes] of [
  ['wrong Payment Link', {payment_link:'plink_other'}],
  ['wrong Stripe environment', {livemode:true}],
  ['missing Payment Link', {payment_link:null}],
  ['missing Stripe environment', {livemode:undefined}],
]) {
  for (const path of ['webhook', 'success page']) {
    test(`#222 rejects ${label} on the ${path}`, async t => {
      const env = {...environment(), ACTIVATION_INGEST:'open', ACTIVATION_ORIGIN:'https://example.invalid',
        STRIPE_WEBHOOK_SECRET:secret, STRIPE_SECRET_KEY:'rk_test_fixture', STRIPE_MODE:'test',
        STRIPE_PAYMENT_LINK:intendedLink, CODE_KEY:'AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=',
        ACTIVATION_LIMITER:{limit:async () => ({success:true})}};
      t.after(() => env.DB.close());
      // Seed enough legacy inventory for the old Worker to reach its fulfillment decision.
      env.DB.prepare('INSERT INTO activation_codes(key_id,serial,code) VALUES (1,1,?)').bind('Z'.repeat(117)).run();
      const order = {...checkout, ...changes};
      const fetcher = async () => Response.json(order);
      if (path === 'webhook') {
        const timestamp = now / 1000;
        const body = JSON.stringify({type:'checkout.session.completed', data:{object:order}});
        const signature = createHmac('sha256', secret).update(`${timestamp}.${body}`).digest('hex');
        const request = new Request('https://example.invalid/v1/stripe/webhook', {method:'POST',
          headers:{'stripe-signature':`t=${timestamp},v1=${signature}`}, body});
        assert.equal((await handle(request, env, now, fetcher)).status, 200);
        assert.equal(env.DB.rows('SELECT order_id FROM activation_codes')[0].order_id, null);
      } else {
        const request = new Request(`https://example.invalid/v1/activation?session=${order.id}`);
        assert.equal((await handle(request, env, now, fetcher)).status, 404);
      }
    });
  }
}
