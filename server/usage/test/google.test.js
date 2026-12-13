import assert from 'node:assert/strict';
import {test} from 'node:test';
import {createHash, createHmac, generateKeyPairSync, randomBytes, sign} from 'node:crypto';
import signer from '../../signer/src/worker.js';
import {environment} from './database.js';
import {handle, prune} from '../src/worker.js';
import {installation, now, paidPurchase, purchaseId, signingEnv} from './license-fixtures.js';

const keys = generateKeyPairSync('rsa', {modulusLength:2048});
const url = 'https://example.invalid/v1/auth/google/';
const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
const random = () => randomBytes(32).toString('base64url');
const challenge = verifier => createHash('sha256').update(verifier).digest('base64url');
function setup(t) {
  const env = {...environment(), ACTIVATION_INGEST:'open', GOOGLE_CLIENT_ID:'test', GOOGLE_CLIENT_SECRET:random(),
    GOOGLE_REDIRECT_URI:url+'callback', GOOGLE_APP_RETURN:'vesqen://google/return', SUBJECT_KEY:randomBytes(32).toString('base64'),
    REDEEM_LIMITER:{limit:async () => ({success:true})},
    SIGNER:{fetch:(u, init) => signer.fetch(new Request(u, init), signingEnv)}};
  t.after(() => env.DB.close());
  return env;
}
async function start(env, changes = {}) {
  const verifier = random();
  const response = await handle(new Request(url+'start?challenge='+challenge(verifier)), env, now);
  assert.equal(response.status, 302);
  const query = new URL(response.headers.get('location')).searchParams;
  assert.equal(query.get('scope'), 'openid');
  assert.equal(query.get('code_challenge_method'), 'S256');
  const request = new Request(url+'callback?code=test&state='+query.get('state'),
    {headers:{cookie:response.headers.get('set-cookie').split(';')[0]}});
  const claims = {iss:'https://accounts.google.com', aud:'test', sub:'123', nonce:query.get('nonce'),
    iat:now/1000, exp:now/1000+3600, ...changes};
  const input = encode({alg:'RS256',kid:'1'})+'.'+encode(claims);
  const fetcher = async (target, init) => {
    if (target === 'https://www.googleapis.com/oauth2/v3/certs')
      return Response.json({keys:[{...keys.publicKey.export({format:'jwk'}), kid:'1', alg:'RS256'}]});
    assert.equal(target,'https://oauth2.googleapis.com/token');
    assert.equal(challenge(init.body.get('code_verifier')),query.get('code_challenge'));
    const signature = sign('sha256', Buffer.from(input), keys.privateKey);
    if (changes.badSignature) signature[0] ^= 1;
    return Response.json({id_token:input+'.'+signature.toString('base64url')});
  };
  return {request, query, verifier, finish: (at=now) => handle(request,env,at,fetcher)};
}
async function login(env, sub='123') {
  const {finish, verifier} = await start(env,{sub});
  const response = await finish();
  assert.equal(response.status,302);
  const ticket = new URL(response.headers.get('location')).hash.slice(1);
  assert.ok(ticket.startsWith(challenge(verifier)+'.'));
  assert.equal(env.DB.rows('SELECT * FROM google_tickets').some(row=>JSON.stringify(row).includes(ticket)),false);
  return {ticket, verifier};
}
async function post(env, path, body, at=now) {
  const r = await handle(new Request(url+path, {method:'POST', headers:{'content-type':'application/json'},
    body:JSON.stringify(body)}),env,at);
  return r.json();
}
test('closed routes, malformed challenge, single-use state and expiry', async t=>{
  const env=setup(t);
  const request=new Request(url+'start?challenge=short');
  assert.equal((await handle(request,{...env,ACTIVATION_INGEST:'closed'})).status,503);
  assert.equal((await handle(request,env)).status,400);
  const {finish}=await start(env);
  assert.equal((await finish()).status,302);
  assert.equal((await finish()).status,400);
  assert.equal((await (await start(env)).finish(now+600000)).status,400);
});
test('rejects invalid Google identity claims and signatures', async t=>{
  const env=setup(t);
  for (const bad of [{badSignature:true},{nonce:'wrong'},{iss:'wrong'},{aud:'wrong'},{azp:'wrong'},
    {exp:now/1000},{iat:now/1000+500},{sub:''}]) {
    const r=await (await start(env,bad)).finish();
    assert.match(r.headers.get('location'),/\.failed$/);
  }
  assert.equal(env.DB.rows('SELECT * FROM google_tickets').length,0);
});
test('PKCE, ticket lifetime and pruning',async t=>{
  const env=setup(t);
  const auth=await login(env);
  assert.equal((await post(env,'purchases',{...auth,verifier:random()})).error,'INVALID_TICKET');
  assert.deepEqual((await post(env,'purchases',auth)).purchases,[]);
  assert.equal((await post(env,'purchases',auth,now+300000)).error,'INVALID_TICKET');
  await start(env);
  await prune(env,now+600000);
  for (const table of ['google_tickets','google_logins']) assert.equal(env.DB.rows('SELECT * FROM '+table).length,0);
});
test('one account owns multiple purchases, binding conflicts, replay and unlink', async t=>{
  const env=setup(t);
  const code=await paidPurchase(env.DB);
  const auth=await login(env);
  const results=await Promise.all([1,2].map(()=>post(env,'bind',{...auth,code})));
  assert.deepEqual(results.map(r=>r.error??'ok').sort(),['INVALID_TICKET','ok']);
  const hash=createHmac('sha256',Buffer.from(env.SUBJECT_KEY,'base64')).update('vesqen.google.v1\n123').digest('hex');
  assert.equal(env.DB.rows('SELECT google_subject_hash FROM purchases')[0].google_subject_hash,hash);
  assert.ok((await post(env,'bind',{...await login(env),code})).ok);
  assert.equal((await post(env,'bind',{...await login(env,'456'),code})).error,'ALREADY_BOUND');
  const code2=await paidPurchase(env.DB,'ab'.repeat(12));
  const race=await Promise.all(['123','456'].map(async sub=>post(env,'bind',{...await login(env,sub),code:code2})));
  assert.equal(race.filter(r=>r.ok).length,1);
  if (!race[0].ok) {
    await post(env,'unbind',{...await login(env,'456'),purchaseId:'ab'.repeat(12)});
    await post(env,'bind',{...await login(env),code:code2});
  }
  assert.equal((await post(env,'purchases',await login(env))).purchases.length,2);
  assert.equal((await post(env,'unbind',{...await login(env,'456'),purchaseId})).error,'NOT_FOUND');
  assert.ok((await post(env,'unbind',{...await login(env),purchaseId})).ok);
});
test('Google recovery uses the rolling license budget, installation identity and revocation',async t=>{
  const env=setup(t);
  const code=await paidPurchase(env.DB);
  await post(env,'bind',{...await login(env),code});
  async function restore(key) {
    const auth=await login(env);
    const msg=['vesqen.redeem.google.v1',auth.ticket,purchaseId,key.publicKey,now].join('\n');
    const signature=sign('sha256',Buffer.from(msg),{key:key.privateKey,dsaEncoding:'ieee-p1363'}).toString('base64');
    const body={...auth,purchaseId,signature,publicKey:key.publicKey,requestedAt:now,appVersion:'2'};
    const replies=await Promise.all([post(env,'redeem',body),post(env,'redeem',body)]);
    if (replies.some(r=>r.license)) assert.equal(replies.filter(r=>r.error==='INVALID_TICKET').length,1);
    return replies.find(r=>r.error!=='INVALID_TICKET');
  }
  const first=installation();
  const result=await restore(first);
  assert.ok(result.license);
  assert.deepEqual(await restore(first),result);
  for(let i=0;i<4;i++) assert.equal((await restore(installation())).remaining,3-i);
  assert.equal((await restore(installation())).error,'ACTIVATION_LIMIT');
  env.DB.db.exec('UPDATE activations SET created_at=created_at-31622400000');
  assert.equal((await restore(installation())).remaining,4);
  env.DB.db.exec("UPDATE purchases SET revoked_at=1,revoke_reason='manual'");
  assert.equal((await restore(first)).error,'REVOKED');
});
test('browser fallback is a no-store page with a fixed app link and a manual return button',async t=>{
  const env=setup(t);
  const response=await handle(new Request(url+'return'),env,now);
  assert.equal(response.headers.get('cache-control'),'no-store');
  const html=await response.text();
  assert.ok(html.includes(env.GOOGLE_APP_RETURN) && html.includes('Return to Vesqen'));
});

test('every authorization prompts for account selection', async t => {
  assert.equal((await start(setup(t))).query.get('prompt'), 'select_account');
});

async function expired(response, text = 'This sign-in has expired.') {
  assert.equal(response.status, 400);
  assert.equal(response.headers.get('location'), null);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  assert.equal(response.headers.get('vary'), 'Accept-Language');
  assert.match(response.headers.get('content-type'), /^text\/html/);
  assert.equal(response.headers.get('content-security-policy'), "default-src 'none'");
  const html = await response.text();
  assert.ok(html.includes(text));
  assert.doesNotMatch(html, /<script|vesqen:\/\//);
}

for (const kind of ['missing', 'other login']) {
  test(`${kind} cookie leaves the original login usable`, async t => {
    const env = setup(t);
    const login = await start(env);
    const headers = kind === 'missing' ? {} : (await start(env)).request.headers;
    const result = await handle(new Request(login.request.url,{headers}),env,now,async () => Response.error());
    assert.equal(result.status, 400);
    assert.equal((await login.finish()).status, 302);
    await expired(result);
  });
}

test('expired and repeated callbacks stop in the browser', async t => {
  const env = setup(t);
  await expired(await (await start(env)).finish(now+600000));
  const login = await start(env);
  await expired(await handle(new Request(login.request.url+'&state=again',login.request),env,now));
  await login.finish();
  await expired(await login.finish());
});

test('provider cancellation differs from sign-in failure', async t => {
  const env = setup(t);
  for (const [error,result] of [['access_denied','cancelled'],['other','failed']]) {
    const {request} = await start(env);
    const response = await handle(new Request(request.url.replace('code=test','error='+error), request),env,now);
    assert.ok(response.headers.get('location').endsWith('.'+result));
  }
});

test('both browser pages negotiate the same language', async t => {
  const env = setup(t);
  for (const [language,button,message] of [
    ['zh-CN','返回 Vesqen','登录已失效'],['zh-HK','返回 Vesqen','登入已失效'],
    ['zh-Hant-TW','返回 Vesqen','登入已失效'],['zh-TW','返回 Vesqen','登入已失效'],
    ['fr, zh;q=0.5, ja-JP;q=0.9','Vesqen に戻る','ログインの有効期限'],
    ['de,ja;q=0','Return to Vesqen','This sign-in has expired.'],
  ]) {
    const headers = {'Accept-Language':language};
    const page = await handle(new Request(url+'return',{headers}),env,now);
    assert.equal(page.headers.get('vary'),'Accept-Language');
    assert.ok((await page.text()).includes(button));
    await expired(await handle(new Request(url+'callback?state=invalid',{headers}),env,now),message);
  }
});
