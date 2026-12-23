import assert from 'node:assert/strict';
import {test} from 'node:test';
import signer from '../../signer/src/worker.js';
import {DAY, MAX_REVOCATIONS_BYTES, unsignedLicense} from '../../signer/src/license-format.js';
import {deriveCode, displayCode} from '../src/purchase-code.js';
import {handle, prune} from '../src/worker.js';
import {environment} from './database.js';
import {codeKey, installation, now, paidPurchase, proof, purchaseId, redeemRequest, signatureValid, signingEnv} from './license-fixtures.js';

const licenseRows = env => env.DB.rows('SELECT * FROM activations');
const signInternally = (url, init) => signer.fetch(new Request(url, init), signingEnv);
const revocations = () => new Request('https://example.invalid/v1/licenses/revocations');

async function setup(t) {
  const env = {...environment(), ACTIVATION_INGEST:'open', SIGNER:{fetch:signInternally}};
  t.after(() => env.DB.close());
  env.REDEEM_LIMITER = {limit:async arg => {env.calls.push(arg); return {success:true};}};
  env.REVOCATIONS_LIMITER = {limit:async () => ({success:true})};
  const code = await paidPurchase(env.DB);
  return {env, code, redeem:(body, at = now) => handle(redeemRequest(body), env, at)};
}

test('redeem signs the specified wire format and returns a stable installation-bound license', async t => {
  const {env, code, redeem} = await setup(t);
  const install = installation();
  const request = proof(code, install, now, {code:displayCode(code).toLowerCase()});
  const response = await redeem(request);
  assert.equal(response.status, 200);
  const first = await response.json();
  assert.equal(first.remaining, 4);
  assert.match(first.license, /^[A-Za-z0-9_-]+$/);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  const [saved] = licenseRows(env);
  const bytes = Buffer.from(first.license, 'base64url');
  assert.equal(bytes.length, 125);
  assert.deepEqual([...bytes.subarray(0, 3)], [1, 42, 1]);
  assert.equal(bytes.subarray(3, 15).toString('hex'), purchaseId);
  assert.equal(bytes.subarray(15, 27).toString('hex'), saved.id);
  assert.match(saved.id, /^[0-9a-f]{24}$/);
  assert.equal(bytes.subarray(27, 59).toString('hex'), install.fingerprint);
  assert.equal(bytes.readUInt16BE(59), Math.floor((now - Date.UTC(2026, 0, 1)) / DAY));
  assert.ok(signatureValid('vesqen.license.v1\n', bytes.subarray(0, 61), bytes.subarray(61)));
  assert.equal(saved.public_key_fingerprint, install.fingerprint);
  assert.ok(!JSON.stringify(saved).includes(install.publicKey));
  assert.ok(!JSON.stringify(saved).includes(request.appVersion));
  const retry = await redeem(proof(code, install, now + 10), now + 10);
  assert.deepEqual(await retry.json(), first);
  assert.equal(licenseRows(env).length, 1);
  assert.deepEqual(env.calls, [{key:'license-redeem'}, {key:'license-redeem'}]);
});

test('invalid redeem bodies, timestamps, signatures, SPKI and codes change no rows', async t => {
  const {env, code, redeem} = await setup(t);
  const install = installation();
  const invalid = [
    [proof(code, install, now, {signature:'wrong'}), 400, 'INVALID_REQUEST'],
    [proof(code, install, now, {publicKey:Buffer.alloc(91).toString('base64')}), 400, 'INVALID_SIGNATURE'],
    [proof(code, install, now, {publicKey:installation().publicKey}), 400, 'INVALID_SIGNATURE'],
    [proof(code, install, now, {unexpected:'field'}), 400, 'INVALID_REQUEST'],
    [proof(code, install, now, {appVersion:'x'.repeat(81)}), 400, 'INVALID_REQUEST'],
    [proof(code, install, now, {code:'WRONG'}), 404, 'INVALID_CODE'],
    [proof(await deriveCode(codeKey, '34'.repeat(12), 0), install), 404, 'INVALID_CODE'],
  ];
  for (const [body, status, error] of invalid) {
    const response = await redeem(body);
    assert.equal(response.status, status);
    assert.deepEqual(await response.json(), {error});
  }
  assert.equal(licenseRows(env).length, 0);
});

test('a clock skew response contains the server time and reserves no slot', async t => {
  const {env, code, redeem} = await setup(t);
  const install = installation();
  for (const offset of [-600001, 600001]) {
    const response = await redeem(proof(code, install, now + offset));
    assert.equal(response.status, 400);
    assert.deepEqual(await response.json(), {error:'CLOCK_SKEW', serverTime:now});
  }
  assert.equal(licenseRows(env).length, 0);
  assert.equal((await redeem(proof(code, install, now - 600000))).status, 200);
});

test('the ingestion switch and a fixed-key limiter short-circuit redemption before reading the body', async t => {
  const {env, redeem} = await setup(t);
  env.ACTIVATION_INGEST = 'closed';
  assert.deepEqual(await (await redeem({})).json(), {error:'SERVICE_PAUSED'});
  assert.deepEqual(env.calls, []);
  env.ACTIVATION_INGEST = 'open';
  env.REDEEM_LIMITER = {limit:async arg => {env.calls.push(arg); return {success:false};}};
  const limited = await redeem({});
  assert.equal(limited.status, 429);
  assert.deepEqual(await limited.json(), {error:'RATE_LIMITED'});
  assert.deepEqual(env.calls, [{key:'license-redeem'}]);
});

// A competing request may arrive before the last signature is committed.
async function assertCapacityResponses(responses, expected) {
  const blocked = responses.filter(response => !response.ok);
  assert.equal(blocked.length, expected);
  for (const response of blocked) {
    assert.ok([429, 503].includes(response.status));
    assert.deepEqual(await response.json(), response.status === 429
      ? {error:'ACTIVATION_LIMIT', remaining:0}
      : {error:'SERVICE_UNAVAILABLE'});
  }
}

test('five concurrent slots are atomic and simultaneous same-install retries use one license', async t => {
  const {env, code, redeem} = await setup(t);
  const firstProof = proof(code, installation());
  const retries = await Promise.all(Array.from({length:5}, () => redeem(firstProof)));
  assert.ok(retries.every(response => response.status === 200));
  const repeated = await Promise.all(retries.map(response => response.json()));
  assert.equal(new Set(repeated.map(value => value.license)).size, 1);
  const competing = await Promise.all(Array.from({length:12}, () => redeem(proof(code, installation()))));
  assert.equal(competing.filter(response => response.status === 200).length, 4);
  await assertCapacityResponses(competing, 8);
  assert.equal(licenseRows(env).length, 5);
  const original = await (await redeem(firstProof)).json();
  assert.equal(original.remaining, 0);

  const retiredId = Buffer.from(original.license, 'base64url').subarray(15, 27).toString('hex');
  await env.DB.prepare('UPDATE activations SET revoked_at=? WHERE id=?').bind(now, retiredId).run();
  assert.equal((await redeem(firstProof)).status, 410);
  const active = licenseRows(env).filter(row => row.revoked_at === null);
  assert.equal(active.length, 4);
  const replacements = await Promise.all(Array.from({length:6}, () => redeem(proof(code, installation()))));
  assert.equal(replacements.filter(response => response.status === 200).length, 1);
  await assertCapacityResponses(replacements, 5);
  assert.equal((await replacements.find(response => response.ok).json()).remaining, 0);
  assert.equal(licenseRows(env).length, 6);
});

test('the rolling window includes its boundary and honors administrative resets', async t => {
  const {env, code, redeem} = await setup(t);
  const at = now - 365 * DAY;
  let index = 0;
  for (const date of [at - 1, at, now - DAY, now - DAY, now - DAY, now - DAY]) {
    const hex = (++index).toString(16);
    await env.DB.prepare("INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at,signed_license) VALUES(?,?,?,?,'issued')")
      .bind(hex.repeat(24), purchaseId, hex.repeat(64), date).run();
  }
  assert.equal((await redeem(proof(code, installation()))).status, 429);
  await env.DB.prepare('UPDATE purchases SET activation_count_from=? WHERE id=?').bind(now - 1, purchaseId).run();
  const accepted = await redeem(proof(code, installation()));
  assert.equal(accepted.status, 200);
  assert.equal((await accepted.json()).remaining, 4);
  assert.equal(licenseRows(env).length, 7);
});

const hold = 15 * 60 * 1000;

test('a failed signature keeps its reservation for a retry within fifteen minutes', async t => {
  const {env, code, redeem} = await setup(t);
  env.SIGNER.fetch = async () => new Response('do not reflect', {status:503});
  const install = installation();
  const request = proof(code, install);
  const failed = await redeem(request);
  assert.equal(failed.status, 503);
  assert.deepEqual(await failed.json(), {error:'SERVICE_UNAVAILABLE'});
  const [pending] = licenseRows(env);
  assert.equal(pending.signed_license, null);
  env.SIGNER.fetch = signInternally;
  const at = now + hold - 1;
  const retry = await redeem(proof(code, install, at), at);
  assert.equal(retry.status, 200);
  assert.equal((await retry.json()).remaining, 4);
  assert.equal(licenseRows(env).length, 1);
  assert.equal(licenseRows(env)[0].id, pending.id);
  assert.equal(licenseRows(env)[0].created_at, now);
});

test('unsigned holds constrain concurrent installs but do not reduce the issued license balance', async t => {
  const {env, code, redeem} = await setup(t);
  env.SIGNER.fetch = async () => new Response(null, {status:503});
  const original = installation();
  assert.equal((await redeem(proof(code, original))).status, 503);
  env.SIGNER.fetch = signInternally;
  for (let i = 1; i <= 4; i++)
    assert.equal((await (await redeem(proof(code, installation()))).json()).remaining, 5 - i);

  const before = now + hold - 1;
  const temporary = await redeem(proof(code, installation(), before), before);
  assert.equal(temporary.status, 503);
  assert.deepEqual(await temporary.json(), {error:'SERVICE_UNAVAILABLE'});
  const at = now + hold;
  const results = await Promise.all(Array.from({length:6}, () => redeem(proof(code, installation(), at), at)));
  assert.equal(results.filter(r => r.status === 200).length, 1);
  await assertCapacityResponses(results, 5);
  const denied = await redeem(proof(code, original, at), at);
  assert.equal(denied.status, 429);
  assert.deepEqual(await denied.json(), {error:'ACTIVATION_LIMIT', remaining:0});
  assert.equal(licenseRows(env).filter(row => row.signed_license).length, 5);
});

test('concurrent retries reclaim one expired reservation and a late signature cannot overwrite it', async t => {
  const {env, code, redeem} = await setup(t);
  for (let i = 0; i < 4; i++) assert.equal((await redeem(proof(code, installation()))).status, 200);
  const install = installation();
  const at = now + hold + 1;
  let fresh;
  env.SIGNER.fetch = async (...args) => {
    env.SIGNER.fetch = signInternally;
    const replies = await Promise.all([1, 2, 3].map(() => redeem(proof(code, install, at), at)));
    const bodies = await Promise.all(replies.map(r => r.json()));
    assert.ok(replies.every(r => r.status === 200));
    assert.equal(new Set(bodies.map(b => b.license)).size, 1);
    fresh = bodies[0];
    return signInternally(...args);
  };
  const late = await redeem(proof(code, install));
  assert.equal(late.status, 200);
  assert.deepEqual(await late.json(), fresh);
  assert.equal(licenseRows(env).length, 5);
  assert.equal(licenseRows(env).find(row => row.public_key_fingerprint === install.fingerprint).created_at, at);
});

test('a delayed signer cannot issue a sixth license after another install claims the expired slot', async t => {
  const {env, code, redeem} = await setup(t);
  for (let i = 0; i < 4; i++) assert.equal((await redeem(proof(code, installation()))).status, 200);
  const at = now + hold;
  let replacement;
  env.SIGNER.fetch = async (...args) => {
    env.SIGNER.fetch = signInternally;
    replacement = await redeem(proof(code, installation(), at), at);
    return signInternally(...args);
  };
  const late = await redeem(proof(code, installation()));
  assert.equal(replacement.status, 200);
  assert.equal(late.status, 429);
  assert.equal(licenseRows(env).filter(row => row.signed_license).length, 5);
});

test('scheduled cleanup only deletes expired unsigned unrevoked reservations', async t => {
  const {env, code, redeem} = await setup(t);
  assert.equal((await redeem(proof(code, installation()))).status, 200);
  env.SIGNER.fetch = async () => new Response(null, {status:503});
  const revoked = installation();
  assert.equal((await redeem(proof(code, revoked))).status, 503);
  await env.DB.prepare('UPDATE activations SET revoked_at=? WHERE public_key_fingerprint=?').bind(now, revoked.fingerprint).run();
  assert.equal((await redeem(proof(code, installation()))).status, 503);
  assert.equal((await redeem(proof(code, installation(), now + 1), now + 1)).status, 503);
  await prune(env, now + hold);
  assert.equal(licenseRows(env).length, 3);
  assert.ok(licenseRows(env).some(r => r.revoked_at === now));
  assert.ok(licenseRows(env).some(r => r.signed_license));
  assert.ok(licenseRows(env).some(r => r.created_at === now + 1));
});

test('license and purchase revocation block retries, and revocation during signing prevents delivery', async t => {
  const {env, code, redeem} = await setup(t);
  const install = installation();
  assert.equal((await redeem(proof(code, install))).status, 200);
  await env.DB.prepare('UPDATE activations SET revoked_at=? WHERE public_key_fingerprint=?').bind(now, install.fingerprint).run();
  assert.equal((await redeem(proof(code, install))).status, 410);

  env.SIGNER.fetch = async (...args) => {
    await env.DB.prepare("UPDATE purchases SET revoked_at=?,revoke_reason='refund' WHERE id=?").bind(now, purchaseId).run();
    return signInternally(...args);
  };
  assert.equal((await redeem(proof(code, installation()))).status, 410);
  assert.equal(licenseRows(env).filter(row => row.signed_license !== null).length, 1);
  assert.equal((await redeem(proof(code, installation()))).status, 410);
  assert.equal(licenseRows(env).length, 2);
});

test('the signed list reports only issued licenses and revoked purchases with an issued license', async t => {
  const {env, code, redeem} = await setup(t);
  assert.equal((await redeem(proof(code, installation()))).status, 200);
  const [individuallyRevoked] = licenseRows(env);
  await env.DB.prepare('UPDATE activations SET revoked_at=? WHERE id=?').bind(now, individuallyRevoked.id).run();

  const other = '56'.repeat(12);
  const otherCode = await paidPurchase(env.DB, other);
  assert.equal((await redeem(proof(otherCode, installation()))).status, 200);
  const refundBeforeActivation = '78'.repeat(12);
  await paidPurchase(env.DB, refundBeforeActivation);
  const unsignedReservation = '9a'.repeat(12);
  await paidPurchase(env.DB, unsignedReservation);
  await env.DB.prepare('INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at,revoked_at) VALUES(?,?,?,?,?)')
    .bind('bc'.repeat(12), unsignedReservation, 'de'.repeat(32), now, now).run();
  for (const id of [other, refundBeforeActivation, unsignedReservation]) {
    await env.DB.prepare("UPDATE purchases SET revoked_at=?,revoke_reason='refund' WHERE id=?").bind(now, id).run();
  }

  env.ACTIVATION_INGEST = 'closed';
  const result = await handle(revocations(), env, now);
  assert.equal(result.status, 200);
  assert.equal(result.headers.get('cache-control'), 'public, max-age=3600');
  const {payload, signature, keyId} = await result.json();
  const bytes = Buffer.from(payload, 'base64');
  assert.equal(keyId, 42);
  assert.deepEqual(JSON.parse(bytes), {version:1, generatedAt:now, purchases:[other], licenses:[individuallyRevoked.id]});
  assert.ok(signatureValid('vesqen.revocations.v1\n', bytes, Buffer.from(signature, 'base64')));
  assert.ok(!signatureValid('vesqen.license.v1\n', bytes, Buffer.from(signature, 'base64')));
  env.SIGNER.fetch = async () => Response.json({signature:'bad', keyId:42});
  assert.equal((await handle(revocations(), env, now)).status, 503);
});

test('the revocation limiter uses a fixed key and rejects before database or signer access', async () => {
  const calls = [];
  const env = {REVOCATIONS_LIMITER:{limit:async argument => {
    calls.push(argument);
    return {success:false};
  }}};
  const response = await handle(revocations(), env, now);
  assert.equal(response.status, 429);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await response.json(), {error:'RATE_LIMITED'});
  assert.deepEqual(calls, [{key:'license-revocations'}]);
});

test('the signer only accepts the two strict formats and never reflects invalid data', async () => {
  const body = unsignedLicense({purchaseId, licenseId:'23'.repeat(12), fingerprint:'ab'.repeat(32), issuedAt:now});
  const internal = async (path, bytes, method = 'POST', env = signingEnv) =>
    signer.fetch(new Request(`https://signer.internal${path}`, {method, body:bytes}), env);
  for (const [offset, invalid] of [[0, 2], [1, 9], [2, 2]]) {
    const wrong = body.slice();
    wrong[offset] = invalid;
    const response = await internal('/license', wrong);
    assert.equal(response.status, 400);
    assert.equal(await response.text(), '');
  }
  assert.equal((await internal('/license', body.slice(1))).status, 400);
  assert.equal((await internal('/license', new Uint8Array(62))).status, 413);
  assert.equal((await internal('/sign', body)).status, 404);
  assert.equal((await internal('/license', undefined, 'GET')).status, 405);
  assert.equal((await internal('/license', body, 'POST', {...signingEnv, LICENSE_KEY_ID:'256'})).status, 503);
  assert.equal((await internal('/license', body, 'POST', {...signingEnv, LICENSE_SIGNING_KEY:'invalid'})).status, 503);

  const list = {version:1, generatedAt:now, purchases:[], licenses:[]};
  for (const extra of [{version:2}, {generatedAt:'now'}, {payload:'unrelated'},
    {purchases:['BAD']}, {licenses:[purchaseId, purchaseId]}]) {
    const response = await internal('/revocations', JSON.stringify({...list, ...extra}));
    assert.equal(response.status, 400);
    assert.equal(await response.text(), '');
  }
  const duplicate = JSON.stringify(list).replace('"version":1', '"version":1,"version":1');
  assert.equal((await internal('/revocations', duplicate)).status, 400);
});

test('oversized signer streams return 413 when cancellation rejects or stalls', {timeout:1500}, async () => {
  for (const [route, size] of [['/license', 62], ['/revocations', MAX_REVOCATIONS_BYTES + 1]]) {
    for (const cancel of [() => Promise.reject(new Error('cleanup failed')), () => new Promise(() => {})]) {
      let cancelled = false;
      const body = new ReadableStream({
        start(controller) { controller.enqueue(new Uint8Array(size)); },
        cancel() { cancelled = true; return cancel(); },
      });
      const response = await signer.fetch(new Request(`https://signer.internal${route}`,
        {method:'POST', body, duplex:'half'}), signingEnv);
      assert.equal(response.status, 413);
      assert.equal(cancelled, true);
    }
  }
});
