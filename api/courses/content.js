// api/courses/content.js
// Course content proxy. Primary path mirrors the vendor player page flow:
// scrape content.html for the request-signing config (secret + header name +
// ttl + api origin/path), sign JWT-style tokens per request, call api.php
// action=overview/content with pagination, cache in memory, and strip every
// vendor host/brand from the payload before it reaches clients. Falls back to
// the legacy nig/mirror candidates when the signed path yields nothing.
'use strict';

let http;
try {
  http = require('../../lib/http');
} catch (e) {
  http = null;
  console.error('[CONTENT] Failed to load ../../lib/http:', e.message);
}

const VENDOR_ORIGIN = 'https://nt.studybeepro.site';
const API_PATH = '/api.php';
const VENDOR_UA = 'Mozilla/5.0 (Linux; Android 14; CPH2381 Build/UKQ1.230924.001; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/159.0.8154.58 Mobile Safari/537.36';
const DEFAULT_LIMIT = 100;
const MAX_LIMIT = 200;
const MAX_PAGES = 10;
const DEFAULT_TIMEOUT_MS = 8000;
const TOTAL_BUDGET_MS = 12000;
const FRESH_MS = 60000;
const STALE_MS = 3600000;
const CONFIG_TTL_MS = 600000;
const CONFIG_RETRY_MS = 60000;
const CONFIG_PAGE_URL = VENDOR_ORIGIN + '/content.html';
const CONFIG_CACHE_KEY = 'https://vendor-config.internal/studikitesz/content.html';
const DEFAULT_SECRET = 'change-this-secret-key-before-deploy';
const DEFAULT_HEADER = 'X-Request-Token';
const DEFAULT_TTL = 120;

let VENDOR_CONFIG = {
  origin: VENDOR_ORIGIN,
  apiPath: API_PATH,
  secret: DEFAULT_SECRET,
  headerName: DEFAULT_HEADER,
  ttl: DEFAULT_TTL,
  source: 'fallback',
  fetchedAt: 0,
  error: null,
};
let configRetryAt = 0;

const MEM = new Map();
const INFLIGHT = new Map();

const BROWSER_HEADERS = {
  'User-Agent': VENDOR_UA,
  Accept: 'application/json, text/plain, */*',
  Referer: VENDOR_ORIGIN + '/content.html',
  Origin: VENDOR_ORIGIN,
};

function safeJson(req, res, status, body, extraHeaders) {
  if (extraHeaders) {
    for (const k in extraHeaders) {
      if (Object.prototype.hasOwnProperty.call(extraHeaders, k)) {
        try { res.setHeader(k, extraHeaders[k]); } catch (e) {}
      }
    }
  }
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json');
  res.end(JSON.stringify(body));
}

function safeOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept, Authorization, x-sk-session, x-sk-sitekey, x-sk-site');
  res.setHeader('Access-Control-Max-Age', '86400');
  res.end();
}

function safeMethod(req, res, allowed) {
  if (http && typeof http.requireMethod === 'function') return http.requireMethod(req, res, allowed);
  if (allowed.indexOf(req.method) === -1) {
    safeJson(req, res, 405, { success: false, error: 'Method not allowed' });
    return false;
  }
  return true;
}

function safeRateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return false;
}

function timeoutMs() {
  const n = Number(process.env.UPSTREAM_TIMEOUT_MS);
  return isFinite(n) && n >= 1000 && n <= 25000 ? n : DEFAULT_TIMEOUT_MS;
}

/* Strip vendor hosts/branding from every string in the payload. */
function scrubVendor(value) {
  if (typeof value === 'string') {
    return value
      .replace(/https?:\/\/(?:nt\.)?studybeepro\.site\b[^\s"'<>]*/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*nexttoppers\.com\b[^\s"'<>]*/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*studybeepro\.site\b[^\s"'<>]*/gi, '')
      .replace(/\bnext\s*toppers\b/gi, 'StudiKitEZ')
      .replace(/\bstudybeepro\b/gi, 'StudiKitEZ');
  }
  if (Array.isArray(value)) return value.map(scrubVendor);
  if (value && typeof value === 'object') {
    const out = {};
    Object.keys(value).forEach((k) => { out[k] = scrubVendor(value[k]); });
    return out;
  }
  return value;
}

/* ------------------------------------------------------------------ legacy helpers (nig / mirror fallback) */
function safeRoutes() {
  try {
    if (http && typeof http.mediaRoutes === 'function') {
      const r = http.mediaRoutes();
      if (r && r.nig) return r;
    }
  } catch (e) {
    console.error('[CONTENT] mediaRoutes() threw:', e.message);
  }
  return { nig: 'https://nt.studybeepro.site/api/nig' };
}

function safeMirror() {
  try {
    if (http && typeof http.mirrorNig === 'function') {
      const m = http.mirrorNig();
      if (m) return String(m);
    }
  } catch (e) {
    console.error('[CONTENT] mirrorNig() threw:', e.message);
  }
  return 'https://nt.studybeepro.site';
}

async function tryUrl(url, headers) {
  let result;
  try {
    if (http && typeof http.fetchUpstream === 'function') {
      result = await http.fetchUpstream(url, { headers: headers || BROWSER_HEADERS, timeout: timeoutMs() });
    } else {
      const r = await fetch(url, { headers: headers || BROWSER_HEADERS });
      const text = await r.text();
      let json = null;
      try { json = JSON.parse(text); } catch { /* not json */ }
      result = { ok: r.ok, status: r.status, text, json };
    }
  } catch (e) {
    result = { ok: false, status: 0, text: String(e && e.message), json: null };
  }
  return result;
}

function hostOf(url) {
  try { return new URL(url).origin; } catch { return url; }
}

/* ------------------------------------------------------------------ vendor-signed path */
function b64urlFromBytes(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
function b64urlFromString(str) {
  return b64urlFromBytes(new TextEncoder().encode(str));
}

async function signVendorToken(params, cfg) {
  const now = Math.floor(Date.now() / 1000);
  const payload = {};
  for (const k in params) {
    if (Object.prototype.hasOwnProperty.call(params, k)) payload[k] = String(params[k]);
  }
  payload.iat = now;
  payload.exp = now + (cfg.ttl || DEFAULT_TTL);
  const signingInput =
    b64urlFromString(JSON.stringify({ alg: 'HS256', typ: 'JWT' })) +
    '.' +
    b64urlFromString(JSON.stringify(payload));
  const secret = cfg.secret || DEFAULT_SECRET;
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(signingInput));
  return signingInput + '.' + b64urlFromBytes(new Uint8Array(sig));
}

function firstMatch(html, re) {
  const m = html.match(re);
  return m && m[1] ? String(m[1]).trim() : null;
}

function parseVendorConfig(html) {
  const out = {};
  let secret = firstMatch(html, /HEADER_SIGNING_SECRET\s*[:=]\s*["']([^"']+)["']/);
  if (!secret) secret = firstMatch(html, /HEADER_SIGNING_SECRET\s*[:=]\s*([^\s,;]+)/);
  if (secret) out.secret = secret;
  let headerName = firstMatch(html, /["'](X-[A-Za-z0-9-]*[Tt]oken[A-Za-z0-9-]*)["']/);
  if (!headerName) headerName = firstMatch(html, /(X-Request-Token)/);
  if (headerName) out.headerName = headerName;
  let ttl = firstMatch(html, /exp\s*[:=][^;,\n]*?\+\s*(\d+)/);
  if (!ttl) ttl = firstMatch(html, /expires?[^;,\n]*?\+\s*(\d+)/i);
  if (ttl && Number(ttl) > 0 && Number(ttl) <= 3600) out.ttl = Number(ttl);
  const apiUrl = firstMatch(html, /API_URL\s*[:=]\s*["']([^"']+)["']/);
  const liveUrl = firstMatch(html, /LIVE_API_URL\s*[:=]\s*["']([^"']+)["']/);
  const chosen = apiUrl || liveUrl;
  if (chosen) {
    try {
      const u = new URL(chosen, VENDOR_ORIGIN);
      if (u.origin && u.origin !== 'null') out.origin = u.origin;
      if (u.pathname && u.pathname !== '/') out.apiPath = u.pathname;
    } catch (e) {}
  }
  return out;
}

let vendor = null;
try { vendor = require('../../lib/vendor'); } catch (e) { vendor = null; }

async function loadVendorConfig(force) {
  const now = Date.now();
  if (!force && VENDOR_CONFIG.fetchedAt && now - VENDOR_CONFIG.fetchedAt < CONFIG_TTL_MS) return VENDOR_CONFIG;
  // Prefer the shared self-healing vendor state (KV/Firestore) when it has a
  // discovered (non-placeholder) secret; otherwise fall back to the page scrape.
  if (vendor && typeof vendor.getContentConfig === 'function') {
    try {
      const vc = await vendor.getContentConfig({ force: force });
      if (vc && vc.secret && vc.secret !== DEFAULT_SECRET) {
        VENDOR_CONFIG = {
          origin: vc.origin || VENDOR_ORIGIN,
          apiPath: vc.apiPath || API_PATH,
          secret: vc.secret,
          headerName: vc.headerName || DEFAULT_HEADER,
          ttl: vc.ttl || DEFAULT_TTL,
          source: vc.source || 'vendor',
          fetchedAt: vc.fetchedAt || now,
          error: vc.error || null,
        };
        return VENDOR_CONFIG;
      }
    } catch (e) { console.warn('[VENDOR-CONFIG] shared state unavailable:', e && e.message); }
  }
  if (!force && now < configRetryAt) return VENDOR_CONFIG;
  const cache = typeof caches !== 'undefined' && caches && caches.default ? caches.default : null;
  const cacheReq = new Request(CONFIG_CACHE_KEY, { method: 'GET' });
  try {
    let html = null;
    if (cache) {
      try {
        const hit = await cache.match(cacheReq);
        if (hit) html = await hit.text();
      } catch (e) {}
    }
    if (!html) {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort('timeout'), 5000);
      let resp;
      try {
        resp = await fetch(CONFIG_PAGE_URL, {
          method: 'GET',
          headers: { 'User-Agent': VENDOR_UA, Accept: 'text/html,application/xhtml+xml' },
          signal: ctrl.signal,
          cf: { cacheEverything: true, cacheTtl: 600 },
        });
      } finally {
        clearTimeout(timer);
      }
      if (!resp || !resp.ok) throw new Error('http_' + (resp ? resp.status : 0));
      html = await resp.text();
      if (cache) {
        try {
          await cache.put(cacheReq, new Response(html, { headers: { 'Cache-Control': 'max-age=600' } }));
        } catch (e) {}
      }
    }
    const parsed = parseVendorConfig(html);
    if (!parsed.secret) console.warn('[VENDOR-CONFIG] HEADER_SIGNING_SECRET not found on page; keeping previous secret');
    VENDOR_CONFIG = {
      origin: parsed.origin || VENDOR_CONFIG.origin || VENDOR_ORIGIN,
      apiPath: parsed.apiPath || VENDOR_CONFIG.apiPath || API_PATH,
      secret: parsed.secret || VENDOR_CONFIG.secret || DEFAULT_SECRET,
      headerName: parsed.headerName || VENDOR_CONFIG.headerName || DEFAULT_HEADER,
      ttl: parsed.ttl || VENDOR_CONFIG.ttl || DEFAULT_TTL,
      source: 'page',
      fetchedAt: now,
      error: null,
    };
    if (vendor && typeof vendor.seedContent === 'function' && parsed.secret) {
      try {
        await vendor.seedContent({
          origin: VENDOR_CONFIG.origin, apiPath: VENDOR_CONFIG.apiPath, secret: VENDOR_CONFIG.secret,
          headerName: VENDOR_CONFIG.headerName, ttl: VENDOR_CONFIG.ttl,
        });
      } catch (e) { /* best effort */ }
    }
    return VENDOR_CONFIG;
  } catch (e) {
    const msg = String((e && e.message) || e);
    console.warn('[VENDOR-CONFIG] load failed (' + msg + '); keeping ' + VENDOR_CONFIG.source + ' config');
    configRetryAt = now + CONFIG_RETRY_MS;
    VENDOR_CONFIG = Object.assign({}, VENDOR_CONFIG, { error: msg });
    return VENDOR_CONFIG;
  }
}

function buildUrl(p) {
  const cfg = VENDOR_CONFIG;
  const u = new URL(cfg.apiPath || API_PATH, cfg.origin || VENDOR_ORIGIN);
  const action = p.action || 'content';
  u.searchParams.set('action', action);
  u.searchParams.set('course_id', String(p.courseId));
  if (p.tabId !== undefined && p.tabId !== null && p.tabId !== '') u.searchParams.set('tab_id', String(p.tabId));
  if (action === 'content') {
    u.searchParams.set('folder_id', String(p.folderId == null ? 0 : p.folderId));
    u.searchParams.set('page', String(p.page == null ? 1 : p.page));
    u.searchParams.set('limit', String(p.limit == null ? DEFAULT_LIMIT : p.limit));
  }
  return u.toString();
}

function pickArray(json) {
  if (!json) return null;
  if (Array.isArray(json)) return json;
  const keys = ['data', 'content', 'result', 'items', 'lessons', 'list', 'tabs', 'folders'];
  for (let i = 0; i < keys.length; i++) {
    if (Array.isArray(json[keys[i]])) return json[keys[i]];
  }
  if (json.data && typeof json.data === 'object') {
    for (let j = 0; j < keys.length; j++) {
      if (Array.isArray(json.data[keys[j]])) return json.data[keys[j]];
    }
  }
  return null;
}

async function vendorHeaders(courseId, url) {
  const cfg = await loadVendorConfig(false);
  const headers = {
    'User-Agent': VENDOR_UA,
    Accept: 'application/json, text/plain, */*',
    Referer: cfg.origin + '/content.html?course_id=' + encodeURIComponent(courseId),
    Origin: cfg.origin,
  };
  const params = {};
  try {
    const u = new URL(url);
    u.searchParams.forEach((v, k) => { params[k] = v; });
  } catch (e) {}
  try {
    headers[cfg.headerName || DEFAULT_HEADER] = await signVendorToken(params, cfg);
  } catch (e) {
    console.warn('[CONTENT] token signing failed: ' + String((e && e.message) || e));
  }
  return headers;
}

async function vendorGet(url, courseId, signal) {
  const started = Date.now();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort('timeout'), timeoutMs());
  const onAbort = () => controller.abort('budget');
  if (signal) signal.addEventListener('abort', onAbort, { once: true });
  let tokenSent = false;
  try {
    const headers = await vendorHeaders(courseId, url);
    tokenSent = !!(headers[VENDOR_CONFIG.headerName || DEFAULT_HEADER] || headers[DEFAULT_HEADER]);
    const r = await fetch(url, {
      method: 'GET',
      headers,
      redirect: 'follow',
      signal: controller.signal,
      cf: { cacheEverything: true, cacheTtl: 60 },
    });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch (e) {}
    return { ok: r.ok, status: r.status, json, text, ms: Date.now() - started, tokenSent };
  } catch (e) {
    return { ok: false, status: controller.signal.aborted ? 504 : 0, json: null, text: String((e && e.message) || e), ms: Date.now() - started, tokenSent };
  } finally {
    clearTimeout(timer);
    if (signal) signal.removeEventListener('abort', onAbort);
  }
}

async function vendorGetWithRetry(url, courseId, signal) {
  let res = await vendorGet(url, courseId, signal);
  const retryable = !res.ok && (res.status === 0 || res.status === 429 || res.status >= 500);
  if (retryable) {
    await new Promise((r) => setTimeout(r, 250));
    const second = await vendorGet(url, courseId, signal);
    if (second.ok || second.status < res.status) res = second;
  }
  return res;
}

async function resolveTabIds(courseId, signal) {
  const url = buildUrl({ action: 'overview', courseId });
  const res = await vendorGetWithRetry(url, courseId, signal);
  const arr = pickArray(res.json);
  if (!arr) {
    return { ids: [], tabs: [], status: res.status, error: res.json ? 'unexpected_shape' : 'http_' + res.status, raw: String(res.text || '').slice(0, 400) };
  }
  const tabs = [];
  for (let i = 0; i < arr.length; i++) {
    const t = arr[i];
    if (!t || typeof t !== 'object') continue;
    const id = t.tab_id !== undefined ? t.tab_id : (t.tabId !== undefined ? t.tabId : (t.tabID !== undefined ? t.tabID : t.id));
    if (id === undefined || id === null || String(id) === '') continue;
    tabs.push({ id: String(id), title: String(t.title || t.name || '').trim() });
  }
  let preferred = null;
  for (let j = 0; j < tabs.length; j++) {
    if (tabs[j].title.toLowerCase() === 'content') { preferred = tabs[j]; break; }
  }
  const ids = preferred ? [preferred.id] : tabs.map((x) => x.id);
  return { ids, tabs, status: res.status, error: ids.length ? null : 'no_tabs', raw: '' };
}

function dedupe(items) {
  const seen = {};
  const out = [];
  for (let i = 0; i < items.length; i++) {
    const it = items[i];
    const id = it && (it.id !== undefined ? it.id : (it.content_id !== undefined ? it.content_id : (it.lesson_id !== undefined ? it.lesson_id : it.folder_id)));
    if (id === undefined || id === null) { out.push(it); continue; }
    const k = String(id);
    if (seen[k]) continue;
    seen[k] = 1;
    out.push(it);
  }
  return out;
}

async function fetchPageSet(courseId, tabId, folderId, limit, signal, deadline) {
  const collected = [];
  let lastStatus = null;
  let lastError = null;
  let lastRaw = '';
  let tokenSent = false;
  for (let page = 1; page <= MAX_PAGES; page++) {
    if (Date.now() > deadline) { lastError = lastError || 'budget'; break; }
    const url = buildUrl({ action: 'content', courseId, tabId, folderId, page, limit });
    const res = await vendorGetWithRetry(url, courseId, signal);
    lastStatus = res.status;
    if (res.tokenSent) tokenSent = true;
    lastRaw = String(res.text || '').slice(0, 400);
    if (!res.ok) { lastError = 'http_' + res.status; break; }
    const arr = pickArray(res.json);
    if (!arr) { lastError = 'unexpected_shape'; break; }
    for (let i = 0; i < arr.length; i++) collected.push(arr[i]);
    if (arr.length < limit) break;
  }
  return { items: collected, status: lastStatus, error: lastError, raw: lastRaw, tokenSent };
}

/* Legacy nig/mirror path (unchanged behaviour, vendor-scrubbed output). */
async function loadLegacy(courseId, folderId) {
  const timestamp = Date.now();
  const routes = safeRoutes();
  const mirrorBase = safeMirror().replace(/\/$/, '');
  const primaryHost = hostOf(routes.nig);
  const candidates = [
    `${mirrorBase}/?content=${courseId}&folder=${folderId}&_t=${timestamp}`,
    `${mirrorBase}/api/nt?content=${courseId}&folder=${folderId}&_t=${timestamp}`,
    `${primaryHost}/api/nt?content=${courseId}&folder=${folderId}&_t=${timestamp}`,
    `${routes.nig}?content=${courseId}&folder=${folderId}&_t=${timestamp}`,
  ];
  for (const url of candidates) {
    const result = await tryUrl(url);
    if (result.ok && result.json && result.json.success) {
      const data = Array.isArray(result.json.data) ? result.json.data : [];
      return { data: scrubVendor(data), source: result.json.source || 'proxy', status: result.status, error: null, candidates };
    }
  }
  return { data: [], source: 'proxy', status: null, error: 'legacy_failed', candidates };
}

async function loadContent(courseId, tabId, folderId, limit, deadline) {
  const controller = new AbortController();
  const budgetTimer = setTimeout(() => controller.abort('budget'), TOTAL_BUDGET_MS);
  try {
    if (tabId !== undefined && tabId !== null && tabId !== '') {
      const r0 = await fetchPageSet(courseId, tabId, folderId, limit, controller.signal, deadline);
      return { data: dedupe(r0.items), tabs: [String(tabId)], status: r0.status, error: r0.error, raw: r0.raw, tokenSent: r0.tokenSent, via: 'signed' };
    }
    const disc = await resolveTabIds(courseId, controller.signal);
    const allIds = disc.tabs.map((x) => x.id);
    let lastStatus = disc.status;
    let lastError = disc.error;
    let lastRaw = disc.raw;
    let tokenSent = false;
    for (let i = 0; i < disc.ids.length; i++) {
      if (Date.now() > deadline) { lastError = lastError || 'budget'; break; }
      const r = await fetchPageSet(courseId, disc.ids[i], folderId, limit, controller.signal, deadline);
      if (r.status != null) lastStatus = r.status;
      if (r.tokenSent) tokenSent = true;
      if (r.error) lastError = lastError || r.error;
      if (r.raw) lastRaw = r.raw;
      if (r.items.length) {
        return { data: dedupe(r.items), tabs: allIds.length ? allIds : [disc.ids[i]], status: r.status, error: null, raw: r.raw, tokenSent, via: 'signed' };
      }
    }
    // Signed path produced nothing: fall back to legacy candidates.
    const legacy = await loadLegacy(courseId, folderId);
    if (legacy.data.length) {
      return { data: legacy.data, tabs: allIds, status: legacy.status, error: null, raw: '', tokenSent, via: 'legacy', source: legacy.source, candidates: legacy.candidates };
    }
    return { data: [], tabs: allIds, status: lastStatus, error: lastError || 'no_tabs', raw: lastRaw, tokenSent, via: 'signed', candidates: legacy.candidates };
  } finally {
    clearTimeout(budgetTimer);
  }
}

function isDigits(s) {
  if (!s) return false;
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    if (c < 48 || c > 57) return false;
  }
  return true;
}
function digits(v, maxLen) {
  const s = String(v == null ? '' : v);
  return isDigits(s) && s.length <= (maxLen || 12) ? s : null;
}
function maskSecret(s) {
  s = String(s || '');
  if (!s) return '';
  if (s.length <= 8) return '****';
  return s.slice(0, 3) + '****' + s.slice(-2) + ' (len ' + s.length + ')';
}

/* Is the caller an admin? Used only to gate ?debug=1 diagnostics. */
async function isAdminRequest(req) {
  try {
    const verify = require('../../lib/verify');
    if (verify && typeof verify.requireAdmin === 'function') { await verify.requireAdmin(req); return true; }
  } catch { /* not admin */ }
  return false;
}

async function handler(req, res) {
  if (req.method === 'OPTIONS') return safeOptions(req, res);
  if (!safeMethod(req, res, ['GET'])) return;
  if (!safeRateLimit(req, res, 'content', 120, 60000)) return;
  const started = Date.now();
  try {
    const q = req.query || {};
    const courseId = digits(q.content != null ? q.content : (q.course_id != null ? q.course_id : q.courseId));
    if (!courseId) return safeJson(req, res, 400, { success: false, error: 'Invalid or missing content ID' });
    const folderId = digits(q.folder != null ? q.folder : (q.folder_id != null ? q.folder_id : q.folderId)) || '0';
    const rawTab = q.tab != null ? q.tab : (q.tab_id != null ? q.tab_id : q.tabId);
    const tabId = (rawTab === undefined || rawTab === null || rawTab === '') ? null : digits(rawTab);
    let limit = Number(digits(q.limit) || DEFAULT_LIMIT);
    if (!isFinite(limit) || limit < 1) limit = DEFAULT_LIMIT;
    if (limit > MAX_LIMIT) limit = MAX_LIMIT;
    const wantsRefresh = String(q.refresh || '') === '1';
    const wantsDebug = String(q.debug || '') === '1';

    if (wantsDebug && !(await isAdminRequest(req))) {
      return safeJson(req, res, 403, { success: false, error: 'Debug requires admin' });
    }

    const key = courseId + ':' + (tabId === null ? '*' : tabId) + ':' + folderId + ':' + limit;
    const now = Date.now();
    const cached = MEM.get(key);
    if (!wantsRefresh && cached && cached.freshUntil > now) {
      const cb = cached.body;
      return safeJson(req, res, 200, { success: true, data: cb.data, count: cb.count, tabs: cb.tabs, source: cb.source, page: 1, limit, has_more: cb.has_more, cache: 'hit' }, {
        'Cache-Control': 'public, max-age=60, s-maxage=60, stale-while-revalidate=600',
        'X-Cache': 'HIT',
        'Server-Timing': 'content;dur=0;desc="mem-hit"',
      });
    }

    let work = INFLIGHT.get(key);
    if (!work || wantsRefresh) {
      const deadline = Date.now() + TOTAL_BUDGET_MS;
      work = loadContent(courseId, tabId, folderId, limit, deadline);
      INFLIGHT.set(key, work);
      (function (w, k) {
        w.then(() => { if (INFLIGHT.get(k) === w) INFLIGHT.delete(k); }, () => { if (INFLIGHT.get(k) === w) INFLIGHT.delete(k); });
      })(work, key);
    }
    let result;
    try { result = await work; }
    catch (e) { result = { data: [], tabs: [], status: null, error: String((e && e.message) || e), raw: '', tokenSent: false, via: 'signed' }; }

    const succeeded = result.data.length > 0 || !result.error;
    if (succeeded) {
      const cleanData = scrubVendor(result.data);
      const body = {
        success: true,
        data: cleanData,
        count: cleanData.length,
        tabs: result.tabs,
        source: result.source || 'vendor',
        page: 1,
        limit,
        has_more: cleanData.length >= limit,
      };
      MEM.set(key, { freshUntil: now + FRESH_MS, staleUntil: now + STALE_MS, body });
      if (MEM.size > 500) {
        const oldest = MEM.keys().next().value;
        MEM.delete(oldest);
      }
      return safeJson(req, res, 200, Object.assign({}, body, { cache: 'miss' }), {
        'Cache-Control': 'public, max-age=60, s-maxage=60, stale-while-revalidate=600',
        'X-Cache': 'MISS',
        'Server-Timing': 'content;dur=' + (Date.now() - started),
      });
    }

    if (cached && cached.staleUntil > now) {
      console.warn('[CONTENT] vendor failed (' + result.error + '); serving stale for ' + key);
      const sb = cached.body;
      return safeJson(req, res, 200, { success: true, data: sb.data, count: sb.count, tabs: sb.tabs, source: 'cache', page: 1, limit, has_more: false, cache: 'stale' }, {
        'Cache-Control': 'public, max-age=30, s-maxage=60',
        'X-Cache': 'STALE',
        'Server-Timing': 'content;dur=' + (Date.now() - started) + ';desc="stale"',
      });
    }

    if (vendor && typeof vendor.noteDrift === 'function') vendor.noteDrift(req.ctx);
    console.error('[CONTENT] FAILED course=' + courseId + ' tab=' + (tabId === null ? '*' : tabId) + ' folder=' + folderId + ' status=' + result.status + ' error=' + result.error + ' token=' + (result.tokenSent ? 'sent' : 'none') + ' via=' + result.via + ' ms=' + (Date.now() - started) + ' raw=' + String(result.raw || '').slice(0, 300));
    const errBody = { success: false, error: 'Content provider temporarily unavailable. Please try again later.' };
    if (wantsDebug) {
      errBody.debug = {
        vendor_status: result.status,
        error: result.error,
        token_sent: !!result.tokenSent,
        via: result.via || null,
        config_source: VENDOR_CONFIG.source,
        tabs: result.tabs,
        candidates: result.candidates || [],
        raw: String(result.raw || '').slice(0, 400),
      };
    }
    return safeJson(req, res, 502, errBody, {
      'Cache-Control': 'no-store',
      'Server-Timing': 'content;dur=' + (Date.now() - started),
    });
  } catch (err) {
    console.error('[CONTENT] CRITICAL:', err && err.message, err && err.stack);
    return safeJson(req, res, 500, { success: false, error: 'Internal server error' });
  }
}

async function diagHandler(req, res) {
  if (req.method === 'OPTIONS') return safeOptions(req, res);
  if (!safeMethod(req, res, ['GET'])) return;
  if (!(await isAdminRequest(req))) return safeJson(req, res, 403, { success: false, error: 'Admin access required' });
  const started = Date.now();
  try {
    const q = req.query || {};
    const courseId = digits(q.course_id != null ? q.course_id : (q.content != null ? q.content : q.courseId)) || '264';
    const cfg = await loadVendorConfig(String(q.refresh || '') === '1');
    const controller = new AbortController();
    const deadline = Date.now() + TOTAL_BUDGET_MS;
    const disc = await resolveTabIds(courseId, controller.signal);
    const out = {
      success: true,
      config: {
        source: cfg.source,
        origin: cfg.origin,
        apiPath: cfg.apiPath,
        headerName: cfg.headerName,
        ttl: cfg.ttl,
        secretAgeSeconds: cfg.fetchedAt ? Math.floor((Date.now() - cfg.fetchedAt) / 1000) : null,
        secretHint: maskSecret(cfg.secret),
        lastError: cfg.error || null,
      },
      course_id: courseId,
      overview: { status: disc.status, error: disc.error, tabs: disc.tabs, selected: disc.ids },
      content: null,
      ms: 0,
    };
    if (disc.ids.length) {
      const r = await fetchPageSet(courseId, disc.ids[0], 0, 10, controller.signal, deadline);
      out.content = { tab_id: disc.ids[0], status: r.status, error: r.error, items: r.items.length, tokenSent: r.tokenSent, raw: String(r.raw || '').slice(0, 200) };
    }
    out.ms = Date.now() - started;
    return safeJson(req, res, 200, out, { 'Cache-Control': 'no-store' });
  } catch (e) {
    return safeJson(req, res, 500, { success: false, error: String((e && e.message) || e) });
  }
}

async function vendorGetOverview(courseId) {
  const url = buildUrl({ action: 'overview', courseId });
  return vendorGetWithRetry(url, courseId, undefined);
}

module.exports = handler;
module.exports.diag = diagHandler;
module.exports.vendorGetOverview = vendorGetOverview;
