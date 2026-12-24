// api/courses/search.js  (reconstructed from the deployed bundle)
// GET /api/courses/search?q=<text>&limit=<n>
// Searches the bundled batch catalog (lib/batches.json) locally — no vendor
// call, no leaky upstream hosts. Falls back to an empty list shape so the UI
// degrades gracefully offline.
'use strict';

let http;
try { http = require('../../lib/http'); } catch (e) { http = null; }

const BUNDLED = (() => {
  try { return require('../../lib/batches.json'); } catch (e) { return { new: [], old: [] }; }
})();

function sendJson(req, res, status, body) {
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json');
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.end(JSON.stringify(body));
}
function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Accept, Authorization, x-sk-session, x-sk-site, x-sk-sitekey, x-requested-with');
  res.setHeader('Access-Control-Max-Age', '86400');
  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.end();
}
function requireMethod(req, res, methods) {
  if (http && typeof http.requireMethod === 'function') return http.requireMethod(req, res, methods);
  if (!methods.includes(req.method)) { sendJson(req, res, 405, { success: false, error: 'Method not allowed' }); return false; }
  return true;
}
function rateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return false;
}

function normalizeTitle(v) {
  return String(v || '').replace(/\s+/g, ' ').trim();
}

function cleanBatch(b) {
  const id = String(b && b.id != null ? b.id : '').replace(/[^0-9]/g, '').slice(0, 8);
  const title = normalizeTitle(b && b.title).slice(0, 200);
  const thumbnail = String((b && b.thumbnail) || '');
  if (!id || !title || !/^https:\/\//i.test(thumbnail)) return null;
  return { id: Number(id), title, thumbnail };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'course-search', 90, 60_000)) return;

  const q = req.query || {};
  const query = String(q.q || q.query || q.search || '').replace(/\s+/g, ' ').trim().slice(0, 120);
  let limit = parseInt(q.limit || '20', 10);
  if (!Number.isFinite(limit) || limit < 1) limit = 20;
  if (limit > 50) limit = 50;

  const all = []
    .concat(Array.isArray(BUNDLED && BUNDLED.new) ? BUNDLED.new : [])
    .concat(Array.isArray(BUNDLED && BUNDLED.old) ? BUNDLED.old : [])
    .map(cleanBatch)
    .filter(Boolean);

  const needle = query.toLowerCase();
  const hits = needle
    ? all.filter((b) => b.title.toLowerCase().includes(needle) || String(b.id) === needle)
    : all;

  return sendJson(req, res, 200, {
    success: true,
    query,
    total: hits.length,
    batches: hits.slice(0, limit),
  });
};
