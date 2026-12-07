/* GET /api/partner/admin/overview?clientId=â€¦
 * Read-only tenant dashboard.
 *   - Super admin (ADMIN_EMAILS / role=admin): any client.
 *   - Tenant admin: only the client assigned to them (users.tenantAdmin).
 * Nothing here can modify data.
 */
'use strict';

const verify = require('../../../lib/verify');
const partner = require('../../../lib/partner');

function validId(v) { return /^skc_[a-f0-9]{8,32}$/.test(String(v || '')); }

async function resolveScope(req) {
  const requested = String((req.query && req.query.clientId) || '').slice(0, 40);

  try {
    await verify.requireAdmin(req);
    if (!validId(requested)) throw Object.assign(new Error('Choose a client'), { status: 400 });
    const client = await partner.fetchClient(requested);
    if (!client) throw Object.assign(new Error('Unknown client'), { status: 404 });
    return { role: 'admin', client };
  } catch (e) {
    if (e && e.status && e.status !== 401 && e.status !== 403) throw e;
  }

  const who = await verify.authorize(req, {});
  if (!who || !who.uid) throw Object.assign(new Error('Sign in required'), { status: 401 });
  const clients = await partner.listClients();
  const client = clients.find((c) => String(c.tenantAdminUid || '') === String(who.uid));
  if (!client) throw Object.assign(new Error('No tenant assigned to this account'), { status: 403 });
  if (requested && requested !== client.clientId) {
    throw Object.assign(new Error('No tenant assigned to this account'), { status: 403 });
  }
  return { role: 'tenant', client };
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET') return partner.json(res, 405, { success: false, error: 'Use GET' }, origin);
  if (origin && !partner.isOurOrigin(origin)) {
    return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
  }

  try {
    const scope = await resolveScope(req);
    const client = scope.client;
    const [members, messages, audit, used] = await Promise.all([
      partner.listMembers(client.clientId, 100).catch(() => []),
      partner.listMessages(client.clientId, 100).catch(() => []),
      scope.role === 'admin' ? partner.listAudit(client.clientId, 40).catch(() => []) : Promise.resolve([]),
      partner.todayUsage(client.clientId).catch(() => 0),
    ]);

    const limit = partner.quotaOf(client);
    const support = messages.filter((m) => m.kind === 'support').length;

    return partner.json(res, 200, {
      success: true,
      role: scope.role,
      client: {
        clientId: client.clientId,
        name: client.name || '',
        prefix: client.prefix || '',
        hosts: scope.role === 'admin' ? (client.hosts || []) : [],
        status: client.status || 'active',
        createdAt: Number(client.createdAt) || 0,
        restricted: Array.isArray(client.contentAllowlist) && client.contentAllowlist.length > 0,
        contentAllowlist: scope.role === 'admin' ? (client.contentAllowlist || []) : [],
        tenantAdminUid: client.tenantAdminUid || '',
      },
      quota: { used, limit, remaining: Math.max(0, limit - used), day: partner.dayKey() },
      members: members.map((m) => ({
        name: m.name || 'Learner',
        shortId: m.shortId || partner.sha256(m.uid || '').slice(0, 6),
        joinedAt: Number(m.at) || 0,
        lastSeen: Number(m.lastSeen) || 0,
      })),
      messages: messages.slice(-50).map((m) => ({
        name: m.name || 'Learner',
        text: m.text || '',
        kind: m.kind === 'support' ? 'support' : 'chat',
        at: Number(m.at) || 0,
      })),
      stats: { members: members.length, messages: messages.length, support },
      audit: scope.role === 'admin' ? audit.map((a) => ({
        event: a.event || '', at: Number(a.at) || 0, host: a.host || '', detail: a.detail || '',
      })) : [],
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status === 401 ? 'Sign in required' : status < 500 ? (err.message || 'Unavailable') : 'Service unavailable',
    }, origin);
  }
};
