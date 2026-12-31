/* Small shared wrapper for /api/pw/* handlers. Keeps each endpoint short and
   consistent with the rest of the StudiKitEZ serverless routes. */
'use strict';

const http = require('./http');
const pw = require('./pw');

const HEADERS = {
  'Content-Type': 'application/json; charset=utf-8',
  'X-Content-Type-Options': 'nosniff',
};

function sendJson(req, res, status, body, extra) {
  if (extra && typeof extra === 'object') {
    for (const k of Object.keys(extra)) {
      try { res.setHeader(k, extra[k]); } catch { /* ignore */ }
    }
  }
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  for (const k of Object.keys(HEADERS)) res.setHeader(k, HEADERS[k]);
  res.setHeader('Cache-Control', 'no-store');
  res.end(JSON.stringify(body));
}

function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept, Authorization, x-sk-session, x-sk-site, x-sk-sitekey, x-requested-with, x-pw-session');
  res.setHeader('Access-Control-Max-Age', '86400');
  res.end();
}

function requireGet(req, res, methods) {
  const allowed = Array.isArray(methods) ? methods : ['GET'];
  if (http && typeof http.requireMethod === 'function') return http.requireMethod(req, res, allowed);
  if (!allowed.includes(req.method)) {
    sendJson(req, res, 405, { success: false, error: 'Method not allowed' });
    return false;
  }
  return true;
}

function rateLimit(req, res, name, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, name, max, windowMs);
  return true;
}

function queryOf(req) {
  if (req && req.query && typeof req.query === 'object') return req.query;
  try {
    const u = new URL(req.url, 'http://localhost');
    const out = {};
    for (const [k, v] of u.searchParams.entries()) out[k] = v;
    return out;
  } catch { return {}; }
}

function pageOf(value) {
  const n = parseInt(value == null ? '1' : String(value), 10);
  return Number.isFinite(n) && n >= 1 && n <= 500 ? n : 1;
}

function fail(req, res, status, code, error, extra) {
  return sendJson(req, res, status, Object.assign({ success: false, code, error }, extra || {}));
}

function failUpstream(req, res, result) {
  const mapped = pw.errorResult(result);
  return sendJson(req, res, mapped.status, mapped.body);
}

function isRefresh(q) {
  return String(q.refresh || '') === '1';
}

module.exports = { sendJson, sendOptions, requireGet, rateLimit, queryOf, pageOf, fail, failUpstream, isRefresh };
