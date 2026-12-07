/* POST /api/partner/ticket
 * Called ONLY by our own partner sign-in page (same-origin) after the user has
 * authenticated with StudiKitEZ. Mints a single-use, 90s login code bound to
 * client + host + uid, and remembers which tenant this browser signed into.
 *
 * Body: { clientId, redirect }
 */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const partner = require('../../lib/partner');

function setTenantCookie(res, clientId, secure) {
  const parts = [
    `sk_tenant=${encodeURIComponent(clientId)}`,
    'Path=/',
    'SameSite=Lax',
    `Max-Age=${7 * 24 * 3600}`,
  ];
  if (secure) parts.push('Secure');
  if (typeof res.setHeader === 'function') {
    const existing = res.getHeader ? res.getHeader('Set-Cookie') : null;
    res.setHeader('Set-Cookie', existing ? [].concat(existing, parts.join('; ')) : parts.join('; '));
  }
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'POST') return partner.json(res, 405, { success: false, error: 'Use POST' }, origin);

  try {
    // Same-origin only: this endpoint mints login codes.
    const rawOrigin = String((req.headers && req.headers.origin) || '');
    let sameSite = !!(rawOrigin && partner.isOurOrigin(rawOrigin));
    if (!rawOrigin) {
      try {
        const ref = String((req.headers && (req.headers.referer || req.headers.referrer)) || '');
        const refOrigin = ref ? new URL(ref).origin : '';
        sameSite = !!(refOrigin && partner.isOurOrigin(refOrigin));
      } catch { sameSite = false; }
    }
    if (!sameSite) {
      return partner.json(res, 403, { success: false, error: 'Rejected' }, '');
    }
    if (!http.rateLimit(req, res, 'partner-ticket', 30, 10 * 60_000)) return;

    const body = await http.readJsonBody(req);
    const clientId = String(body.clientId || '').slice(0, 40);
    const redirect = String(body.redirect || '').slice(0, 500);

    const client = await partner.fetchClient(clientId);
    if (!client || client.status !== 'active') {
      return partner.json(res, 404, { success: false, error: 'Unknown client' }, origin);
    }

    let target;
    try { target = new URL(redirect); } catch { target = null; }
    if (!target || !/^https?:$/.test(target.protocol)) {
      return partner.json(res, 400, { success: false, error: 'Invalid redirect' }, origin);
    }
    const host = target.host.toLowerCase();
    if (!partner.hostAllowed(client, host)) {
      return partner.json(res, 403, { success: false, error: 'Domain is not registered for this client' }, origin);
    }
    if (!partner.isLocalHost(host) && target.protocol !== 'https:') {
      return partner.json(res, 400, { success: false, error: 'HTTPS required' }, origin);
    }

    const who = await verify.authorize(req, {});
    if (!who || !who.uid) {
      return partner.json(res, 401, { success: false, error: 'Sign in required' }, origin);
    }

    const ticket = await partner.issueTicket(req, client, who.uid, host, target.toString());
    setTenantCookie(res, client.clientId, !partner.isLocalHost(host));

    return partner.json(res, 200, {
      success: true,
      code: ticket.code,
      expiresIn: ticket.expiresIn,
      redirect: target.toString(),
      tenant: { clientId: client.clientId, name: client.name || '' },
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Sign-in failed') : 'Sign-in service unavailable',
    }, origin);
  }
};
