/* POST|GET /api/partner/me
 * Returns the signed-in partner user plus live quota usage.
 * Auth: Bearer skp1… (or x-sk-partner header).
 */
'use strict';

const partner = require('../../lib/partner');

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);

  try {
    const who = await partner.requirePartner(req);
    const client = who.client;
    if (!partner.rateLimit(client.clientId, 900, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }
    const user = await partner.profile(who.uid);
    const limit = partner.quotaOf(client);
    const used = partner.usedToday(client.clientId);

    return partner.json(res, 200, {
      success: true,
      user: { uid: user.uid, name: user.name, shortId: user.shortId },
      tenant: { clientId: client.clientId, name: client.name || '', prefix: client.prefix || '' },
      quota: { used, limit, remaining: Math.max(0, limit - used) },
      content: { restricted: Array.isArray(client.contentAllowlist) && client.contentAllowlist.length > 0 },
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
