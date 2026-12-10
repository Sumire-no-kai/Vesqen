import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {codeFingerprint, deriveCode, displayCode, normalizeCode} from '../src/purchase-code.js';

const vectors = JSON.parse(readFileSync(new URL('../../../contracts/licenses/purchase-codes-v1.json', import.meta.url), 'utf8'));

test('purchase code generation, display and fingerprint match shared vectors', async () => {
  for (const entry of vectors.generations) {
    const code = await deriveCode(vectors.testCodeKeyBase64, entry.purchaseId, entry.generation);
    assert.equal(code, entry.normalized);
    assert.equal(displayCode(code), entry.display);
    assert.equal(await codeFingerprint(code), entry.fingerprint);
  }
});

test('purchase code input aliases and checksums match shared vectors', async () => {
  for (const entry of vectors.inputs)
    assert.equal(await normalizeCode(entry.input), entry.normalized, entry.input);
  assert.equal(await normalizeCode(null), null);
});
