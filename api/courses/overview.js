/* GET /api/courses/overview?course_id=264
   Course details + timetable for the Overview tab (direct Next Toppers
   `POST /course/course-details`, public). Normalised so the browser only sees
   StudiKitEZ routes and the stable shape:
     { success, course:{id,title,description,thumbnail,...}, timetable:{...}, tabs:[...] } */
'use strict';

let http = null;
try { http = require('../../lib/http'); } catch { http = null; }
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch { nt = null; }
let bundled = null;
try { bundled = require('../../lib/batches.json'); } catch { bundled = null; }

const CACHE_MS = 5 * 60 * 1000;
const cache = new Map();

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

function cleanText(value, max) {
  return String(value == null ? '' : value)
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '')
    .trim()
    .slice(0, max || 50000);
}
function scrub(value) {
  if (nt && typeof nt.scrubVendor === 'function') return nt.scrubVendor(value);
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

function bundledTitle(courseId) {
  const all = [].concat((bundled && bundled.new) || [], (bundled && bundled.old) || []);
  const hit = all.find((b) => String(b && b.id) === String(courseId));
  return hit ? String(hit.title || '') : '';
}

function normalize(raw, courseId) {
  const tabs = scrub(Array.isArray(raw && raw.data) ? raw.data : []);
  const details = findDetails(tabs) || {};
  const timetable = findTimetable(tabs);
  const course = {
    id: String(details.id != null ? details.id : courseId),
    title: cleanText(details.title || bundledTitle(courseId) || 'Course', 200),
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
  return { success: true, course, timetable, tabs, source: 'nexttoppers' };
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

  let r = { ok: false, status: 502, json: null };
  if (nt) {
    try { r = await nt.courseDetails(courseId); } catch (e) { console.error('[OVERVIEW] course details failed:', e && e.message); }
  }
  if (!r.ok) {
    if (hit) {
      res.setHeader('Cache-Control', 'public, max-age=30, s-maxage=60');
      return sendJson(req, res, 200, Object.assign({}, hit.data, { cached: true, stale: true }));
    }
    // Graceful fallback: still render the course shell so content remains usable.
    const fallback = {
      success: true,
      course: {
        id: courseId,
        title: bundledTitle(courseId) || 'Course',
        description: '', thumbnail: '', mrp: '', offer_price: '',
        start_date: '', end_date: '', is_purchased: '0', review_count: 0, average_rating: 0,
      },
      timetable: { title: 'Time Table', description: '', images: [] },
      tabs: [],
      source: 'fallback',
    };
    return sendJson(req, res, 200, fallback, { 'Cache-Control': 'public, max-age=30, s-maxage=60' });
  }

  const data = normalize(r.json, courseId);
  cache.set(courseId, { at: Date.now(), data });
  res.setHeader('Cache-Control', 'public, max-age=60, s-maxage=300, stale-while-revalidate=3600');
  return sendJson(req, res, 200, Object.assign({}, data, { cached: false }));
};
