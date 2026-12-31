/* Role based access control for StudiKitEZ staff tools.
   Roles: owner > admin > moderator > support > user.
   Privileged mutations must be enforced on the server with these capabilities. */
'use strict';

const ROLES = ['owner', 'admin', 'moderator', 'support', 'user'];

const CAPABILITIES = {
  owner: ['*'],
  admin: [
    'overview', 'users.view', 'users.moderate', 'users.subscription',
    'content.manage', 'comms.announce', 'comms.notify', 'comms.force', 'comms.notices',
    'support.manage', 'appeals.view', 'appeals.manage', 'community.moderate',
    'app.manage', 'referrals.manage', 'feedback.manage', 'audit.view', 'partner.manage',
    'ai.manage', 'ai.usage', 'ai.supervise',
  ],
  moderator: [
    'overview', 'users.view', 'users.moderate', 'appeals.view', 'appeals.manage',
    'community.moderate', 'audit.view',
  ],
  support: [
    'overview', 'users.view', 'support.manage', 'appeals.view', 'audit.view',
  ],
  user: [],
};

function normalizeRole(role) {
  const r = String(role || '').trim().toLowerCase();
  return ROLES.includes(r) ? r : 'user';
}

function isStaffRole(role) {
  return ['owner', 'admin', 'moderator', 'support'].includes(normalizeRole(role));
}

function capabilitiesFor(role) {
  const r = normalizeRole(role);
  return (CAPABILITIES[r] || []).slice();
}

function can(role, capability) {
  const caps = capabilitiesFor(role);
  if (caps.includes('*')) return true;
  if (!capability) return true;
  return caps.includes(capability);
}

module.exports = { ROLES, CAPABILITIES, normalizeRole, isStaffRole, capabilitiesFor, can };
