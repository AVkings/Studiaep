'use strict';
/* lib/vendor.js — self-healing vendor adapter.
   Single source of truth for everything vendor-controlled: origin, api path,
   signing secret/header, ttl, player/play endpoint, AES key + stream salt.
   State lives in KV (binding VENDOR_STATE) when available, else Firestore
   vendor_state/current, else memory. Discovery scrapes vendor pages+scripts
   (allowlisted origin only), validates candidates with real probes, and
   promotes per-capability (content / play) only when probes pass. Last-good
   config is always retained for rollback. Secrets are NEVER returned to
   clients; diagnostics expose only fingerprints/masks. */

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const UA = 'Mozilla/5.0 (Linux; Android 14; CPH2381 Build/UKQ1.230924.001; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/159.0.8154.58 Mobile Safari/537.36';
const KV_KEY = 'vendor_config_v1';
const VENDOR_SITE_ORIGIN = 'https://nt.studybeepro.cc';
const VENDOR_API_ORIGIN = 'https://api.studybeepro.cc';
const LEGACY_SITE_ORIGIN = 'https://nt.studybeepro.site';
const DEFAULT_SIGNING_SECRET = 'change-this-secret-key-before-deploy';
const MEM_TTL_MS = 30000;
const WATCH_THROTTLE_MS = 12 * 60 * 1000;

function defaultConfig() {
  return {
    version: 1,
    updatedAt: 0,
    source: 'seed',
    content: {
      origin: VENDOR_API_ORIGIN,
      apiPath: '/ntapi.php',
      secret: process.env.VENDOR_SIGNING_SECRET || DEFAULT_SIGNING_SECRET,
      headerName: 'X-Request-Token',
      ttl: 120,
      contentPage: '/content.html',
      pageOrigin: VENDOR_SITE_ORIGIN,
    },
    play: {
      origin: VENDOR_API_ORIGIN,
      path: '/ntplay.php',
      aesKey: 'St#dyB33R3spK3y!',
      aesCipher: 'AES-CBC',
      ivLength: 16,
      payloadKey: 'd',
      streamHeader: 'X-Stream-Token',
      streamSalt: 'St#dyB33HdrS@lt!99',
      playerPage: '/player.html',
      pageOrigin: VENDOR_SITE_ORIGIN,
    },
    status: 'seed',
    lastProbe: null,
    lastWatchAt: 0,
    lastGood: null,
  };
}

let kv = null;
let memCache = null; // {at, state}
let inflightLoad = null;
let inflightWatch = null;

function setKV(binding) { if (binding && typeof binding.get === 'function') kv = binding; }
function bindFromEnv(env) { try { if (env && env.VENDOR_STATE) setKV(env.VENDOR_STATE); } catch {} }

function normalizeOrigin(u) {
  return String(u || '').trim().replace(/\/+$/, '')
    .replace(/^https?:\/\/(?:nt\.)?studybeepro\.site$/i, VENDOR_SITE_ORIGIN)
    .replace(/^https?:\/\/nt\.studybeepro\.cc$/i, VENDOR_API_ORIGIN);
}
function allowedOrigins() {
  const list = new Set();
  const add = (u) => {
    if (!u) return;
    try { const x = new URL(normalizeOrigin(u)); if (x.protocol === 'https:') list.add(x.origin); } catch {}
  };
  add(process.env.VENDOR_API_ORIGIN || process.env.VENDOR_ORIGIN);
  add(VENDOR_API_ORIGIN);
  add(VENDOR_SITE_ORIGIN);
  return list;
}
function pageOrigins() {
  const list = new Set();
  const add = (u) => { try { const x = new URL(normalizeOrigin(u)); if (x.protocol === 'https:') list.add(x.origin); } catch {} };
  add(process.env.VENDOR_SITE_ORIGIN);
  add(VENDOR_SITE_ORIGIN);
  return list;
}
function isAllowedVendorUrl(u) {
  try { return allowedOrigins().has(new URL(u).origin); } catch { return false; }
}

/* ---------------- crypto helpers ---------------- */
function b64urlBytes(bytes) {
  let bin = '';
  for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
  const std = typeof btoa === 'function' ? btoa(bin) : Buffer.from(bytes).toString('base64');
  return std.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
function b64urlStr(s) { return b64urlBytes(new TextEncoder().encode(s)); }
async function sha256Hex(text) {
  try {
    const subtle = (typeof crypto !== 'undefined' && crypto.subtle) || (globalThis.crypto && globalThis.crypto.subtle);
    if (subtle) {
      const buf = await subtle.digest('SHA-256', new TextEncoder().encode(String(text)));
      return Array.from(new Uint8Array(buf)).map((b) => b.toString(16).padStart(2, '0')).join('');
    }
  } catch {}
  try { return require('crypto').createHash('sha256').update(String(text)).digest('hex'); } catch { return ''; }
}
async function fingerprint(cfg) {
  const core = JSON.stringify({ c: cfg.content, p: cfg.play });
  return (await sha256Hex(core)).slice(0, 16);
}
function mask(s) {
  s = String(s || '');
  if (!s) return '';
  if (s.length <= 8) return '****';
  return s.slice(0, 3) + '****' + s.slice(-2) + ' (len ' + s.length + ')';
}

async function signToken(params, contentCfg) {
  const now = Math.floor(Date.now() / 1000);
  const payload = {};
  for (const k in params) payload[k] = String(params[k]);
  payload.iat = now;
  payload.exp = now + (contentCfg.ttl || 120);
  const input = b64urlStr(JSON.stringify({ alg: 'HS256', typ: 'JWT' })) + '.' + b64urlStr(JSON.stringify(payload));
  const enc = new TextEncoder();
  const subtle = (typeof crypto !== 'undefined' && crypto.subtle) || globalThis.crypto.subtle;
  const key = await subtle.importKey('raw', enc.encode(contentCfg.secret || ''), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await subtle.sign('HMAC', key, enc.encode(input));
  return input + '.' + b64urlBytes(new Uint8Array(sig));
}
async function buildStreamToken(courseId, contentId, salt) {
  const enc = new TextEncoder();
  const header = b64urlStr(JSON.stringify({ alg: 'HS256', typ: 'JWT' }));
  const payload = b64urlStr(JSON.stringify({ course_id: String(courseId), content_id: String(contentId), iat: Math.floor(Date.now() / 1000) }));
  const input = header + '.' + payload;
  const subtle = (typeof crypto !== 'undefined' && crypto.subtle) || globalThis.crypto.subtle;
  const key = await subtle.importKey('raw', enc.encode(salt || ''), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await subtle.sign('HMAC', key, enc.encode(input));
  return input + '.' + b64urlBytes(new Uint8Array(sig));
}
function base64ToBytes(b64) {
  const clean = String(b64 || '').replace(/\s+/g, '');
  if (typeof atob === 'function') {
    const bin = atob(clean);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }
  return Uint8Array.from(Buffer.from(clean, 'base64'));
}
async function decryptPayload(json, playCfg) {
  const keyField = (playCfg && playCfg.payloadKey) || 'd';
  if (!json || typeof json[keyField] !== 'string') return json;
  const packed = base64ToBytes(json[keyField]);
  const ivLen = Number(playCfg.ivLength) || 16;
  if (packed.length <= ivLen) throw new Error('Invalid encrypted payload');
  const iv = packed.slice(0, ivLen);
  const cipher = packed.slice(ivLen);
  const subtle = (typeof crypto !== 'undefined' && crypto.subtle) || globalThis.crypto.subtle;
  const keyStr = String(playCfg.aesKey || '');
  if (![16, 24, 32].includes(keyStr.length)) throw new Error('AES key length unsupported');
  const key = await subtle.importKey('raw', new TextEncoder().encode(keyStr), { name: playCfg.aesCipher || 'AES-CBC' }, false, ['decrypt']);
  const plain = await subtle.decrypt({ name: playCfg.aesCipher || 'AES-CBC', iv }, key, cipher);
  return JSON.parse(new TextDecoder().decode(plain));
}
function findUrl(obj, depth) {
  if (!obj || depth > 6) return null;
  if (typeof obj === 'string') return /^https?:\/\//i.test(obj) ? obj : null;
  if (Array.isArray(obj)) { for (const it of obj) { const u = findUrl(it, depth + 1); if (u) return u; } return null; }
  if (typeof obj === 'object') {
    for (const k of ['file_url', 'download_url', 'm3u8_url', 'stream_url', 'url', 'link']) {
      if (typeof obj[k] === 'string' && obj[k].length > 8) return obj[k];
      if (obj[k] && typeof obj[k] === 'object') { const u = findUrl(obj[k], depth + 1); if (u) return u; }
    }
    for (const k in obj) { const u = findUrl(obj[k], depth + 1); if (u) return u; }
  }
  return null;
}

/* ---------------- storage ---------------- */
function fsStr(fields) { return fields && fields.configJson && fields.configJson.stringValue; }
async function readState() {
  const now = Date.now();
  if (memCache && now - memCache.at < MEM_TTL_MS) return memCache.state;
  if (inflightLoad) return inflightLoad;
  inflightLoad = (async () => {
    let state = null;
    try {
      if (kv) {
        const raw = await kv.get(KV_KEY);
        if (raw) state = JSON.parse(raw);
      } else if (firestore) {
        const doc = await firestore.getDocument('vendor_state', 'current').catch(() => null);
        const raw = fsStr(doc && doc.fields);
        if (raw) state = JSON.parse(raw);
      }
    } catch (e) { console.warn('[VENDOR] state read failed:', e && e.message); }
    if (!state || !state.content || !state.play) state = defaultConfig();
    /* Vendor moved its pages to nt.studybeepro.cc and its API to
       api.studybeepro.cc (ntapi/ntplay/ntlive). Migrate persisted KV/Firestore
       state once so cached origins/paths self-heal on deploy. */
    let migrated = false;
    const apiLeaf = (p) => String(p || '').replace(/^\/+/, '').toLowerCase();
    if (state.content) {
      if (!state.content.origin || /studybeepro\.(?:site|cc)$/i.test(String(state.content.origin).replace(/^https?:\/\//, '')) || /^https?:\/\/nt\.studybeepro\.cc$/i.test(state.content.origin)) {
        if (state.content.origin !== VENDOR_API_ORIGIN) { state.content.origin = VENDOR_API_ORIGIN; migrated = true; }
      }
      const apiLeafNow = apiLeaf(state.content.apiPath);
      const legacyApi = !apiLeafNow || ['api.php', 'api/nig', 'api/nt'].includes(apiLeafNow);
      if (legacyApi) {
        if (state.content.apiPath !== '/ntapi.php') { state.content.apiPath = '/ntapi.php'; migrated = true; }
        // The new site ships the same placeholder signing secret in content.html.
        if (state.content.secret !== DEFAULT_SIGNING_SECRET) { state.content.secret = DEFAULT_SIGNING_SECRET; migrated = true; }
      }
      if (state.content.pageOrigin !== VENDOR_SITE_ORIGIN) { state.content.pageOrigin = VENDOR_SITE_ORIGIN; migrated = true; }
      if (!state.content.secret) { state.content.secret = DEFAULT_SIGNING_SECRET; migrated = true; }
    }
    if (state.play) {
      if (!state.play.origin || /studybeepro\.(?:site|cc)$/i.test(String(state.play.origin).replace(/^https?:\/\//, '')) || /^https?:\/\/nt\.studybeepro\.cc$/i.test(state.play.origin)) {
        if (state.play.origin !== VENDOR_API_ORIGIN) { state.play.origin = VENDOR_API_ORIGIN; migrated = true; }
      }
      const playLeaf = apiLeaf(state.play.path);
      if (!playLeaf || ['mj.php', 'mjx.php', 'api/play'].includes(playLeaf)) {
        if (state.play.path !== '/ntplay.php') { state.play.path = '/ntplay.php'; migrated = true; }
      }
      if (state.play.playerPage !== '/player.html') { state.play.playerPage = '/player.html'; migrated = true; }
      if (state.play.pageOrigin !== VENDOR_SITE_ORIGIN) { state.play.pageOrigin = VENDOR_SITE_ORIGIN; migrated = true; }
    }
    memCache = { at: Date.now(), state };
    if (migrated) { try { await writeState(state); } catch {} }
    return state;
  })();
  try { return await inflightLoad; } finally { inflightLoad = null; }
}
async function writeState(state) {
  memCache = { at: Date.now(), state };
  try {
    if (kv) { await kv.put(KV_KEY, JSON.stringify(state)); return true; }
    if (firestore) {
      const fp = await fingerprint(state);
      const fields = {
        configJson: { stringValue: JSON.stringify(state) },
        fingerprint: { stringValue: fp },
        version: { integerValue: String(state.version || 1) },
        updatedAt: { integerValue: String(state.updatedAt || Date.now()) },
        status: { stringValue: String(state.status || '') },
      };
      await firestore.patchDocument('vendor_state', 'current', fields, ['configJson', 'fingerprint', 'version', 'updatedAt', 'status']);
      return true;
    }
  } catch (e) { console.warn('[VENDOR] state write failed:', e && e.message); }
  return false;
}
async function recordEvent(kind, detail) {
  try {
    if (!firestore) return;
    const id = Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 8);
    await firestore.patchDocumentPath('vendor_state_events/' + id, {
      kind: { stringValue: String(kind).slice(0, 40) },
      at: { integerValue: String(Date.now()) },
      detail: { stringValue: JSON.stringify(detail || {}).slice(0, 1500) },
    });
  } catch {}
}

/* ---------------- discovery ---------------- */
function firstMatch(text, re) { const m = text.match(re); return m && m[1] ? String(m[1]).trim() : null; }
function quotedNear(text, anchorRe, lenMin, lenMax) {
  const out = [];
  const spans = [];
  let m;
  const re = new RegExp(anchorRe, 'gi');
  while ((m = re.exec(text)) && spans.length < 12) spans.push([Math.max(0, m.index - 500), Math.min(text.length, m.index + 900)]);
  for (const [a, b] of spans) {
    const chunk = text.slice(a, b);
    const qre = /["'`]([^"'`\n]{6,80})["'`]/g;
    let q;
    while ((q = qre.exec(chunk))) {
      const v = q[1];
      if (v.length >= lenMin && v.length <= lenMax && !/[<>\s]{2,}/.test(v) && !/^[a-z0-9_-]+\.(js|css|html|php|png|jpg|svg|woff2?)$/i.test(v) && !/^https?:\/\//i.test(v)) {
        if (!out.includes(v)) out.push(v);
      }
    }
  }
  return out;
}
function parseDiscovery(pages) {
  const cand = { content: {}, play: {}, playKeys: [], streamSalts: [], playPaths: [], apiPaths: [] };
  const texts = (pages || []).map((p) => String((p && p.text) || ''));
  const joined = texts.join('\n;\n');
  let secret = firstMatch(joined, /HEADER_SIGNING_SECRET\s*[:=]\s*["']([^"']+)["']/) || firstMatch(joined, /HEADER_SIGNING_SECRET\s*[:=]\s*([^\s,;]+)/);
  if (secret) cand.content.secret = secret.replace(/["',;]+$/, '');
  const headerNames = [...joined.matchAll(/["'](X-[A-Za-z0-9-]*[Tt]oken[A-Za-z0-9-]*)["']/g)].map((x) => x[1]);
  if (headerNames.length) cand.content.headerName = headerNames.find((h) => /request/i.test(h)) || headerNames[0];
  const streamHeaders = [...joined.matchAll(/["'](X-[A-Za-z0-9-]*[Ss]tream[A-Za-z0-9-]*)["']/g)].map((x) => x[1]);
  if (streamHeaders.length) cand.play.streamHeader = streamHeaders[0];
  let ttl = firstMatch(joined, /exp\s*[:=][^;,\n]*?\+\s*(\d+)/) || firstMatch(joined, /expires?[^;,\n]*?\+\s*(\d+)/i);
  if (ttl && Number(ttl) > 0 && Number(ttl) <= 3600) cand.content.ttl = Number(ttl);
  for (const mm of joined.matchAll(/["']((?:\/[A-Za-z0-9_.\/-]*?\.php))["'`]/g)) {
    const p = mm[1];
    if (/mjx|mj\.php|play/i.test(p) && !cand.playPaths.includes(p)) cand.playPaths.push(p);
    if (/api\.php/i.test(p) && !cand.apiPaths.includes(p)) cand.apiPaths.push(p);
  }
  for (const mm of joined.matchAll(/\b([A-Za-z0-9_\/.-]*(?:mjx\.php|mj\.php))\b/g)) {
    const p = mm[1].startsWith('/') ? mm[1] : '/' + mm[1].split('/').pop();
    if (!cand.playPaths.includes(p)) cand.playPaths.push(p);
  }
  if (!cand.playPaths.length) cand.playPaths = ['/ntplay.php'];
  // AES key candidates: quoted 16/24/32-char strings near crypto anchors.
  const keyCands = quotedNear(joined, '(AES|decrypt|CryptoJS|mjx|cipher)', 16, 32).filter((v) => [16, 24, 32].includes(v.length) && /^[\x21-\x7e]+$/.test(v));
  const keyAssign = firstMatch(joined, /(?:AES_KEY|MJX_KEY|decryptKey|ENCRYPTION_KEY)\s*[:=]\s*["']([^"']{12,40})["']/i);
  if (keyAssign) keyCands.unshift(keyAssign);
  cand.playKeys = [...new Set(keyCands)].filter((v) => /[#!@$%^&*0-9]/.test(v) && !/\s/.test(v)).slice(0, 10);
  // Stream salt candidates near HMAC signing anchors.
  let salts = quotedNear(joined, '(HMAC|signToken|X-Stream-Token|streamSalt|salt)', 12, 40);
  const saltAssign = firstMatch(joined, /(?:SALT|streamSalt)\s*[:=]\s*["']([^"']{8,60})["']/i);
  if (saltAssign) salts.unshift(saltAssign);
  salts = salts.filter((v) => !/\s/.test(v) && /[#@!0-9]/.test(v) && !/^(GET|POST|application|text\/)/i.test(v));
  cand.streamSalts = [...new Set(salts)].slice(0, 10);
  // page paths
  const contentPage = firstMatch(joined, /["']([^"']*content\.html[^"']*)["']/);
  if (contentPage) cand.content.contentPage = contentPage.startsWith('/') ? contentPage.split('?')[0] : '/' + contentPage.split('/').pop().split('?')[0];
  const playerPage = firstMatch(joined, /["']([^"']*player\.html[^"']*)["']/);
  if (playerPage) cand.play.playerPage = playerPage.startsWith('/') ? playerPage.split('?')[0] : '/player.html';
  const apiUrl = firstMatch(joined, /(?:API_URL|LIVE_API_URL)\s*[:=]\s*["']([^"']+)["']/);
  if (apiUrl) {
    try {
      const u = new URL(apiUrl, VENDOR_API_ORIGIN);
      if (isAllowedVendorUrl(u.origin + '/')) { cand.content.origin = u.origin; if (u.pathname !== '/') cand.content.apiPath = u.pathname; }
    } catch {}
  }
  if (cand.apiPaths.length) cand.content.apiPath = cand.apiPaths[0];
  return cand;
}

async function fetchText(url, timeoutMs, headers) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort('timeout'), timeoutMs || 8000);
  try {
    const merged = Object.assign({ 'User-Agent': UA, Accept: 'text/html,application/xhtml+xml,text/javascript,*/*' }, headers || {});
    const r = await fetch(url, { headers: merged, signal: ctrl.signal, redirect: 'follow' });
    const text = await r.text();
    return { ok: r.ok, status: r.status, text: text.slice(0, 600000), finalUrl: r.url || url };
  } catch (e) {
    return { ok: false, status: 0, text: '', error: String((e && e.message) || e) };
  } finally { clearTimeout(t); }
}

async function discover() {
  const state = await readState();
  const origins = allowedOrigins();
  const pages = [];
  const seen = new Set();
  const queue = [];
  for (const origin of pageOrigins()) {
    queue.push(origin + (state.content.contentPage || '/content.html'));
    queue.push(origin + (state.play.playerPage || '/player.html'));
  }
  let scripts = 0;
  while (queue.length && pages.length < 9) {
    const url = queue.shift();
    if (seen.has(url) || !isAllowedVendorUrl(url)) continue;
    seen.add(url);
    const page = await fetchText(url);
    if (!page.text) continue;
    pages.push({ url, text: page.text });
    if (scripts < 6) {
      const srcs = [...page.text.matchAll(/<script[^>]+src=["']([^"']+)["']/gi)].map((x) => x[1]);
      for (const s of srcs.slice(0, 6)) {
        try {
          const abs = new URL(s, url).toString();
          if (isAllowedVendorUrl(abs) && !seen.has(abs)) { queue.push(abs); scripts++; }
        } catch {}
      }
    }
  }
  return parseDiscovery(pages);
}

/* ---------------- probes ---------------- */
function pickArray(json) {
  if (!json) return null;
  if (Array.isArray(json)) return json;
  for (const k of ['data', 'content', 'result', 'items', 'tabs', 'folders']) {
    if (Array.isArray(json[k])) return json[k];
    if (json.data && typeof json.data === 'object' && Array.isArray(json.data[k])) return json.data[k];
  }
  return null;
}
async function probeContent(contentCfg, courseId) {
  const started = Date.now();
  try {
    const course = String(courseId || process.env.VENDOR_PROBE_COURSE_ID || '264');
    const u = new URL(contentCfg.apiPath || '/api.php', contentCfg.origin);
    u.searchParams.set('action', 'overview');
    u.searchParams.set('course_id', course);
    const params = {};
    u.searchParams.forEach((v, k) => { params[k] = v; });
    const headers = { 'User-Agent': UA, Accept: 'application/json, text/plain, */*', Referer: VENDOR_SITE_ORIGIN + (contentCfg.contentPage || '/content.html') + '?course_id=' + course, Origin: VENDOR_SITE_ORIGIN };
    let signed = false;
    try { headers[contentCfg.headerName || 'X-Request-Token'] = await signToken(params, contentCfg); signed = true; } catch (e) { /* unseeded secret */ }
    const r = await fetchText(u.toString(), 9000, signed ? headers : undefined);
    let json = null;
    try { json = JSON.parse(r.text); } catch {}
    const arr = pickArray(json);
    const ok = !!(r.ok && json && json.success !== false && arr && arr.length >= 0 && (arr.length > 0 || json.success === true));
    return { ok, status: r.status, ms: Date.now() - started, shape: arr ? 'array:' + arr.length : (json ? 'object' : 'none') };
  } catch (e) {
    return { ok: false, status: 0, ms: Date.now() - started, error: String((e && e.message) || e).slice(0, 120) };
  }
}
async function probePlay(playCfg, courseId, contentId) {
  const started = Date.now();
  try {
    const course = String(courseId || process.env.VENDOR_PROBE_COURSE_ID || '264');
    const content = String(contentId || process.env.VENDOR_PROBE_CONTENT_ID || '35775');
    const base = String(playCfg.origin || '').replace(/\/+$/, '');
    const path = String(playCfg.path || '/mjx.php').startsWith('/') ? playCfg.path : '/' + playCfg.path;
    const url = base + path + '?content_id=' + encodeURIComponent(content) + '&course_id=' + encodeURIComponent(course);
    const headers = { 'User-Agent': UA, Accept: 'application/json, text/plain, */*', Referer: VENDOR_SITE_ORIGIN + (playCfg.playerPage || '/player.html') + '?course_id=' + course + '&content_id=' + content, Origin: VENDOR_SITE_ORIGIN };
    if (playCfg.streamSalt) {
      try { headers[playCfg.streamHeader || 'X-Stream-Token'] = await buildStreamToken(course, content, playCfg.streamSalt); } catch {}
    }
    const r = await fetchText(url, 9000, headers);
    let json = null;
    try { json = JSON.parse(r.text); } catch {}
    if (!json) return { ok: false, status: r.status, ms: Date.now() - started, shape: 'none' };
    let payload = json;
    if (typeof json[playCfg.payloadKey || 'd'] === 'string') {
      try { payload = await decryptPayload(json, playCfg); }
      catch (e) { return { ok: false, status: r.status, ms: Date.now() - started, shape: 'decrypt_failed', error: String((e && e.message) || e).slice(0, 120) }; }
    }
    const mediaUrl = findUrl(payload, 0);
    return { ok: !!mediaUrl, status: r.status, ms: Date.now() - started, shape: mediaUrl ? 'media' : 'no_media' };
  } catch (e) {
    return { ok: false, status: 0, ms: Date.now() - started, error: String((e && e.message) || e).slice(0, 120) };
  }
}

/* ---------------- watch / self-heal ---------------- */
async function runWatch(opts) {
  const force = !!(opts && opts.force);
  const now = Date.now();
  const state = await readState();
  if (!force && state.lastWatchAt && now - state.lastWatchAt < WATCH_THROTTLE_MS) {
    return { skipped: true, reason: 'throttled', status: state.status, fingerprint: await fingerprint(state) };
  }
  const contentProbe = await probeContent(state.content);
  let playProbe = await probePlay(state.play);
  // If the stored path is stale (e.g. old /mjx.php or /mj.php) probe the
  // current player endpoint (/ntplay.php) before trusting it, so vendor moves self-heal.
  if (playProbe.ok && String(state.play.path || '') !== '/ntplay.php' && String(state.play.path || '') !== 'ntplay.php') {
    const fresh = Object.assign({}, state.play, { path: '/ntplay.php' });
    const p2 = await probePlay(fresh);
    if (p2.ok) {
      const next = JSON.parse(JSON.stringify(state));
      next.play = fresh;
      next.version = (state.version || 1) + 1;
      next.updatedAt = now;
      next.lastWatchAt = now;
      next.status = 'recovered';
      next.lastProbe = { content: contentProbe, play: p2, at: now };
      await writeState(next);
      return { ok: true, changed: true, probes: next.lastProbe, fingerprint: await fingerprint(next), status: 'recovered' };
    }
  }
  const probes = { content: contentProbe, play: playProbe, at: now };
  if (contentProbe.ok && playProbe.ok) {
    const next = Object.assign({}, state, { status: 'healthy', lastProbe: probes, lastWatchAt: now, updatedAt: now });
    await writeState(next);
    return { ok: true, changed: false, probes, fingerprint: await fingerprint(next) };
  }
  // Drift suspected: rediscover + validate candidates.
  let cand = null;
  try { cand = await discover(); } catch (e) { console.warn('[VENDOR] discovery failed:', e && e.message); }
  const next = JSON.parse(JSON.stringify(state));
  next.lastGood = { content: state.content, play: state.play, at: now };
  let changed = false;
  const changes = [];
  if (cand) {
    // Content candidate
    if (!contentProbe.ok) {
      const cc = Object.assign({}, state.content, cand.content, { origin: VENDOR_API_ORIGIN });
      const p = await probeContent(cc);
      if (p.ok) {
        if (JSON.stringify(cc) !== JSON.stringify(state.content)) { changes.push('content'); changed = true; }
        next.content = cc;
      } else {
        probes.contentCandidate = p;
      }
    }
    // Play candidates: try discovered paths x keys x salts (bounded).
    if (!playProbe.ok) {
      const playPaths = [...new Set(['/ntplay.php', ...(cand.playPaths || []), state.play.path].filter(Boolean))].slice(0, 4);
      const keys = [...new Set([state.play.aesKey, ...(cand.playKeys || [])].filter(Boolean))].slice(0, 6);
      const salts = [...new Set([state.play.streamSalt, ...(cand.streamSalts || [])].filter(Boolean))].slice(0, 4);
      let found = null;
      outer: for (const path of playPaths) {
        for (const aesKey of keys) {
          for (const streamSalt of salts) {
            const pc = Object.assign({}, state.play, cand.play, { origin: VENDOR_API_ORIGIN, path, aesKey, streamSalt });
            const p = await probePlay(pc);
            if (p.ok) { found = { cfg: pc, probe: p }; break outer; }
          }
          if (Date.now() - now > 45000) break outer;
        }
      }
      if (found) {
        if (JSON.stringify(found.cfg) !== JSON.stringify(state.play)) { changes.push('play'); changed = true; }
        next.play = found.cfg;
        probes.playCandidate = found.probe;
      }
    }
  }
  // Guard: a request may have seeded a real secret while probes were running.
  // Never overwrite newer state with our older base (last-good wins).
  let fresh = null;
  try { fresh = await readState(); } catch {}
  if (fresh && (fresh.updatedAt || 0) > (state.updatedAt || 0)) {
    if (JSON.stringify(next.content) === JSON.stringify(state.content)) next.content = fresh.content;
    if (JSON.stringify(next.play) === JSON.stringify(state.play)) next.play = fresh.play;
    next.version = Math.max(state.version || 1, fresh.version || 1) + (changed ? 1 : 0);
  } else {
    next.version = (state.version || 1) + (changed ? 1 : 0);
  }
  next.lastProbe = probes;
  next.lastWatchAt = now;
  next.updatedAt = now;
  next.status = changed ? 'recovered' : 'degraded';
  next.source = changed ? 'discovery' : (fresh && fresh.source && fresh.updatedAt > (state.updatedAt || 0) ? fresh.source : state.source);
  await writeState(next);
  await recordEvent(changed ? 'vendor_recovered' : 'vendor_degraded', { changes, contentProbe, playProbe, fingerprint: await fingerprint(next) });
  if (!changed) console.warn('[VENDOR] degraded; keeping last-good config. probes=', JSON.stringify(probes).slice(0, 400));
  return { ok: changed, changed, probes, fingerprint: await fingerprint(next), status: next.status };
}
function watch(opts) {
  if (inflightWatch) return inflightWatch;
  inflightWatch = runWatch(opts || {}).finally(() => { inflightWatch = null; });
  return inflightWatch;
}
function noteDrift(ctx) {
  // Fire-and-forget self-heal. Errors are swallowed; last-good stays in place.
  const p = watch({ force: true }).catch(() => null);
  try { if (ctx && typeof ctx.waitUntil === 'function') ctx.waitUntil(p); } catch {}
  return p;
}

/* ---------------- public getters ---------------- */
async function getState() { return readState(); }
async function getContentConfig(opts) {
  const state = await readState();
  return Object.assign({}, state.content, {
    source: state.source,
    fetchedAt: state.updatedAt || 0,
    error: state.status === 'degraded' ? 'degraded' : null,
  });
}
async function getPlayConfig() {
  const state = await readState();
  return Object.assign({}, state.play);
}
async function publicStatus() {
  const state = await readState();
  return {
    success: true,
    status: state.status,
    version: state.version,
    source: state.source,
    fingerprint: await fingerprint(state),
    updatedAt: state.updatedAt || null,
    lastWatchAt: state.lastWatchAt || null,
    content: {
      origin: state.content.origin,
      apiPath: state.content.apiPath,
      headerName: state.content.headerName,
      ttl: state.content.ttl,
      secretHint: mask(state.content.secret),
    },
    play: {
      path: state.play.path,
      payloadKey: state.play.payloadKey,
      streamHeader: state.play.streamHeader,
      aesKeyHint: mask(state.play.aesKey),
      streamSaltHint: mask(state.play.streamSalt),
    },
    lastProbe: state.lastProbe,
  };
}

async function seedContent(patch) {
  const state = JSON.parse(JSON.stringify(await readState()));
  const next = Object.assign({}, state.content, patch || {});
  if (JSON.stringify(next) === JSON.stringify(state.content)) return false;
  state.content = next;
  if (state.source === 'seed') { state.source = 'page'; state.status = state.status === 'seed' ? 'healthy' : state.status; }
  state.updatedAt = Date.now();
  state.version = (state.version || 1) + 1;
  await writeState(state);
  return true;
}
async function seedPlay(patch) {
  const state = JSON.parse(JSON.stringify(await readState()));
  const next = Object.assign({}, state.play, patch || {});
  if (JSON.stringify(next) === JSON.stringify(state.play)) return false;
  state.play = next;
  state.updatedAt = Date.now();
  state.version = (state.version || 1) + 1;
  await writeState(state);
  return true;
}

module.exports = {
  setKV, bindFromEnv, allowedOrigins, isAllowedVendorUrl,
  signToken, buildStreamToken, decryptPayload, findUrl,
  parseDiscovery, discover, probeContent, probePlay,
  watch, noteDrift, getState, getContentConfig, getPlayConfig, publicStatus,
  seedContent, seedPlay,
  fingerprint, mask, defaultConfig, UA,
  // exposed for tests
  _resetCache: () => { memCache = null; },
};
