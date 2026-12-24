#!/usr/bin/env node
import {spawnSync} from 'node:child_process';
import {generateKeyPairSync, randomBytes} from 'node:crypto';
import {readFileSync, writeFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';
import {parseArgs} from 'node:util';
import {FINGERPRINT, ID} from '../../signer/src/license-format.js';
import {codeFingerprint, deriveCode, displayCode, normalizeCode} from '../src/purchase-code.js';
import {SESSION_ID} from '../src/stripe-purchases.js';

const timestamp = "CAST(unixepoch('subsec') * 1000 AS INTEGER)";
const quoted = (value, pattern) => {
  if (typeof value !== 'string' || !pattern.test(value) || value !== value.trim())
    throw new Error('Invalid identifier or fingerprint.');
  return `'${value}'`;
};

export function purchaseStatusSql(column, value) {
  const columns = {id:ID, checkout_session:SESSION_ID, code_fingerprint:FINGERPRINT};
  if (!Object.hasOwn(columns, column)) throw new Error('Invalid purchase selector.');
  return `SELECT p.id AS purchase_id,p.checkout_session,p.payment_intent,p.created_at AS purchased_at,
    p.revoked_at AS purchase_revoked_at,p.revoke_reason,p.code_generation,p.activation_count_from,
    CASE WHEN p.google_subject_hash IS NULL THEN 'no' ELSE 'yes' END AS google_bound,
    p.region_refund_submitted_at,a.id AS license_id,a.created_at AS activated_at,a.revoked_at AS license_revoked_at,
    a.signed_license IS NOT NULL AS license_issued
    FROM purchases p LEFT JOIN activations a ON p.id=a.purchase_id
    WHERE p.${column}=${quoted(value, columns[column])} ORDER BY a.created_at,a.id;`;
}

export function pendingRegionRefundsSql() {
  return `SELECT p.id AS purchase_id,p.checkout_session,p.payment_intent,p.revoked_at AS region_blocked_at,
    r.revoke_reason AS payment_revocation_reason
    FROM purchases p
    LEFT JOIN activation_payment_revocations r ON r.payment_intent=p.payment_intent
    WHERE p.revoke_reason='region' AND p.region_refund_submitted_at IS NULL
      AND (r.revoke_reason IS NULL OR r.revoke_reason<>'refund')
    ORDER BY p.revoked_at,p.id;`;
}

export function mutationSql(command, value) {
  const id = quoted(value, ID);
  switch (command) {
    case 'unbind-google':
      return `UPDATE purchases SET google_subject_hash=NULL WHERE id=${id} AND google_subject_hash IS NOT NULL RETURNING id;`;
    case 'reset-activations':
      return `UPDATE purchases SET activation_count_from=${timestamp} WHERE id=${id} AND revoked_at IS NULL RETURNING id,activation_count_from;`;
    case 'revoke':
      return `UPDATE purchases SET revoked_at=${timestamp},revoke_reason='manual' WHERE id=${id} AND revoked_at IS NULL RETURNING id,revoked_at;`;
    case 'revoke-license':
      return `UPDATE activations SET revoked_at=${timestamp} WHERE id=${id} AND revoked_at IS NULL RETURNING id,revoked_at;`;
    default:
      throw new Error('Unknown license mutation.');
  }
}

export async function rotateCode(purchaseId, key, query) {
  const id = quoted(purchaseId, ID);
  const [purchase] = query(`SELECT code_generation,code_fingerprint FROM purchases WHERE id=${id} AND revoked_at IS NULL;`);
  if (!purchase) throw new Error('No active purchase matches that ID.');
  const {code_generation:previous, code_fingerprint:oldFingerprint} = purchase;
  const old = quoted(oldFingerprint, FINGERPRINT);
  if (!Number.isSafeInteger(previous) || previous < 0 || previous > Number.MAX_SAFE_INTEGER - 32)
    throw new Error('Invalid stored code generation.');
  if (await codeFingerprint(await deriveCode(key, purchaseId, previous)) !== oldFingerprint)
    throw new Error('The supplied code key does not match this purchase.');
  for (let generation = previous + 1; generation <= previous + 32; generation++) {
    const code = await deriveCode(key, purchaseId, generation);
    const next = quoted(await codeFingerprint(code), FINGERPRINT);
    if (query(`SELECT id FROM purchases WHERE code_fingerprint=${next};`).length) continue;
    // If the row changed after the read or another purchase took the fingerprint, the operator must retry.
    return {
      sql:`UPDATE purchases SET code_generation=${generation},code_fingerprint=${next} WHERE id=${id}
        AND code_generation=${previous} AND code_fingerprint=${old} AND revoked_at IS NULL RETURNING id,code_generation;`,
      code:displayCode(code),
    };
  }
  throw new Error('Could not find an unused code fingerprint.');
}

function queryD1(sql, {remote, config, database}) {
  if (!/^[a-zA-Z0-9_-]{1,64}$/.test(database)) throw new Error('Invalid D1 database name.');
  if (remote && !config) throw new Error('--remote requires the intended --config and --database.');
  const cli = fileURLToPath(new URL('../node_modules/wrangler/bin/wrangler.js', import.meta.url));
  const result = spawnSync(process.execPath, [cli, 'd1', 'execute', database,
    '--config', config ?? 'wrangler.jsonc', remote ? '--remote' : '--local', '--command', sql, '--json'],
  {cwd:fileURLToPath(new URL('../', import.meta.url)), encoding:'utf8', maxBuffer:8 * 1024 * 1024,
    env:{...process.env, WRANGLER_SEND_METRICS:'false'}});
  if (result.error || result.status !== 0) throw new Error('D1 query failed. Check the database, config, authentication and migrations.');
  const json = JSON.parse(result.stdout);
  if (!Array.isArray(json) || json[0]?.success !== true || !Array.isArray(json[0].results))
    throw new Error('D1 returned an unexpected result.');
  return json[0].results;
}

async function main() {
  const [command, ...args] = process.argv.slice(2);
  if (command === 'unbind-google' && args.length === 1 && !args[0].startsWith('-')) args.unshift('--purchase');
  const {values} = parseArgs({args, options:{
    out:{type:'string'}, 'code-key-file':{type:'string'}, purchase:{type:'string'}, session:{type:'string'},
    'code-file':{type:'string'}, license:{type:'string'}, remote:{type:'boolean'}, config:{type:'string'}, database:{type:'string'},
  }});
  if (command === 'keygen' || command === 'secret') {
    if (!values.out) throw new Error('--out is required.');
    const options = {mode:0o600, flag:'wx', flush:true};
    if (command === 'secret') {
      writeFileSync(values.out, randomBytes(32).toString('base64') + '\n', options);
    } else {
      const {privateKey, publicKey} = generateKeyPairSync('ec', {namedCurve:'prime256v1'});
      writeFileSync(values.out, privateKey.export({type:'pkcs8', format:'pem'}), options);
      console.log(publicKey.export({type:'spki', format:'der'}).toString('base64'));
    }
    return;
  }

  if (values.remote && !values.database) throw new Error('--remote requires the intended --config and --database.');
  const query = sql => queryD1(sql, {...values, database:values.database ?? 'vesqen-usage'});
  switch (command) {
    case 'show': {
      const selectors = [values.purchase, values.session, values['code-file']].filter(value => value !== undefined);
      if (selectors.length !== 1) throw new Error('show needs one of --purchase, --session or --code-file.');
      let sql;
      if (values.purchase) sql = purchaseStatusSql('id', values.purchase);
      else if (values.session) sql = purchaseStatusSql('checkout_session', values.session);
      else {
        const code = await normalizeCode(readFileSync(values['code-file'], 'utf8').trim());
        if (!code) throw new Error('Invalid activation code.');
        sql = purchaseStatusSql('code_fingerprint', await codeFingerprint(code));
      }
      console.log(JSON.stringify(query(sql), null, 2));
      break;
    }
    case 'pending-region-refunds':
      console.log(JSON.stringify(query(pendingRegionRefundsSql()), null, 2));
      break;
    case 'rotate-code': {
      if (!values['code-key-file']) throw new Error('rotate-code needs --purchase and --code-key-file.');
      const key = readFileSync(values['code-key-file'], 'utf8').trim();
      const {sql, code} = await rotateCode(values.purchase, key, query);
      console.log(sql);
      console.error(`New code (share only after the UPDATE returns the intended purchase): ${code}`);
      break;
    }
    case 'unbind-google':
    case 'reset-activations':
    case 'revoke':
    case 'revoke-license':
      if (values.remote) throw new Error('This command only prints SQL. Run it against the intended D1 database separately.');
      console.log(mutationSql(command, command === 'revoke-license' ? values.license : values.purchase));
      break;
    default:
      throw new Error('Use keygen, secret, show, pending-region-refunds, unbind-google, reset-activations, rotate-code, revoke or revoke-license.');
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try { await main(); }
  catch (error) {
    // Invalid options and file errors can include user-supplied values; do not print them.
    console.error(error.code ? 'Invalid options, file access or output path.' : error.message);
    process.exitCode = 1;
  }
}
