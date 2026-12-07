/* /api/partner/admin/clients  (super admin only)
 * GET  â†’ every client key with hosts, quota, status and today's usage.
 * POST â†’ { action: "create" | "update" | "rotate" | "revoke" | "restore" | "assign" }
 *
 * Admins use the StudiKitEZ console; the browser sends a Firebase ID token so
 * verify.requireAdmin can check the ADMIN_EMAILS allowlist or role=admin.
 */
'use strict';

const crypto = require('crypto');
const http = require('../../../lib/http');
const verify = require('../../../lib/verify');
const partner = require('../../../lib/partner');
const firestore = require('../../../lib/firestore-admin');

function validId(v) { return /^skc_[a-f0-9]{8,32}$/.test(String(v || '')); }
function uidOk(v) { return /^[A-Za-z0-9_-]{6,128}$/.test(String(v || '')); }

function cleanHosts(input) {
  const out = [];
  for (const raw of Array.isArray(input) ? input.slice(0, 20) : []) {
    const h = partner.normalizeHost(raw);
    if (!h || h.length > 190 || !/^[a-z0-9.\-:\[\]]+$/.test(h)) continue;
    if (!out.includes(h)) out.push(h);
  }
  return out;
}

function cleanAllowlist(input) {
  const out = [];
  for (const raw of Array.isArray(input) ? input.slice(0, 300) : []) {
    const id = String(raw == null ? '' : raw).replace(/[^0-9]/g, '').slice(0, 8);
    if (id && !out.includes(id)) out.push(id);
  }
  return out;
}

function clampQuota(v) {
  const n = Number(v);
  if (!Number.isFinite(n)) return partner.DEFAULT_QUOTA;
  return Math.max(100, Math.min(1000000, Math.trunc(n)));
}

function publicClient(c) {
  return {
    clientId: c.clientId,
    name: c.name || '',
    prefix: c.prefix || '',
    hosts: Array.isArray(c.hosts) ? c.hosts : [],
    quota: partner.quotaOf(c),
    status: c.status || 'active',
    contentAllowlist: Array.isArray(c.contentAllowlist) ? c.contentAllowlist : [],
    tenantAdminUid: c.tenantAdminUid || '',
    createdAt: Number(c.createdAt) || 0,
    tokenVersion: Number(c.tokenVersion) || 1,
  };
}

async function guardAdmin(req) {
  try {
    return await verify.requireAdmin(req);
  } catch (e) {
    if (e && (e.status === 401 || e.status === 403 || e.status === 503)) throw e;
    throw Object.assign(new Error('Admin access required'), { status: 403 });
  }
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET' && req.method !== 'POST') {
    return partner.json(res, 405, { success: false, error: 'Use GET or POST' }, origin);
  }
  // Admin console is same-origin; block partner pages outright.
  if (origin && !partner.isOurOrigin(origin)) {
    return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
  }

  try {
    const admin = await guardAdmin(req);

    if (req.method === 'GET') {
      const clients = await partner.listClients();
      const out = await Promise.all(clients.slice(0, 100).map(async (c) => {
        const base = publicClient(c);
        base.usedToday = await partner.todayUsage(c.clientId).catch(() => 0);
        return base;
      }));
      out.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
      return partner.json(res, 200, { success: true, clients: out, quotaDefault: partner.DEFAULT_QUOTA }, origin);
    }

    const body = await http.readJsonBody(req);
    const action = String(body.action || '').slice(0, 20);

    if (action === 'create') {
      const name = partner.sanitizeText(body.name, 80);
      if (!name) return partner.json(res, 400, { success: false, error: 'Client name is required' }, origin);
      const hosts = cleanHosts(body.hosts);
      if (!hosts.length) return partner.json(res, 400, { success: false, error: 'Add at least one domain' }, origin);

      const clientId = `skc_${crypto.randomBytes(8).toString('hex')}`;
      const prefix = `SK-${crypto.randomBytes(2).toString('hex').toUpperCase()}`;
      const now = Date.now();
      await firestore.createDocument(partner.API_CLIENTS, clientId, {
        clientId: partner.S(clientId),
        name: partner.S(name),
        prefix: partner.S(prefix),
        hosts: partner.A(hosts),
        quota: partner.I(clampQuota(body.quota)),
        status: partner.S('active'),
        contentAllowlist: partner.A(cleanAllowlist(body.contentAllowlist)),
        tenantAdminUid: partner.S(''),
        tokenVersion: partner.I(1),
        createdAt: partner.I(now),
        createdBy: partner.S(String((admin && (admin.email || admin.uid)) || 'admin').slice(0, 120)),
      });
      partner.invalidateClient(clientId);
      partner.audit(req, clientId, 'client_created', { host: hosts[0], detail: name });
      const c = await partner.fetchClient(clientId, true);
      return partner.json(res, 200, { success: true, client: publicClient(c) }, origin);
    }

    const clientId = String(body.clientId || '');
    if (!validId(clientId)) return partner.json(res, 400, { success: false, error: 'Unknown client' }, origin);
    const current = await partner.fetchClient(clientId, true);
    if (!current) return partner.json(res, 404, { success: false, error: 'Unknown client' }, origin);

    if (action === 'update') {
      const fields = {};
      const mask = [];
      if (body.name !== undefined) {
        const name = partner.sanitizeText(body.name, 80);
        if (!name) return partner.json(res, 400, { success: false, error: 'Name is required' }, origin);
        fields.name = partner.S(name); mask.push('name');
      }
      if (body.hosts !== undefined) {
        const hosts = cleanHosts(body.hosts);
        if (!hosts.length) return partner.json(res, 400, { success: false, error: 'Add at least one domain' }, origin);
        fields.hosts = partner.A(hosts); mask.push('hosts');
      }
      if (body.quota !== undefined) {
        fields.quota = partner.I(clampQuota(body.quota)); mask.push('quota');
      }
      if (body.contentAllowlist !== undefined) {
        fields.contentAllowlist = partner.A(cleanAllowlist(body.contentAllowlist)); mask.push('contentAllowlist');
      }
      if (body.status !== undefined) {
        const st = body.status === 'paused' ? 'paused' : 'active';
        fields.status = partner.S(st); mask.push('status');
        if (st !== current.status) { fields.tokenVersion = partner.I(Number(current.tokenVersion || 1) + 1); mask.push('tokenVersion'); }
      }
      if (!mask.length) return partner.json(res, 400, { success: false, error: 'Nothing to update' }, origin);
      await firestore.patchDocument(partner.API_CLIENTS, clientId, fields, mask);
      partner.invalidateClient(clientId);
      partner.audit(req, clientId, 'client_updated', { detail: mask.join(',') });
      const c = await partner.fetchClient(clientId, true);
      return partner.json(res, 200, { success: true, client: publicClient(c) }, origin);
    }

    if (action === 'rotate' || action === 'revoke' || action === 'restore') {
      const next = Number(current.tokenVersion || 1) + 1;
      const status = action === 'revoke' ? 'revoked' : 'active';
      await firestore.patchDocument(partner.API_CLIENTS, clientId, {
        tokenVersion: partner.I(next), status: partner.S(status),
      }, ['tokenVersion', 'status']);
      partner.invalidateClient(clientId);
      partner.audit(req, clientId, `client_${action}`, {});
      const c = await partner.fetchClient(clientId, true);
      return partner.json(res, 200, { success: true, client: publicClient(c) }, origin);
    }

    if (action === 'assign') {
      const uid = String(body.uid || '').trim();
      if (uid && !uidOk(uid)) return partner.json(res, 400, { success: false, error: 'Invalid user id' }, origin);
      const previous = String(current.tenantAdminUid || '');
      await firestore.patchDocument(partner.API_CLIENTS, clientId, {
        tenantAdminUid: partner.S(uid),
      }, ['tenantAdminUid']);
      partner.invalidateClient(clientId);
      // Mirror on the user so the tenant console can find them, and clear a
      // previous holder so removing an admin really removes their access.
      try {
        if (previous && previous !== uid) {
          await firestore.patchDocument('users', previous, {
            tenantAdmin: partner.S(''), tenantAdminName: partner.S(''),
          }, ['tenantAdmin', 'tenantAdminName']);
        }
        if (uid) {
          await firestore.patchDocument('users', uid, {
            tenantAdmin: partner.S(clientId),
            tenantAdminName: partner.S(current.name || ''),
          }, ['tenantAdmin', 'tenantAdminName']);
        }
      } catch { /* non-fatal */ }
      partner.audit(req, clientId, uid ? 'tenant_admin_assigned' : 'tenant_admin_cleared', { uid });
      return partner.json(res, 200, { success: true, tenantAdminUid: uid }, origin);
    }

    return partner.json(res, 400, { success: false, error: 'Unknown action' }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Request failed') : 'Service unavailable',
    }, origin);
  }
};
