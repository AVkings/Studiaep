/* GET /api/partner/lessons?course=123&folder=0
 * Lesson/folder listing for a batch, proxied and scoped to the client's
 * content allowlist. Auth: Bearer skp1… (or x-sk-partner).
 *
 * Upstream note: the vendor serves the JSON folder list from its mirror
 * (`MIRROR_NIG_URL`, default nts.khatikgaurav38.workers.dev). The public
 * nt.studybeepro.site host returns the HTML app shell unless `action=content`
 * is used, and that action can fall back to a different course. So try the
 * mirror first, verify the payload really belongs to the requested course,
 * and never cache a failed lookup.
 */
'use strict';

const partner = require('../../lib/partner');

let http = null;
try { http = require('../../lib/http'); } catch { http = null; }

const DEFAULT_MIRROR = 'https://nts.khatikgaurav38.workers.dev';
const DEFAULT_PRIMARY = 'https://nt.studybeepro.site';
const CACHE_MS = 2 * 60 * 1000;
const UPSTREAM_TIMEOUT_MS = 7000;
const cache = new Map();

function digits(v, max) {
  const s = String(v == null ? '' : v);
  return /^\d{1,12}$/.test(s) ? s : '';
}

function trimBase(url, fallback) {
  try { return String(url || fallback).replace(/\/+$/, ''); } catch { return fallback; }
}

function bases() {
  let mirror = DEFAULT_MIRROR;
  let primary = DEFAULT_PRIMARY;
  try {
    if (http && typeof http.mirrorNig === 'function') mirror = trimBase(http.mirrorNig(), DEFAULT_MIRROR);
  } catch {}
  try {
    if (http && typeof http.mediaRoutes === 'function') {
      const routes = http.mediaRoutes();
      if (routes && routes.nig) primary = new URL(routes.nig).origin;
    }
  } catch {}
  return { mirror: trimBase(mirror, DEFAULT_MIRROR), primary: trimBase(primary, DEFAULT_PRIMARY) };
}

async function fetchJson(url) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), UPSTREAM_TIMEOUT_MS);
  try {
    const r = await fetch(url, {
      headers: { Accept: 'application/json', 'User-Agent': 'StudiKitEZ-Partner/1.0' },
      signal: ctrl.signal,
    });
    if (!r.ok) {
      console.log(`[partner/lessons] ${url} -> HTTP ${r.status}`);
      return null;
    }
    const j = await r.json().catch(() => null);
    if (!j || j.success !== true || !Array.isArray(j.data)) {
      console.log(`[partner/lessons] ${url} -> non-JSON/unsuccessful payload`);
      return null;
    }
    return j.data;
  } catch (err) {
    console.log(`[partner/lessons] ${url} -> ${err && err.message}`);
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function fetchFolder(course, folder) {
  const key = `${course}:${folder}`;
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < CACHE_MS) return hit.data;

  const { mirror, primary } = bases();
  const qs = `content=${encodeURIComponent(course)}&folder=${encodeURIComponent(folder)}&_t=${Date.now()}`;
  const candidates = [
    `${mirror}/?${qs}`,
    `${mirror}/api/nt?${qs}`,
    `${primary}/api/nt?action=content&${qs}`,
  ];

  for (const url of candidates) {
    const data = await fetchJson(url);
    if (!data) continue;

    // Some upstream responses ignore the course id and return a default course.
    // Reject those instead of silently serving the wrong catalogue.
    const ids = data.map((it) => String((it && it.course_id) || '')).filter(Boolean);
    if (ids.length && !ids.includes(String(course))) {
      console.log(`[partner/lessons] ${url} -> wrong course (${ids[0]})`);
      continue;
    }

    cache.set(key, { at: Date.now(), data });
    if (cache.size > 500) cache.clear();
    return data;
  }

  if (hit && Array.isArray(hit.data)) return hit.data;
  throw Object.assign(new Error('Lesson list temporarily unavailable'), { status: 502 });
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET') return partner.json(res, 405, { success: false, error: 'Use GET' }, origin);

  try {
    const who = await partner.requirePartner(req);
    const client = who.client;
    if (!partner.rateLimit(client.clientId, 600, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }
    const q = req.query || {};
    const course = digits(q.course || q.course_id, 12);
    const folder = digits(q.folder, 12) || '0';
    if (!course) return partner.json(res, 400, { success: false, error: 'Missing course' }, origin);
    if (!partner.contentAllowed(client, course)) {
      return partner.json(res, 403, { success: false, error: 'This course is not available for this client' }, origin);
    }
    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, {
        success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.',
      }, origin);
    }
    partner.meter(req, client);
    const items = await fetchFolder(course, folder);

    return partner.json(res, 200, {
      success: true,
      course,
      folder,
      items: items.map((it) => ({
        id: String((it && (it.entity_id != null ? it.entity_id : it.id)) || ''),
        type: String((it && it.type) || ''),
        title: String((it && (it.title || it.name)) || '').slice(0, 200),
      })).filter((it) => it.id),
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    if (status >= 500) console.error('[partner/lessons]', (err && (err.stack || err.message)) || err);
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
