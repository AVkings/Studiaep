/* StudiKitEZ partner (third-party site) core.
 *
 * Security model
 * --------------
 * - A "client key" (skc_…) is a PUBLIC tenant identifier. It is safe to embed.
 * - Nothing is authorised by the key alone: every user request must ALSO carry
 *   a short-lived HMAC token minted by us after the user signed in on OUR
 *   origin for that exact client + host.
 * - The token is bound to: clientId + uid + host + tokenVersion + expiry.
 *   Rotating a key bumps tokenVersion and invalidates every outstanding token.
 * - Requests from an unknown REAL domain are rejected. Localhost is allowed for
 *   testing. Sub-domains are NOT wildcarded: the exact host must be registered.
 * - All tenant data lives under partner_tenants/{clientId}/… and is only ever
 *   touched by this server module (Firestore stays closed to browsers).
 *
 * This module is CommonJS because every /api handler is CommonJS.
 */
'use strict';

const crypto = require('crypto');

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const API_CLIENTS = 'api_clients';
const TENANTS = 'partner_tenants';
const USAGE = 'partner_usage';
const TICKETS = 'partner_tickets';

const DEFAULT_QUOTA = 20000;
const TOKEN_TTL_MS = 12 * 60 * 60 * 1000;        // partner user session
const TICKET_TTL_MS = 90 * 1000;                  // one-time login code
const MEDIA_TTL_MS = 3 * 60 * 1000;               // embed playback ticket
const CLIENT_CACHE_MS = 25 * 1000;

/* ------------------------------------------------------------------ secret */
function partnerSecret() {
  // Fail closed: no hardcoded default. Partner tokens are only minted when a
  // real secret exists (callers check partnerSecretConfigured()).
  return String(
    process.env.PARTNER_SECRET ||
    process.env.SESSION_SECRET ||
    process.env.SK_SITE_SECRET ||
    ''
  );
}
function partnerSecretConfigured() { return !!partnerSecret(); }

function b64(v) { return Buffer.from(String(v), 'utf8').toString('base64url'); }
function unb64(v) { return Buffer.from(String(v), 'base64url').toString('utf8'); }
function sha256(v) { return crypto.createHash('sha256').update(String(v)).digest('hex'); }
function rand(n) { return crypto.randomBytes(n).toString('base64url'); }

function safeEqual(a, b) {
  const x = Buffer.from(String(a || ''));
  const y = Buffer.from(String(b || ''));
  if (x.length !== y.length) return false;
  try { return crypto.timingSafeEqual(x, y); } catch { return false; }
}

function sign(body) {
  if (!partnerSecretConfigured()) throw Object.assign(new Error('Partner secret is not configured'), { status: 503 });
  return crypto.createHmac('sha256', partnerSecret()).update(body).digest('base64url');
}

/* ------------------------------------------------ Firestore typed values */
const S = (v) => ({ stringValue: String(v) });
const I = (v) => ({ integerValue: String(Math.trunc(Number(v) || 0)) });
const B = (v) => ({ booleanValue: !!v });
const A = (arr) => ({ arrayValue: { values: (Array.isArray(arr) ? arr : []).map(S) } });

function fieldVal(f) {
  if (!f || typeof f !== 'object') return undefined;
  if ('stringValue' in f) return f.stringValue;
  if ('booleanValue' in f) return f.booleanValue;
  if ('integerValue' in f) return Number(f.integerValue);
  if ('doubleValue' in f) return Number(f.doubleValue);
  if ('timestampValue' in f) return f.timestampValue;
  if ('arrayValue' in f) return (f.arrayValue.values || []).map(fieldVal);
  if ('mapValue' in f) return decodeFields(f.mapValue.fields || {});
  return undefined;
}

function decodeFields(fields) {
  const out = {};
  for (const k of Object.keys(fields || {})) out[k] = fieldVal(fields[k]);
  return out;
}

function decodeDoc(doc) {
  if (!doc || !doc.fields) return null;
  const out = decodeFields(doc.fields);
  out.__updateTime = doc.updateTime || '';
  return out;
}

function json(res, status, obj, origin) {
  if (typeof res.setHeader === 'function') {
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('Cache-Control', 'no-store');
    res.setHeader('X-Content-Type-Options', 'nosniff');
    res.setHeader('Referrer-Policy', 'no-referrer');
    res.setHeader('Vary', 'Origin');
    if (origin) {
      res.setHeader('Access-Control-Allow-Origin', origin.replace(/\/+$/, ''));
      res.setHeader('Access-Control-Allow-Credentials', 'true');
    }
  }
  res.statusCode = status;
  res.end(JSON.stringify(obj));
  return true;
}

function options(res, origin) {
  if (typeof res.setHeader === 'function') {
    if (origin) {
      res.setHeader('Access-Control-Allow-Origin', origin.replace(/\/+$/, ''));
      res.setHeader('Access-Control-Allow-Credentials', 'true');
    }
    res.setHeader('Vary', 'Origin');
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept, Authorization, x-sk-session, x-sk-partner, x-sk-site, x-requested-with');
    res.setHeader('Access-Control-Max-Age', '600');
  }
  res.statusCode = 204;
  res.end('');
  return true;
}

function waitUntil(req, promise) {
  const ctx = req && req.ctx;
  const p = Promise.resolve(promise).catch(() => {});
  if (ctx && typeof ctx.waitUntil === 'function') { try { ctx.waitUntil(p); return; } catch {} }
  return p;
}

function clientIp(req) {
  const h = (req && req.headers) || {};
  return String(
    h['cf-connecting-ip'] || h['x-real-ip'] ||
    (String(h['x-forwarded-for'] || '').split(',')[0].trim()) || 'unknown'
  ).slice(0, 64);
}

/* --------------------------------------------------------- host handling */
function normalizeHost(value) {
  const v = String(value || '').trim().toLowerCase().replace(/\.$/, '');
  if (!v) return '';
  // Accept a bare host or a full URL.
  if (/^https?:\/\//.test(v)) {
    try { return new URL(v).host.toLowerCase(); } catch { return ''; }
  }
  return v.replace(/^\/+|\/+$/g, '').slice(0, 190);
}

function isLocalHost(host) {
  const h = String(host || '').toLowerCase().split(':')[0];
  return h === 'localhost' || h === '127.0.0.1' || h === '[::1]' || h === '::1';
}

function hostFromRequest(req) {
  const h = (req && req.headers) || {};
  const origin = String(h.origin || '');
  if (origin) { try { return new URL(origin).host.toLowerCase(); } catch {} }
  const ref = String(h.referer || h.referrer || '');
  if (ref) { try { return new URL(ref).host.toLowerCase(); } catch {} }
  return '';
}

function originOf(req) {
  const h = (req && req.headers) || {};
  const origin = String(h.origin || '');
  if (!origin) return '';
  try {
    const u = new URL(origin);
    if (u.protocol !== 'https:' && !isLocalHost(u.host)) return '';
    return u.origin;
  } catch { return ''; }
}

function isOurOrigin(origin) {
  if (!origin) return false;
  try {
    const g = require('./site-gate');
    return typeof g.isAllowedOrigin === 'function' ? g.isAllowedOrigin(origin) : false;
  } catch { return false; }
}

function hostAllowed(client, host) {
  if (!client || !host) return false;
  if (isLocalHost(host)) return true; // explicit testing allowance
  const list = Array.isArray(client.hosts) ? client.hosts : [];
  return list.some((h) => normalizeHost(h) === host);
}

/* Token can be used from: the registered partner host, our own origins (for the
   embedded player / admin console), or localhost. Nothing else. */
function originAllowedForToken(client, tokenHost, origin) {
  if (!origin) return true; // server-side callers carry the token explicitly
  const oh = hostFromRequest({ headers: { origin } });
  if (!oh) return false;
  if (oh === tokenHost) return true;
  if (isLocalHost(oh)) return true;
  return isOurOrigin(origin);
}

/* ------------------------------------------------------------- client cache */
const clientCache = new Map(); // id -> { at, doc }

async function fetchClient(clientId, force) {
  const id = String(clientId || '');
  if (!/^skc_[a-f0-9]{8,32}$/.test(id)) return null;
  const hit = clientCache.get(id);
  if (!force && hit && Date.now() - hit.at < CLIENT_CACHE_MS) return hit.doc;
  if (!firestore || typeof firestore.getDocument !== 'function') return null;
  const raw = await firestore.getDocument(API_CLIENTS, id);
  const doc = decodeDoc(raw);
  if (doc) doc.clientId = id;
  clientCache.set(id, { at: Date.now(), doc });
  return doc;
}

function invalidateClient(clientId) {
  if (clientId) clientCache.delete(clientId);
  else clientCache.clear();
}

async function listClients() {
  if (!firestore || typeof firestore.listDocuments !== 'function') return [];
  const docs = await firestore.listDocuments(API_CLIENTS, 200, 'createdAt');
  return docs.map((d) => {
    const doc = decodeDoc(d);
    if (!doc) return null;
    doc.clientId = doc.clientId || String(d.name || '').split('/').pop();
    return doc;
  }).filter(Boolean);
}

/* ---------------------------------------------------------------- profiles */
const userCache = new Map();
async function profile(uid) {
  const hit = userCache.get(uid);
  if (hit && Date.now() - hit.at < 60_000) return hit.value;
  let name = '';
  try {
    if (firestore && typeof firestore.getDocument === 'function') {
      const doc = decodeDoc(await firestore.getDocument('users', uid));
      name = String((doc && (doc.displayName || doc.username || doc.name)) || '').trim().slice(0, 60);
    }
  } catch {}
  const value = { uid, name: name || 'Learner', shortId: sha256(uid).slice(0, 6) };
  userCache.set(uid, { at: Date.now(), value });
  if (userCache.size > 2000) userCache.clear();
  return value;
}

/* ------------------------------------------------------------------ tokens */
function mintToken(client, uid, host) {
  const exp = Date.now() + TOKEN_TTL_MS;
  const body = `skp1.${b64(client.clientId)}.${b64(uid)}.${b64(host)}.${exp}.${Number(client.tokenVersion || 1)}`;
  return `${body}.${sign(body)}`;
}

function parseToken(token) {
  if (!partnerSecretConfigured()) return null;
  const parts = String(token || '').split('.');
  if (parts.length !== 7 || parts[0] !== 'skp1') return null;
  const exp = Number(parts[4]);
  if (!Number.isFinite(exp) || exp <= Date.now()) return null;
  const body = parts.slice(0, 6).join('.');
  if (!safeEqual(sign(body), parts[6])) return null;
  let clientId, uid, host;
  try {
    clientId = unb64(parts[1]);
    uid = unb64(parts[2]);
    host = unb64(parts[3]);
  } catch { return null; }
  if (!clientId || !uid || !host) return null;
  return { clientId, uid, host, exp, version: Number(parts[5]) || 1 };
}

async function verifyToken(token) {
  const parsed = parseToken(token);
  if (!parsed) throw Object.assign(new Error('Invalid or expired partner session'), { status: 401 });
  const client = await fetchClient(parsed.clientId);
  if (!client || client.status !== 'active') throw Object.assign(new Error('Client disabled'), { status: 403 });
  if (Number(client.tokenVersion || 1) !== parsed.version) {
    throw Object.assign(new Error('Partner session revoked'), { status: 401 });
  }
  return { client, uid: parsed.uid, host: parsed.host };
}

/* Full request authentication for token-protected partner routes. */
async function requirePartner(req) {
  const token = tokenFromRequest(req);
  const who = await verifyToken(token);
  const origin = originOf(req);
  if (!originAllowedForToken(who.client, who.host, origin)) {
    throw Object.assign(new Error('Rejected'), { status: 403 });
  }
  return who;
}

function tokenFromRequest(req) {
  const h = (req && req.headers) || {};
  const auth = String(h.authorization || '');
  const m = auth.match(/^Bearer\s+(skp1\.[A-Za-z0-9_.-]+)$/i);
  if (m) return m[1];
  return String(h['x-sk-partner'] || (req && req.query && req.query.ptoken) || '');
}

/* ------------------------------------------------------------ media tickets */
function mintMediaTicket(client, uid, courseId, contentId) {
  const exp = Date.now() + MEDIA_TTL_MS;
  const body = `skt1.${b64(client.clientId)}.${b64(uid)}.${b64(courseId)}.${b64(contentId)}.${exp}`;
  return `${body}.${sign(body)}`;
}

function verifyMediaTicket(ticket, expected) {
  if (!partnerSecretConfigured()) return null;
  const parts = String(ticket || '').split('.');
  if (parts.length !== 7 || parts[0] !== 'skt1') return null;
  const exp = Number(parts[5]);
  if (!Number.isFinite(exp) || exp <= Date.now()) return null;
  const body = parts.slice(0, 6).join('.');
  if (!safeEqual(sign(body), parts[6])) return null;
  try {
    const out = {
      clientId: unb64(parts[1]),
      uid: unb64(parts[2]),
      courseId: unb64(parts[3]),
      contentId: unb64(parts[4]),
    };
    if (expected && expected.courseId && String(expected.courseId) !== out.courseId) return null;
    if (expected && expected.contentId && String(expected.contentId) !== out.contentId) return null;
    return out;
  } catch { return null; }
}

/* ------------------------------------------------------------- quota/meter */
const usage = new Map(); // `${clientId}:${day}` -> { n, at }
const rlBuckets = new Map();

function dayKey(d) {
  const t = d || new Date();
  return `${t.getUTCFullYear()}${String(t.getUTCMonth() + 1).padStart(2, '0')}${String(t.getUTCDate()).padStart(2, '0')}`;
}

function quotaOf(client) {
  const q = Number(client && client.quota);
  return Number.isFinite(q) && q >= 100 ? Math.min(q, 1000000) : DEFAULT_QUOTA;
}

function usageCounter(clientId, day) {
  const k = `${clientId}:${day}`;
  let e = usage.get(k);
  if (!e) { e = { n: 0, at: Date.now() }; usage.set(k, e); }
  if (usage.size > 5000) {
    const now = Date.now();
    for (const [kk, vv] of usage) if (now - vv.at > 36 * 3600_000) usage.delete(kk);
  }
  return e;
}

function usedToday(clientId) {
  const e = usage.get(`${clientId}:${dayKey()}`);
  return e ? e.n : 0;
}

async function todayUsage(clientId) {
  const mem = usedToday(clientId);
  if (!firestore || typeof firestore.getDocument !== 'function') return mem;
  try {
    const doc = decodeDoc(await firestore.getDocument(USAGE, `${clientId}_${dayKey()}`));
    return Math.max(mem, Number(doc && doc.count) || 0);
  } catch {
    return mem;
  }
}

function persistUsage(req, clientId, day, n) {
  if (!firestore || typeof firestore.patchDocument !== 'function') return;
  waitUntil(req, firestore.patchDocument(USAGE, `${clientId}_${day}`, {
    clientId: S(clientId), day: S(day), count: I(n), at: I(Date.now()),
  }, ['clientId', 'day', 'count', 'at']).catch(() => {}));
}

/* Count one metered call. Returns { ok, used, limit, remaining }. Persists at
   most every 20th call (free-tier friendly); in-memory count is authoritative
   for the current isolate. */
function meter(req, client) {
  const limit = quotaOf(client);
  const day = dayKey();
  const e = usageCounter(client.clientId, day);
  e.at = Date.now();
  e.n += 1;
  if (e.n % 20 === 0) persistUsage(req, client.clientId, day, e.n);
  return { ok: e.n <= limit, used: e.n, limit, remaining: Math.max(0, limit - e.n) };
}

function rateLimit(clientId, max, windowMs) {
  const key = `${clientId}`;
  const now = Date.now();
  let e = rlBuckets.get(key);
  if (!e || now - e.at > windowMs) e = { at: now, n: 0 };
  e.n += 1;
  rlBuckets.set(key, e);
  if (rlBuckets.size > 5000) {
    for (const [k, v] of rlBuckets) if (now - v.at > 600_000) rlBuckets.delete(k);
  }
  return e.n <= max;
}

/* ------------------------------------------------------------------- audit */
function audit(req, clientId, event, detail) {
  if (!firestore || typeof firestore.createDocumentPath !== 'function') return;
  if (!/^skc_[a-f0-9]{8,32}$/.test(String(clientId || ''))) return;
  const id = `${Date.now().toString(36)}${crypto.randomBytes(4).toString('hex')}`;
  const fields = {
    event: S(String(event || '').slice(0, 48)),
    at: I(Date.now()),
    host: S(String((detail && detail.host) || '').slice(0, 190)),
    uid: S(String((detail && detail.uid) || '').slice(0, 128)),
    ip: S(String((detail && detail.ip) || '').slice(0, 64)),
    detail: S(String((detail && detail.detail) || '').slice(0, 300)),
  };
  waitUntil(req, firestore.createDocumentPath(`${API_CLIENTS}/${clientId}/audit`, id, fields).catch(() => {}));
}

/* ------------------------------------------------------------ login tickets */
function ticketId(code) { return sha256(code); }

async function issueTicket(req, client, uid, host, redirect) {
  const code = rand(32);
  const now = Date.now();
  await firestore.createDocumentPath(TICKETS, ticketId(code), {
    clientId: S(client.clientId),
    uid: S(uid),
    host: S(host),
    redirect: S(String(redirect || '').slice(0, 500)),
    used: B(false),
    at: I(now),
    exp: I(now + TICKET_TTL_MS),
  });
  audit(req, client.clientId, 'login_ticket', { uid, host, ip: clientIp(req) });
  return { code, expiresIn: Math.floor(TICKET_TTL_MS / 1000) };
}

async function redeemTicket(req, code, clientId, host) {
  if (!code || String(code).length < 20) throw Object.assign(new Error('Invalid code'), { status: 400 });
  const id = ticketId(code);
  const doc = await firestore.getDocument(TICKETS, id);
  const t = decodeDoc(doc);
  if (!t || t.used) throw Object.assign(new Error('This sign-in link was already used'), { status: 409 });
  if (Number(t.exp) <= Date.now()) throw Object.assign(new Error('This sign-in link expired'), { status: 410 });
  if (String(t.clientId) !== String(clientId)) throw Object.assign(new Error('Invalid code'), { status: 400 });
  if (String(t.host) !== String(host)) throw Object.assign(new Error('Host mismatch'), { status: 403 });
  // Atomic-ish consume: only succeeds if the doc is unchanged since we read it.
  try {
    await firestore.patchDocument(TICKETS, id, { used: B(true) }, ['used'], t.__updateTime || undefined);
  } catch (e) {
    if (e && e.status === 409) throw Object.assign(new Error('This sign-in link was already used'), { status: 409 });
    throw e;
  }
  const client = await fetchClient(clientId);
  if (!client || client.status !== 'active') throw Object.assign(new Error('Client disabled'), { status: 403 });
  const user = await profile(t.uid);
  // Tenant membership snapshot (tenant admin sees users, read-only).
  waitUntil(req, firestore.createDocumentPath(`${TENANTS}/${client.clientId}/members`, t.uid, {
    uid: S(t.uid), name: S(user.name), shortId: S(user.shortId),
    at: I(Date.now()), lastSeen: I(Date.now()),
  }).catch(() => {}));
  const token = mintToken(client, t.uid, host);
  audit(req, client.clientId, 'login', { uid: t.uid, host, ip: clientIp(req) });
  return { token, user, client };
}

/* --------------------------------------------------------------- allowance */
function contentAllowed(client, courseId) {
  const list = Array.isArray(client && client.contentAllowlist) ? client.contentAllowlist : [];
  if (!list.length) return true; // empty allowlist = whole catalogue
  return list.map(String).includes(String(courseId));
}

/* --------------------------------------------------------------- messaging */
function sanitizeText(value, max) {
  return String(value == null ? '' : value)
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .trim()
    .slice(0, max || 200);
}

async function listMessages(clientId, limit) {
  if (!firestore || typeof firestore.listDocuments !== 'function') return [];
  const docs = await firestore.listDocuments(`${TENANTS}/${clientId}/messages`, Math.min(200, Number(limit) || 100), 'at');
  const rows = docs.map((d) => {
    const m = decodeDoc(d);
    if (!m) return null;
    m.id = String(d.name || '').split('/').pop();
    return m;
  }).filter(Boolean);
  rows.sort((a, b) => Number(a.at || 0) - Number(b.at || 0));
  return rows;
}

async function addMessage(req, client, uid, text, kind) {
  const user = await profile(uid);
  const body = sanitizeText(text, 1000);
  if (!body) throw Object.assign(new Error('Message is empty'), { status: 400 });
  const id = `${Date.now().toString(36)}${crypto.randomBytes(3).toString('hex')}`;
  await firestore.createDocumentPath(`${TENANTS}/${client.clientId}/messages`, id, {
    uid: S(uid),
    name: S(user.name),
    text: S(body),
    kind: S(kind === 'support' ? 'support' : 'chat'),
    at: I(Date.now()),
  });
  return { id, at: Date.now() };
}

async function listMembers(clientId, limit) {
  if (!firestore || typeof firestore.listDocuments !== 'function') return [];
  const docs = await firestore.listDocuments(`${TENANTS}/${clientId}/members`, Math.min(200, Number(limit) || 100));
  return docs.map((d) => {
    const m = decodeDoc(d);
    if (!m) return null;
    m.uid = m.uid || String(d.name || '').split('/').pop();
    return m;
  }).filter(Boolean);
}

async function memberOf(clientId, uid) {
  if (!firestore || typeof firestore.getDocument !== 'function') return false;
  if (!/^skc_[a-f0-9]{8,32}$/.test(String(clientId || '')) || !uid) return false;
  try {
    return !!(await firestore.getDocument(`${TENANTS}/${clientId}/members`, String(uid)));
  } catch {
    return false;
  }
}

async function listAudit(clientId, limit) {
  if (!firestore || typeof firestore.listDocuments !== 'function') return [];
  const docs = await firestore.listDocuments(`${API_CLIENTS}/${clientId}/audit`, Math.min(200, Number(limit) || 60));
  const rows = docs.map((d) => {
    const a = decodeDoc(d);
    if (!a) return null;
    a.id = String(d.name || '').split('/').pop();
    return a;
  }).filter(Boolean);
  rows.sort((a, b) => Number(b.at || 0) - Number(a.at || 0));
  return rows;
}

module.exports = {
  API_CLIENTS,
  TENANTS,
  USAGE,
  TICKETS,
  DEFAULT_QUOTA,
  TOKEN_TTL_MS,
  partnerSecret,
  partnerSecretConfigured,
  sign,
  sha256,
  safeEqual,
  rand,
  S,
  I,
  B,
  A,
  decodeDoc,
  json,
  options,
  waitUntil,
  clientIp,
  normalizeHost,
  isLocalHost,
  hostFromRequest,
  originOf,
  isOurOrigin,
  hostAllowed,
  originAllowedForToken,
  fetchClient,
  invalidateClient,
  listClients,
  profile,
  mintToken,
  parseToken,
  verifyToken,
  requirePartner,
  tokenFromRequest,
  mintMediaTicket,
  verifyMediaTicket,
  quotaOf,
  dayKey,
  meter,
  usedToday,
  todayUsage,
  rateLimit,
  audit,
  issueTicket,
  redeemTicket,
  contentAllowed,
  sanitizeText,
  listMessages,
  addMessage,
  listMembers,
  memberOf,
  listAudit,
};
