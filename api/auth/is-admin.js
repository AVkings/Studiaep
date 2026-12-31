/* POST /api/auth/is-admin
   Resolves the caller's staff role from a verified Firebase ID token. Staff
   access comes from a private email allowlist (owner) or users/{uid}.role.
   Never leaks internals/provider details. */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const verify = require('../../lib/verify');
const rbac = require('../../lib/rbac');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  if (!rateLimit(req, res, 'is-admin', 30, 60_000)) return;

  const authorization = String((req.headers && req.headers.authorization) || '');
  const match = authorization.match(/^Bearer\s+(\S+)$/i);
  if (!match) return sendJson(req, res, 401, { success: false, admin: false, error: 'Sign in required' });

  try {
    const identity = await verify.checkIdToken(match[1]);
    const user = await verify.userRecord(identity.uid, match[1]);
    if (user && user.banned) return sendJson(req, res, 403, { success: false, admin: false, error: 'Account unavailable' });
    if (user && user.suspended) return sendJson(req, res, 403, { success: false, admin: false, error: 'Account suspended' });
    const allowlisted = verify.adminEmails().includes(identity.email);
    let role = '';
    if (allowlisted) role = 'owner';
    else if (rbac.isStaffRole(user && user.role)) role = rbac.normalizeRole(user.role);
    const admin = !!role;

    /* Bootstrap the owner role once so Firestore helpers can see it without
       re-checking the allowlist; never downgrades an existing staff role. */
    if (allowlisted && firestore && !(user && rbac.isStaffRole(user.role))) {
      firestore.patchDocument('users', identity.uid, { role: { stringValue: 'owner' } }, ['role']).catch(() => {});
    }
    return sendJson(req, res, 200, {
      success: true,
      admin,
      staff: admin,
      uid: identity.uid,
      role: admin ? role : 'user',
      capabilities: admin ? rbac.capabilitiesFor(role) : [],
      via: allowlisted ? 'allowlist' : admin ? 'role' : 'none',
    });
  } catch (error) {
    console.error('[IS-ADMIN] error:', error && error.message);
    const status = error.status || 503;
    return sendJson(req, res, status, {
      success: false,
      admin: false,
      error: status < 500 ? error.message : 'Admin status unavailable',
    });
  }
};
