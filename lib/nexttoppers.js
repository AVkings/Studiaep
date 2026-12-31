/* lib/nexttoppers.js — direct Next Toppers Course Content API client.
   Replaces the old studybeepro vendor proxy. All upstream hosts stay
   server-side; callers only ever see scrubbed StudiKitEZ payloads.

   Optional auth:
     - Set NEXTTOPPERS_TOKEN (or NEXTTOPPERS_ACCESS_TOKEN) env secret, OR
     - The app's OTP verify route stores the returned JWT in KV
       (VENDOR_STATE -> nexttoppers_auth_v1).
   Public course tree (`all-content`) and course details work without auth.
   Playback falls back to the public encrypted MP4 downloads when no token. */
'use strict';

const crypto = require('crypto');
const http = require('./http');

const AUTH_HOST = 'https://auth.nexttoppers.com';
const COURSE_HOST = 'https://course.nexttoppers.com';
const TEST_HOST = 'https://test.nexttoppers.com';
const WEB_ORIGIN = 'https://nexttoppers.com';
const UA_WEB = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36';
const UA_APP = 'okhttp/4.12.0';

const APP_ID = '1770981347';
const EXTRA_VALUE = 'NEXT400';
const APP_VERSION = '107';

const TOKEN_KV_KEY = 'nexttoppers_auth_v1';
const TOKEN_MEM_TTL_MS = 30 * 1000;
const ITEM_CACHE_MS = 10 * 60 * 1000;
const FOLDER_CACHE_MS = 45 * 1000;
const MAX_FIND_FOLDERS = 60;
const FIND_DEADLINE_MS = 7000;

/* Web AES key/IV for /course/content-details base64 payload. */
const DETAILS_KEY = 'Ch@tS3cr3tK3y!16';
const DETAILS_IV = 'Ch@tIV#16Bytes!!';

/* Offline MP4 decryption tables (derived from the 3rd vdc_id segment). */
const DOWNLOAD_KEY_TABLE = '!*@#)($^%1fgv&C=';
const DOWNLOAD_IV_TABLE = '?\\:><{}@#Vjekl/4';
const DOWNLOAD_HOST = 'dylnd2lqy6eys.cloudfront.net';

let kv = null;
let tokenMem = null; // { token, userId, mobile, source, at }
const itemCache = new Map(); // `${courseId}:${contentId}` -> { at, item }
const folderCache = new Map(); // `${courseId}:${folderId}:${limit}` -> { at, data }

function bindFromEnv(env) {
  try { if (env && env.VENDOR_STATE && typeof env.VENDOR_STATE.get === 'function') kv = env.VENDOR_STATE; } catch {}
}
function setKV(binding) { if (binding && typeof binding.get === 'function') kv = binding; }

function b64urlEncode(input) {
  const buf = Buffer.isBuffer(input) ? input : Buffer.from(String(input), 'utf8');
  return buf.toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
function b64urlDecode(str) {
  const pad = String(str || '').replace(/-/g, '+').replace(/_/g, '/');
  return Buffer.from(pad + '='.repeat((4 - (pad.length % 4)) % 4), 'base64');
}

function scrubVendor(value) {
  if (typeof value === 'string') {
    return value
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*nexttoppers\.com\b[^\s"'<>]*/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*studybeepro\.(?:site|cc)\b[^\s"'<>]*/gi, '')
      .replace(/\bnext\s*toppers\b/gi, 'StudiKitEZ')
      .replace(/\bstudybeepro\b/gi, 'StudiKitEZ');
  }
  if (Array.isArray(value)) return value.map(scrubVendor);
  if (value && typeof value === 'object') {
    const out = {};
    for (const k of Object.keys(value)) {
      // Drop links that point back at the upstream player/site entirely.
      if (k === 'dynamic_link') { out[k] = ''; continue; }
      out[k] = scrubVendor(value[k]);
    }
    return out;
  }
  return value;
}

/* ------------------------------ headers ------------------------------ */
function webHeaders(extra) {
  return Object.assign({
    'Content-Type': 'application/json',
    Accept: 'application/json, text/plain, */*',
    'Accept-Language': 'en-US,en;q=0.9',
    platform: '3',
    Version: '1',
    app_id: APP_ID,
    extra_value: EXTRA_VALUE,
    'x-app-id': APP_ID,
    'x-extra-value': EXTRA_VALUE,
    'User-Agent': UA_WEB,
    Origin: WEB_ORIGIN,
    Referer: WEB_ORIGIN + '/',
  }, extra || {});
}
function appHeaders(userId, extra) {
  return Object.assign({
    'Content-Type': 'application/json',
    Accept: 'application/json',
    platform: '1',
    version: APP_VERSION,
    app_id: APP_ID,
    user_id: String(userId || '0'),
    'User-Agent': UA_APP,
  }, extra || {});
}

/* ------------------------------ token store ------------------------------ */
function decodeJwt(token) {
  try {
    const parts = String(token || '').split('.');
    if (parts.length < 2) return null;
    return JSON.parse(b64urlDecode(parts[1]).toString('utf8'));
  } catch { return null; }
}
function tokenUsable(token) {
  if (!token) return false;
  const payload = decodeJwt(token);
  if (payload && payload.exp && Number(payload.exp) * 1000 < Date.now() - 60_000) return false;
  return true;
}
function normalizeTokenRecord(raw, source) {
  if (!raw) return null;
  let rec = raw;
  if (typeof raw === 'string') {
    try { rec = JSON.parse(raw); } catch { rec = { token: raw }; }
  }
  const token = String((rec && (rec.token || rec.access_token || rec.accessToken)) || '').trim();
  if (!token) return null;
  const payload = decodeJwt(token) || {};
  return {
    token,
    userId: String(rec.userId || rec.user_id || payload.user_id || payload.id || ''),
    mobile: String(rec.mobile || payload.mobile || ''),
    source: source || rec.source || 'kv',
    at: Date.now(),
  };
}

/* Per-request Next Toppers token sent by the browser (the site already keeps
   the token from OTP login in localStorage) or the app. Only 3-part JWTs are
   accepted so a random string can never be forwarded upstream. */
function overrideFromReq(req) {
  try {
    const h = (req && req.headers) || {};
    const raw = String(h['x-nt-token'] || (req && req.query && req.query.nt_token) || '').trim();
    return raw.split('.').length === 3 && raw.length > 40 ? raw : '';
  } catch { return ''; }
}

async function loadTokenRecord(force, overrideToken) {
  if (tokenUsable(overrideToken)) {
    const rec = normalizeTokenRecord({ token: overrideToken }, 'client');
    return Object.assign(rec, { at: Date.now() });
  }
  const envToken = String(process.env.NEXTTOPPERS_TOKEN || process.env.NEXTTOPPERS_ACCESS_TOKEN || '').trim();
  if (tokenUsable(envToken)) {
    const rec = normalizeTokenRecord({ token: envToken }, 'env');
    return Object.assign(rec, { at: Date.now() });
  }
  if (!force && tokenMem && Date.now() - tokenMem.at < TOKEN_MEM_TTL_MS && tokenUsable(tokenMem.token)) return tokenMem;
  if (kv) {
    try {
      const raw = await kv.get(TOKEN_KV_KEY);
      const rec = normalizeTokenRecord(raw, 'kv');
      if (rec && tokenUsable(rec.token)) { tokenMem = rec; return rec; }
    } catch { /* KV unavailable */ }
  }
  // Optional shared fallback on Vercel (Firestore) — best effort.
  try {
    const firestore = require('./firestore-admin');
    const doc = await firestore.getDocument('vendor_state', 'nexttoppers_auth').catch(() => null);
    const fields = doc && doc.fields;
    const raw = fields && fields.tokenJson && fields.tokenJson.stringValue;
    const rec = normalizeTokenRecord(raw, 'firestore');
    if (rec && tokenUsable(rec.token)) { tokenMem = rec; return rec; }
  } catch { /* not configured */ }
  return null;
}

async function saveTokenRecord(data) {
  const rec = normalizeTokenRecord(data, (data && data.source) || 'auth');
  if (!rec) return false;
  tokenMem = rec;
  let saved = false;
  if (kv) {
    try {
      await kv.put(TOKEN_KV_KEY, JSON.stringify({ token: rec.token, userId: rec.userId, mobile: rec.mobile, savedAt: Date.now() }));
      saved = true;
    } catch { /* ignore */ }
  }
  try {
    const firestore = require('./firestore-admin');
    await firestore.patchDocument('vendor_state', 'nexttoppers_auth', {
      tokenJson: { stringValue: JSON.stringify({ token: rec.token, userId: rec.userId, mobile: rec.mobile, savedAt: Date.now() }) },
    }, ['tokenJson']);
    saved = true;
  } catch { /* not configured */ }
  return saved;
}

async function clearToken() {
  tokenMem = null;
  if (kv) { try { await kv.delete(TOKEN_KV_KEY); } catch {} }
  try {
    const firestore = require('./firestore-admin');
    await firestore.patchDocument('vendor_state', 'nexttoppers_auth', { tokenJson: { stringValue: '' } }, ['tokenJson']);
  } catch {}
}

async function tokenInfo() {
  const rec = await loadTokenRecord(false);
  return {
    configured: !!(rec && rec.token),
    source: rec ? rec.source : null,
    userId: rec ? rec.userId : null,
    tokenHint: rec && rec.token ? rec.token.slice(0, 6) + '...' + rec.token.slice(-4) : null,
  };
}

async function authHeaders(extra) {
  const rec = await loadTokenRecord(false);
  const h = webHeaders(extra);
  if (rec && rec.token) h.Authorization = 'Bearer ' + rec.token;
  return h;
}
async function authUserId() {
  const rec = await loadTokenRecord(false);
  if (!rec) return '0';
  if (rec.userId) return rec.userId;
  const p = decodeJwt(rec.token) || {};
  return String(p.user_id || p.id || '0');
}

/* ------------------------------ HTTP ------------------------------ */
async function request(base, path, opts) {
  opts = opts || {};
  const method = opts.method || 'GET';
  let url = base + path;
  if (opts.query) {
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(opts.query)) {
      if (v !== undefined && v !== null && String(v) !== '') qs.set(k, String(v));
    }
    const s = qs.toString();
    if (s) url += (url.includes('?') ? '&' : '?') + s;
  }
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort('timeout'), Math.min(Number(opts.timeout) || 10000, 45000));
  try {
    const r = await fetch(url, {
      method,
      headers: opts.headers || webHeaders(),
      body: opts.body === undefined ? undefined : (typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body)),
      signal: ctrl.signal,
      redirect: 'follow',
    });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { json = null; }
    let setCookie = '';
    try {
      if (typeof r.headers.getSetCookie === 'function') setCookie = r.headers.getSetCookie().join('\n');
      else setCookie = r.headers.get('set-cookie') || '';
    } catch {}
    return { ok: r.ok, status: r.status, json, text, setCookie };
  } catch (e) {
    const aborted = ctrl.signal.aborted;
    return { ok: false, status: aborted ? 504 : 0, json: null, text: String((e && e.message) || e), error: aborted ? 'timeout' : String((e && e.message) || e), setCookie: '' };
  } finally {
    clearTimeout(timer);
  }
}

/* ------------------------------ course content ------------------------------ */
function cacheItems(courseId, items) {
  if (!Array.isArray(items)) return;
  const now = Date.now();
  for (const it of items) {
    if (!it || it.type === 'folder') continue;
    const id = it.entity_id != null ? it.entity_id : (it.data && it.data.id);
    if (id === undefined || id === null || id === '') continue;
    itemCache.set(String(courseId) + ':' + String(id), { at: now, item: it });
  }
  if (itemCache.size > 4000) {
    for (const [k, v] of itemCache) { if (now - v.at > ITEM_CACHE_MS) itemCache.delete(k); }
    while (itemCache.size > 3000) itemCache.delete(itemCache.keys().next().value);
  }
}

function getCachedItem(courseId, contentId) {
  const hit = itemCache.get(String(courseId) + ':' + String(contentId));
  if (!hit) return null;
  if (Date.now() - hit.at > ITEM_CACHE_MS) { itemCache.delete(String(courseId) + ':' + String(contentId)); return null; }
  return hit.item;
}

async function allContent(params) {
  params = params || {};
  const courseId = String(params.courseId || params.course_id || '').replace(/[^0-9]/g, '');
  if (!courseId) return { ok: false, status: 400, data: [], json: null, error: 'missing_course_id' };
  const folderId = String(params.folderId == null ? (params.folder_id == null ? '0' : params.folder_id) : params.folderId).replace(/[^0-9]/g, '') || '0';
  const body = {
    course_id: courseId,
    folder_id: folderId,
    page: String(params.page || 1),
    limit: String(Math.min(Number(params.limit) || 100, 200)),
    keyword: String(params.keyword || ''),
    parent_course_id: String(params.parentCourseId || '0'),
    tab_type: String(params.tabType || ''),
    is_free: '',
  };
  const res = await request(COURSE_HOST, '/course/all-content', {
    method: 'POST',
    headers: webHeaders(),
    body,
    timeout: params.timeout || 10000,
  });
  const json = res.json;
  const data = json && Array.isArray(json.data) ? json.data : [];
  if (data.length) cacheItems(courseId, data);
  const success = !!(res.ok && json && json.success === true && Array.isArray(json.data));
  return {
    ok: success,
    status: res.status,
    responseCode: json ? json.responseCode : null,
    message: json ? json.message : null,
    data,
    json,
    error: success ? null : (json && json.message) || ('http_' + res.status),
  };
}

async function folderContent(courseId, folderId, limit, opts) {
  opts = opts || {};
  const key = String(courseId) + ':' + String(folderId || '0') + ':' + String(limit || 100);
  if (!opts.noCache) {
    const hit = folderCache.get(key);
    if (hit && Date.now() - hit.at < FOLDER_CACHE_MS) return hit.data;
  }
  const r = await allContent({ courseId, folderId, page: 1, limit: limit || 100 });
  folderCache.set(key, { at: Date.now(), data: r });
  if (folderCache.size > 500) folderCache.clear();
  return r;
}

async function findContentItem(courseId, contentId, folderHint) {
  const cached = getCachedItem(courseId, contentId);
  if (cached) return cached;
  const folder = String(folderHint || '').replace(/[^0-9]/g, '');
  if (folder) {
    const r = await allContent({ courseId, folderId: folder, page: 1, limit: 100 });
    const hit = (r.data || []).find((it) => String(it.entity_id) === String(contentId));
    if (hit) return hit;
  }
  // Breadth-first walk of the public course tree (bounded).
  const started = Date.now();
  const visited = new Set();
  const queue = ['0'];
  let requests = 0;
  while (queue.length && requests < MAX_FIND_FOLDERS && Date.now() - started < FIND_DEADLINE_MS) {
    const batch = [];
    while (batch.length < 4 && queue.length) {
      const next = String(queue.shift());
      if (visited.has(next)) continue;
      visited.add(next);
      batch.push(next);
    }
    if (!batch.length) continue;
    const results = await Promise.all(batch.map(async (f) => {
      requests++;
      return allContent({ courseId, folderId: f, page: 1, limit: 200, timeout: 7000 });
    }));
    for (const r of results) {
      for (const it of r.data || []) {
        if (String(it.entity_id) === String(contentId)) return it;
        if (it.type === 'folder' && it.entity_id != null) {
          const fid = String(it.entity_id);
          if (!visited.has(fid)) queue.push(fid);
        }
      }
    }
  }
  return null;
}

async function courseDetails(courseId) {
  const id = String(courseId || '').replace(/[^0-9]/g, '');
  if (!id) return { ok: false, status: 400, json: null, data: null };
  const res = await request(COURSE_HOST, '/course/course-details', {
    method: 'POST',
    headers: webHeaders(),
    body: { course_id: id, short_code: '' },
    timeout: 15000,
  });
  const json = res.json;
  const ok = !!(res.ok && json && json.success === true && Array.isArray(json.data));
  return { ok, status: res.status, json, data: ok ? json.data : [], error: ok ? null : (json && json.message) || ('http_' + res.status) };
}

/* ------------------------------ content details / crypto ------------------------------ */
function base64Bytes(input) {
  const clean = String(input || '').replace(/\s+/g, '');
  return Buffer.from(clean, 'base64');
}

async function decryptDetailsPayload(encoded) {
  const buf = base64Bytes(encoded);
  if (buf.length <= 16) throw new Error('Invalid encrypted content payload');
  // WebCrypto prefers PKCS7; try both padded and raw.
  try {
    const subtle = globalThis.crypto && globalThis.crypto.subtle;
    if (subtle) {
      const key = await subtle.importKey('raw', new TextEncoder().encode(DETAILS_KEY), { name: 'AES-CBC' }, false, ['decrypt']);
      const plain = Buffer.from(await subtle.decrypt({ name: 'AES-CBC', iv: new TextEncoder().encode(DETAILS_IV) }, key, buf));
      return JSON.parse(plain.toString('utf8').replace(/\u0000+$/g, ''));
    }
  } catch { /* fall through to node crypto */ }
  const key = Buffer.from(DETAILS_KEY, 'utf8');
  const iv = Buffer.from(DETAILS_IV, 'utf8');
  for (const autoPadding of [true, false]) {
    try {
      const decipher = crypto.createDecipheriv('aes-128-cbc', key, iv);
      decipher.setAutoPadding(autoPadding);
      let plain = Buffer.concat([decipher.update(buf), decipher.final()]);
      if (!autoPadding) {
        const pad = plain[plain.length - 1];
        if (pad >= 1 && pad <= 16 && plain.slice(-pad).every((b) => b === pad)) plain = plain.slice(0, -pad);
      }
      const text = plain.toString('utf8').replace(/\u0000+$/g, '').trim();
      return JSON.parse(text);
    } catch { /* try next padding mode */ }
  }
  throw new Error('Could not decrypt content payload');
}

async function contentDetails(params) {
  params = params || {};
  const contentId = String(params.contentId || params.content_id || '').replace(/[^0-9]/g, '');
  const courseId = String(params.courseId || params.course_id || '').replace(/[^0-9]/g, '');
  if (!contentId || !courseId) return { ok: false, status: 400, data: null, error: 'missing_ids' };
  const rec = await loadTokenRecord(false, params.token);
  if (!rec || !rec.token) return { ok: false, status: 401, data: null, error: 'upstream_auth_required', needsAuth: true };
  const headers = webHeaders({ Authorization: 'Bearer ' + rec.token });
  const res = await request(COURSE_HOST, '/course/content-details', {
    method: 'GET',
    headers,
    query: { content_id: contentId, course_id: courseId },
    timeout: 12000,
  });
  if (!res.ok || !res.json || res.json.success !== true) {
    return {
      ok: false,
      status: res.status,
      raw: res.json,
      data: null,
      error: (res.json && res.json.message) || ('http_' + res.status),
      needsAuth: res.status === 401,
    };
  }
  let data = res.json.data;
  try {
    if (typeof data === 'string') {
      const trimmed = data.trim();
      if (trimmed.startsWith('{') || trimmed.startsWith('[')) data = JSON.parse(trimmed);
      else data = await decryptDetailsPayload(trimmed);
    }
  } catch (e) {
    return { ok: false, status: 502, raw: res.json, data: null, error: 'decrypt_failed: ' + (e && e.message) };
  }
  if (data && typeof data === 'object' && data.data && typeof data.data === 'object' && !data.file_url && !data.file_type) data = data.data;
  return { ok: true, status: res.status, data: data || {}, raw: res.json };
}

/* ------------------------------ offline downloads ------------------------------ */
function deriveDownloadKey(vdcId) {
  const seg = String(vdcId || '').split('_')[2] || '';
  if (!/^\d{16}$/.test(seg)) return null;
  let key = '';
  let iv = '';
  for (const ch of seg) {
    const d = Number(ch);
    key += DOWNLOAD_KEY_TABLE[d];
    iv += DOWNLOAD_IV_TABLE[d];
  }
  if (key.length !== 16 || iv.length !== 16) return null;
  return { key, iv };
}

function parseDownloadUrls(itemOrData) {
  const d = itemOrData && itemOrData.data ? itemOrData.data : (itemOrData || {});
  let raw = d.download_urls;
  if (!raw) return [];
  let arr = raw;
  if (typeof raw === 'string') {
    try { arr = JSON.parse(raw); } catch { return []; }
  }
  if (!Array.isArray(arr)) return [];
  return arr
    .filter((x) => x && typeof x.url === 'string' && /^https:\/\//i.test(x.url))
    .map((x) => ({ title: String(x.title || ''), url: x.url }));
}

function pickDownloadUrl(itemOrData, quality) {
  const urls = parseDownloadUrls(itemOrData);
  if (!urls.length) return null;
  const q = String(quality || '').replace(/[^0-9p]/gi, '').toLowerCase();
  if (q) {
    const wanted = q.replace(/p.*$/, 'p') || q;
    const exact = urls.find((x) => x.title.toLowerCase() === wanted || x.title.toLowerCase().startsWith(wanted.replace(/p$/, '')));
    if (exact) return exact;
  }
  // Default highest numeric quality available (720 > 480 > ...).
  const scored = urls.slice().sort((a, b) => (parseInt(b.title, 10) || 0) - (parseInt(a.title, 10) || 0));
  return scored[0] || urls[0];
}

function isAllowedDownloadUrl(url) {
  try {
    const u = new URL(url);
    return u.protocol === 'https:' && u.hostname === DOWNLOAD_HOST;
  } catch { return false; }
}

/* ------------------------------ signed stream ticket ------------------------------ */
function streamSecret() {
  return String(process.env.SESSION_SECRET || process.env.SK_SITE_SECRET || 'studikitez-local-stream-secret');
}
function signStreamTicket(payload, ttlMs) {
  const body = Object.assign({}, payload || {}, { exp: Date.now() + (ttlMs || 6 * 60 * 60 * 1000) });
  const enc = b64urlEncode(JSON.stringify(body));
  const sig = b64urlEncode(crypto.createHmac('sha256', streamSecret()).update(enc).digest());
  return enc + '.' + sig;
}
function verifyStreamTicket(ticket) {
  try {
    const parts = String(ticket || '').split('.');
    if (parts.length !== 2) return null;
    const expected = b64urlEncode(crypto.createHmac('sha256', streamSecret()).update(parts[0]).digest());
    const a = Buffer.from(parts[1]);
    const b = Buffer.from(expected);
    if (a.length !== b.length || !crypto.timingSafeEqual(a, b)) return null;
    const payload = JSON.parse(b64urlDecode(parts[0]).toString('utf8'));
    if (!payload || !payload.exp || Number(payload.exp) < Date.now()) return null;
    return payload;
  } catch { return null; }
}

/* ------------------------------ classes / resources / links ------------------------------ */
async function classes(params) {
  params = params || {};
  const rec = await loadTokenRecord(false, params.token);
  if (!rec || !rec.token) return { ok: false, status: 401, json: null, error: 'upstream_auth_required', needsAuth: true };
  const headers = webHeaders({ Authorization: 'Bearer ' + rec.token });
  const body = { type: String(params.type == null ? '1' : params.type), page: String(params.page || '1') };
  if (params.courseId) body.course_id = String(params.courseId);
  const res = await request(COURSE_HOST, '/course/classes', { method: 'POST', headers, body, timeout: 12000 });
  const json = res.json;
  const ok = !!(res.ok && json && (json.success === true || json.ok === true));
  return { ok, status: res.status, json, error: ok ? null : (json && json.message) || ('http_' + res.status), needsAuth: res.status === 401 };
}

async function contentResources(contentId, page) {
  const rec = await loadTokenRecord(false, '');
  if (!rec || !rec.token) return { ok: false, status: 401, json: null, error: 'upstream_auth_required', needsAuth: true };
  const userId = rec.userId || (decodeJwt(rec.token) || {}).user_id || '0';
  const headers = appHeaders(userId, { Authorization: 'Bearer ' + rec.token });
  const res = await request(COURSE_HOST, '/course/content-resources', {
    method: 'GET',
    headers,
    query: { content_id: String(contentId || ''), page: String(page || 1) },
  });
  const json = res.json;
  return { ok: !!(res.ok && json && json.success === true), status: res.status, json, error: json && json.message };
}

async function dynamicLink(shortCode, token) {
  const rec = await loadTokenRecord(false, token);
  const headers = rec && rec.token ? webHeaders({ Authorization: 'Bearer ' + rec.token }) : webHeaders();
  const res = await request(COURSE_HOST, '/dl/dynamic-link', {
    method: 'GET',
    headers,
    query: { short_code: String(shortCode || ''), is_first_launch: '1' },
  });
  return { ok: !!(res.ok && res.json && res.json.success === true), status: res.status, json: res.json, error: res.json && res.json.message };
}

/* ------------------------------ tests ------------------------------ */
async function testRequest(path, opts) {
  opts = opts || {};
  const rec = await loadTokenRecord(false, opts.token);
  if (!rec || !rec.token) return { ok: false, status: 401, json: { success: false, responseCode: 401, message: 'Authentication token is required.' }, error: 'upstream_auth_required', needsAuth: true };
  const headers = webHeaders({ Authorization: 'Bearer ' + rec.token });
  const res = await request(TEST_HOST, path, {
    method: opts.method || 'GET',
    headers,
    query: opts.query,
    body: opts.body,
    timeout: opts.timeout || 40000,
  });
  return Object.assign({}, res, { ok: res.ok && !!res.json });
}

/* ------------------------------ auth (OTP) ------------------------------ */
function extractTokenFromAuth(res) {
  const json = res.json;
  let token = '';
  const visit = (v, depth) => {
    if (!v || depth > 4 || token) return;
    if (typeof v === 'string') return;
    if (Array.isArray(v)) { v.forEach((x) => visit(x, depth + 1)); return; }
    if (typeof v === 'object') {
      for (const k of ['access_token', 'accessToken', 'token', 'auth_token', 'jwt']) {
        if (typeof v[k] === 'string' && v[k].split('.').length === 3) { token = v[k]; return; }
      }
      if (v.data) visit(v.data, depth + 1);
    }
  };
  visit(json, 0);
  // Last resort: find a JWT anywhere in the raw response text.
  if (!token && res.text) {
    const m = String(res.text).match(/eyJ[A-Za-z0-9_-]{8,}\.eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}/);
    if (m) token = m[0];
  }
  if (!token && res.setCookie) {
    const m = String(res.setCookie).match(/(?:^|[;,]\s*)access_token=([^;,\s]+)/i);
    if (m) token = decodeURIComponent(m[1]);
  }
  return token;
}

async function sendOtp(mobile, deviceId) {
  const base = String(process.env.NEXTTOPPERS_AUTH_BASE || AUTH_HOST).replace(/\/+$/, '');
  const body = {
    mobile: String(mobile),
    mobile_otp_login: 1,
    otp: '',
    is_sms: '2',
    device_id: String(deviceId || ''),
  };
  const res = await request(base, '/auth/check-user', { method: 'POST', headers: webHeaders(), body, timeout: 12000 });
  return { ok: !!(res.ok && res.json && res.json.success === true), status: res.status, json: res.json, error: (res.json && res.json.message) || ('http_' + res.status) };
}

async function verifyOtp(mobile, otp, deviceId) {
  const base = String(process.env.NEXTTOPPERS_AUTH_BASE || AUTH_HOST).replace(/\/+$/, '');
  const body = { mobile: String(mobile), otp: String(otp), signup_needed: '0', device_id: String(deviceId || '') };
  const res = await request(base, '/auth/verify-otp', { method: 'POST', headers: webHeaders(), body, timeout: 12000 });
  const token = extractTokenFromAuth(res);
  let saved = false;
  if (res.ok && res.json && res.json.success === true && token) {
    saved = await saveTokenRecord({ token, mobile: String(mobile), source: 'otp' });
  }
  return {
    ok: !!(res.ok && res.json && res.json.success === true),
    status: res.status,
    json: res.json,
    token,
    saved,
    error: (res.json && res.json.message) || ('http_' + res.status),
  };
}

/* ------------------------------ diagnostics ------------------------------ */
async function health(courseId) {
  const started = Date.now();
  const r = await allContent({ courseId: String(courseId || '264'), folderId: '0', page: 1, limit: 1, timeout: 8000 });
  return {
    ok: r.ok,
    status: r.status,
    ms: Date.now() - started,
    responseCode: r.responseCode,
    error: r.error,
  };
}

module.exports = {
  AUTH_HOST,
  COURSE_HOST,
  TEST_HOST,
  bindFromEnv,
  setKV,
  overrideFromReq,
  webHeaders,
  appHeaders,
  scrubVendor,
  request,
  decodeJwt,
  tokenInfo,
  authHeaders,
  saveTokenRecord,
  clearToken,
  loadTokenRecord,
  allContent,
  folderContent,
  findContentItem,
  getCachedItem,
  courseDetails,
  contentDetails,
  decryptDetailsPayload,
  deriveDownloadKey,
  parseDownloadUrls,
  pickDownloadUrl,
  isAllowedDownloadUrl,
  signStreamTicket,
  verifyStreamTicket,
  classes,
  contentResources,
  dynamicLink,
  testRequest,
  sendOtp,
  verifyOtp,
  extractTokenFromAuth,
  health,
  _resetCaches: () => { itemCache.clear(); folderCache.clear(); tokenMem = null; },
};
