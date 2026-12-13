import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {createPrivateKey, createPublicKey} from 'node:crypto';
import {mkdtempSync, readFileSync, rmSync, statSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {fileURLToPath} from 'node:url';
import {test} from 'node:test';
import {mutationSql, pendingRegionRefundsSql, purchaseStatusSql, rotateCode} from '../scripts/licenses.js';
import {codeFingerprint, deriveCode, normalizeCode} from '../src/purchase-code.js';
import {Database} from './database.js';
import {codeKey, now, paidPurchase, purchaseId} from './license-fixtures.js';

test('owner keygen and secret write exclusive 0600 files and print only public key material', t => {
  const temporary = mkdtempSync(join(tmpdir(), 'vesqen-license-cli-'));
  t.after(() => rmSync(temporary, {recursive:true}));
  const script = fileURLToPath(new URL('../scripts/licenses.js', import.meta.url));
  const run = (command, path) => execFileSync(process.execPath, [script, command, '--out', path],
    {encoding:'utf8', stdio:['ignore','pipe','pipe']});
  const key = join(temporary, 'signer.pem');
  const secret = join(temporary, 'secret');
  const output = run('keygen', key).trim();
  const privateKey = createPrivateKey(readFileSync(key));
  assert.equal(output, createPublicKey(privateKey).export({format:'der', type:'spki'}).toString('base64'));
  assert.equal(run('secret', secret), '');
  assert.equal(Buffer.from(readFileSync(secret, 'utf8').trim(), 'base64').length, 32);
  for (const path of [key, secret])
    assert.equal(statSync(path).mode & 0o777, 0o600);
  assert.throws(() => run('keygen', key));
});

test('owner selectors show purchase status, activation timestamps and whether signing succeeded', async t => {
  const db = new Database(); t.after(() => db.close());
  const code = await paidPurchase(db);
  const fingerprints = ['ab', 'cd'].map(part => part.repeat(32));
  const ids = ['ab', 'cd'].map(part => part.repeat(12));
  for (const [i, issued] of [null, 'stored-license'].entries())
    await db.prepare('INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at,signed_license) VALUES(?,?,?,?,?)')
      .bind(ids[i], purchaseId, fingerprints[i], now + i, issued).run();
  const expected = db.rows(purchaseStatusSql('id', purchaseId));
  assert.deepEqual(db.rows(purchaseStatusSql('checkout_session', `cs_test_${purchaseId}`)), expected);
  assert.deepEqual(db.rows(purchaseStatusSql('code_fingerprint', await codeFingerprint(code))), expected);
  assert.deepEqual(expected.map(row => [row.activated_at, row.license_issued]), [[now, 0], [now + 1, 1]]);
  assert.ok(!JSON.stringify(expected).includes('stored-license'));
  assert.throws(() => purchaseStatusSql('id', "' OR '1'='1"));
  assert.throws(() => purchaseStatusSql('other', purchaseId));
});

test('owner SQL resets activation counting and revokes purchases or individual licenses', async t => {
  const db = new Database(); t.after(() => db.close());
  await paidPurchase(db);
  const license = 'cd'.repeat(12);
  await db.prepare('INSERT INTO activations(id,purchase_id,public_key_fingerprint,created_at) VALUES(?,?,?,?)')
    .bind(license, purchaseId, 'a'.repeat(64), now).run();
  assert.ok(db.rows(mutationSql('reset-activations', purchaseId))[0].activation_count_from > 0);
  assert.ok(db.rows(mutationSql('revoke-license', license))[0].revoked_at > 0);
  assert.ok(db.rows(mutationSql('revoke', purchaseId))[0].revoked_at > 0);
  const [purchase] = db.rows('SELECT revoke_reason FROM purchases');
  assert.equal(purchase.revoke_reason, 'manual');
  assert.deepEqual(db.rows(mutationSql('reset-activations', purchaseId)), []);
  assert.deepEqual(db.rows(mutationSql('revoke', purchaseId)), []);
  assert.throws(() => mutationSql('revoke', "bad'"));
});

test('owner follow-up lists region blocks that still need a refund review', async t => {
  const db = new Database(); t.after(() => db.close());
  const scenarios = [
    ['11', 'region', null, null],
    ['22', 'region', now, null],
    ['33', 'region', null, 'refund'],
    ['44', 'region', null, 'dispute'],
    ['55', 'refund', null, 'refund'],
  ];
  for (const [i, [prefix, reason, submittedAt, notice]] of scenarios.entries()) {
    const id = prefix.repeat(12);
    await db.prepare(`INSERT INTO purchases
      (id,checkout_session,payment_intent,created_at,revoked_at,revoke_reason,region_refund_submitted_at)
      VALUES(?,?,?,?,?,?,?)`).bind(id, `cs_test_${id}`, `pi_${id}`, now, now + i, reason, submittedAt).run();
    if (notice) await db.prepare('INSERT INTO activation_payment_revocations VALUES(?,?,?)')
      .bind(`pi_${id}`, now, notice).run();
  }
  const pending = db.rows(pendingRegionRefundsSql());
  assert.deepEqual(pending.map(row => [row.purchase_id, row.region_blocked_at, row.payment_revocation_reason]),
    [['11'.repeat(12), now, null], ['44'.repeat(12), now + 3, 'dispute']]);
});

test('code rotation skips a collision, checks the old generation and invalidates the old fingerprint', async t => {
  const db = new Database(); t.after(() => db.close());
  const old = await paidPurchase(db);
  const other = '34'.repeat(12);
  await paidPurchase(db, other);
  const colliding = await codeFingerprint(await deriveCode(codeKey, purchaseId, 1));
  await db.prepare('UPDATE purchases SET code_fingerprint=? WHERE id=?').bind(colliding, other).run();
  const rotation = await rotateCode(purchaseId, codeKey, sql => db.rows(sql));
  assert.equal(await normalizeCode(rotation.code), await deriveCode(codeKey, purchaseId, 2));
  assert.ok(!rotation.sql.includes(codeKey));
  assert.ok(!rotation.sql.includes(rotation.code));
  assert.deepEqual(db.rows(rotation.sql), [{id:purchaseId, code_generation:2}]);
  assert.deepEqual(db.rows(rotation.sql), []);
  assert.deepEqual(db.rows(purchaseStatusSql('code_fingerprint', await codeFingerprint(old))), []);
  const wrongCodeKey = 'B'.repeat(42) + 'A=';
  await assert.rejects(rotateCode(purchaseId, wrongCodeKey, sql => db.rows(sql)), /does not match/);
});

test('unbind-google prints scoped SQL and show exposes only yes or no', async t => {
  const db = new Database(); t.after(()=>db.close());
  await paidPurchase(db);
  await paidPurchase(db,'34'.repeat(12));
  db.db.exec("UPDATE purchases SET google_subject_hash='private-value'");
  const script = fileURLToPath(new URL('../scripts/licenses.js',import.meta.url));
  const show = () => db.rows(purchaseStatusSql('id',purchaseId))[0];
  assert.equal(show().google_bound,'yes');
  assert.ok(!JSON.stringify(show()).includes('private-value'));
  const sql = mutationSql('unbind-google',purchaseId);
  for (const args of [[purchaseId],['--purchase',purchaseId]]) {
    assert.equal(execFileSync(process.execPath,[script,'unbind-google',...args],{encoding:'utf8'}).trim(),sql);
  }
  assert.throws(()=>mutationSql('unbind-google','invalid'));
  assert.deepEqual(db.rows(sql),[{id:purchaseId}]);
  assert.equal(show().google_bound,'no');
  assert.equal(db.rows(purchaseStatusSql('id','34'.repeat(12)))[0].google_bound,'yes');
});
