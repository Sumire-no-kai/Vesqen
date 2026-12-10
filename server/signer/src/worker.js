import {InvalidRequest, object, readBoundedText, requireValid, hasDuplicateKeys} from '../../usage/src/validation.js';
import {base64, ID, LICENSE_VERSION, MAX_REVOCATIONS_BYTES, PRO_PRODUCT, SIGNED_LICENSE_BYTES,
  UNSIGNED_LICENSE_BYTES, validKeyId} from './license-format.js';

const encoder = new TextEncoder();
const headers = {'cache-control':'no-store', 'x-content-type-options':'nosniff'};

async function sign(env, domain, payload) {
  const pem = typeof env.LICENSE_SIGNING_KEY === 'string' && env.LICENSE_SIGNING_KEY.trim()
    .match(/^-----BEGIN PRIVATE KEY-----\s+([A-Za-z0-9+/=\s]+)\s+-----END PRIVATE KEY-----$/);
  if (!pem) throw new Error('invalid_signing_key');
  const pkcs8 = Uint8Array.from(atob(pem[1].replace(/\s/g, '')), character => character.charCodeAt(0));
  const key = await crypto.subtle.importKey('pkcs8', pkcs8, {name:'ECDSA', namedCurve:'P-256'}, false, ['sign']);
  const prefix = encoder.encode(domain);
  const bytes = new Uint8Array(prefix.length + payload.length);
  bytes.set(prefix);
  bytes.set(payload, prefix.length);
  return new Uint8Array(await crypto.subtle.sign({name:'ECDSA', hash:'SHA-256'}, key, bytes));
}

async function license(request, env, keyId) {
  // A fixed-length body is checked for overflow by the streaming reader before signing.
  const reader = request.body?.getReader();
  requireValid(reader);
  const body = new Uint8Array(UNSIGNED_LICENSE_BYTES);
  let offset = 0;
  try {
    while (true) {
      const {done, value} = await reader.read();
      if (done) break;
      if (offset + value.length > body.length) {
        void reader.cancel().catch(() => {});
        throw new InvalidRequest(413);
      }
      body.set(value, offset);
      offset += value.length;
    }
  } finally { reader.releaseLock(); }
  requireValid(offset === body.length && body[0] === LICENSE_VERSION && body[1] === 0 && body[2] === PRO_PRODUCT);
  body[1] = keyId;
  const signature = await sign(env, 'vesqen.license.v1\n', body);
  const signed = new Uint8Array(SIGNED_LICENSE_BYTES);
  signed.set(body);
  signed.set(signature, body.length);
  return new Response(signed, {headers:{...headers, 'content-type':'application/octet-stream'}});
}

function sortedIds(values) {
  return Array.isArray(values) && values.every((id, i) =>
    typeof id === 'string' && ID.test(id) && (i === 0 || values[i - 1] < id));
}

async function revocations(request, env, keyId) {
  const text = await readBoundedText(request.body, MAX_REVOCATIONS_BYTES);
  requireValid(!hasDuplicateKeys(text));
  let list;
  try { list = JSON.parse(text); }
  catch (error) {
    if (error instanceof SyntaxError) throw new InvalidRequest();
    throw error;
  }
  object(list, ['version', 'generatedAt', 'purchases', 'licenses']);
  requireValid(list.version === LICENSE_VERSION && Number.isSafeInteger(list.generatedAt) && list.generatedAt > 0 &&
    sortedIds(list.purchases) && sortedIds(list.licenses));
  const signature = await sign(env, 'vesqen.revocations.v1\n', encoder.encode(text));
  return Response.json({signature:base64(signature), keyId}, {headers});
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.search || !['/license', '/revocations'].includes(url.pathname))
      return new Response(null, {status:404, headers});
    if (request.method !== 'POST') return new Response(null, {status:405, headers});
    const keyId = Number(env.LICENSE_KEY_ID);
    if (!validKeyId(keyId)) return new Response(null, {status:503, headers});
    try {
      return url.pathname === '/license' ? await license(request, env, keyId) : await revocations(request, env, keyId);
    } catch (error) {
      return new Response(null, {status:error instanceof InvalidRequest ? error.status : 503, headers});
    }
  },
};
