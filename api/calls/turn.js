/* GET /api/calls/turn -> short-lived-friendly ICE server list.
   Uses free public STUN by default. If TURN credentials are configured as
   Worker secrets (TURN_URL, TURN_USER, TURN_PASS) they are added for reliable
   calls on strict mobile networks. */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

function iceServers() {
  const urls = [];
  const turnUrl = String(process.env.TURN_URL || '').trim();
  if (turnUrl) {
    turnUrl.split(',').map((x) => x.trim()).filter(Boolean).forEach((u) => urls.push(u));
  }
  const user = String(process.env.TURN_USER || process.env.TURN_USERNAME || '').trim();
  const pass = String(process.env.TURN_PASS || process.env.TURN_PASSWORD || process.env.TURN_CREDENTIAL || '').trim();
  const servers = [
    { urls: ['stun:stun.l.google.com:19302', 'stun:stun1.l.google.com:19302'] },
  ];
  if (urls.length) {
    servers.push({ urls, ...(user ? { username: user } : {}), ...(pass ? { credential: pass } : {}) });
  }
  return servers;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    if (!rateLimit(req, res, 'calls-turn', 60, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    return sendJson(req, res, 200, { success: true, iceServers: iceServers() });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not load call configuration' : 'Call service temporarily unavailable',
    });
  }
};
