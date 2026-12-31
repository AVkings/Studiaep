/* PW upstream integration (server-side only).
 * Handles phone OTP auth/session storage and real PW catalog/content/media.
 * No upstream origin/token is exposed to the browser. */
'use strict';

const http = require('./http');
let activity = null;
try { activity = require('./pw-activity'); } catch { activity = null; }

const BROWSER_UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
const SESSION_COOKIE = 'sk_pw_sess';
const SESSION_PREFIX = 'pw:sess:';
const SESSION_TTL_SECONDS = 60 * 60 * 24 * 30; // 30 days
const CATALOG_TTL_MS = 3 * 60 * 1000;
const DETAIL_TTL_MS = 2 * 60 * 1000;
const MEDIA_TTL_MS = 2 * 60 * 1000;
const AUTH_COOKIES = ['accessToken', 'refreshToken', 'anon_id'];

function defaultOrigin() {
  // Neutral default; can be overridden by PW_UPSTREAM_ORIGIN env.
  return 'https://studybee.cc';
}

function upstreamOrigin() {
  const env = (typeof process !== 'undefined' && process.env) ? process.env : {};
  const raw = String(env.PW_UPSTREAM_ORIGIN || env.PW_API_ORIGIN || '').trim().replace(/\/+$/, '');
  if (raw && /^https?:\/\//i.test(raw)) return raw;
  return defaultOrigin();
}

function makeUrl(path) {
  const base = upstreamOrigin();
  if (!base) return '';
  const p = String(path || '');
  if (/^https?:\/\//i.test(p)) return p;
  return base + (p.startsWith('/') ? p : '/' + p);
}

/* ------------------------------------------------------------------ errors */
function errorResult(r) {
  const status = r && Number(r.status);
  if (!r || status === 0) return { status: 504, body: { success: false, code: 'PW_UNREACHABLE', error: 'PW content is unreachable right now. Please try again.' } };
  if (status === 401 || status === 403) return { status: 401, body: { success: false, code: 'PW_AUTH_REQUIRED', error: 'Please sign in with your phone number to continue.', authRequired: true } };
  if (status === 429) return { status: 429, body: { success: false, code: 'PW_RATE', error: 'Too many requests right now. Please wait a moment and try again.' } };
  if (status === 404) return { status: 404, body: { success: false, code: 'PW_NOT_FOUND', error: 'That PW item was not found.' } };
  if (status === 504) return { status: 504, body: { success: false, code: 'PW_TIMEOUT', error: 'PW content took too long to respond. Please try again.' } };
  return { status: 502, body: { success: false, code: 'PW_UPSTREAM', error: 'PW content is temporarily unavailable. Please try again.' } };
}

function ok(body) { return { ok: true, status: 200, body }; }
function fail(status, code, error, extra) { return { ok: false, status, body: Object.assign({ success: false, code, error }, extra || {}) }; }

/* -------------------------------------------------------------- primitives */
function cleanId(value) {
  const s = String(value == null ? '' : value).trim();
  // Mongo-style ids and numeric ids.
  return /^[A-Za-z0-9._:-]{1,120}$/.test(s) ? s : '';
}

function cleanPhone(value) {
  const digits = String(value == null ? '' : value).replace(/\D+/g, '');
  // Accept 10-digit Indian mobile or longer international; keep last 10-15 digits.
  if (digits.length >= 10 && digits.length <= 15) return digits;
  if (digits.length > 15) return digits.slice(-15);
  return '';
}

function formatPhone(value) {
  const digits = String(value == null ? '' : value).replace(/\D+/g, '');
  if (digits.length === 12 && digits.startsWith('91')) return digits.slice(2);
  if (digits.length === 10) return digits;
  return digits.slice(-15);
}

function cleanOtp(value) {
  const s = String(value == null ? '' : value).replace(/\D+/g, '').slice(0, 8);
  return s.length >= 4 ? s : '';
}

function text(value, max) {
  return String(value == null ? '' : value)
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, max || 240);
}

function imageUrl(value) {
  const s = String(value == null ? '' : value).trim();
  if (!s) return '';
  if (/^https:\/\//i.test(s)) return s;
  if (s.startsWith('//')) return 'https:' + s;
  return '';
}

function safeRemoteUrl(value) {
  let u;
  try { u = new URL(String(value || '').trim()); } catch { return ''; }
  if (u.protocol !== 'https:') return '';
  const host = u.hostname.toLowerCase();
  if (!host || host === 'localhost' || host.endsWith('.localhost') || host.endsWith('.local')) return '';
  if (/^(?:127|10|0)\./.test(host) || /^192\.168\./.test(host) || /^169\.254\./.test(host)) return '';
  if (/^172\.(?:1[6-9]|2\d|3[01])\./.test(host)) return '';
  if (host === '[::1]' || host === '::1' || host.startsWith('fc') || host.startsWith('fd')) return '';
  return u.toString();
}

function assetUrl(value) {
  if (!value) return '';
  if (typeof value === 'string') return imageUrl(value);
  if (typeof value === 'object') {
    const base = imageUrl(value.baseUrl || value.base_url || '');
    const key = text(value.key || value.path || '', 500);
    if (base && key) return safeRemoteUrl(base.replace(/\/+$/, '') + '/' + key.replace(/^\/+/, ''));
    return imageUrl(value.url || value.src || value.image || value.fileUrl || '');
  }
  return '';
}

function firstDefined(obj, keys) {
  if (!obj || typeof obj !== 'object') return undefined;
  for (const k of keys) {
    if (obj[k] !== undefined && obj[k] !== null && obj[k] !== '') return obj[k];
  }
  return undefined;
}

function parseDateMs(value) {
  if (typeof value === 'number' && Number.isFinite(value)) return value;
  const t = Date.parse(String(value || ''));
  return Number.isFinite(t) ? t : 0;
}

function parseDurationSeconds(value) {
  if (typeof value === 'number' && Number.isFinite(value)) return Math.round(value);
  const s = String(value == null ? '' : value).trim();
  if (!s) return 0;
  if (/^\d+(?:\.\d+)?$/.test(s)) return Math.round(Number(s));
  const parts = s.split(':').map((x) => parseInt(x, 10) || 0);
  if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + parts[2];
  if (parts.length === 2) return parts[0] * 60 + parts[1];
  return 0;
}

function now() { return Date.now(); }

function parseCookies(req) {
  const raw = String((req && req.headers && (req.headers.cookie || req.headers.Cookie)) || '');
  const out = {};
  raw.split(';').forEach((part) => {
    const idx = part.indexOf('=');
    if (idx < 0) return;
    const k = part.slice(0, idx).trim();
    const v = part.slice(idx + 1).trim();
    if (k) { try { out[k] = decodeURIComponent(v || ''); } catch { out[k] = v; } }
  });
  return out;
}

function makeSessionId() {
  const bytes = crypto.getRandomValues(new Uint8Array(18));
  let s = '';
  for (const b of bytes) s += b.toString(16).padStart(2, '0');
  return s;
}

function randomUuid() {
  try { if (crypto && typeof crypto.randomUUID === 'function') return crypto.randomUUID(); } catch {}
  const b = crypto.getRandomValues(new Uint8Array(16));
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  const h = [];
  for (let i = 0; i < b.length; i += 1) h.push(b[i].toString(16).padStart(2, '0'));
  return h.slice(0, 4).join('') + '-' + h.slice(4, 6).join('') + '-' + h.slice(6, 8).join('') + '-' + h.slice(8, 10).join('') + '-' + h.slice(10).join('');
}

function cookieHeader(value, maxAgeSeconds) {
  const attrs = [
    SESSION_COOKIE + '=' + encodeURIComponent(value || ''),
    'Path=/',
    'HttpOnly',
    'SameSite=Lax',
    'Max-Age=' + String(Math.max(0, Math.floor(maxAgeSeconds || 0))),
  ];
  // Secure when behind https; Workers always https.
  attrs.push('Secure');
  return attrs.join('; ');
}

/* -------------------------------------------------------- cookie capture */
function splitSetCookieHeader(raw) {
  const list = [];
  const textValue = String(raw || '');
  let start = 0;
  for (let i = 0; i < textValue.length; i += 1) {
    if (textValue[i] !== ',') continue;
    const rest = textValue.slice(i + 1);
    if (/^\s*[A-Za-z0-9_\-.]+=/.test(rest)) {
      const part = textValue.slice(start, i).trim();
      if (part) list.push(part);
      start = i + 1;
    }
  }
  const tail = textValue.slice(start).trim();
  if (tail) list.push(tail);
  return list;
}

function captureCookies(res) {
  const out = {};
  const headers = res && res.headers;
  if (!headers) return out;
  let lines = [];
  try {
    if (typeof headers.getSetCookie === 'function') {
      lines = headers.getSetCookie() || [];
    } else if (typeof headers.getAll === 'function') {
      lines = headers.getAll('set-cookie') || [];
    } else if (typeof headers.get === 'function') {
      const raw = headers.get('set-cookie');
      if (raw) lines = splitSetCookieHeader(raw);
    }
  } catch {
    try {
      const raw = headers.get && headers.get('set-cookie');
      if (raw) lines = splitSetCookieHeader(raw);
    } catch {}
  }
  const flat = [];
  for (const rawLine of lines) {
    // Some runtimes fold multiple Set-Cookie values into one comma string.
    const parts = splitSetCookieHeader(rawLine);
    if (parts.length) flat.push(...parts); else if (rawLine) flat.push(String(rawLine));
  }
  for (const line of flat) {
    const first = String(line || '').split(';')[0];
    const idx = first.indexOf('=');
    if (idx <= 0) continue;
    const k = first.slice(0, idx).trim();
    let v = first.slice(idx + 1).trim();
    if (v.length >= 2 && v[0] === '"' && v[v.length - 1] === '"') v = v.slice(1, -1);
    if (k) out[k] = v;
  }
  return out;
}

function sessionCookies(session) {
  const c = Object.assign({}, (session && session.cookies && typeof session.cookies === 'object') ? session.cookies : {});
  if (!c.accessToken && session && session.accessToken) c.accessToken = String(session.accessToken);
  if (!c.refreshToken && session && session.refreshToken) c.refreshToken = String(session.refreshToken);
  return c;
}

function cookieHeaderFrom(obj) {
  return Object.keys(obj || {})
    .filter((k) => obj[k] !== undefined && obj[k] !== null && obj[k] !== '')
    .map((k) => k + '=' + obj[k])
    .join('; ');
}

/* ------------------------------------------------------------------- cache */
const cache = new Map();
function cacheGet(key) {
  const hit = cache.get(key);
  if (!hit) return null;
  if (now() - hit.at > hit.ttl) { cache.delete(key); return null; }
  return hit.value;
}
function cacheSet(key, value, ttlMs) {
  if (cache.size > 500) {
    const cutoff = now() - 10 * 60 * 1000;
    for (const [k, v] of cache) if (v.at < cutoff) cache.delete(k);
  }
  cache.set(key, { at: now(), ttl: ttlMs || 120000, value });
  return value;
}

function findCachedTitle(prefix, listKey, id) {
  if (!id) return '';
  for (const [key, hit] of cache) {
    if (!key.startsWith(prefix)) continue;
    const body = hit && hit.value;
    const arr = body && Array.isArray(body[listKey]) ? body[listKey] : null;
    if (!arr) continue;
    const found = arr.find((item) => item && (item.id === id || item.batchId === id || item.subjectId === id));
    if (found && found.title) return found.title;
  }
  return '';
}

/* --------------------------------------------------------------- KV storage */
function getKv(env) {
  const e = env || (typeof process !== 'undefined' ? process.env : {}) || {};
  return e.VENDOR_STATE || e.SESSIONS_KV || null;
}

async function kvGetJson(kv, key) {
  if (!kv || !key) return null;
  try {
    if (typeof kv.get === 'function') {
      const v = await kv.get(key, 'json');
      if (v && typeof v === 'object') return v;
      const raw = typeof v === 'string' ? v : null;
      if (raw) return JSON.parse(raw);
      // Some KV bindings return string only.
      const raw2 = await kv.get(key);
      if (typeof raw2 === 'string' && raw2) return JSON.parse(raw2);
    }
  } catch {}
  return null;
}

async function kvPutJson(kv, key, value, ttlSeconds) {
  if (!kv || !key) return false;
  try {
    await kv.put(key, JSON.stringify(value), { expirationTtl: Math.max(60, Math.floor(ttlSeconds || SESSION_TTL_SECONDS)) });
    return true;
  } catch {
    try { await kv.put(key, JSON.stringify(value)); return true; } catch { return false; }
  }
}

async function kvDelete(kv, key) {
  if (!kv || !key) return false;
  try { await kv.delete(key); return true; } catch { return false; }
}

/* ----------------------------------------------------------------- session */
function sessionKey(id) { return SESSION_PREFIX + String(id || ''); }

async function readSession(req, env) {
  const cookies = parseCookies(req);
  const hdr = req && req.headers ? (req.headers['x-pw-session'] || req.headers['X-PW-Session'] || '') : '';
  const sid = cleanId(hdr || cookies[SESSION_COOKIE] || '');
  if (!sid) return { sid: '', session: null };
  const kv = getKv(env);
  const session = await kvGetJson(kv, sessionKey(sid));
  if (!session || typeof session !== 'object') return { sid: '', session: null };
  return { sid, session };
}

async function saveSession(env, sid, session) {
  const kv = getKv(env);
  return kvPutJson(kv, sessionKey(sid), session, SESSION_TTL_SECONDS);
}

async function clearSession(req, env) {
  const { sid } = await readSession(req, env);
  if (sid) await kvDelete(getKv(env), sessionKey(sid));
  return { 'Set-Cookie': cookieHeader('', 0) };
}

function publicSession(session) {
  if (!session) return { loggedIn: false };
  const user = session.user && typeof session.user === 'object' ? session.user : {};
  return {
    loggedIn: true,
    user: {
      name: text(user.name || 'Learner', 80),
      phone: formatPhone(user.phoneNumber || user.phone || session.phoneNumber || ''),
      photoUrl: imageUrl(user.photoUrl || user.PhotoUrl || ''),
    },
  };
}

/* ------------------------------------------------------------- activity log */
function sessionActor(session) {
  const user = session && session.user && typeof session.user === 'object' ? session.user : {};
  return {
    phone: formatPhone((session && session.phoneNumber) || user.phoneNumber || user.phone || ''),
    name: text(user.name || '', 80),
  };
}

async function linkedUid(req) {
  const h = (req && req.headers) || {};
  const hasAuth = h['x-sk-session'] || h['X-Sk-Session'] || h.authorization || h.Authorization ||
    (h.cookie && /(?:^|;\s*)sk_session=/.test(String(h.cookie)));
  if (!hasAuth) return '';
  try {
    const verify = require('./verify');
    const who = await verify.authorize(req, {});
    return who && who.uid && who.uid !== 'site' ? String(who.uid) : '';
  } catch { return ''; }
}

function logActivity(req, env, session, event, extra) {
  if (!activity || typeof activity.record !== 'function') return;
  try {
    const actor = sessionActor(session || {});
    const payload = Object.assign({
      event,
      phone: actor.phone,
      name: actor.name,
      at: now(),
    }, extra || {});
    const run = (async () => {
      try { if (!payload.uid) payload.uid = await linkedUid(req); } catch {}
      try { await activity.record(env, payload); } catch {}
    })();
    if (req && req.ctx && typeof req.ctx.waitUntil === 'function') {
      try { req.ctx.waitUntil(run); return; } catch {}
    }
    run.catch(() => {});
  } catch {}
}

/* ------------------------------------------------------------- upstream API */
function baseHeaders() {
  const origin = upstreamOrigin();
  return {
    'Accept': 'application/json, text/plain, */*',
    'Content-Type': 'application/json',
    'User-Agent': BROWSER_UA,
    'Origin': origin,
    'Referer': origin + '/',
  };
}

/* PW only serves India. Cloudflare workers egress from many regions, so pass
   the learner's country and address through to the upstream request. */
function geoHeaders(req) {
  const h = (req && req.headers) || {};
  const country = String(h['cf-ipcountry'] || h['x-vercel-ip-country'] || h['x-country-code'] || 'IN').trim().toUpperCase();
  const ip = String(h['cf-connecting-ip'] || h['x-real-client-ip'] || h['x-forwarded-for'] || '').split(',')[0].trim();
  const out = {
    'CF-IPCountry': country || 'IN',
    'X-Country-Code': country || 'IN',
    'Accept-Language': 'en-IN,en;q=0.9',
  };
  if (ip) out['X-Forwarded-For'] = ip;
  return out;
}

async function upstreamFetch(path, opts) {
  const url = makeUrl(path);
  if (!url) return { ok: false, status: 503, json: null, text: '', error: 'missing_origin' };
  const options = opts || {};
  const headers = Object.assign(baseHeaders(), geoHeaders(options.req), options.headers || {});
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), Math.min(Math.max(Number(options.timeout) || 15000, 2000), 30000));
  try {
    const res = await fetch(url, {
      method: options.method || 'GET',
      headers,
      body: options.body !== undefined ? (typeof options.body === 'string' ? options.body : JSON.stringify(options.body)) : undefined,
      signal: ctrl.signal,
      redirect: 'manual',
    });
    const txt = await res.text().catch(() => '');
    let json = null;
    try { json = txt ? JSON.parse(txt) : null; } catch { json = null; }
    return { ok: res.ok, status: res.status, json, text: txt, headers: res.headers, url };
  } catch (e) {
    return { ok: false, status: e && e.name === 'AbortError' ? 504 : 0, json: null, text: '', error: String((e && e.message) || e) };
  } finally {
    clearTimeout(timer);
  }
}

async function upstreamAuthed(path, req, env, opts) {
  const options = Object.assign({ req }, opts || {});
  const auth = await readSession(req, env);
  const session = auth.session;
  const cookies = session ? sessionCookies(session) : {};
  if (!session || !cookies.accessToken) {
    return { ok: false, status: 401, json: { message: 'Not logged in' }, text: '', authRequired: true, session: null, sid: '' };
  }
  const r = await upstreamFetch(path, Object.assign({}, options, {
    headers: Object.assign({}, options.headers || {}, { Cookie: cookieHeaderFrom(cookies) }),
  }));
  // Persist rotated auth cookies so long sessions keep working.
  try {
    const fresh = captureCookies(r);
    const updated = Object.assign({}, cookies);
    let changed = false;
    for (const k of AUTH_COOKIES) {
      if (fresh[k] && fresh[k] !== updated[k]) { updated[k] = fresh[k]; changed = true; }
    }
    if (changed && auth.sid) {
      session.cookies = updated;
      if (updated.accessToken) session.accessToken = updated.accessToken;
      if (updated.refreshToken) session.refreshToken = updated.refreshToken;
      session.updatedAt = now();
      await saveSession(env, auth.sid, session);
    }
  } catch {}
  // Only a real 401 means the upstream login is dead. A 403 can be an
  // access/verification gate (e.g. video shield) and must not log the user out.
  if (r.status === 401) {
    // Keep the stored session. A single upstream 401 (rotated cookie, short
    // glitch) used to delete the PW login and log the learner out at random.
    // The client clears its own token and asks for PW OTP login again; the
    // next fresh login simply replaces this stored session.
    return Object.assign(r, { authRequired: true, cookies });
  }
  return Object.assign(r, { session, sid: auth.sid, cookies });
}

/* -------------------------------------------------------------------- auth */
async function sendOtp(req, env, body) {
  const phone = cleanPhone(body && (body.phoneNumber || body.phone || body.mobile));
  if (!phone) return fail(400, 'PW_BAD_PHONE', 'Enter a valid phone number.');
  const smsType = String(body && body.smsType) === '0' ? '0' : '1';
  const payload = { phoneNumber: phone, smsType, fallback: 'false' };
  const r = await upstreamFetch('/api/auth/login', { method: 'POST', body: payload, timeout: 20000, req });
  if (!r.ok) {
    const msg = text((r.json && (r.json.message || r.json.error)) || '', 180);
    if (r.status === 429) return fail(429, 'PW_RATE', msg || 'Too many OTP requests. Please wait and try again.');
    if (r.status === 400) return fail(400, 'PW_OTP_FAILED', msg || 'Could not send OTP. Check the phone number.');
    return fail(502, 'PW_UPSTREAM', msg || 'Could not send OTP right now. Please try again.');
  }
  return ok({ success: true, sent: true, smsType: smsType === '0' ? 'sms' : 'whatsapp', phone: formatPhone(phone), message: text((r.json && r.json.message) || 'OTP sent.', 180) });
}

async function resendOtp(req, env, body) {
  const phone = cleanPhone(body && (body.phoneNumber || body.phone || body.mobile));
  if (!phone) return fail(400, 'PW_BAD_PHONE', 'Enter a valid phone number.');
  const smsType = String(body && body.smsType) === '0' ? '0' : '1';
  const payload = { phoneNumber: phone, smsType, fallback: 'false' };
  const r = await upstreamFetch('/api/auth/resend-otp', { method: 'POST', body: payload, timeout: 20000, req });
  if (!r.ok || (r.json && r.json.success === false)) {
    const msg = text((r.json && (r.json.message || r.json.error)) || '', 180);
    if (r.status === 429) return fail(429, 'PW_RATE', msg || 'Too many OTP requests. Please wait and try again.');
    return fail(502, 'PW_UPSTREAM', msg || 'Could not resend OTP right now. Please try again.');
  }
  return ok({ success: true, sent: true, smsType: smsType === '0' ? 'sms' : 'whatsapp', phone: formatPhone(phone), message: text((r.json && r.json.message) || 'OTP resent.', 180) });
}

function decodeJwtPayload(token) {
  try {
    const parts = String(token || '').split('.');
    if (parts.length < 2) return null;
    const bytes = b64uToBytes(parts[1]);
    const json = new TextDecoder().decode(bytes);
    const obj = JSON.parse(json);
    return obj && typeof obj === 'object' ? obj : null;
  } catch { return null; }
}

async function verifyOtp(req, env, body) {
  const phone = cleanPhone(body && (body.phoneNumber || body.phone || body.mobile));
  const otp = cleanOtp(body && (body.otp || body.code));
  if (!phone) return fail(400, 'PW_BAD_PHONE', 'Enter a valid phone number.');
  if (!otp) return fail(400, 'PW_BAD_OTP', 'Enter the OTP you received.');
  const r = await upstreamFetch('/api/auth/verify-otp', { method: 'POST', body: { phoneNumber: phone, otp }, timeout: 20000, req });
  const j = r.json && typeof r.json === 'object' ? r.json : {};
  const jar = captureCookies(r);
  // Some upstream variants return tokens in JSON; accept either transport.
  if (!jar.accessToken) {
    const tok = firstDefined(j, ['accessToken', 'token', 'access_token']) ||
      (j.data && typeof j.data === 'object' ? firstDefined(j.data, ['accessToken', 'token', 'access_token']) : undefined);
    if (tok) jar.accessToken = String(tok);
  }
  if (!jar.refreshToken) {
    const rt = firstDefined(j, ['refreshToken', 'refresh_token']) ||
      (j.data && typeof j.data === 'object' ? firstDefined(j.data, ['refreshToken', 'refresh_token']) : undefined);
    if (rt) jar.refreshToken = String(rt);
  }
  const upstreamOk = r.ok && j.success !== false;
  const msg = text(j.message || j.error || '', 180);
  if (!upstreamOk || !jar.accessToken) {
    if (r.status === 400 || r.status === 401 || (r.ok && j.success === false && /otp|invalid|expired/i.test(msg))) {
      return fail(401, 'PW_OTP_INVALID', msg || 'Invalid OTP. Please try again.');
    }
    if (r.status === 429) return fail(429, 'PW_RATE', msg || 'Too many attempts. Please wait a moment.');
    return fail(502, 'PW_UPSTREAM', msg || 'Could not verify OTP right now. Please try again.');
  }
  if (!jar.anon_id) jar.anon_id = randomUuid();
  const jwt = decodeJwtPayload(jar.accessToken) || {};
  const rawUser = (j.user && typeof j.user === 'object') ? j.user : ((j.data && j.data.user && typeof j.data.user === 'object') ? j.data.user : {});
  const user = {
    userId: text(rawUser.userId || rawUser._id || rawUser.id || jwt.userId || '', 80),
    name: text(rawUser.name || jwt.name || 'Learner', 80),
    phoneNumber: formatPhone(rawUser.phoneNumber || rawUser.phone || phone),
    photoUrl: imageUrl(rawUser.photoUrl || rawUser.PhotoUrl || jwt.PhotoUrl || ''),
  };
  const sid = makeSessionId();
  const session = {
    sid,
    phoneNumber: phone,
    accessToken: String(jar.accessToken || ''),
    refreshToken: String(jar.refreshToken || ''),
    cookies: jar,
    user,
    createdAt: now(),
    updatedAt: now(),
  };
  const saved = await saveSession(env, sid, session);
  if (!saved) return fail(503, 'PW_SESSION_STORE', 'Login succeeded but session storage is unavailable. Please try again.');
  logActivity(req, env, session, 'login', { phone: formatPhone(phone), name: user.name });
  return {
    ok: true,
    status: 200,
    headers: { 'Set-Cookie': cookieHeader(sid, SESSION_TTL_SECONDS) },
    body: { success: true, loggedIn: true, sessionToken: sid, user: publicSession(session).user, message: 'Signed in successfully.' },
  };
}

async function sessionStatus(req, env) {
  const { session, sid } = await readSession(req, env);
  if (!session) return ok({ success: true, loggedIn: false });
  return ok(Object.assign({ success: true, sessionToken: sid }, publicSession(session)));
}

async function logout(req, env) {
  const { session } = await readSession(req, env);
  if (session) logActivity(req, env, session, 'logout', {});
  const headers = await clearSession(req, env);
  return { ok: true, status: 200, headers, body: { success: true, loggedIn: false, sessionToken: '' } };
}

/* --------------------------------------------------------------- normalize */
function pickArray(...vals) {
  for (const v of vals) if (Array.isArray(v)) return v;
  return [];
}

function normalizeBatch(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const id = cleanId(firstDefined(raw, ['batchId', '_id', 'id']));
  const title = text(firstDefined(raw, ['batchName', 'name', 'title']), 220);
  if (!id || !title) return null;
  return {
    id,
    batchId: id,
    title,
    thumbnail: imageUrl(firstDefined(raw, ['batchImage', 'image', 'thumbnail'])),
    language: text(firstDefined(raw, ['language', 'lang']), 40),
    byName: text(firstDefined(raw, ['byName', 'teacher', 'author']), 80),
    price: firstDefined(raw, ['batchPrice', 'price', 'actualPrice']),
    batchType: text(firstDefined(raw, ['BatchType', 'batchType', 'type']), 30),
    template: text(raw.template, 30),
    startDate: text(raw.startDate, 40),
    endDate: text(raw.endDate, 40),
  };
}

function normalizeSubject(raw, batchId) {
  if (!raw || typeof raw !== 'object') return null;
  const id = cleanId(firstDefined(raw, ['_id', 'subjectId', 'id']));
  const title = text(firstDefined(raw, ['subject', 'name', 'title']), 220);
  if (!id || !title) return null;
  const thumbnail = assetUrl(raw.imageId) || assetUrl(raw.fileId) || imageUrl(firstDefined(raw, ['thumbnail', 'image']));
  return {
    id,
    subjectId: id,
    batchId: cleanId(batchId || raw.batchId),
    title,
    subject: title,
    description: text(raw.description || raw.batchDescriptionSchedules || '', 240),
    thumbnail,
    lectureCount: Number(raw.lectureCount || 0) || 0,
    tagCount: Number(raw.tagCount || 0) || 0,
    isResources: !!raw.isResources,
    slug: text(raw.slug, 200),
  };
}

function normalizeTopic(raw, batchId, subjectId) {
  if (!raw || typeof raw !== 'object') return null;
  const id = cleanId(firstDefined(raw, ['_id', 'id', 'topicId']));
  const title = text(firstDefined(raw, ['name', 'title', 'topic']), 220);
  if (!id || !title) return null;
  return {
    id,
    topicId: id,
    batchId: cleanId(batchId),
    subjectId: cleanId(subjectId),
    title,
    name: title,
    videos: Number(raw.videos || raw.lectureVideos || 0) || 0,
    lectureVideos: Number(raw.lectureVideos || raw.videos || 0) || 0,
    notes: Number(raw.notes || 0) || 0,
    exercises: Number(raw.exercises || 0) || 0,
    slug: text(raw.slug, 200),
  };
}

function normalizeVideoItem(raw, batchId, subjectId, topicId) {
  if (!raw || typeof raw !== 'object') return null;
  const id = cleanId(firstDefined(raw, ['_id', 'id']));
  if (!id) return null;
  const vd = raw.videoDetails && typeof raw.videoDetails === 'object' ? raw.videoDetails : {};
  const title = text(firstDefined(raw, ['topic', 'name', 'title']) || firstDefined(vd, ['name', 'title']), 220) || 'Video lecture';
  const thumb = imageUrl(firstDefined(vd, ['image', 'thumbnail']) || firstDefined(raw, ['thumbnail', 'image']));
  const dateRaw = firstDefined(raw, ['startTime', 'date']) || firstDefined(vd, ['createdAt', 'date']) || '';
  const duration = parseDurationSeconds(vd.duration);
  return {
    id,
    contentId: id,
    scheduleId: id,
    batchId: cleanId(batchId),
    subjectId: cleanId(subjectId),
    topicId: cleanId(topicId),
    title,
    kind: 'video',
    contentType: 'video',
    videoId: cleanId(vd._id || vd.id || raw.videoId || ''),
    urlType: text(raw.urlType || vd.urlType, 40),
    isVideoLecture: !!raw.isVideoLecture,
    isDPPVideos: !!raw.isDPPVideos,
    thumbnail: thumb,
    duration: duration || undefined,
    date: text(dateRaw, 40),
    at: parseDateMs(dateRaw),
    status: text(raw.status, 40),
  };
}

function normalizeNoteItem(raw, batchId, subjectId, topicId) {
  if (!raw || typeof raw !== 'object') return null;
  const payload = (raw.data && typeof raw.data === 'object' && !Array.isArray(raw.data)) ? raw.data : raw;
  const id = cleanId(firstDefined(raw, ['_id', 'id'])) || cleanId(firstDefined(payload, ['_id', 'id']));
  if (!id) return null;
  const hw = pickArray(payload.homeworkIds, raw.homeworkIds);
  const attachments = [];
  const homeworkIds = [];
  hw.forEach((h) => {
    if (!h || typeof h !== 'object') return;
    const hid = cleanId(firstDefined(h, ['_id', 'id']));
    const topic = text(h.topic || h.name || '', 220);
    const note = text(h.note || h.noteType || '', 60);
    let count = 0;
    pickArray(h.attachmentIds).forEach((a) => {
      if (!a || typeof a !== 'object') return;
      const aid = cleanId(firstDefined(a, ['_id', 'id']));
      const baseUrl = imageUrl(a.baseUrl || a.base_url || '');
      const key = text(a.key || a.path || '', 500);
      const url = (baseUrl && key)
        ? safeRemoteUrl(baseUrl.replace(/\/+$/, '') + '/' + key.replace(/^\/+/, ''))
        : safeRemoteUrl(a.url || a.fileUrl || '');
      if (!aid && !url) return;
      count += 1;
      attachments.push({
        id: aid,
        attachmentId: aid,
        homeworkId: hid,
        name: text(a.name || topic || 'Notes', 220),
        url,
        baseUrl,
        key,
      });
    });
    if (hid || topic) homeworkIds.push({ id: hid, topic, note, attachmentCount: count });
  });
  const title = text(payload.topic || raw.topic || (hw[0] && hw[0].topic) || (attachments[0] && attachments[0].name) || 'Notes', 220);
  const dateRaw = firstDefined(payload, ['startTime', 'date']) || firstDefined(raw, ['startTime', 'date']) || '';
  const noteKind = (payload.isDPPNotes || raw.isDPPNotes) ? 'dpp-notes' : 'notes';
  return {
    id,
    contentId: id,
    scheduleId: id,
    batchId: cleanId(batchId),
    subjectId: cleanId(subjectId),
    topicId: cleanId(topicId),
    title,
    subtitle: text((hw[0] && hw[0].note) || (noteKind === 'dpp-notes' ? 'DPP Notes' : 'Notes'), 80),
    kind: 'pdf',
    contentType: 'note',
    noteKind,
    isDPPNotes: !!payload.isDPPNotes || !!raw.isDPPNotes,
    date: text(dateRaw, 40),
    at: parseDateMs(dateRaw),
    attachments,
    homeworkIds,
  };
}

function normalizeExerciseItem(raw, batchId, subjectId, topicId) {
  if (!raw || typeof raw !== 'object') return null;
  const payload = (raw.data && typeof raw.data === 'object' && !Array.isArray(raw.data) && !raw.exerciseIds) ? raw.data : raw;
  const id = cleanId(firstDefined(raw, ['_id', 'id'])) || cleanId(firstDefined(payload, ['_id', 'id']));
  if (!id) return null;
  const exIds = pickArray(payload.exerciseIds);
  let questions = 0;
  let marks = 0;
  let durationMinutes = 0;
  const exercises = [];
  exIds.forEach((ex) => {
    if (!ex || typeof ex !== 'object') return;
    const title = text(ex.title || ex.name || '', 220);
    let exQ = 0, exM = 0, exD = 0, exId = '';
    pickArray(ex.content).forEach((c) => {
      if (!c || typeof c !== 'object') return;
      const d = c.exerciseDetails && typeof c.exerciseDetails === 'object' ? c.exerciseDetails : c;
      exQ += Number(d.totalQuestions || 0) || 0;
      exM += Number(d.totalMarks || 0) || 0;
      exD += Number(d.maxDuration || d.duration || 0) || 0;
      if (!exId) exId = cleanId(d._id || c.exerciseId || c._id || '');
    });
    questions += exQ;
    marks += exM;
    durationMinutes += exD;
    exercises.push({
      id: cleanId(ex._id || ex.id || exId || ''),
      title,
      type: text(ex.type || '', 40),
      questions: exQ,
      marks: exM,
      durationMinutes: exD,
    });
  });
  const title = text(payload.topic || raw.topic || (exIds[0] && (exIds[0].title || exIds[0].name)) || 'Exercise', 220);
  const dateRaw = firstDefined(payload, ['startTime', 'date']) || firstDefined(raw, ['startTime', 'date']) || '';
  return {
    id,
    contentId: id,
    scheduleId: id,
    batchId: cleanId(batchId),
    subjectId: cleanId(subjectId),
    topicId: cleanId(topicId),
    title,
    kind: 'exercise',
    contentType: 'exercise',
    questions,
    marks,
    durationMinutes,
    exercises,
    date: text(dateRaw, 40),
    at: parseDateMs(dateRaw),
  };
}

function normalizeTopicContent(raw, batchId, subjectId, topicId, contentType) {
  if (!raw || typeof raw !== 'object') return null;
  const body = (raw.data && typeof raw.data === 'object' && !Array.isArray(raw.data)) ? raw.data : raw;
  const type = String(raw.type || body.type || contentType || '').toUpperCase();
  if (type === 'NOTES' || type === 'DPP_NOTES' || Array.isArray(body.homeworkIds) || Array.isArray(raw.homeworkIds)) {
    return normalizeNoteItem(raw, batchId, subjectId, topicId);
  }
  if (type === 'EXERCISES' || type === 'EXERCISE' || Array.isArray(body.exerciseIds) || Array.isArray(raw.exerciseIds)) {
    return normalizeExerciseItem(raw, batchId, subjectId, topicId);
  }
  if (body.videoDetails || raw.videoDetails || body.urlType || type === 'VIDEO' || type === 'BATCH_SCHEDULE_VIDEO' || body.isVideoLecture || raw.isVideoLecture) {
    const merged = raw.videoDetails ? raw : Object.assign({}, body, { _id: raw._id || body._id, id: raw.id || body.id });
    return normalizeVideoItem(merged, batchId, subjectId, topicId);
  }
  // Fallback: treat as video only when it looks like a schedule item.
  if (body._id || raw._id) return normalizeVideoItem(raw, batchId, subjectId, topicId);
  return null;
}

/* ------------------------------------------------------------------- data */
async function listBatches(req, env, opts) {
  const options = opts || {};
  const page = Math.max(1, Math.min(500, parseInt(String(options.page || '1'), 10) || 1));
  const query = text(options.q, 100);
  const refresh = !!options.refresh;
  const cacheKey = 'pw:batches:' + (query ? 'q:' + query.toLowerCase() : 'all') + ':p' + page;
  if (!refresh) {
    const hit = cacheGet(cacheKey);
    if (hit) {
      const auth = await readSession(req, env);
      if (auth.session) {
        if (query) logActivity(req, env, auth.session, 'search', { query });
        else if (page === 1) logActivity(req, env, auth.session, 'catalog', {});
      }
      return ok(hit);
    }
  }

  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const path = query
    ? '/api/searchBatch?name=' + encodeURIComponent(query) + '&page=' + page
    : '/api/AllBatches?page=' + page;
  const r = await upstreamAuthed(path, req, env, { timeout: 15000 });
  if (r.authRequired) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  if (!r.ok) {
    if (r.status === 429) return fail(429, 'PW_RATE', 'Too many requests. Please wait a moment.');
    return fail(502, 'PW_UPSTREAM', text((r.json && (r.json.message || r.json.error)) || '', 160) || 'Could not load batches right now.');
  }
  const j = (r.json && typeof r.json === 'object') ? r.json : {};
  const items = pickArray(j.data).map(normalizeBatch).filter(Boolean);
  const body = {
    success: true,
    source: 'pw',
    query,
    page: Number(j.currentPage || page) || page,
    totalPages: Number(j.totalPages || 1) || 1,
    total: Number(j.totalItems || items.length) || items.length,
    hasMore: (Number(j.currentPage || page) || page) < (Number(j.totalPages || 1) || 1),
    batches: items,
  };
  cacheSet(cacheKey, body, CATALOG_TTL_MS);
  if (query) logActivity(req, env, r.session || auth.session, 'search', { query });
  else if (page === 1) logActivity(req, env, r.session || auth.session, 'catalog', {});
  return ok(body);
}

async function getBatchDetail(req, env, batchId, type) {
  const id = cleanId(batchId);
  if (!id) return fail(400, 'PW_BAD_REQUEST', 'A valid batchId is required.');
  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const kind = /announce/i.test(String(type || '')) ? 'announcement' : 'subjects';
  const cacheKey = 'pw:batch:' + id + ':' + kind;
  const hit = cacheGet(cacheKey);
  if (hit) {
    logActivity(req, env, auth.session, 'batch', { batchId: id, title: findCachedTitle('pw:batches:', 'batches', id), detail: kind });
    return ok(hit);
  }
  const r = await upstreamAuthed('/api/BatchInfo?BatchId=' + encodeURIComponent(id) + '&Type=' + encodeURIComponent(kind), req, env, { timeout: 15000 });
  if (r.authRequired) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  if (!r.ok) {
    if (r.status === 404) return fail(404, 'PW_NOT_FOUND', 'Batch not found.');
    return fail(502, 'PW_UPSTREAM', text((r.json && (r.json.message || r.json.error)) || '', 160) || 'Could not load this batch right now.');
  }
  const j = (r.json && typeof r.json === 'object') ? r.json : {};
  const items = pickArray(j.data);
  const batchTitle = findCachedTitle('pw:batches:', 'batches', id) || 'PW Batch';
  let body;
  if (kind === 'announcement') {
    const announcements = items.map((a) => ({
      id: cleanId(a._id || a.id),
      title: text(a.title || a.name || '', 220),
      message: text(a.message || a.description || a.body || '', 2000),
      date: text(a.createdAt || a.date || '', 40),
    })).filter((a) => a.id || a.title || a.message);
    body = { success: true, source: 'pw', batchId: id, type: kind, batch: { id, batchId: id, title: batchTitle }, page: 1, totalPages: 1, total: announcements.length, hasMore: false, items: announcements, announcements };
  } else {
    const subjects = items.map((s) => normalizeSubject(s, id)).filter(Boolean);
    body = { success: true, source: 'pw', batchId: id, type: kind, batch: { id, batchId: id, title: batchTitle }, page: 1, totalPages: 1, total: subjects.length, hasMore: false, items: subjects, subjects };
  }
  cacheSet(cacheKey, body, DETAIL_TTL_MS);
  logActivity(req, env, r.session || auth.session, 'batch', { batchId: id, title: batchTitle, detail: kind });
  return ok(body);
}

async function getSubject(req, env, batchId, subjectId, page) {
  const b = cleanId(batchId); const s = cleanId(subjectId);
  if (!b || !s) return fail(400, 'PW_BAD_REQUEST', 'batchId and subjectId are required.');
  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const pg = Math.max(1, parseInt(String(page || 1), 10) || 1);
  const cacheKey = 'pw:subject:' + b + ':' + s + ':p' + pg;
  const hit = cacheGet(cacheKey);
  if (hit) {
    logActivity(req, env, auth.session, 'subject', { batchId: b, subjectId: s, title: subjectTitleFor(b, s), page: pg });
    return ok(hit);
  }
  const r = await upstreamAuthed('/api/SubjectInfo?BatchId=' + encodeURIComponent(b) + '&SubjectId=' + encodeURIComponent(s) + '&page=' + pg, req, env, { timeout: 15000 });
  if (r.authRequired) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  if (!r.ok) {
    if (r.status === 404) return fail(404, 'PW_NOT_FOUND', 'Subject not found.');
    return fail(502, 'PW_UPSTREAM', text((r.json && (r.json.message || r.json.error)) || '', 160) || 'Could not load subject content right now.');
  }
  const j = (r.json && typeof r.json === 'object') ? r.json : {};
  const topics = pickArray(j.data).map((t) => normalizeTopic(t, b, s)).filter(Boolean);
  const subjectTitle = subjectTitleFor(b, s) || 'Subject';
  const body = {
    success: true,
    source: 'pw',
    batchId: b,
    subjectId: s,
    subject: { id: s, subjectId: s, title: subjectTitle },
    page: pg,
    totalPages: Number(j.totalPages || 1) || 1,
    total: topics.length,
    hasMore: !!j.hasMore,
    items: topics,
    topics,
    chapters: topics,
    files: [],
  };
  cacheSet(cacheKey, body, DETAIL_TTL_MS);
  logActivity(req, env, r.session || auth.session, 'subject', { batchId: b, subjectId: s, title: subjectTitle, page: pg });
  return ok(body);
}

function subjectTitleFor(batchId, subjectId) {
  const batchKey = 'pw:batch:' + batchId + ':subjects';
  const body = cacheGet(batchKey);
  const subjects = body && Array.isArray(body.subjects) ? body.subjects : [];
  const found = subjects.find((x) => x && x.id === subjectId);
  return found ? found.title : '';
}

function topicTitleFor(batchId, subjectId, topicId) {
  for (const pg of [1, 2, 3]) {
    const body = cacheGet('pw:subject:' + batchId + ':' + subjectId + ':p' + pg);
    const topics = body && Array.isArray(body.topics) ? body.topics : [];
    const found = topics.find((x) => x && x.id === topicId);
    if (found) return found.title;
  }
  return '';
}

const TOPIC_TYPE_LABELS = {
  videos: 'videos',
  notes: 'notes',
  dppnotes: 'DppNotes',
  dppvideos: 'DppVideos',
  exercises: 'exercises',
};

const TOPIC_ALL_TYPES = ['videos', 'notes', 'DppNotes', 'DppVideos', 'exercises'];

function canonicalContentType(value) {
  const k = String(value || '').trim().toLowerCase().replace(/[\s_-]+/g, '');
  if (k === 'videos' || k === 'video') return 'videos';
  if (k === 'notes' || k === 'note') return 'notes';
  if (k === 'dppnotes' || k === 'dpnotes') return 'dppnotes';
  if (k === 'dppvideos' || k === 'dpvideos') return 'dppvideos';
  if (k === 'exercises' || k === 'exercise' || k === 'dpp') return 'exercises';
  return 'all';
}

function contentTypeLabel(ct) {
  return TOPIC_TYPE_LABELS[ct] || ct;
}

function kindRank(item) {
  if (!item) return 9;
  if (item.kind === 'video') return 0;
  if (item.kind === 'pdf') return item.noteKind === 'dpp-notes' ? 2 : 1;
  if (item.kind === 'exercise') return 3;
  return 4;
}

async function getTopic(req, env, batchId, subjectId, topicId, contentType, page) {
  const b = cleanId(batchId); const s = cleanId(subjectId); const t = cleanId(topicId);
  if (!b || !s || !t) return fail(400, 'PW_BAD_REQUEST', 'batchId, subjectId and topicId are required.');
  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const pg = Math.max(1, parseInt(String(page || 1), 10) || 1);
  const ct = canonicalContentType(contentType);
  const cacheKey = 'pw:topic:' + b + ':' + s + ':' + t + ':' + ct + ':p' + pg;
  const hit = cacheGet(cacheKey);
  if (hit) {
    logActivity(req, env, auth.session, 'topic', { batchId: b, subjectId: s, topicId: t, title: topicTitleFor(b, s, t), detail: ct });
    return ok(hit);
  }
  const labels = ct === 'all' ? TOPIC_ALL_TYPES : [contentTypeLabel(ct)];
  const results = await Promise.all(labels.map(async (label) => {
    const path = '/api/TopicInfo?BatchId=' + encodeURIComponent(b) + '&SubjectId=' + encodeURIComponent(s) + '&TopicId=' + encodeURIComponent(t) + '&ContentType=' + encodeURIComponent(label) + '&page=' + pg;
    const r = await upstreamAuthed(path, req, env, { timeout: 15000, allowForbidden: false });
    return { label, r };
  }));
  for (const res of results) {
    if (res.r && res.r.authRequired) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  }
  const good = results.filter((res) => res.r && res.r.ok && res.r.json && typeof res.r.json === 'object');
  if (!good.length) {
    const first = results[0] && results[0].r;
    if (first && first.status === 404) return fail(404, 'PW_NOT_FOUND', 'Chapter not found.');
    const msg = text((first && first.json && (first.json.message || first.json.error)) || '', 160);
    if (first && first.status === 429) return fail(429, 'PW_RATE', msg || 'Too many requests. Please wait a moment.');
    return fail(502, 'PW_UPSTREAM', msg || 'Could not load chapter content right now.');
  }
  const items = [];
  const seen = new Set();
  let totalPages = 1;
  let hasMore = false;
  for (const res of good) {
    const j = res.r.json || {};
    const labelCt = canonicalContentType(res.label);
    const arr = pickArray(j.data);
    if (Number(j.totalPages || 1) > totalPages) totalPages = Number(j.totalPages) || 1;
    if (j.hasMore) hasMore = true;
    for (const raw of arr) {
      const item = normalizeTopicContent(raw, b, s, t, res.label);
      if (!item) continue;
      const key = item.kind + ':' + (item.id || '') + ':' + (item.noteKind || '');
      if (seen.has(key)) continue;
      seen.add(key);
      item.sourceType = labelCt;
      items.push(item);
    }
  }
  // Newest first, with videos before notes/DPPs/exercises for the same lecture.
  items.sort((a, b2) => {
    const at = Number(a.at || 0); const bt = Number(b2.at || 0);
    if (bt !== at) return bt - at;
    const ra = kindRank(a); const rb = kindRank(b2);
    if (ra !== rb) return ra - rb;
    return String(a.title || '').localeCompare(String(b2.title || ''));
  });
  const session = (good[0].r && good[0].r.session) || auth.session;
  const topicTitle = topicTitleFor(b, s, t);
  const body = {
    success: true,
    source: 'pw',
    batchId: b,
    subjectId: s,
    topicId: t,
    contentType: ct,
    topic: { id: t, title: topicTitle || 'Chapter' },
    page: pg,
    totalPages,
    total: items.length,
    hasMore,
    items,
  };
  cacheSet(cacheKey, body, DETAIL_TTL_MS);
  logActivity(req, env, session, 'topic', { batchId: b, subjectId: s, topicId: t, title: topicTitle, detail: ct });
  return ok(body);
}

async function resolvePdf(req, env, batchId, subjectId, pdfId, attachment) {
  const b = cleanId(batchId); const s = cleanId(subjectId); const p = cleanId(pdfId);
  if (!b || !p) return fail(400, 'PW_BAD_REQUEST', 'batchId and pdfId are required.');
  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const cacheKey = 'pw:pdf:' + b + ':' + (s || '') + ':' + p;
  const hit = cacheGet(cacheKey);
  if (hit) return ok(hit);

  // 1) If attachment URL is provided and safe (static CDN), use it directly.
  if (attachment && attachment.url) {
    const direct = safeRemoteUrl(attachment.url);
    if (direct) {
      const body = { success: true, source: 'pw', title: text(attachment.name, 180) || 'Notes', url: direct, fileType: 1 };
      cacheSet(cacheKey, body, DETAIL_TTL_MS);
      logActivity(req, env, auth.session, 'pdf', { batchId: b, subjectId: s, contentId: p, title: body.title });
      return ok(body);
    }
  }

  // 2) Ask upstream GetPdf. `pdfId` is the schedule _id (not homework/attachment id).
  const qs = '/api/GetPdf?BatchId=' + encodeURIComponent(b) + '&SubjectId=' + encodeURIComponent(s || '') + '&PdfId=' + encodeURIComponent(p);
  const r = await upstreamAuthed(qs, req, env, { timeout: 15000 });
  if (r.authRequired) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  if (r.ok && r.json && typeof r.json === 'object') {
    const d = (r.json.data && typeof r.json.data === 'object') ? r.json.data : r.json;
    const baseUrl = imageUrl(d.baseUrl || d.base_url || '');
    const key = text(d.key || d.fileKey || '', 800);
    const url = (baseUrl && key)
      ? safeRemoteUrl(baseUrl.replace(/\/+$/, '') + '/' + key.replace(/^\/+/, ''))
      : safeRemoteUrl(d.url || d.fileUrl || d.link || '');
    if (url) {
      const body = {
        success: true,
        source: 'pw',
        title: text(d.name || d.title, 180) || text(attachment && attachment.name, 180) || 'Notes',
        url,
        fileType: 1,
      };
      cacheSet(cacheKey, body, DETAIL_TTL_MS);
      logActivity(req, env, r.session || auth.session, 'pdf', { batchId: b, subjectId: s, contentId: p, title: body.title });
      return ok(body);
    }
  }
  if (r.status === 429) return fail(429, 'PW_RATE', 'Too many requests. Please wait a moment and try again.');
  return fail(404, 'PW_NOT_FOUND', 'Could not find this PDF note.');
}

/* ------------------------------------------------------------ video shield */
function bytesToB64u(value) {
  const arr = value instanceof Uint8Array ? value : new Uint8Array(value);
  let s = '';
  for (let i = 0; i < arr.length; i += 1) s += String.fromCharCode(arr[i]);
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

function b64uToBytes(value) {
  let s = String(value || '').replace(/-/g, '+').replace(/_/g, '/');
  while (s.length % 4) s += '=';
  const bin = atob(s);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) out[i] = bin.charCodeAt(i);
  return out;
}

async function makeShield(batchId, childId) {
  const webCrypto = (typeof crypto !== 'undefined' && crypto) ? crypto : null;
  const subtle = webCrypto && webCrypto.subtle;
  if (!subtle) throw new Error('WebCrypto unavailable');
  const enc = new TextEncoder();
  const ts = String(Date.now());
  const nonceBytes = webCrypto.getRandomValues(new Uint8Array(16));
  const nonce = bytesToB64u(nonceBytes);
  const keyPair = await subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, false, ['deriveBits']);
  const pubRaw = new Uint8Array(await subtle.exportKey('raw', keyPair.publicKey));
  const pub = bytesToB64u(pubRaw);
  const proofInput = 'StudyBeePlayerShield::v2|' + batchId + '|' + childId + '|' + ts + '|' + nonce + '|' + pub;
  const proof = bytesToB64u(new Uint8Array(await subtle.digest('SHA-256', enc.encode(proofInput))));
  return {
    headers: {
      'X-Player-Key': pub,
      'X-Player-Ts': ts,
      'X-Player-Nonce': nonce,
      'X-Player-Proof': proof,
    },
    async decrypt(container) {
      if (!container || !container.encrypted) return container;
      if (!container.epk || !container.salt || !container.iv || !container.payload) {
        throw new Error('Invalid encrypted stream payload');
      }
      const theirKey = await subtle.importKey('raw', b64uToBytes(container.epk), { name: 'ECDH', namedCurve: 'P-256' }, false, []);
      const shared = await subtle.deriveBits({ name: 'ECDH', public: theirKey }, keyPair.privateKey, 256);
      const salt = b64uToBytes(container.salt);
      const hkdfSalt = new Uint8Array(nonceBytes.length + salt.length);
      hkdfSalt.set(nonceBytes, 0);
      hkdfSalt.set(salt, nonceBytes.length);
      const info = enc.encode('sb-vdo-v2|' + batchId + '|' + childId + '|' + ts);
      const hkdfKey = await subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
      const aesKey = await subtle.deriveKey(
        { name: 'HKDF', hash: 'SHA-256', salt: hkdfSalt, info },
        hkdfKey,
        { name: 'AES-GCM', length: 256 },
        false,
        ['decrypt']
      );
      const plain = await subtle.decrypt(
        { name: 'AES-GCM', iv: b64uToBytes(container.iv), additionalData: info },
        aesKey,
        b64uToBytes(container.payload)
      );
      return JSON.parse(new TextDecoder().decode(plain));
    },
  };
}

/* PW gates each batch behind a short "verification" handshake tied to the
   browser anon_id cookie: /key-generate -> (signed token) -> /verify?token=...
   -> /verify/complete?handoff=... . The handshake is what the PW site itself
   runs in the browser, so perform it server-side for the session's anon_id and
   retry the video request once. */
function headerLocation(r) {
  try {
    const h = r && r.headers;
    if (!h || typeof h.get !== 'function') return '';
    return h.get('location') || h.get('Location') || '';
  } catch { return ''; }
}

function extractVerifyToken(html) {
  const raw = String(html || '');
  if (!raw) return '';
  const normalized = raw.replace(/\\+"/g, '"').replace(/&quot;/g, '"');
  const m = normalized.match(/"token"\s*:\s*"([A-Za-z0-9._~-]{20,})"/);
  if (m && m[1]) return m[1];
  const loose = normalized.match(/\/verify\?token=([A-Za-z0-9._~-]{20,})/);
  return loose && loose[1] ? loose[1] : '';
}

function sessionUserId(session, cookies) {
  const u = (session && session.user && typeof session.user === 'object') ? session.user : {};
  const id = u.id || u.userId || u._id || '';
  if (id) return String(id);
  const jwt = decodeJwtPayload(cookies && cookies.accessToken);
  return jwt && jwt.userId ? String(jwt.userId) : '';
}

function absorbUpstreamCookies(session, cookies, response) {
  try {
    const fresh = captureCookies(response);
    for (const k of AUTH_COOKIES) {
      if (fresh[k] && fresh[k] !== cookies[k]) {
        cookies[k] = fresh[k];
        if (!session.cookies || typeof session.cookies !== 'object') session.cookies = {};
        session.cookies[k] = fresh[k];
        if (k === 'accessToken') session.accessToken = fresh[k];
        if (k === 'refreshToken') session.refreshToken = fresh[k];
      }
    }
  } catch {}
}

async function verifyBatchAccess(env, sid, session, batchId) {
  const cookies = sessionCookies(session);
  if (!cookies.anon_id) {
    cookies.anon_id = randomUuid();
    session.cookies = Object.assign({}, session.cookies || {}, { anon_id: cookies.anon_id });
    if (sid) { try { await saveSession(env, sid, session); } catch {} }
  }
  const cacheKey = 'pw:verify:' + cookies.anon_id + ':' + batchId;
  if (cacheGet(cacheKey)) return true;
  const origin = upstreamOrigin();
  const baseCookie = cookieHeaderFrom(cookies);
  const kgPath = '/key-generate?anon_id=' + encodeURIComponent(cookies.anon_id) + '&batchId=' + encodeURIComponent(batchId);
  let r;
  try { r = await upstreamFetch(kgPath, { timeout: 15000, headers: { Cookie: baseCookie } }); } catch { return false; }
  absorbUpstreamCookies(session, cookies, r);
  const follow = async (location, extraCookies, referer) => {
    if (!location) return null;
    const target = /^https?:\/\//i.test(location) ? location : origin + (location.startsWith('/') ? location : '/' + location);
    try {
      return await upstreamFetch(target, {
        timeout: 15000,
        headers: {
          Cookie: cookieHeaderFrom(Object.assign({}, cookies, extraCookies || {})),
          Referer: referer || (origin + kgPath),
        },
      });
    } catch { return null; }
  };

  let completed = false;
  const kgLoc = headerLocation(r);
  if (r.status >= 300 && r.status < 400 && /\/verify\/complete/i.test(kgLoc)) {
    const done = await follow(kgLoc, null, origin + kgPath);
    if (done) absorbUpstreamCookies(session, cookies, done);
    completed = !!done && done.status < 400;
  } else if (r.status === 200 && r.text) {
    const token = extractVerifyToken(r.text);
    if (token) {
      const verifyPath = '/verify?token=' + encodeURIComponent(token);
      const temp = {
        verify_batch: batchId,
        verify_redirect: '/study/batches/' + batchId,
      };
      const uid = sessionUserId(session, cookies);
      if (uid) temp.verify_user = uid;
      let v;
      try {
        v = await upstreamFetch(origin + verifyPath, {
          timeout: 15000,
          headers: {
            Cookie: cookieHeaderFrom(Object.assign({}, cookies, temp)),
            Referer: 'https://tipsguru.in/',
          },
        });
      } catch { v = null; }
      if (v) absorbUpstreamCookies(session, cookies, v);
      const vLoc = v ? headerLocation(v) : '';
      if (v && v.status >= 300 && v.status < 400 && vLoc) {
        const done = await follow(vLoc, temp, origin + verifyPath);
        if (done) absorbUpstreamCookies(session, cookies, done);
        completed = !!done && done.status < 400;
      }
    }
  }
  if (completed) {
    session.cookies = Object.assign({}, session.cookies || {}, {
      anon_id: cookies.anon_id,
      accessToken: cookies.accessToken,
      refreshToken: cookies.refreshToken,
    });
    session.updatedAt = now();
    if (sid) { try { await saveSession(env, sid, session); } catch {} }
    cacheSet(cacheKey, true, 20 * 60 * 1000);
    return true;
  }
  return false;
}

function pickVideoUrl(data) {
  if (!data || typeof data !== 'object') return '';
  const d = data.data && typeof data.data === 'object' ? data.data : data;
  const candidates = [
    d.streamUrl, d.url, d.directUrl, d.signedUrl, d.playUrl,
    data.streamUrl, data.url, data.directUrl, data.signedUrl,
  ];
  for (const c of candidates) {
    const u = safeRemoteUrl(c);
    if (u) return u;
  }
  for (const c of candidates) {
    const s = String(c || '').trim();
    if (/^https:\/\//i.test(s)) return s;
  }
  return '';
}

async function resolveVideo(req, env, payload) {
  const batchId = cleanId(payload.batchId || payload.batch);
  const subjectId = cleanId(payload.subjectId || payload.subject);
  const topicId = cleanId(payload.topicId || payload.topic || payload.chapterId);
  const childId = cleanId(payload.contentId || payload.childId || payload.videoId || payload.id);
  const requestedVideoId = cleanId(payload.videoId);
  const upstreamVideoId = requestedVideoId && requestedVideoId !== childId ? requestedVideoId : '';
  if (!batchId || !subjectId || !childId) return fail(400, 'PW_BAD_REQUEST', 'batchId, subjectId and videoId are required.');
  const auth = await readSession(req, env);
  if (!auth.session) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
  const session = auth.session;
  const title = text(payload.title, 180) || 'PW Lecture';
  const cacheKey = 'pw:video:' + batchId + ':' + subjectId + ':' + childId;
  const hit = cacheGet(cacheKey);
  if (hit && hit.url) {
    const body = {
      success: true,
      source: 'pw',
      videoId: childId,
      url: hit.url,
      title,
      thumbnail: imageUrl(payload.thumbnail || hit.thumbnail || ''),
      fileType: 2,
      isLive: !!hit.isLive,
    };
    logActivity(req, env, session, 'video', { batchId, subjectId, topicId, contentId: childId, title });
    return ok(body);
  }

  let qs = '/api/get-video-url?batchId=' + encodeURIComponent(batchId)
    + '&subjectId=' + encodeURIComponent(subjectId)
    + '&childId=' + encodeURIComponent(childId)
    + '&videoId=' + encodeURIComponent(upstreamVideoId)
    + '&topicId=' + encodeURIComponent(topicId || '');
  if (payload.container) qs += '&container=' + encodeURIComponent(text(payload.container, 40));
  if (payload.isLive) qs += '&isLive=1';

  let shield = null;
  let r = null;
  let j = null;
  for (let attempt = 0; attempt < 2; attempt += 1) {
    try { shield = await makeShield(batchId, childId); } catch (e) {
      return fail(500, 'PW_VIDEO_UNSUPPORTED', 'Video playback is not available in this runtime.');
    }
    r = await upstreamAuthed(qs, req, env, { timeout: 20000, headers: Object.assign({}, shield.headers), allowForbidden: true });
    j = r.json;
    if (!j) { try { j = JSON.parse(r.text || '{}'); } catch { j = null; } }

    if (r.status === 401) return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
    if (r.status === 403) {
      const msg403 = text((j && (j.message || j.error)) || '', 180);
      const verifyGate = !!(j && j.needsVerification) || /verif/i.test(msg403);
      if (verifyGate && attempt === 0) {
        try {
          const latest = await readSession(req, env);
          const verified = await verifyBatchAccess(env, latest.sid || auth.sid, latest.session || session, batchId);
          if (verified) continue;
        } catch {}
      }
      if (verifyGate || msg403) {
        const anonId = sessionCookies(session).anon_id || '';
        const verifyUrl = upstreamOrigin() + '/key-generate?anon_id=' + encodeURIComponent(anonId) + '&batchId=' + encodeURIComponent(batchId);
        return fail(403, 'PW_VERIFY_REQUIRED', 'This batch needs access verification before videos can play. Please complete verification on the official PW access page, then come back and try again.', { needsVerification: true, verifyUrl });
      }
      return fail(401, 'PW_AUTH_REQUIRED', 'Please sign in with your phone number to continue.', { authRequired: true });
    }
    break;
  }
  if (r.status === 429) {
    return fail(429, 'PW_RATE', text((j && (j.message || j.error)) || '', 160) || 'Too many requests right now. Please wait a moment and try again.');
  }
  if (!j) return fail(502, 'PW_UPSTREAM', 'Could not resolve this video right now.');

  let dec = j;
  if (j && j.encrypted) {
    try { dec = await shield.decrypt(j); } catch (e) {
      return fail(502, 'PW_VIDEO_DECODE', 'Could not decode the video response.');
    }
  }
  if (!dec || dec.success === false) {
    const msg = text(dec && (dec.message || dec.error), 180);
    const status = String((dec && dec.status) || '').toLowerCase();
    if (status.includes('all_tokens') || /exhausted/i.test(msg) || /no video url/i.test(msg)) {
      return fail(503, 'PW_VIDEO_UNAVAILABLE', 'PW has no streaming links available for this batch right now. Please try again in a little while.');
    }
    if (/verif/i.test(msg)) {
      return fail(403, 'PW_VERIFY_REQUIRED', 'This batch needs access verification before videos can play.', { needsVerification: true });
    }
    return fail(502, 'PW_UPSTREAM', msg || 'Could not resolve this video right now.');
  }
  const url = pickVideoUrl(dec);
  if (!url) {
    return fail(502, 'PW_VIDEO_UNAVAILABLE', 'A playable video link was not available for this lecture.');
  }
  const d = (dec.data && typeof dec.data === 'object') ? dec.data : {};
  cacheSet(cacheKey, {
    url,
    thumbnail: imageUrl(payload.thumbnail || d.thumbnail || ''),
    isLive: !!(dec.isLive || d.isLive),
  }, MEDIA_TTL_MS);
  logActivity(req, env, r.session || session, 'video', { batchId, subjectId, topicId, contentId: childId, title });
  const body = {
    success: true,
    source: 'pw',
    videoId: childId,
    url,
    title,
    thumbnail: imageUrl(payload.thumbnail || d.thumbnail || ''),
    fileType: 2,
    isLive: !!(dec.isLive || d.isLive),
  };
  return ok(body);
}

/* ------------------------------------------------------------ PDF bytes */
async function externalRequest(rawUrl, opts) {
  const options = opts || {};
  const url = safeRemoteUrl(rawUrl);
  if (!url) return { ok: false, status: 400, contentType: '', bytes: null, text: 'Invalid remote URL', headers: null };
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), Math.min(Math.max(Number(options.timeout) || 20000, 2000), 25000));
  try {
    const origin = upstreamOrigin();
    const headers = {
      'User-Agent': BROWSER_UA,
      Accept: options.accept || '*/*',
      Referer: origin + '/',
    };
    const res = await fetch(url, { headers, signal: ctrl.signal, redirect: 'follow' });
    const contentType = res.headers.get('content-type') || '';
    if (options.binary) {
      const bytes = new Uint8Array(await res.arrayBuffer());
      return { ok: res.ok, status: res.status, contentType, bytes, text: '', headers: res.headers };
    }
    return { ok: res.ok, status: res.status, contentType, bytes: null, text: await res.text(), headers: res.headers };
  } catch (e) {
    return { ok: false, status: e && e.name === 'AbortError' ? 504 : 0, contentType: '', bytes: null, text: String((e && e.message) || e), headers: null };
  } finally { clearTimeout(timer); }
}

module.exports = {
  errorResult,
  cleanId,
  cleanPhone,
  formatPhone,
  text,
  imageUrl,
  safeRemoteUrl,
  parseCookies,
  cookieHeader,
  readSession,
  sendOtp,
  resendOtp,
  verifyOtp,
  sessionStatus,
  logout,
  listBatches,
  getBatchDetail,
  getSubject,
  getTopic,
  resolvePdf,
  resolveVideo,
  externalRequest,
  cacheGet,
  cacheSet,
};
