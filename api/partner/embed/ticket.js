/* POST /api/partner/embed/ticket
 * Exchanges the partner user token for a short-lived (3 min) playback ticket
 * consumed by /api/media/play. Bound to client + user + course + content.
 *
 * Body: { courseId, contentId }
 */
'use strict';

const http = require('../../../lib/http');
const partner = require('../../../lib/partner');

function digits(v, max) {
  const s = String(v == null ? '' : v);
  return /^\d{1,12}$/.test(s) ? s : '';
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'POST') return partner.json(res, 405, { success: false, error: 'Use POST' }, origin);

  try {
    const who = await partner.requirePartner(req);
    const client = who.client;
    if (!partner.rateLimit(client.clientId, 900, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }

    const body = await http.readJsonBody(req);
    const courseId = digits(body.courseId || body.course_id, 12);
    const contentId = digits(body.contentId || body.content_id, 12);
    if (!courseId || !contentId) {
      return partner.json(res, 400, { success: false, error: 'Missing lesson' }, origin);
    }
    if (!partner.contentAllowed(client, courseId)) {
      return partner.json(res, 403, { success: false, error: 'This lesson is not available for this client' }, origin);
    }

    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, {
        success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.',
      }, origin);
    }
    partner.meter(req, client);
    partner.audit(req, client.clientId, 'embed', {
      uid: who.uid, host: who.host, ip: partner.clientIp(req), detail: `${courseId}/${contentId}`,
    });

    return partner.json(res, 200, {
      success: true,
      pt: partner.mintMediaTicket(client, who.uid, courseId, contentId),
      expiresIn: 180,
      watermark: `${client.prefix || 'SK'} Â· ${partner.sha256(who.uid).slice(0, 6)}`,
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
