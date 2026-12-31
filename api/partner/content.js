/* GET /api/partner/content
 * Partner-facing catalogue. Whole catalogue by default; if the client has an
 * allowlist, only those batch ids are returned.
 * Auth: Bearer skp1… (or x-sk-partner).
 */
'use strict';

const partner = require('../../lib/partner');
let bundled = null;
try { bundled = require('../../lib/batches.json'); } catch { bundled = { new: [], old: [] }; }

function cleanBatch(b) {
  const id = String(b && b.id != null ? b.id : '').replace(/[^0-9]/g, '').slice(0, 8);
  const title = String((b && b.title) || '').trim().slice(0, 200);
  const thumbnail = String((b && b.thumbnail) || '');
  if (!id || !title) return null;
  return { id: Number(id), title, thumbnail: /^https:\/\//i.test(thumbnail) ? thumbnail : '' };
}

function loadCatalog() {
  const raw = bundled && Array.isArray(bundled.new) ? bundled.new : (Array.isArray(bundled) ? bundled : []);
  return raw.map(cleanBatch).filter(Boolean);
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

    const all = loadCatalog();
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
