import {InvalidRequest, object, readJsonRequest} from './validation.js';
import {codeFingerprint, normalizeCode, randomLicenseId, sha256, toHex} from './purchase-code.js';
import {base64, base64url, DAY, LICENSE_VERSION, MAX_REVOCATIONS_BYTES, SIGNED_LICENSE_BYTES,
  unsignedLicense, validKeyId} from '../../signer/src/license-format.js';

const REDEEM_PATH = '/v1/licenses/redeem';
const REVOCATIONS_PATH = '/v1/licenses/revocations';
export const MAX_ACTIVATIONS = 3;
export const WINDOW_MS = 365 * DAY;
export const RESERVATION_MS = 15 * 60 * 1000;
const SKEW_MS = 10 * 60 * 1000;
const encoder = new TextEncoder();
const SERVICE_UNAVAILABLE = {error:'SERVICE_UNAVAILABLE'};

export const isLicensePath = path => path === REDEEM_PATH || path === REVOCATIONS_PATH;
const reply = (status, value, cache = 'no-store') => Response.json(value, {
  status, headers:{'cache-control':cache, 'x-content-type-options':'nosniff'},
});

function canonicalBase64(value, length) {
  if (typeof value !== 'string' || value.length !== Math.ceil(length / 3) * 4 ||
      value !== value.trim() || !/^[A-Za-z0-9+/]+={0,2}$/.test(value)) return null;
  const bytes = Uint8Array.from(atob(value), character => character.charCodeAt(0));
  return bytes.length === length && base64(bytes) === value ? bytes : null;
}

async function installationFingerprint(request, publicKey, signature, code) {
  let key;
  try {
    key = await crypto.subtle.importKey('spki', publicKey, {name:'ECDSA', namedCurve:'P-256'}, false, ['verify']);
  } catch (error) {
    if (error.name === 'DataError') return null;
    throw error;
  }
  const message = encoder.encode(`vesqen.redeem.v1\n${code}\n${request.publicKey}\n${request.requestedAt}`);
  if (!await crypto.subtle.verify({name:'ECDSA', hash:'SHA-256'}, key, signature, message)) return null;
  return toHex(await sha256(publicKey));
}

export async function handleLicenses(request, env, now, url) {
  const redeeming = url.pathname === REDEEM_PATH;
  if (request.method !== (redeeming ? 'POST' : 'GET')) return reply(405, {error:'METHOD_NOT_ALLOWED'});
  if (url.search) return reply(400, {error:'INVALID_REQUEST'});
  if (redeeming && env.ACTIVATION_INGEST !== 'open') return reply(503, {error:'SERVICE_PAUSED'});
  try {
    return redeeming ? await redeem(request, env, now) : await revocations(env, now, url);
  } catch (error) {
    if (error instanceof InvalidRequest) return reply(error.status, {error:'INVALID_REQUEST'});
    return reply(503, SERVICE_UNAVAILABLE);
  }
}

async function redeem(request, env, now) {
  if (!(await env.REDEEM_LIMITER.limit({key:'license-redeem'})).success)
    return reply(429, {error:'RATE_LIMITED'});
  const {value} = await readJsonRequest(request, 4096);
  object(value, ['code', 'publicKey', 'signature', 'requestedAt', 'appVersion']);
  const publicKey = canonicalBase64(value.publicKey, 91);
  const signature = canonicalBase64(value.signature, 64);
  if (!publicKey || !signature || !Number.isSafeInteger(value.requestedAt) ||
      typeof value.appVersion !== 'string' || !/^[0-9A-Za-z.+-]{1,80}$/.test(value.appVersion))
    return reply(400, {error:'INVALID_REQUEST'});
  if (Math.abs(now - value.requestedAt) > SKEW_MS)
    return reply(400, {error:'CLOCK_SKEW', serverTime:now});
  const code = await normalizeCode(value.code);
  if (!code) return reply(404, {error:'INVALID_CODE'});
  const publicKeyFingerprint = await installationFingerprint(value, publicKey, signature, code);
  if (!publicKeyFingerprint) return reply(400, {error:'INVALID_SIGNATURE'});

  const fingerprint = await codeFingerprint(code);
  await reserveActivation(env, fingerprint, publicKeyFingerprint, now);
  let activation = await readActivation(env, fingerprint, publicKeyFingerprint, now);
  if (!activation) return reply(404, {error:'INVALID_CODE'});
  if (activation.purchase_revoked_at !== null || activation.license_revoked_at !== null)
    return reply(410, {error:'REVOKED'});
  if (activation.license_id === null) {
    return activation.used >= MAX_ACTIVATIONS
      ? reply(429, {error:'ACTIVATION_LIMIT', remaining:0})
      : reply(503, SERVICE_UNAVAILABLE);
  }
  if (!activation.signed_license) {
    const license = await signLicense(env, activation, publicKeyFingerprint);
    // Concurrent retries may finish signing in any order. Store the first signature and return it
    // to every caller. A rotation or revocation during signing makes the write ineligible.
    await env.DB.prepare(`UPDATE activations SET signed_license=?1
      WHERE id=?2 AND signed_license IS NULL AND revoked_at IS NULL AND EXISTS (
        SELECT 1 FROM purchases WHERE id=activations.purchase_id AND revoked_at IS NULL AND code_fingerprint=?3
      )`).bind(license, activation.license_id, fingerprint).run();
    activation = await readActivation(env, fingerprint, publicKeyFingerprint, now);
    if (!activation) return reply(404, {error:'INVALID_CODE'});
    if (activation.purchase_revoked_at !== null || activation.license_revoked_at !== null)
      return reply(410, {error:'REVOKED'});
    if (activation.license_id === null && activation.used >= MAX_ACTIVATIONS)
      return reply(429, {error:'ACTIVATION_LIMIT', remaining:0});
    if (!activation.signed_license) return reply(503, SERVICE_UNAVAILABLE);
  }
  return reply(200, {license:activation.signed_license, remaining:Math.max(0, MAX_ACTIVATIONS - activation.used)});
}

const expiredHolds = `DELETE FROM activations
  WHERE signed_license IS NULL AND revoked_at IS NULL AND created_at <= ?1`;

export function pruneReservations(db, now) {
  return db.prepare(expiredHolds).bind(now - RESERVATION_MS);
}

async function reserveActivation(env, fingerprint, publicKeyFingerprint, now) {
  // Reap this purchase's stale holds and reserve in one D1 transaction. A signer still
  // in flight can only update its old ID, never a new hold for the same installation.
  const release = env.DB.prepare(`${expiredHolds} AND purchase_id=(
    SELECT id FROM purchases WHERE code_fingerprint=?2 AND revoked_at IS NULL
  )`).bind(now - RESERVATION_MS, fingerprint);
  const reserve = env.DB.prepare(`INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at)
    SELECT ?1,purchases.id,?2,?3 FROM purchases
    WHERE code_fingerprint=?4 AND revoked_at IS NULL AND (
      SELECT COUNT(*) FROM activations WHERE purchase_id=purchases.id AND revoked_at IS NULL
        AND created_at>=MAX(?5,COALESCE(activation_count_from,?5))
    )<?6
    ON CONFLICT(purchase_id,public_key_fingerprint) DO NOTHING`)
    .bind(randomLicenseId(), publicKeyFingerprint, now, fingerprint, now - WINDOW_MS, MAX_ACTIVATIONS);
  await env.DB.batch([release, reserve]);
}

async function readActivation(env, fingerprint, publicKeyFingerprint, now) {
  const {results} = await env.DB.prepare(`SELECT p.id AS purchase_id,p.revoked_at AS purchase_revoked_at,
      a.id AS license_id,a.revoked_at AS license_revoked_at,a.created_at,a.signed_license,
      (SELECT COUNT(*) FROM activations WHERE purchase_id=p.id AND revoked_at IS NULL AND signed_license IS NOT NULL
        AND created_at>=MAX(?3,COALESCE(p.activation_count_from,?3))) AS used
    FROM purchases p LEFT JOIN activations a ON a.purchase_id=p.id AND a.public_key_fingerprint=?2
    WHERE p.code_fingerprint=?1`).bind(fingerprint, publicKeyFingerprint, now - WINDOW_MS).all();
  return results[0];
}

async function signLicense(env, activation, fingerprint) {
  const unsigned = unsignedLicense({
    purchaseId:activation.purchase_id, licenseId:activation.license_id, fingerprint, issuedAt:activation.created_at,
  });
  const response = await env.SIGNER.fetch('https://signer.internal/license', {method:'POST', body:unsigned});
  if (!response.ok) throw new Error('signer_unavailable');
  const bytes = new Uint8Array(await response.arrayBuffer());
  if (bytes.length !== SIGNED_LICENSE_BYTES || !validKeyId(bytes[1]) ||
      unsigned.some((byte, index) => index !== 1 && byte !== bytes[index])) throw new Error('invalid_signed_license');
  return base64url(bytes);
}

async function revocations(env, now, url) {
  if (!(await env.REVOCATIONS_LIMITER.limit({key:'license-revocations'})).success)
    return reply(429, {error:'RATE_LIMITED'});

  // The response contains only public, signed data. Use one cache key per hostname without
  // forwarding conditional or client-supplied headers to Cache API.
  const cache = globalThis.caches?.default;
  const cacheKey = new Request(new URL(REVOCATIONS_PATH, url.origin));
  const cached = await cache?.match(cacheKey).catch(() => undefined);
  if (cached) return cached;

  // An unsigned reservation never reached an installation and has no public ID to revoke.
  const {results} = await env.DB.prepare(`SELECT id, 1 AS purchase FROM purchases
    WHERE revoked_at IS NOT NULL AND EXISTS (
      SELECT 1 FROM activations WHERE purchase_id=purchases.id AND signed_license IS NOT NULL
    )
    UNION ALL SELECT id, 0 AS purchase FROM activations
    WHERE revoked_at IS NOT NULL AND signed_license IS NOT NULL ORDER BY id`).bind().all();
  const list = {version:LICENSE_VERSION, generatedAt:now, purchases:[], licenses:[]};
  for (const row of results) (row.purchase ? list.purchases : list.licenses).push(row.id);
  const payload = encoder.encode(JSON.stringify(list));
  if (payload.length > MAX_REVOCATIONS_BYTES) throw new Error('revocations_too_large');
  const signed = await env.SIGNER.fetch('https://signer.internal/revocations', {method:'POST', body:payload});
  if (!signed.ok) throw new Error('signer_unavailable');
  const {signature, keyId} = await signed.json();
  if (!validKeyId(keyId) || !canonicalBase64(signature, 64)) throw new Error('invalid_signed_revocations');
  const response = reply(200, {payload:base64(payload), signature, keyId}, 'public, max-age=3600');
  // Cache availability is best-effort. The route limiter also applies on misses or cache errors.
  await cache?.put(cacheKey, response.clone()).catch(() => {});
  return response;
}
