// api/courses/content.js
// GET /api/courses/content?content=<courseId>&folder=<folderId>
// Direct Next Toppers course tree (`POST course.nexttoppers.com/course/all-content`).
// Public (no token needed), cached briefly in memory, vendor hosts scrubbed.
'use strict';

let http = null;
try { http = require('../../lib/http'); } catch { http = null; }
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch (e) { console.error('[CONTENT] nexttoppers module missing:', e.message); }

const FRESH_MS = 60 * 1000;
const STALE_MS = 60 * 60 * 1000;
const DEFAULT_LIMIT = 100;
const MAX_LIMIT = 200;
const MAX_PAGES = 5;
const MEM = new Map();
const INFLIGHT = new Map();

function sendJson(req, res, status, body, extraHeaders) {
  if (extraHeaders) {
    for (const k of Object.keys(extraHeaders)) {
      try { res.setHeader(k, extraHeaders[k]); } catch {}
    }
  }
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.end(JSON.stringify(body));
}
function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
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
function digits(v, max) {
  const s = String(v == null ? '' : v);
  return /^\d{1,12}$/.test(s) && s.length <= (max || 12) ? s : null;
}

function dedupe(items) {
  const seen = new Set();
  const out = [];
  for (const it of items) {
    if (!it) continue;
    const key = it.type === 'folder'
      ? 'f:' + String(it.entity_id)
      : 'i:' + String(it.entity_id != null ? it.entity_id : (it.data && it.data.id));
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(it);
  }
  return out;
}

async function loadFolder(courseId, folderId, limit) {
  if (!nt) return { data: [], status: 503, error: 'nexttoppers module missing' };
  const collected = [];
  let lastStatus = 200;
  let lastError = null;
  for (let page = 1; page <= MAX_PAGES; page++) {
    const r = await nt.allContent({ courseId, folderId, page, limit });
    lastStatus = r.status;
    if (!r.ok) { lastError = r.error || 'upstream_error'; break; }
    collected.push(...r.data);
    if (r.data.length < limit) break;
  }
  const cleaned = dedupe(collected).map((it) => {
    // Keep the exact item shape the frontend renders, minus upstream links.
    const scrubbed = nt.scrubVendor(it);
    if (scrubbed && scrubbed.data && typeof scrubbed.data === 'object') {
      if (Array.isArray(scrubbed.data.download_urls)) {
        scrubbed.data.download_urls = JSON.stringify(scrubbed.data.download_urls);
      }
    }
    return scrubbed;
  });
  return { data: cleaned, status: lastStatus, error: cleaned.length ? null : (lastError || null) };
}

async function isAdminRequest(req) {
  try {
    const verify = require('../../lib/verify');
    if (verify && typeof verify.requireAdmin === 'function') { await verify.requireAdmin(req); return true; }
  } catch { /* not admin */ }
  return false;
}

async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'content', 120, 60_000)) return;
  const started = Date.now();
  try {
    const q = req.query || {};
    const courseId = digits(q.content != null ? q.content : (q.course_id != null ? q.course_id : q.courseId));
    if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing content ID' });
    const folderId = digits(q.folder != null ? q.folder : (q.folder_id != null ? q.folder_id : q.folderId)) || '0';
    let limit = Number(digits(q.limit) || DEFAULT_LIMIT);
    if (!Number.isFinite(limit) || limit < 1) limit = DEFAULT_LIMIT;
    if (limit > MAX_LIMIT) limit = MAX_LIMIT;
    const wantsRefresh = String(q.refresh || '') === '1';

    const key = courseId + ':' + folderId + ':' + limit;
    const now = Date.now();
    const cached = MEM.get(key);
    if (!wantsRefresh && cached && cached.freshUntil > now) {
      const b = cached.body;
      return sendJson(req, res, 200, Object.assign({}, b, { cache: 'hit' }), {
        'Cache-Control': 'public, max-age=60, s-maxage=60, stale-while-revalidate=600',
        'X-Cache': 'HIT',
      });
    }

    let work = INFLIGHT.get(key);
    if (!work || wantsRefresh) {
      work = loadFolder(courseId, folderId, limit);
      INFLIGHT.set(key, work);
      work.then(() => { if (INFLIGHT.get(key) === work) INFLIGHT.delete(key); },
        () => { if (INFLIGHT.get(key) === work) INFLIGHT.delete(key); });
    }
    const result = await work;

    if (result.data.length || !result.error) {
      const body = {
        success: true,
        data: result.data,
        count: result.data.length,
        tabs: ['content'],
        source: 'nexttoppers',
        page: 1,
        limit,
        has_more: result.data.length >= limit,
      };
      MEM.set(key, { freshUntil: now + FRESH_MS, staleUntil: now + STALE_MS, body });
      if (MEM.size > 500) MEM.delete(MEM.keys().next().value);
      return sendJson(req, res, 200, Object.assign({}, body, { cache: 'miss' }), {
        'Cache-Control': 'public, max-age=60, s-maxage=60, stale-while-revalidate=600',
        'X-Cache': 'MISS',
        'Server-Timing': 'content;dur=' + (Date.now() - started),
      });
    }

    if (cached && cached.staleUntil > now) {
      const b = cached.body;
      return sendJson(req, res, 200, Object.assign({}, b, { cache: 'stale', source: 'cache' }), {
        'Cache-Control': 'public, max-age=30, s-maxage=60',
        'X-Cache': 'STALE',
      });
    }

    console.error('[CONTENT] failed course=' + courseId + ' folder=' + folderId + ' status=' + result.status + ' error=' + result.error + ' ms=' + (Date.now() - started));
    return sendJson(req, res, 502, {
      success: false,
      error: 'Content provider temporarily unavailable. Please try again later.',
    }, { 'Cache-Control': 'no-store' });
  } catch (err) {
    console.error('[CONTENT] CRITICAL:', err && err.message, err && err.stack);
    return sendJson(req, res, 500, { success: false, error: 'Internal server error' });
  }
}

async function diagHandler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!(await isAdminRequest(req))) return sendJson(req, res, 403, { success: false, error: 'Admin access required' });
  try {
    const q = req.query || {};
    const courseId = digits(q.course_id || q.content || q.courseId) || '264';
    const started = Date.now();
    const r = await nt.allContent({ courseId, folderId: '0', page: 1, limit: 5 });
    return sendJson(req, res, 200, {
      success: true,
      provider: 'nexttoppers',
      course_id: courseId,
      status: r.status,
      ok: r.ok,
      responseCode: r.responseCode,
      items: (r.data || []).length,
      ms: Date.now() - started,
    }, { 'Cache-Control': 'no-store' });
  } catch (e) {
    return sendJson(req, res, 500, { success: false, error: String((e && e.message) || e) });
  }
}

/* Compatibility helpers retained for partner-lessons / old imports. */
async function vendorGetOverview(courseId) {
  if (!nt) return { ok: false, status: 503, json: null, text: '' };
  const r = await nt.courseDetails(courseId);
  return { ok: r.ok, status: r.status, json: r.json, text: '' };
}
async function vendorGetFolder(courseId, folderId, limit) {
  const r = await nt.allContent({ courseId, folderId: folderId == null ? '0' : folderId, page: 1, limit: limit || 100 });
  return { items: r.data, status: r.status, error: r.error };
}

module.exports = handler;
module.exports.diag = diagHandler;
module.exports.vendorGetOverview = vendorGetOverview;
module.exports.vendorGetFolder = vendorGetFolder;
