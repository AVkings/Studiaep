/* GET /api/partner/content
 * Partner-facing catalogue. Whole catalogue by default; if the client has an
 * allowlist, only those batch ids are returned.
 * Auth: Bearer skp1… (or x-sk-partner).
 */
'use strict';

const partner = require('../../lib/partner');

const UPSTREAM = 'https://nt.studybeepro.site/batches.json';
const CACHE_MS = 5 * 60 * 1000;
let cache = { at: 0, data: null };

function cleanBatch(b) {
  const id = String(b && b.id != null ? b.id : '').replace(/[^0-9]/g, '').slice(0, 8);
  const title = String((b && b.title) || '').trim().slice(0, 200);
  const thumbnail = String((b && b.thumbnail) || '');
  if (!id || !title || !/^https:\/\//i.test(thumbnail)) return null;
  return { id: Number(id), title, thumbnail };
}

async function loadCatalog() {
  if (cache.data && Date.now() - cache.at < CACHE_MS) return cache.data;
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 8000);
  try {
    const r = await fetch(`${UPSTREAM}?_t=${Date.now()}`, {
      headers: { Accept: 'application/json', 'User-Agent': 'StudiKitEZ-Partner/1.0' },
      signal: ctrl.signal,
    });
    const j = await r.json().catch(() => null);
    const raw = j && Array.isArray(j.new) ? j.new : (Array.isArray(j) ? j : []);
    const list = raw.map(cleanBatch).filter(Boolean);
    if (list.length) cache = { at: Date.now(), data: list };
    else if (!cache.data) cache = { at: Date.now(), data: [] };
    return cache.data;
  } catch {
    return cache.data || [];
  } finally {
    clearTimeout(timer);
  }
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET' && req.method !== 'POST') {
    return partner.json(res, 405, { success: false, error: 'Use GET' }, origin);
  }

  try {
    const who = await partner.requirePartner(req);
    const client = who.client;
    if (!partner.rateLimit(client.clientId, 600, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }
    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, {
        success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.',
      }, origin);
    }
    partner.meter(req, client);

    const all = await loadCatalog();
    const restricted = Array.isArray(client.contentAllowlist) && client.contentAllowlist.length > 0;
    const list = restricted
      ? all.filter((b) => partner.contentAllowed(client, b.id))
      : all;

    res.setHeader && res.setHeader('Cache-Control', 'private, max-age=60');
    return partner.json(res, 200, {
      success: true,
      restricted,
      total: list.length,
      batches: list,
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
