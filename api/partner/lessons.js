/* GET /api/partner/lessons?course=123&folder=0
 * Lesson/folder listing for a batch, proxied and scoped to the client's
 * content allowlist. Auth: Bearer skp1… (or x-sk-partner).
 */
'use strict';

const partner = require('../../lib/partner');

const MIRROR = 'https://nt.studybeepro.site';
const CACHE_MS = 2 * 60 * 1000;
const cache = new Map();

function digits(v, max) {
  const s = String(v == null ? '' : v);
  return /^\d{1,12}$/.test(s) ? s : '';
}

async function fetchFolder(course, folder) {
  const key = `${course}:${folder}`;
  const hit = cache.get(key);
  if (hit && Date.now() - hit.at < CACHE_MS) return hit.data;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 8000);
  try {
    const r = await fetch(`${MIRROR}/?content=${course}&folder=${folder}&_t=${Date.now()}`, {
      headers: { Accept: 'application/json', 'User-Agent': 'StudiKitEZ-Partner/1.0' },
      signal: ctrl.signal,
    });
    const j = await r.json().catch(() => null);
    const data = j && Array.isArray(j.data) ? j.data : (Array.isArray(j) ? j : []);
    cache.set(key, { at: Date.now(), data });
    if (cache.size > 500) cache.clear();
    return data;
  } catch {
    return (hit && hit.data) || [];
  } finally {
    clearTimeout(timer);
  }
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
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
