/* POST /api/partner/redeem
 * Called by the PARTNER page (cross-origin) to exchange the one-time login code
 * for a StudiKitEZ-issued partner session token. The request Origin must be a
 * host registered on that client, so a leaked code is useless anywhere else.
 *
 * Body: { clientId, code }
 */
'use strict';

const http = require('../../lib/http');
const partner = require('../../lib/partner');

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'POST') return partner.json(res, 405, { success: false, error: 'Use POST' }, origin);

  try {
    const host = partner.hostFromRequest(req);
    if (!origin || !host) {
      return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
    }
    if (!http.rateLimit(req, res, 'partner-redeem', 20, 10 * 60_000)) return;

    const body = await http.readJsonBody(req);
    const clientId = String(body.clientId || '').slice(0, 40);
    const code = String(body.code || '').slice(0, 300);

    const client = await partner.fetchClient(clientId);
    if (!client || client.status !== 'active') {
      return partner.json(res, 404, { success: false, error: 'Unknown client' }, origin);
    }
    if (!partner.hostAllowed(client, host)) {
      // Unregistered domain: same generic rejection, no hint about the system.
      return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
    }
    if (!partner.rateLimit(client.clientId, 600, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }

    const day = partner.dayKey();
    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, {
        success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.',
      }, origin);
    }

    const result = await partner.redeemTicket(req, code, client.clientId, host);
    partner.meter(req, client);

    return partner.json(res, 200, {
      success: true,
      token: result.token,
      expiresIn: Math.floor(partner.TOKEN_TTL_MS / 1000),
      user: { uid: result.user.uid, name: result.user.name, shortId: result.user.shortId },
      tenant: { clientId: client.clientId, name: client.name || '', prefix: client.prefix || '' },
      quota: { used: used + 1, limit: partner.quotaOf(client), day },
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    if (status >= 500) console.error('[partner/redeem]', (err && (err.stack || err.message)) || err);
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Sign-in failed') : 'Sign-in service unavailable',
    }, origin);
  }
};
