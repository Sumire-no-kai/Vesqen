export const ID = /^[a-f0-9]{24}$/;
export const FINGERPRINT = /^[a-f0-9]{64}$/;
export const LICENSE_VERSION = 1;
export const PRO_PRODUCT = 1;
export const UNSIGNED_LICENSE_BYTES = 61;
export const SIGNED_LICENSE_BYTES = UNSIGNED_LICENSE_BYTES + 64;
export const MAX_REVOCATIONS_BYTES = 8 * 1024 * 1024;
export const DAY = 86400000;
const EPOCH = Date.UTC(2026, 0, 1);

function hexBytes(hex) {
  return Uint8Array.from(hex.match(/../g), pair => Number.parseInt(pair, 16));
}

export function unsignedLicense({purchaseId, licenseId, fingerprint, issuedAt}) {
  const issueDay = Math.floor((issuedAt - EPOCH) / DAY);
  if (!ID.test(purchaseId) || !ID.test(licenseId) || !FINGERPRINT.test(fingerprint) ||
      !Number.isInteger(issueDay) || issueDay < 0 || issueDay > 65535) throw new Error('invalid_license_fields');
  const body = new Uint8Array(UNSIGNED_LICENSE_BYTES);
  body[0] = LICENSE_VERSION;
  body[2] = PRO_PRODUCT;
  body.set(hexBytes(purchaseId), 3);
  body.set(hexBytes(licenseId), 15);
  body.set(hexBytes(fingerprint), 27);
  new DataView(body.buffer).setUint16(59, issueDay);
  return body;
}

export function validKeyId(id) {
  return Number.isInteger(id) && id >= 1 && id <= 255;
}

export function base64(bytes) {
  // Small slices avoid exceeding the argument limit when encoding a revocation list.
  let binary = '';
  for (let i = 0; i < bytes.length; i += 8192)
    binary += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(binary);
}

export function base64url(bytes) {
  return base64(bytes).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}
