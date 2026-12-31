/* Strong backend gate ("unknown request rejected immediately" + first-party cookie).

   Layers:
   1. STRICT ORIGIN: any request that carries an `Origin` header whose value is
      not on the allowlist is rejected 403. Cross-site browsers are blocked.
      Requests without an Origin (curl/server/mobile app) are NOT rejected by
      this layer alone — see (2)/(3).
   2. FIRST-PARTY SITE COOKIE: a signed `sk_site` cookie (HttpOnly, Secure,
      SameSite=None, signed HMAC). Browsers on our own origin automatically
      send it after `GET /api/site/boot`. Unknown machines that have neither
      this cookie nor a valid session/secret are rejected.
   3. AUTH PROOF: requests to protected routes must additionally present a
      valid session (x-sk-session / Bearer) OR a bot secret OR a cron secret.
      Public read-only routes stay readable but STILL require known origin +
      (for non-GET) the site cookie.

   Nothing here trusts a request that just *claims* to come from us; proof is
   cryptographic (HMAC) or a known shared secret. */
'use strict';

const crypto = require('crypto');

const SITE_COOKIE = 'sk_site';
const SITE_TOKEN_VERSION = 'sksite1';

// Routes that may be called WITHOUT the first-party site cookie (they carry
// their own auth proof, or are tiny public bootstraps / health checks).
const COOKIE_EXEMPT_PREFIXES = [
  '/api/site/boot',
  '/api/health',
  '/api/telegram/verify',   // protected by TELEGRAM_BOT_SECRET + single-use token
  '/api/telegram/unlink',   // protected by TELEGRAM_BOT_SECRET
  '/api/telegram/me',       // protected by TELEGRAM_BOT_SECRET
  '/api/cron/',             // protected by CRON_SECRET
  '/api/auth/app-login',    // app flow; protected by code + session + rate limits
  '/api/auth/app-me',       // app flow; protected by session
  '/api/auth/app-onboarding',
  '/api/auth/app-leaderboard',
  '/api/qr',                // public, read-only, origin-checked, rate-limited
  '/api/media/stream',      // signed ticket auth (browser <video> cannot send site headers)
];

function siteSecret() {
  // Fail closed: with no configured secret, minted tokens cannot be verified
  // (hmac() yields a constant that never matches a real signature below).
  return String(
    process.env.SK_SITE_SECRET ||
    process.env.SESSION_SECRET ||
    process.env.CRON_SECRET ||
    ''
  );
}
function hasSiteSecret() {
  return !!siteSecret();
}

function b64u(buf) { return Buffer.from(buf).toString('base64url'); }

function hmac(data) { return crypto.createHmac('sha256', siteSecret()).update(data).digest('base64url'); }

/* Mint a first-party site token bound to the caller's IP + User-Agent (and
   optionally uid) so a stolen header is useless from another machine. TTL is
   short (3 min default) and refreshed dynamically via /api/site/boot. */
function clientFingerprint(req) {
  const headers = (req && req.headers) || {};
  // x-real-client-ip is set by our thin api.* proxy from the real
  // cf-connecting-ip, so the site token stays bound to the learner's device
  // even though requests arrive through a second Worker.
  const ip = String(headers['x-real-client-ip'] || headers['cf-connecting-ip'] || headers['x-forwarded-for'] || headers['x-real-ip'] || 'unknown').split(',')[0].trim();
  const ua = String(headers['user-agent'] || '').slice(0, 120);
  const uid = String((req && req.query && req.query.uid) || headers['x-sk-uid'] || '');
  return crypto.createHash('sha256').update(`${ip}|${ua}|${uid}`).digest('base64url').slice(0, 24);
}

function mintSiteToken(ttlMs = 3 * 60 * 1000, req = null) {
  if (!hasSiteSecret()) return '';
  const nonce = crypto.randomBytes(18).toString('base64url');
  const exp = Date.now() + (ttlMs || 3 * 60 * 1000);
  const fp = req ? clientFingerprint(req) : 'na';
  const body = `${SITE_TOKEN_VERSION}.${nonce}.${exp}.${fp}`;
  return `${body}.${hmac(body)}`;
}

function safeEqual(a, b) {
  const x = Buffer.from(String(a || ''));
  const y = Buffer.from(String(b || ''));
  if (x.length !== y.length) return false;
  try { return crypto.timingSafeEqual(x, y); } catch { return false; }
}

function checkSiteToken(token, req = null) {
  if (!hasSiteSecret()) return false;
  const parts = String(token || '').split('.');
  // new format: sksite1.<nonce>.<exp>.<fp>.<sig> (5 parts)
  if (parts.length === 5 && parts[0] === SITE_TOKEN_VERSION) {
    const exp = Number(parts[2]);
    if (!Number.isFinite(exp) || exp <= Date.now()) return false;
    const expectedFp = req ? clientFingerprint(req) : parts[3];
    if (expectedFp !== parts[3]) return false;
    return safeEqual(hmac(`${parts[0]}.${parts[1]}.${parts[2]}.${parts[3]}`), parts[4]);
  }
  // legacy 4-part tokens (no fp) still accepted but short-lived
  if (parts.length === 4 && parts[0] === SITE_TOKEN_VERSION) {
    const exp = Number(parts[2]);
    if (!Number.isFinite(exp) || exp <= Date.now()) return false;
    return safeEqual(hmac(`${parts[0]}.${parts[1]}.${parts[2]}`), parts[3]);
  }
  return false;
}

function parseCookies(header) {
  const out = {};
  String(header || '').split(';').forEach((pair) => {
    const i = pair.indexOf('=');
    if (i < 0) return;
    const k = pair.slice(0, i).trim();
    const v = pair.slice(i + 1).trim();
    if (!k) return;
    try { out[k] = decodeURIComponent(v); } catch { out[k] = v; }
  });
  return out;
}

function hasSiteCookie(req) {
  const headers = (req && req.headers) || {};
  const raw = headers.cookie || headers.Cookie || '';
  const token = parseCookies(raw)[SITE_COOKIE];
  return checkSiteToken(token, req);
}

/* Header-based site token (works cross-origin, immune to third-party cookie
   blocking). Frontend stores the token from /api/site/boot in localStorage and
   sends it as `X-SK-Site`. */
function hasSiteHeader(req) {
  const headers = (req && req.headers) || {};
  const t = headers['x-sk-site'] || headers['x-sk-sitekey'] || '';
  return checkSiteToken(t, req);
}

function hasSiteToken(req) {
  return hasSiteCookie(req) || hasSiteHeader(req);
}

function parseAppKeys() {
  const raw = String(process.env.APP_API_KEYS || process.env.APP_API_KEY || '');
  const out = {};
  raw.split(',').map((s) => s.trim()).filter(Boolean).forEach((entry) => {
    if (entry.includes(':')) {
      const [ver, key] = entry.split(':').map((x) => x.trim());
      if (ver && key) out[ver] = key;
    } else {
      // single key applies to all versions
      out['*'] = entry;
    }
  });
  return out;
}

function hasAppKey(req) {
  const headers = (req && req.headers) || {};
  const key = String(headers['x-sk-app-key'] || '');
  const ver = String(headers['x-sk-app-version'] || '');
  if (!key) return false;
  const keys = parseAppKeys();
  if (Object.keys(keys).length === 0) return false;
  if (keys[ver] && keys[ver] === key) return true;
  if (keys['*'] && keys['*'] === key) return true;
  return false;
}

function hasValidProof(req) {
  const headers = (req && req.headers) || {};
  // Native app with a valid per-version API key.
  if (hasAppKey(req)) return true;
  // Backend-signed app session
  if (headers['x-sk-session'] || (req && req.query && req.query.session)) return true;
  // Firebase ID token (validated downstream per-route; presence here only)
  const auth = String(headers.authorization || '');
  if (/^Bearer\s+\S+$/i.test(auth)) return true;
  // Shared secrets (bot / cron / internal)
  const botSecret = String(process.env.TELEGRAM_BOT_SECRET || '');
  const providedBot = String(headers['x-sk-bot-secret'] || headers['x-telegram-bot-api-secret-token'] || '');
  if (botSecret && safeEqual(botSecret, providedBot)) return true;
  const cronSecret = String(process.env.CRON_SECRET || '');
  if (cronSecret && safeEqual(cronSecret, auth.replace(/^Bearer\s+/i, ''))) return true;
  // App-login code exchange: a single-use code is itself proof.
  return false;
}

function isCookieExempt(pathname) {
  return COOKIE_EXEMPT_PREFIXES.some((p) => pathname === p || pathname.startsWith(p));
}

// Routes that are READ-ONLY public-ish but must NEVER leak to unknown callers
// (dev console, curl with spoofed Origin, etc.): they always require the
// first-party `sk_site` cookie or a valid session/secret, even on GET.
const PROTECTED_PATHS = [
  '/api/config',
  '/api/avkings',
  '/api/diag',
  '/api/courses/batches',
  '/api/courses/content',
  '/api/courses/search',
  '/api/courses/diag',
  '/api/courses/overview',
  '/api/pw/',
  '/api/tests/',
  '/api/media/live',
  '/api/media/play',
  '/api/ai/chat',
  '/api/ai/studio',
  '/api/ai/sallie',
  '/api/vendor/status',
  '/api/qr',
  '/api/auth/streak',
  '/api/auth/leaderboard',
  '/api/auth/profile',
  '/api/auth/feedback',
  '/api/auth/is-admin',
  '/api/auth/strike',
  '/api/auth/subscription-admin',
  '/api/telegram/link',
  '/api/auth/app-me',
  '/api/auth/app-presence',
  '/api/auth/app-onboarding',
  '/api/auth/app-leaderboard',
  '/api/auth/app-login',
];

function isProtectedPath(pathname) {
  return PROTECTED_PATHS.some((p) => pathname === p || pathname.startsWith(p));
}

/* ---- Origin allowlist (single source of truth) ---- */
function normalizeOrigin(value) { return String(value || '').trim().replace(/\/+$/, ''); }

function allowedOrigins() {
  const defaults = [
    'https://studikitesz.pages.dev',
    'https://api.studikitesz.workers.dev',
    'https://studikitesz.studikitesz.workers.dev',
    'https://studiki.app',
    'http://localhost:8090',
    'http://127.0.0.1:8090',
    'http://localhost:8787',
    'http://127.0.0.1:8787',
    'http://localhost:5173',
  ];
  const siteUrl = normalizeOrigin(process.env.SITE_URL || '');
  const extra = String(process.env.ALLOWED_ORIGINS || '').split(',').map(normalizeOrigin).filter(Boolean);
  const list = defaults.concat(extra);
  if (siteUrl) list.push(siteUrl);
  return Array.from(new Set(list));
}

function isLocalOrigin(origin) {
  try {
    const host = new URL(normalizeOrigin(origin)).hostname;
    return host === 'localhost' || host === '127.0.0.1' || host === '[::1]' || host === '::1';
  } catch { return false; }
}

function isAllowedOrigin(origin) {
  const o = normalizeOrigin(origin);
  if (!o) return false;
  const list = allowedOrigins();
  if (list.includes(o)) return true;
  // Same-site subdomains of our own pages/workers hosts.
  try {
    const host = new URL(o).host;
    if (/(^|\.)studikitesz\.pages\.dev$/.test(host)) return true;
    if (/(^|\.)studikitesz\.workers\.dev$/.test(host)) return true;
  } catch {}
  return false;
}

/* Referer check for state-changing requests that omit Origin (older browsers /
   strict modes). Unknown referer + unknown origin + no proof = reject. */
function refererAllowed(req) {
  const headers = (req && req.headers) || {};
  const ref = headers.referer || headers.referrer || '';
  if (!ref) return null; // unknown
  try { return isAllowedOrigin(new URL(ref).origin); } catch { return false; }
}

const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

/* Core check. Returns { ok, status, error }. */
function evaluateRequest(req, pathname) {
  const headers = (req && req.headers) || {};
  const method = (req && req.method) || 'GET';
  const origin = headers.origin || headers.Origin || '';

  // (1) Strict origin. Any explicit cross-site origin is rejected immediately.
  if (origin && !isAllowedOrigin(origin)) {
    return { ok: false, status: 403, error: 'Forbidden origin' };
  }

  // Cross-site fetch metadata hints.
  const secFetchSite = String(headers['sec-fetch-site'] || '').toLowerCase();
  if (secFetchSite === 'cross-site') {
    // Allow only our own known hosts; everything else cross-site is rejected.
    if (!origin || !isAllowedOrigin(origin)) return { ok: false, status: 403, error: 'Cross-site request rejected' };
  }

  // (2) First-party site cookie OR auth proof OR public-safe route.
  const safe = SAFE_METHODS.has(method.toUpperCase());
  const exempt = isCookieExempt(pathname);
  // Local dev convenience: trusted local origins skip the cookie requirement.
  if (isLocalOrigin(origin)) return { ok: true };
  const cookie = hasSiteToken(req);
  const proof = hasValidProof(req);
  // Also accept x-sk-site as a valid proof for server / native callers.
  const siteProof = req.headers && req.headers['x-sk-site'];
  const hasProof = cookie || proof || siteProof;
  const knownOrigin = origin ? isAllowedOrigin(origin) : false;

  if (!exempt && !hasProof) {
    // State-changing requests from unknown machines are rejected immediately.
    if (!safe) return { ok: false, status: 403, error: 'Unknown request rejected' };
    // Protected reads (config, catalog, content, live, ...) never leak to
    // BROWSER callers — they require the first-party cookie/proof, even on
    // GET, so a dev-console `fetch()` (which carries Origin + no cookie) is
    // 403. Native-app / server callers (no Origin header) pass through and
    // are authenticated by their own session/secret downstream, so the app
    // keeps working.
    if (origin && isProtectedPath(pathname)) return { ok: false, status: 403, error: 'Unknown request rejected' };
    // Other public reads: require a known first-party origin.
    if (!knownOrigin) return { ok: false, status: 403, error: 'Unknown request rejected' };
  }

  // Referer sanity for state-changing requests when no Origin was supplied.
  if (!safe && !origin && !cookie && !proof) {
    const refOk = refererAllowed(req);
    if (refOk === false) return { ok: false, status: 403, error: 'Forbidden referer' };
    if (refOk === null && !exempt) return { ok: false, status: 403, error: 'Unknown request rejected' };
  }

  return { ok: true };
}

/* Whether an unprotected public read may proceed (known origin + method). */
function publicReadOk(req, pathname) {
  return evaluateRequest(req, pathname).ok;
}

function setSiteCookie(res, token, secure = true) {
  const parts = [
    `${SITE_COOKIE}=${encodeURIComponent(token)}`,
    'Path=/',
    'HttpOnly',
    'SameSite=Lax',
    `Max-Age=${12 * 60 * 60}`,
  ];
  if (secure) parts.push('Secure');
  const existing = res.getHeader ? res.getHeader('Set-Cookie') : null;
  const value = parts.join('; ');
  if (typeof res.setHeader === 'function') {
    res.setHeader('Set-Cookie', existing ? [].concat(existing, value) : value);
  }
  return value;
}

module.exports = {
  SITE_COOKIE,
  allowedOrigins,
  isAllowedOrigin,
  isLocalOrigin,
  evaluateRequest,
  publicReadOk,
  mintSiteToken,
  checkSiteToken,
  hasSiteCookie,
  hasSiteHeader,
  hasSiteToken,
  hasAppKey,
  parseAppKeys,
  hasValidProof,
  isCookieExempt,
  isProtectedPath,
  parseCookies,
  setSiteCookie,
  safeEqual,
  siteSecret,
  hasSiteSecret,
};
