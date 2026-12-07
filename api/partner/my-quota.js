/* GET /api/partner/my-quota
 * Same-origin helper for the StudiKitEZ dashboard. Shows which partner site the
 * signed-in learner came through (if any) and today's shared request quota.
 */
'use strict';

const verify = require('../../lib/verify');
const partner = require('../../lib/partner');

function cookie(req, name) {
  const raw = String((req.headers && req.headers.cookie) || '');
  for (const part of raw.split(';')) {
    const i = part.indexOf('=');
    if (i < 0) continue;
    if (part.slice(0, i).trim() !== name) continue;
    try { return decodeURIComponent(part.slice(i + 1).trim()); } catch { return ''; }
  }
  return '';
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET') return partner.json(res, 405, { success: false, error: 'Use GET' }, origin);

  try {
    if (origin && !partner.isOurOrigin(origin)) {
      return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
    }
    const who = await verify.authorize(req, {});
    if (!who || !who.uid) return partner.json(res, 401, { success: false, error: 'Sign in required' }, origin);

    const clientId = String((req.query && req.query.client) || cookie(req, 'sk_tenant') || '').slice(0, 40);
    if (!clientId) return partner.json(res, 200, { success: true, tenant: null, quota: null }, origin);

    const client = await partner.fetchClient(clientId);
    if (!client || client.status !== 'active') {
      return partner.json(res, 200, { success: true, tenant: null, quota: null }, origin);
    }
    const isMember = String(client.tenantAdminUid || '') === String(who.uid) ||
      await partner.memberOf(client.clientId, who.uid);
    if (!isMember) {
      return partner.json(res, 200, { success: true, tenant: null, quota: null }, origin);
    }
    const limit = partner.quotaOf(client);
    const used = partner.usedToday(client.clientId);

    return partner.json(res, 200, {
      success: true,
      tenant: { clientId: client.clientId, name: client.name || '', prefix: client.prefix || '' },
      quota: { used, limit, remaining: Math.max(0, limit - used), day: partner.dayKey() },
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status === 401 ? 'Sign in required' : status < 500 ? (err.message || 'Unavailable') : 'Service unavailable',
    }, origin);
  }
};
