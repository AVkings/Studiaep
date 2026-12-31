/* GET /api/partner/lessons?course=123&folder=0
 * Lesson/folder listing for a batch, proxied through Next Toppers content API
 * and scoped to the client's content allowlist. Auth: Bearer skp1… */
'use strict';

const partner = require('../../lib/partner');
let content = null;
try { content = require('../courses/content.js'); } catch { content = null; }

function digits(v) {
  const s = String(v == null ? '' : v);
  return /^\d{1,12}$/.test(s) ? s : '';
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
    const course = digits(q.course || q.course_id);
    const folder = digits(q.folder) || '0';
    if (!course) return partner.json(res, 400, { success: false, error: 'Missing course' }, origin);
    if (!partner.contentAllowed(client, course)) {
      return partner.json(res, 403, { success: false, error: 'This course is not available for this client' }, origin);
    }
    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, { success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.' }, origin);
    }
    partner.meter(req, client);

    if (!content || typeof content.vendorGetFolder !== 'function') {
      return partner.json(res, 503, { success: false, error: 'Content service unavailable' }, origin);
    }
    const r = await content.vendorGetFolder(course, folder, 100);
    const items = Array.isArray(r && r.items) ? r.items : [];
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
