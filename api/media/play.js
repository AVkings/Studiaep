/* GET /api/media/play?course_id=&content_id=&key=&device_id=&vdc_id=&title=&debug=1
   VERIFIED REQUESTS ONLY: playback keys minted client-side via smexgod
   (key + device_id always required). Proxies the vendor media endpoints and
   returns {success, file_url, token, file_type, title} — no redirect to the
   vendor site, no Turnstile, no 24h key page. PDF and video share this route.

   Vendor facts (verified live):
     PDF   -> /vc/media?course_id=&content_id=  ({decryptedData:{file_url,file_type:1,title}})
     Video -> /vc/{vdc_id}                      ({data:{data:{link:{file_url}}}} — no title/type)
   so the client may pass `title` to fill the gap, and we infer file_type from
   the URL when the vendor omits it.
*/
'use strict';

let http, verify;
try {
  http = require('../../lib/http');
} catch (e) {
  http = null;
  console.error('[PLAY] Failed to load ../../lib/http:', e.message);
}
try {
  verify = require('../../lib/verify');
} catch (e) {
  verify = null;
  console.error('[PLAY] Failed to load ../../lib/verify:', e.message);
}
let vendor = null;
try { vendor = require('../../lib/vendor'); } catch (e) { vendor = null; }

const BROWSER_HEADERS = {
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
  'Accept': 'application/json, text/plain, */*',
  'Referer': 'https://nt.studybeepro.site/player.html',
  'Origin': 'https://nt.studybeepro.site'
};

const VIDEO_EXT = /\.(m3u8|mp4|mpd|webm|m4v|mov)(\?|#|$)/i;
const PDF_EXT = /\.pdf(\?|#|$)/i;

/* mjx.php returns { d: base64(iv + AES-CBC cipher) }. The key below matches the
   vendor player (16 bytes -> AES-128-CBC) and is used only server-side. */
const MJX_KEY = 'St#dyB33R3spK3y!';

/* Current vendor player also requires an HMAC-signed X-Stream-Token header
   (JWT-style, salt below) and then replies with plain JSON. Both paths are
   supported server-side; the salt/key are never sent to the browser. */
const STREAM_SALT = 'St#dyB33HdrS@lt!99';

function b64urlEncode(bytes) {
  let bin = '';
  bytes.forEach((b) => { bin += String.fromCharCode(b); });
  const std = typeof btoa === 'function' ? btoa(bin) : Buffer.from(bytes).toString('base64');
  return std.replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function buildStreamToken(courseId, contentId, salt) {
  const enc = new TextEncoder();
  const header = b64urlEncode(enc.encode(JSON.stringify({ alg: 'HS256', typ: 'JWT' })));
  const payload = b64urlEncode(enc.encode(JSON.stringify({
    course_id: String(courseId),
    content_id: String(contentId),
    iat: Math.floor(Date.now() / 1000),
  })));
  const input = `${header}.${payload}`;
  const webcrypto = (typeof crypto !== 'undefined' && crypto.subtle) ? crypto : globalThis.crypto;
  const key = await webcrypto.subtle.importKey('raw', enc.encode(salt || STREAM_SALT), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await webcrypto.subtle.sign('HMAC', key, enc.encode(input));
  return `${input}.${b64urlEncode(new Uint8Array(sig))}`;
}

function base64ToBytes(b64) {
  const clean = String(b64 || '').replace(/\s+/g, '');
  if (typeof atob === 'function') {
    const bin = atob(clean);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i += 1) out[i] = bin.charCodeAt(i);
    return out;
  }
  return Uint8Array.from(Buffer.from(clean, 'base64'));
}

async function decryptPayload(json, cfg) {
  const keyField = (cfg && cfg.payloadKey) || 'd';
  if (!json || typeof json[keyField] !== 'string') return json;
  const packed = base64ToBytes(json[keyField]);
  const ivLen = Number(cfg && cfg.ivLength) || 16;
  if (packed.length <= ivLen) throw new Error('Invalid encrypted payload');
  const iv = packed.slice(0, ivLen);
  const cipher = packed.slice(ivLen);
  const webcrypto = (typeof crypto !== 'undefined' && crypto.subtle) ? crypto : globalThis.crypto;
  const key = await webcrypto.subtle.importKey(
    'raw',
    new TextEncoder().encode((cfg && cfg.aesKey) || MJX_KEY),
    { name: (cfg && cfg.aesCipher) || 'AES-CBC' },
    false,
    ['decrypt']
  );
  const plain = await webcrypto.subtle.decrypt({ name: (cfg && cfg.aesCipher) || 'AES-CBC', iv }, key, cipher);
  return JSON.parse(new TextDecoder().decode(plain));
}

// ---- safe wrappers for lib/http ----
function sendJson(req, res, status, body) {
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json');
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.end(JSON.stringify(body));
}

function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept, Authorization, x-sk-session, x-sk-sitekey');
  res.setHeader('Access-Control-Max-Age', '86400');
  res.end();
}

function requireMethod(req, res, methods) {
  if (http && typeof http.requireMethod === 'function') return http.requireMethod(req, res, methods);
  if (!methods.includes(req.method)) {
    sendJson(req, res, 405, { success: false, error: 'Method not allowed' });
    return false;
  }
  return true;
}

function rateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return true;
}

function asId(v, max) {
  if (http && typeof http.asId === 'function') return http.asId(v, max);
  const s = String(v == null ? '' : v).trim();
  if (!s || s.length > max) return '';
  return s.replace(/[^A-Za-z0-9_\-]/g, '').slice(0, max);
}

function mediaRoutes() {
  try {
    if (http && typeof http.mediaRoutes === 'function') {
      const r = http.mediaRoutes();
      if (r && r.play) return r;
    }
  } catch (e) {
    console.error('[PLAY] mediaRoutes() threw:', e.message);
  }
  return { play: 'https://nt.studybeepro.site/api/play' };
}

function mirrorNig() {
  try {
    if (http && typeof http.mirrorNig === 'function') {
      const m = http.mirrorNig();
      if (m) return String(m);
    }
  } catch (e) {
    console.error('[PLAY] mirrorNig() threw:', e.message);
  }
  return 'https://nt.studybeepro.site';
}

async function fetchUpstream(url, opts) {
  if (http && typeof http.fetchUpstream === 'function') return http.fetchUpstream(url, opts);
  // minimal fallback
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), (opts && opts.timeout) || 10000);
  try {
    const r = await fetch(url, { headers: (opts && opts.headers) || {}, signal: ctrl.signal });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* not json */ }
    return { ok: r.ok, status: r.status, text, json };
  } catch (e) {
    return { ok: false, status: 0, json: null, text: String(e && e.message) };
  } finally {
    clearTimeout(t);
  }
}

function validAppKey(key, deviceId) {
  if (verify && typeof verify.validAppKey === 'function') return verify.validAppKey(key, deviceId);
  // fallback: accept anything non-empty (only used if lib/verify is missing)
  return !!(key && deviceId);
}

async function authorize(req, ctx) {
  if (verify && typeof verify.authorize === 'function') return verify.authorize(req, ctx);
  return null;
}

// ---- existing helpers (unchanged logic, with guards) ----
async function tryUrl(url, extraHeaders) {
  try {
    const headers = Object.assign({}, BROWSER_HEADERS, extraHeaders || {});
    const result = await fetchUpstream(url, { headers, timeout: 10000 });
    console.log(`[PLAY] ${url} -> status=${result.status} ok=${result.ok}`);
    return result;
  } catch (e) {
    console.log(`[PLAY] ${url} -> ERROR: ${e.message}`);
    return { ok: false, status: 0, json: null, text: '' };
  }
}

/* mjx.php is the vendor player's own endpoint: it hands back the signed HLS
   (or PDF) URL as an AES-CBC encrypted `{d}` envelope. */
async function playCfg() {
  try {
    if (vendor && typeof vendor.getPlayConfig === 'function') {
      const cfg = await vendor.getPlayConfig();
      if (cfg && cfg.origin) return cfg;
    }
  } catch (e) { console.warn('[PLAY] vendor play config unavailable:', e && e.message); }
  return {
    origin: 'https://nt.studybeepro.site', path: '/mjx.php', aesKey: MJX_KEY, aesCipher: 'AES-CBC',
    ivLength: 16, payloadKey: 'd', streamHeader: 'X-Stream-Token', streamSalt: STREAM_SALT, playerPage: '/player.html',
  };
}
async function streamTokenFor(cfg, courseId, contentId) {
  try {
    if (cfg && cfg.streamSalt) return await buildStreamToken(courseId, contentId, cfg.streamSalt);
  } catch (e) { console.log(`[PLAY] stream token failed: ${e.message}`); }
  return '';
}
function playHeaders(base, cfg, courseId, contentId, streamToken) {
  return {
    Accept: 'application/json, text/plain, */*',
    Referer: `${base}${cfg.playerPage || '/player.html'}?course_id=${encodeURIComponent(courseId)}&content_id=${encodeURIComponent(contentId)}`,
    Origin: base,
    ...(streamToken ? { [cfg.streamHeader || 'X-Stream-Token']: streamToken } : {}),
  };
}
async function tryMjx(contentId, courseId, title) {
  const cfg = await playCfg();
  const base = String(cfg.origin || 'https://nt.studybeepro.site').replace(/\/+$/, '');
  const mirror = mirrorNig().replace(/\/$/, '');
  const configuredPath = String(cfg.path || '/mj.php').startsWith('/') ? cfg.path : '/' + cfg.path;
  // Vendor player currently uses mj.php with an X-Stream-Token header; older
  // builds used the encrypted mjx.php. Try both, discovered path first.
  const paths = [...new Set(['/mj.php', configuredPath, '/mjx.php'].filter(Boolean))];
  const streamToken = await streamTokenFor(cfg, courseId, contentId);
  const headers = playHeaders(base, cfg, courseId, contentId, streamToken);
  const qs = `content_id=${encodeURIComponent(contentId)}&course_id=${encodeURIComponent(courseId)}`;
  const urls = [];
  for (const p of paths) { urls.push(`${base}${p}?${qs}`); }
  for (const p of paths) { urls.push(`${mirror}${p}?${qs}`); }
  for (const url of urls) {
    const result = await tryUrl(url, headers);
    if (!result.json) continue;
    try {
      const payload = (typeof result.json[cfg.payloadKey || 'd'] === 'string') ? await decryptPayload(result.json, cfg) : result.json;
      const media = extractMedia(payload, title);
      if (media) return { media, url, status: result.status };
    } catch (e) {
      console.log(`[PLAY] mj decrypt failed: ${e.message}`);
    }
  }
  return null;
}

function findUrl(obj) {
  if (!obj) return null;
  if (typeof obj === 'string') return /^https?:\/\//i.test(obj) ? obj : null;
  if (Array.isArray(obj)) { for (const it of obj) { const u = findUrl(it); if (u) return u; } return null; }
  if (typeof obj === 'object') {
    const keys = ['file_url', 'download_url', 'url', 'link', 'm3u8_url', 'stream_url'];
    for (const k of keys) {
      if (obj[k] && typeof obj[k] === 'string' && obj[k].length > 8) return obj[k];
      if (obj[k] && typeof obj[k] === 'object') { const u = findUrl(obj[k]); if (u) return u; }
    }
    for (const k in obj) { const u = findUrl(obj[k]); if (u) return u; }
  }
  return null;
}

function inferType(url) {
  if (!url) return null;
  if (PDF_EXT.test(url)) return 1;
  if (VIDEO_EXT.test(url)) return 2;
  return null;
}

function titleFromUrl(url) {
  try {
    const clean = String(url).split('?')[0].split('#')[0];
    let base = decodeURIComponent(clean.substring(clean.lastIndexOf('/') + 1));
    base = base.replace(/\.(pdf|m3u8|mp4|mpd|webm|m4v|mov)$/i, '');
    base = base.replace(/^[0-9]+_[0-9]+_/, '').replace(/^[0-9]+_/, '');
    base = base.replace(/[_-]+/g, ' ').trim();
    return base.length > 3 && /[^\x00-\x7F]/.test(base) ? base : '';
  } catch {
    return '';
  }
}

function normalizeFileUrl(url, token, file_type, title, is_drm, vdcId) {
  if (!url || typeof url !== 'string') return null;
  const u = String(url).trim();
  if (!/^https?:\/\//i.test(u)) return null;
  if (/developers\.cloudflare\.com|cloudflare\.com\/support|error\.html|captcha|challenge-platform/i.test(u)) return null;
  const type = Number(file_type) === 1 ? 1 : Number(file_type) === 2 ? 2 : inferType(u);
  if (!type) return null;
  return {
    file_url: u,
    token: token || '',
    file_type: type,
    title: String(title || '').trim() || titleFromUrl(u),
    is_drm: !!is_drm,
    vdc_id: String(vdcId || '')
  };
}

function extractMedia(json, fallbackTitle) {
  if (!json || typeof json !== 'object') return null;

  const inner = (json.data && json.data.data && json.data.data.link) ? json.data.data.link
    : (json.data && json.data.link) ? json.data.link
    : null;
  if (inner && inner.file_url) {
    return normalizeFileUrl(inner.file_url, inner.token || '', null, fallbackTitle, Number(inner.is_drm) === 1, inner.vdc_id);
  }

  const data = json.decryptedData || json.data || json;
  if (!data || typeof data !== 'object') return null;

  if (data.file_url) {
    return normalizeFileUrl(data.file_url, data.token || '', data.file_type, data.title || fallbackTitle, Number(data.is_drm) === 1, data.vdc_id);
  }

  const found = findUrl(data);
  if (found) return normalizeFileUrl(found, '', null, fallbackTitle, false);

  return null;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;

  try {
    const q = req.query || {};
    const courseId = /^[0-9]+$/.test(String(q.course_id || '')) ? String(q.course_id) : '';
    const contentId = /^[0-9]+$/.test(String(q.content_id || '')) ? String(q.content_id) : '';
    const key = asId(q.key, 64);
    const deviceId = asId(q.device_id, 128);
    const vdcId = String(q.vdc_id || '').trim().slice(0, 120);
    const hintTitle = String(q.title || '').slice(0, 200).trim();
    // Debug output (upstream routes/URLs) is admin-only; see below.

    if (!key || !deviceId || !validAppKey(key, deviceId)) {
      return sendJson(req, res, 400, { success: false, error: 'Missing playback parameters' });
    }

    if (!rateLimit(req, res, 'play', 30, 60_000)) return;
    const auth = await authorize(req, { courseId, contentId });

    const routes = mediaRoutes();
    const mirrorBase = mirrorNig().replace(/\/$/, '');
    const timestamp = Date.now();
    const params = new URLSearchParams({
      content_id: contentId,
      course_id: courseId,
      key,
      device_id: deviceId
    }).toString();

    const candidates = [];
    if (courseId && contentId) {
      // New vendor player shape: mj.php?content_id=&course_id= with X-Stream-Token.
      candidates.push(`https://nt.studybeepro.site/mj.php?content_id=${contentId}&course_id=${courseId}&_t=${timestamp}`);
      const qs = `content_id=${contentId}&course_id=${courseId}&key=${encodeURIComponent(key)}&device_id=${encodeURIComponent(deviceId)}&_t=${timestamp}`;
      candidates.push(`https://nt.studybeepro.site/mj.php?${qs}`);
      candidates.push(`https://nt.studybeepro.site/vc/media?${qs}`);
      candidates.push(`${mirrorBase}/vc/media?${qs}`);
    }
    if (vdcId) {
      const vq = `key=${encodeURIComponent(key)}&device_id=${encodeURIComponent(deviceId)}&_t=${timestamp}`;
      candidates.push(`https://nt.studybeepro.site/vc/${encodeURIComponent(vdcId)}?${vq}`);
      candidates.push(`${mirrorBase}/vc/${encodeURIComponent(vdcId)}?${vq}`);
    }
    candidates.push(`${routes.play}?${params}&_t=${timestamp}`);
    candidates.push(`${mirrorBase}/api/play?${params}&_t=${timestamp}`);
    // (attempt URLs are logged server-side only; never returned to clients)

    // Debug mode: show plan without hitting upstream (admins only).
    if (String(q.debug || '') === '1') {
      let isAdmin = false;
      try { await (verify && verify.requireAdmin)(req); isAdmin = true; } catch { isAdmin = false; }
      if (!isAdmin) return sendJson(req, res, 403, { success: false, error: 'Debug requires admin' });
      return sendJson(req, res, 200, {
        success: true,
        debug: true,
        routes,
        mirrorBase,
        auth: auth ? { preview: !!auth.preview } : null,
        candidates
      });
    }

    // Overall deadline: leave ~5s buffer for Vercel's 25s maxDuration
    const deadline = Date.now() + 20000;
    const attempts = [];
    let lastStatus = 0;

    // Primary path: the vendor player media endpoint (mj.php + X-Stream-Token).
    if (courseId && contentId) {
      let quick = await tryMjx(contentId, courseId, hintTitle);
      if (!quick && vendor && typeof vendor.watch === 'function') {
        // Self-heal: vendor may have rotated its play path/key/salt. Rediscover,
        // validate, promote, then retry once (bounded wait).
        try {
          await Promise.race([vendor.watch({ force: true }), new Promise((r) => setTimeout(r, 9000))]);
          quick = await tryMjx(contentId, courseId, hintTitle);
        } catch (e) { console.warn('[PLAY] self-heal failed:', e && e.message); }
      }
      if (quick) {
        return sendJson(req, res, 200, {
          success: true,
          ...quick.media,
          vdc_id: quick.media.vdc_id || vdcId || '',
          via: auth && auth.preview ? 'preview' : 'verified',
          issuedAt: Date.now()
        });
      }
      attempts.push({ url: `mjx.php?content_id=${contentId}&course_id=${courseId}`, status: 'no-media' });
      if (vendor && typeof vendor.noteDrift === 'function') vendor.noteDrift(req.ctx);
    }

    // Token headers for any vendor player candidate (mj.php / mjx.php).
    let candCfg = null;
    try { candCfg = await playCfg(); } catch (e) { candCfg = null; }
    const candToken = await streamTokenFor(candCfg || {}, courseId, contentId);
    const vendorBase = String((candCfg && candCfg.origin) || 'https://nt.studybeepro.site').replace(/\/+$/, '');
    const vendorHeaders = playHeaders(vendorBase, candCfg || {}, courseId, contentId, candToken);

    for (const url of candidates) {
      if (Date.now() > deadline) {
        attempts.push({ url, status: 'skipped-deadline' });
        continue;
      }
      const tokenized = /\/(mjx?|mj)\.php(\?|$)/i.test(url);
      const result = await tryUrl(url, tokenized ? vendorHeaders : undefined);
      lastStatus = result.status || lastStatus;
      attempts.push({
        url,
        status: result.status,
        ok: !!result.ok,
        hadJson: !!result.json
      });
      const extracted = extractMedia(result.json, hintTitle);
      if (extracted) {
        console.log(`[PLAY] OK via ${url} type=${extracted.file_type} title="${extracted.title}"`);
        return sendJson(req, res, 200, {
          success: true,
          ...extracted,
          vdc_id: vdcId || extracted.vdc_id || '',
          via: auth && auth.preview ? 'preview' : 'verified',
          issuedAt: Date.now()
        });
      }
    }

    console.error(`[PLAY] all candidates failed (last status ${lastStatus}) attempts=${JSON.stringify(attempts)}`);
    return sendJson(req, res, 502, {
      success: false,
      error: 'Lecture source is temporarily unavailable. Please retry in a moment.'
    });
  } catch (err) {
    console.error('[PLAY] handler error:', err && err.message, err && err.stack);
    const status = (err && err.status) || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Playback denied') : 'Playback temporarily unavailable. Please retry.',
      detail: err && err.message
    });
  }
};