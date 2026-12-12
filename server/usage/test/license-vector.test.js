import {createHash, createPublicKey, verify} from 'node:crypto';
import {readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {unsignedLicense} from '../../signer/src/license-format.js';

const vector = JSON.parse(readFileSync(new URL('../../../contracts/licenses/license-v1.json', import.meta.url), 'utf8'));

test('the shared license vector matches the server header and signature format', () => {
  const {expected} = vector;
  const fingerprint = createHash('sha256').update(Buffer.from(vector.installationPublicKey, 'base64')).digest('hex');
  assert.equal(fingerprint, expected.installationFingerprint);
  const body = unsignedLicense({...expected, fingerprint, issuedAt:Date.UTC(2026, 0, 1 + expected.issuedDay)});
  body[1] = vector.keyId;
  const license = Buffer.from(vector.license, 'base64url');
  assert.equal(license.length, 125);
  assert.deepEqual(license.subarray(0, 61), Buffer.from(body));
  const key = createPublicKey({key:Buffer.from(vector.signingPublicKey, 'base64'), format:'der', type:'spki'});
  assert.ok(verify('sha256', Buffer.concat([Buffer.from('vesqen.license.v1\n'), body]),
    {key, dsaEncoding:'ieee-p1363'}, license.subarray(61)));
});
