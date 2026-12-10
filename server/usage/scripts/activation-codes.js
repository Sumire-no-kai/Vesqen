#!/usr/bin/env node
// Verify a historical pre-signed code against its public key.
import {parseArgs} from 'node:util';
import {verifyCode} from '../src/activation-code.js';

const {values, positionals} = parseArgs({allowPositionals:true, options:{
  'key-id':{type:'string'}, public:{type:'string'},
}});
const [command, code] = positionals;
const keyId = Number(values['key-id']);
if (command !== 'verify' || positionals.length !== 2 || !values.public ||
    !Number.isInteger(keyId) || keyId < 1 || keyId > 255) {
  console.error('usage: activation-codes.js verify --key-id <id> --public <SPKI base64> <code>');
  process.exitCode = 1;
} else {
  console.log(JSON.stringify(verifyCode(code, {[keyId]:values.public})));
}
