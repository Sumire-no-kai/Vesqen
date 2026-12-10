const ALPHABET = '0123456789ABCDEFGHJKMNPQRSTVWXYZ';
const encoder = new TextEncoder();

export const toHex = bytes => Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
export const randomLicenseId = () => toHex(crypto.getRandomValues(new Uint8Array(12)));

function leadingBase32(bytes, length) {
  let buffer = 0;
  let bits = 0;
  let index = 0;
  let result = '';
  while (result.length < length) {
    if (bits < 5) {
      buffer = (buffer << 8) | bytes[index++];
      bits += 8;
    }
    bits -= 5;
    result += ALPHABET[(buffer >>> bits) & 31];
    buffer &= (1 << bits) - 1;
  }
  return result;
}

export async function sha256(bytes) {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
}

async function checkDigits(prefix) {
  return leadingBase32(await sha256(encoder.encode(prefix)), 2);
}

export async function normalizeCode(value) {
  if (typeof value !== 'string' || !/^[a-zA-Z0-9 -]+$/.test(value)) return null;
  const code = value.replace(/[ -]/g, '').toUpperCase().replace(/O/g, '0').replace(/[IL]/g, '1');
  if (!/^[0-9A-HJKMNP-TV-Z]{16}$/.test(code)) return null;
  return code.slice(14) === await checkDigits(code.slice(0, 14)) ? code : null;
}

export async function deriveCode(secret, purchaseId, generation) {
  if (typeof secret !== 'string' || !/^[A-Za-z0-9+/]{43}=$/.test(secret)) throw new Error('invalid_code_key');
  const keyBytes = Uint8Array.from(atob(secret), character => character.charCodeAt(0));
  const key = await crypto.subtle.importKey('raw', keyBytes, {name:'HMAC', hash:'SHA-256'}, false, ['sign']);
  const mac = await crypto.subtle.sign('HMAC', key, encoder.encode(`vesqen.code.v1\n${purchaseId}\n${generation}`));
  const prefix = leadingBase32(new Uint8Array(mac), 14);
  return prefix + await checkDigits(prefix);
}

export const displayCode = code => code.match(/.{4}/g).join('-');
export const codeFingerprint = async code => toHex(await sha256(encoder.encode(code)));
