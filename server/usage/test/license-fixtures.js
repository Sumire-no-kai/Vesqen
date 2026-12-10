import {createHash, generateKeyPairSync, sign, verify} from 'node:crypto';
import {codeFingerprint, deriveCode} from '../src/purchase-code.js';

export const now = Date.parse('2026-12-10T02:00:00Z');
export const purchaseId = '12'.repeat(12);
export const codeKey = 'AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=';
export const signingKeys = generateKeyPairSync('ec', {namedCurve:'P-256'});
export const signingEnv = {
  LICENSE_KEY_ID:'42', LICENSE_SIGNING_KEY:signingKeys.privateKey.export({format:'pem', type:'pkcs8'}),
};

export async function paidPurchase(db, id = purchaseId, at = now) {
  const code = await deriveCode(codeKey, id, 0);
  await db.prepare(`INSERT INTO purchases(id,checkout_session,payment_intent,created_at,code_fingerprint)
    VALUES(?,?,?,?,?)`).bind(id, `cs_test_${id}`, `pi_${id}`, at, await codeFingerprint(code)).run();
  return code;
}

export function installation() {
  const {publicKey, privateKey} = generateKeyPairSync('ec', {namedCurve:'P-256'});
  const spki = publicKey.export({type:'spki', format:'der'});
  return {publicKey:spki.toString('base64'), privateKey, fingerprint:createHash('sha256').update(spki).digest('hex')};
}

export function proof(code, install, requestedAt = now, override = {}) {
  const {publicKey, privateKey} = install;
  const message = Buffer.from(`vesqen.redeem.v1\n${code}\n${publicKey}\n${requestedAt}`);
  const signature = sign('sha256', message, {key:privateKey, dsaEncoding:'ieee-p1363'}).toString('base64');
  return {code, publicKey, signature, requestedAt, appVersion:'2.0.0-beta.1', ...override};
}

export function redeemRequest(body) {
  return new Request('https://example.invalid/v1/licenses/redeem', {
    method:'POST', headers:{'content-type':'application/json'}, body:JSON.stringify(body),
  });
}

export function signatureValid(domain, payload, signature) {
  const data = Buffer.concat([Buffer.from(domain), payload]);
  return verify('sha256', data, {key:signingKeys.publicKey, dsaEncoding:'ieee-p1363'}, signature);
}
