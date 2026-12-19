import {InvalidRequest, object, readJsonRequest, requireValid} from './validation.js';
import {codeFingerprint, normalizeCode, sha256, toHex} from './purchase-code.js';
import {base64url} from '../../signer/src/license-format.js';
import {MAX_ACTIVATIONS, WINDOW_MS, redeemLicense} from './licenses.js';

export const LOGIN_MS = 600000;
export const TICKET_MS = 300000;
const encoder = new TextEncoder();
const random = () => base64url(crypto.getRandomValues(new Uint8Array(32)));
const digest = text => sha256(encoder.encode(text));
const valid = text => typeof text === 'string' && /^[A-Za-z0-9_-]{43}$/.test(text);
const headers = {'cache-control':'no-store','referrer-policy':'no-referrer','x-content-type-options':'nosniff'};
const reply = (status, result) => Response.json(result,{status,headers});
const ticketError = () => reply(401,{error:'INVALID_TICKET'});

async function start(env, now, query) {
  const challenge = query.get('challenge');
  requireValid(valid(challenge) && query.size === 1);
  const state = random(), nonce = random(), verifier = random();
  await env.DB.prepare('INSERT INTO google_logins(state,challenge,nonce,verifier,created_at) VALUES(?,?,?,?,?)')
    .bind(state,challenge,nonce,verifier,now).run();
  const target = new URL('https://accounts.google.com/o/oauth2/v2/auth');
  target.search = new URLSearchParams({
    client_id:env.GOOGLE_CLIENT_ID, redirect_uri:env.GOOGLE_REDIRECT_URI, response_type:'code',
    scope:'openid', prompt:'select_account', state, nonce, code_challenge_method:'S256', code_challenge:base64url(await digest(verifier)),
  });
  return new Response(null,{status:302,headers:{...headers,location:target.href,
    'set-cookie':`__Host-vesqen=${state}; Secure; HttpOnly; SameSite=Lax; Path=/; Max-Age=600`}});
}

function decode(value) {
  requireValid(/^[A-Za-z0-9_-]+$/.test(value));
  return Uint8Array.from(atob(value.replaceAll('-','+').replaceAll('_','/')), c=>c.charCodeAt(0));
}
const jsonPart = value => JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(decode(value)));

async function googleJson(fetcher, url, body) {
  const response = await fetcher(url,{method:body?'POST':'GET', body, redirect:'error',
    signal:AbortSignal.timeout(10000), headers:{'user-agent':''}});
  if (!response.ok) throw new Error('google_request_failed');
  return response.json();
}

async function subjectHash(env, login, code, now, fetcher) {
  const tokens = await googleJson(fetcher,'https://oauth2.googleapis.com/token',new URLSearchParams({
    client_id:env.GOOGLE_CLIENT_ID, client_secret:env.GOOGLE_CLIENT_SECRET, redirect_uri:env.GOOGLE_REDIRECT_URI,
    code, code_verifier:login.verifier, grant_type:'authorization_code',
  }));
  const parts = tokens.id_token.split('.');
  requireValid(parts.length === 3);
  const header = jsonPart(parts[0]);
  requireValid(header.alg === 'RS256' && typeof header.kid === 'string');
  const {keys} = await googleJson(fetcher,'https://www.googleapis.com/oauth2/v3/certs');
  const jwk = keys.find(k=>k.kid === header.kid && k.kty === 'RSA' && k.alg === 'RS256');
  const alg = {name:'RSASSA-PKCS1-v1_5', hash:'SHA-256'};
  const key = await crypto.subtle.importKey('jwk',jwk,alg,false,['verify']);
  requireValid(await crypto.subtle.verify(alg,key,decode(parts[2]),encoder.encode(parts.slice(0,2).join('.'))));
  const c = jsonPart(parts[1]);
  requireValid(['https://accounts.google.com','accounts.google.com'].includes(c.iss) &&
    c.aud === env.GOOGLE_CLIENT_ID && (c.azp === undefined || c.azp === c.aud) &&
    Number.isSafeInteger(c.exp) && c.exp > now/1000 && Number.isSafeInteger(c.iat) &&
    c.iat <= now/1000+60 && c.iat >= login.created_at/1000-60 && c.iat < c.exp &&
    (c.nbf === undefined || (Number.isSafeInteger(c.nbf) && c.nbf <= now/1000)) &&
    c.nonce === login.nonce && typeof c.sub === 'string' && /^[!-~]{1,255}$/.test(c.sub));
  const secret = Uint8Array.from(atob(env.SUBJECT_KEY),c=>c.charCodeAt(0));
  requireValid(secret.length === 32);
  const hmac = await crypto.subtle.importKey('raw',secret,{name:'HMAC',hash:'SHA-256'},false,['sign']);
  return toHex(new Uint8Array(await crypto.subtle.sign('HMAC',hmac,encoder.encode('vesqen.google.v1\n'+c.sub))));
}

const copy = {
  en:['Return to Vesqen','This sign-in has expired. Return to Vesqen and try again.'],
  'zh-Hans':['返回 Vesqen','登录已失效，请返回 Vesqen 重试。'],
  'zh-Hant':['返回 Vesqen','登入已失效，請返回 Vesqen 重試。'],
  ja:['Vesqen に戻る','ログインの有効期限が切れました。Vesqen に戻って、もう一度お試しください。'],
};

function browserLanguage(header) {
  let best = 'en', weight = 0;
  for (const part of (header ?? '').split(',')) {
    const match = /^(en|ja|zh)((?:-[a-z0-9]+)*)(?:\s*;\s*q=(0(?:\.\d{0,3})?|1(?:\.0{0,3})?))?$/.exec(part.trim().toLowerCase());
    if (!match || Number(match[3] ?? 1) <= weight) continue;
    weight = Number(match[3] ?? 1);
    best = match[1] === 'zh' ? (/-(tw|hk|hant)(-|$)/.test(match[2]) ? 'zh-Hant' : 'zh-Hans') : match[1];
  }
  return best;
}

const pageHeaders = {...headers, vary:'Accept-Language', 'content-type':'text/html; charset=utf-8'};
function expiredPage(language) {
  const html = `<!doctype html><html lang="${language}"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><p>${copy[language][1]}</p></html>`;
  return new Response(html,{status:400,headers:{...pageHeaders,'content-security-policy':"default-src 'none'"}});
}

async function callback(env, now, query, cookie, fetcher, language) {
  const state = query.get('state');
  if (!valid(state) || query.getAll('state').length !== 1 ||
    !cookie?.split(/;\s*/).includes('__Host-vesqen='+state)) return expiredPage(language);
  const {results:[login]} = await env.DB.prepare('DELETE FROM google_logins WHERE state=? AND created_at>? RETURNING *')
    .bind(state,now-LOGIN_MS).all();
  if (!login) return expiredPage(language);
  const back = result => {
    // Browsers can discard the body of a 302. Keep the button on a real page with a fragment
    // so the browser never sends the ticket to the landing endpoint.
    const location = new URL('/v1/auth/google/return',env.GOOGLE_REDIRECT_URI).href+'#'+login.challenge+'.'+result;
    return new Response(null,{status:302,headers:{...headers,location,
        'set-cookie':'__Host-vesqen=; Secure; HttpOnly; SameSite=Lax; Path=/; Max-Age=0'}});
  };
  if (query.has('error')) return back(query.get('error') === 'access_denied' ? 'cancelled':'failed');
  try {
    requireValid(query.get('code') && query.getAll('code').length === 1);
    const subject = await subjectHash(env,login,query.get('code'),now,fetcher);
    const token = random();
    const hash = toHex(await digest(login.challenge+'.'+token));
    await env.DB.prepare('INSERT INTO google_tickets(fingerprint,subject_hash,challenge,created_at) VALUES(?,?,?,?)')
      .bind(hash,subject,login.challenge,now).run();
    return back(token);
  } catch {
    // Never forward provider messages, authorization codes or token details.
    return back('failed');
  }
}

const fields = {
  purchases:[], bind:['code'], unbind:['purchaseId'],
  redeem:['purchaseId','publicKey','signature','requestedAt','appVersion'],
};
const changes = result => result.meta?.changes ?? result.changes;
// The mutation checks the unused ticket inside the same serialized D1 batch as consumption.
// An earlier request that wins the race makes both statements no-ops.
const guard = 'EXISTS (SELECT 1 FROM google_tickets WHERE fingerprint=? AND used_at IS NULL)';

async function useTicket(env, now, action, value) {
  object(value,['ticket','verifier',...fields[action]]);
  if (!valid(value.verifier) || typeof value.ticket !== 'string' ||
      !/^[\w-]{43}\.[\w-]{43}$/.test(value.ticket)) return ticketError();
  const hash = toHex(await digest(value.ticket));
  const challenge = base64url(await digest(value.verifier));
  const {results:[ticket]} = await env.DB.prepare(`SELECT subject_hash FROM google_tickets
    WHERE fingerprint=? AND challenge=? AND created_at>? AND used_at IS NULL`)
    .bind(hash,challenge,now-TICKET_MS).all();
  if (!ticket) return ticketError();
  const subject = ticket.subject_hash;
  if (action === 'purchases') {
    const {results} = await env.DB.prepare(`SELECT id,created_at,revoked_at,
      (SELECT COUNT(*) FROM activations WHERE purchase_id=p.id AND revoked_at IS NULL
        AND created_at>=MAX(?1,COALESCE(p.activation_count_from,?1))) AS used
      FROM purchases p WHERE google_subject_hash=?2 AND ${guard} ORDER BY created_at DESC,id`)
      .bind(now-WINDOW_MS,subject,hash).all();
    return reply(200,{purchases:results.map(p=>({purchaseId:p.id,createdAt:p.created_at,
      revoked:p.revoked_at!==null,used:p.used,remaining:Math.max(0,MAX_ACTIVATIONS-p.used)}))});
  }
  const consume = async statement => {
    const [mutation,used] = await env.DB.batch([statement,env.DB.prepare(
      'UPDATE google_tickets SET used_at=? WHERE fingerprint=? AND used_at IS NULL').bind(now,hash)]);
    return changes(used) === 1 ? mutation : null;
  };
  if (action === 'bind') {
    const code = await normalizeCode(value.code);
    if (!code) return reply(404,{error:'INVALID_CODE'});
    const fingerprint = await codeFingerprint(code);
    const result = await consume(env.DB.prepare(`UPDATE purchases SET google_subject_hash=?
      WHERE code_fingerprint=? AND revoked_at IS NULL AND (google_subject_hash IS NULL OR google_subject_hash=?)
      AND ${guard}`).bind(subject,fingerprint,subject,hash));
    if (!result) return ticketError();
    if (changes(result)) return reply(200,{ok:true});
    const {results:[purchase]} = await env.DB.prepare('SELECT revoked_at FROM purchases WHERE code_fingerprint=?')
      .bind(fingerprint).all();
    if (!purchase) return reply(404,{error:'INVALID_CODE'});
    return purchase.revoked_at!==null ? reply(410,{error:'REVOKED'}) : reply(409,{error:'ALREADY_BOUND'});
  }
  const id = value.purchaseId;
  requireValid(typeof id === 'string' && /^[0-9a-f]{24}$/.test(id));
  if (action === 'unbind') {
    const result = await consume(env.DB.prepare(`UPDATE purchases SET google_subject_hash=NULL
      WHERE id=? AND google_subject_hash=? AND ${guard}`).bind(id,subject,hash));
    if (!result) return ticketError();
    return changes(result) ? reply(200,{ok:true}) : reply(404,{error:'NOT_FOUND'});
  }
  const read = async () => (await env.DB.prepare(
    'SELECT code_fingerprint, revoked_at FROM purchases WHERE id=? AND google_subject_hash=?')
    .bind(id,subject).all()).results[0];
  const purchase = await read();
  if (!purchase) return reply(404,{error:'NOT_FOUND'});
  if (purchase.revoked_at !== null) return reply(410,{error:'REVOKED'});
  return redeemLicense(value,env,now,{consume,guard,hash,subject,id,fingerprint:purchase.code_fingerprint,
    stillBound:read});
}

function returnPage(app, language) {
  const nonce = random();
  const html = `<!doctype html><html lang="${language}"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><meta name="referrer" content="no-referrer">
    <a hidden>${copy[language][0]}</a><script nonce="${nonce}">
    const fragment = location.hash;
    if (/^#[A-Za-z0-9_-]{43}[.]([A-Za-z0-9_-]{43}|cancelled|failed)$/.test(fragment)) {
      const link = document.querySelector('a');
      link.href = '${app}' + fragment;
      link.hidden = false;
      location.replace(link.href);
    }
    </script></html>`;
  return new Response(html,{headers:{...pageHeaders,
    'content-security-policy':`default-src 'none'; script-src 'nonce-${nonce}'; frame-ancestors 'none'`}});
}

export async function handleGoogle(request, env, now, url, fetcher) {
  if (env.ACTIVATION_INGEST !== 'open') return reply(503,{error:'SERVICE_PAUSED'});
  const action = url.pathname.slice('/v1/auth/google/'.length);
  const write = Object.hasOwn(fields,action);
  if (!write && !['start','callback','return'].includes(action)) return reply(404,{error:'NOT_FOUND'});
  if (request.method !== (write?'POST':'GET')) return reply(405,{error:'METHOD_NOT_ALLOWED'});
  try {
    if (!(await env.REDEEM_LIMITER.limit({key:'google-'+action})).success) return reply(429,{error:'RATE_LIMITED'});
    if (!write) {
      if (!env.GOOGLE_CLIENT_ID || !env.GOOGLE_CLIENT_SECRET || !env.SUBJECT_KEY ||
          env.GOOGLE_REDIRECT_URI !== url.origin+'/v1/auth/google/callback' ||
          env.GOOGLE_APP_RETURN !== 'vesqen://google/return') return reply(503,{error:'SERVICE_UNAVAILABLE'});
      const language = browserLanguage(request.headers.get('accept-language'));
      if (action === 'return') return returnPage(env.GOOGLE_APP_RETURN,language);
      if (action === 'start') return await start(env,now,url.searchParams);
      return await callback(env,now,url.searchParams,request.headers.get('cookie'),fetcher,language);
    }
    requireValid(!url.search);
    return await useTicket(env,now,action,(await readJsonRequest(request,4096)).value);
  } catch (error) {
    if (error instanceof InvalidRequest) return reply(error.status,{error:'INVALID_REQUEST'});
    return reply(503,{error:'SERVICE_UNAVAILABLE'});
  }
}
