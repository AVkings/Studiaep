/* GET /api/courses/overview?course_id=264
   Course details + timetable for the Overview tab.

   The vendor overview payload is normalised here so the browser only ever sees
   StudiKitEZ routes and the stable shape:
     { success, course:{id,title,description,thumbnail,...}, timetable:{title,
       description,images:[...]}, tabs:[...] }
   Nothing in the response points at the upstream host. */
'use strict';

let http;
try { http = require('../../lib/http'); } catch { http = null; }

const CACHE_MS = 5 * 60 * 1000;
const cache = new Map();
const BROWSER_HEADERS = {
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
  Accept: 'application/json, text/plain, */*',
  'Accept-Language': 'en-US,en;q=0.9',
};

function sendJson(req, res, status, body) {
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
  if (!methods.includes(req.method)) { sendJson(req, res, 405, { success: false, error: 'Method not allowed' }); return false; }
  return true;
}
function rateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return true;
}
async function fetchUpstream(url, opts) {
  if (http && typeof http.fetchUpstream === 'function') return http.fetchUpstream(url, opts);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), (opts && opts.timeout) || 9000);
  try {
    const r = await fetch(url, { headers: (opts && opts.headers) || {}, signal: controller.signal });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* not json */ }
    return { ok: r.ok, status: r.status, text, json };
  } catch (e) {
    return { ok: false, status: 0, text: String((e && e.message) || e), json: null };
  } finally { clearTimeout(timer); }
}

/* Upstream base is derived from the configured media route, so there is one
   vendor default in the whole codebase instead of another hard-coded copy. */
function upstreamBase() {
  const explicit = String(process.env.COURSE_API_BASE || '').trim().replace(/\/+$/, '');
  if (/^https:\/\//i.test(explicit)) return explicit;
  try {
    if (http && typeof http.mediaRoutes === 'function') {
      const routes = http.mediaRoutes();
      if (routes && routes.nig) return new URL(routes.nig).origin;
    }
  } catch { /* fall through */ }
  return 'https://nt.studybeepro.site';
}

function cleanText(value, max) {
  return String(value == null ? '' : value)
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .trim()
    .slice(0, max || 50000);
}

/* Keep response free of vendor hosts. Images live on the CDN and are fine. */
function scrub(value) {
  if (typeof value === 'string') {
    return value
      .replace(/https?:\/\/(?:nt\.)?studybeepro\.site/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*nexttoppers\.com\b[^\s"'<>]*/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*studybeepro\.site\b[^\s"'<>]*/gi, '')
      .replace(/\bnext\s*toppers\b/gi, 'StudiKitEZ')
      .replace(/\bstudybeepro\b/gi, 'StudiKitEZ');
  }
  if (Array.isArray(value)) return value.map(scrub);
  if (value && typeof value === 'object') {
    const out = {};
    Object.keys(value).forEach((key) => { out[key] = scrub(value[key]); });
    return out;
  }
  return value;
}

function extractImages(html) {
  const out = [];
  const seen = new Set();
  String(html || '').replace(/<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*>/gi, (m, src) => {
    const url = String(src || '').trim();
    if (!/^https:\/\//i.test(url) || seen.has(url)) return m;
    seen.add(url);
    out.push(url);
    return m;
  });
  return out;
}

function findTimetable(tabs) {
  const list = Array.isArray(tabs) ? tabs : [];
  const tab = list.find((t) => t && /timetable|time table|schedule/i.test(String(t.title || ''))) ||
    list.find((t) => t && t.type === 'extra_overview') || null;
  if (!tab) return { title: 'Time Table', description: '', images: [] };
  const description = cleanText(tab.description || '', 60000);
  return {
    tab_id: tab.tab_id != null ? tab.tab_id : null,
    title: cleanText(tab.title || 'Time Table', 120),
    description,
    images: extractImages(description),
  };
}

function findDetails(tabs) {
  const overview = (Array.isArray(tabs) ? tabs : []).find((t) => t && t.type === 'overview');
  const blocks = (overview && Array.isArray(overview.data)) ? overview.data : [];
  const details = blocks.find((b) => b && b.layout_type === 'details');
  const item = details && Array.isArray(details.layout_data) ? details.layout_data[0] : null;
  return item || null;
}

function normalize(raw, courseId) {
  const tabs = scrub(Array.isArray(raw && raw.data) ? raw.data : []);
  const details = findDetails(tabs) || {};
  const timetable = findTimetable(tabs);
  const course = {
    id: String(details.id != null ? details.id : courseId),
    title: cleanText(details.title || 'Course', 200),
    description: cleanText(details.description || '', 80000),
    thumbnail: /^https:\/\//i.test(String(details.thumbnail || '')) ? String(details.thumbnail) : '',
    mrp: details.mrp != null ? String(details.mrp) : '',
    offer_price: details.offer_price != null ? String(details.offer_price) : '',
    start_date: details.start_date != null ? String(details.start_date) : '',
    end_date: details.end_date != null ? String(details.end_date) : '',
    is_purchased: details.is_purchased != null ? String(details.is_purchased) : '0',
    review_count: Number(details.review_count) || 0,
    average_rating: Number(details.average_rating) || 0,
  };
  return { success: true, course, timetable, tabs, source: 'course-overview' };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'course-overview', 90, 60_000)) return;

  const q = req.query || {};
  const courseId = String(q.course_id || q.course || q.id || '').replace(/[^0-9]/g, '').slice(0, 12);
  if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing course_id' });

  const force = String(q.refresh || '') === '1';
  const hit = cache.get(courseId);
  if (!force && hit && Date.now() - hit.at < CACHE_MS) {
    res.setHeader('Cache-Control', 'public, max-age=60, s-maxage=300, stale-while-revalidate=3600');
    return sendJson(req, res, 200, Object.assign({}, hit.data, { cached: true }));
  }

  const url = `${upstreamBase()}/api.php?action=overview&course_id=${encodeURIComponent(courseId)}`;
  let result = await fetchUpstream(url, { headers: BROWSER_HEADERS, timeout: 20000 });
  // The vendor now rejects unsigned overview calls (403). Retry via the signed
  // client shared with the content proxy (config scrape + JWT-style token).
  if (!result.ok || !result.json || !result.json.success) {
    try {
      const content = require('./content.js');
      const signed = typeof content.vendorGetOverview === 'function'
        ? await content.vendorGetOverview(courseId)
        : null;
      if (signed && signed.json && signed.json.success) {
        result = { ok: true, status: signed.status, json: signed.json, text: signed.text || '' };
      }
    } catch (e) {
      console.error('[OVERVIEW] signed retry failed:', e && e.message);
    }
  }
  if (!result.ok || !result.json || !result.json.success || !Array.isArray(result.json.data)) {
    try { const v = require('../../lib/vendor'); if (v && typeof v.noteDrift === 'function') v.noteDrift(req.ctx); } catch {}
    if (hit) {
      res.setHeader('Cache-Control', 'public, max-age=30, s-maxage=60');
      return sendJson(req, res, 200, Object.assign({}, hit.data, { cached: true, stale: true }));
    }
    return sendJson(req, res, 502, {
      success: false,
      error: 'Course details are temporarily unavailable. Please retry.',
    });
  }

  const data = normalize(result.json, courseId);
  cache.set(courseId, { at: Date.now(), data });
  res.setHeader('Cache-Control', 'public, max-age=60, s-maxage=300, stale-while-revalidate=3600');
  return sendJson(req, res, 200, Object.assign({}, data, { cached: false }));
};
