/* POST /api/auth/session
   Exchanges a Firebase ID token (Bearer) or a backend-signed x-sk-session for
   an HttpOnly, Secure, SameSite=Lax `sk_session` cookie so the token is never
   exposed to JavaScript (XSS-resistant). 
   Body: { action: "create" } (auth via Bearer or x-sk-session)
         { action: "clear"  } (logs out / clears cookie) */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, applyCors } = require('../../lib/http');
const { authorize, mintSession, checkSession } = require('../../lib/verify');
const crypto = require('crypto');

function parseCookies(h) { const out = {}; String(h || '').split(';').forEach(p => { const i = p.indexOf('='); if (i < 0) return; const k = p.slice(0, i).trim(); try { out[k] = decodeURIComponent(p.slice(i + 1).trim()); } catch { out[k] = p.slice(i + 1).trim(); } }); return out; }

function setSessionCookie(res, token, secure) {
  const parts = [`sk_session=${encodeURIComponent(token)}`, 'Path=/', 'HttpOnly', 'SameSite=Lax', `Max-Age=${30 * 24 * 3600}`];
  if (secure) parts.push('Secure');
  const v = parts.join('; ');
  const existing = res.getHeader ? res.getHeader('set-cookie') : null;
  if (typeof res.setHeader === 'function') res.setHeader('Set-Cookie', existing ? [].concat(existing, v) : v);
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'session', 60, 10 * 60_000)) return;
    const body = await readJsonBody(req);
    const action = String((body && body.action) || 'create');
    const headers = (req && req.headers) || {};
    const secure = String(headers['x-forwarded-proto'] || '').toLowerCase() === 'https' || String(headers.origin || '').startsWith('https://');

    if (action === 'clear') {
      if (typeof res.setHeader === 'function') res.setHeader('Set-Cookie', 'sk_session=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0' + (secure ? '; Secure' : ''));
      return sendJson(req, res, 200, { success: true, cleared: true });
    }

    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const provider = who.via === 'phone' ? 'phone' : 'google';
    const token = mintSession(who.uid, provider, 30 * 24 * 3600 * 1000);
    setSessionCookie(res, token, secure);
    return sendJson(req, res, 200, { success: true, uid: who.uid, provider });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Session failed' : 'Session service unavailable' });
  }
};
