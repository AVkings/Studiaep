/* GET /api/auth/app-me — current signed-in user for app + web clients.
   Uses authorize(): Firebase ID token (Bearer) OR backend-signed x-sk-session. */
'use strict';

const { sendJson, sendOptions, requireMethod } = require('../../lib/http');
const { authorize, checkSession, checkIdToken } = require('../../lib/verify');
const firestore = require('../../lib/firestore-admin');
const { isPremiumActive } = require('../../lib/subscription');

function decodeValue(v) {
  if (!v) return undefined;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.doubleValue !== undefined) return Number(v.doubleValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  if (v.nullValue !== undefined) return null;
  if (v.timestampValue !== undefined) return v.timestampValue;
  if (v.arrayValue) return (v.arrayValue.values || []).map(decodeValue);
  if (v.mapValue) return decodeFields(v.mapValue.fields || {});
  return undefined;
}
function decodeFields(fields) {
  const out = {};
  for (const k of Object.keys(fields || {})) out[k] = decodeValue(fields[k]);
  return out;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    let identity = null;
    try {
      identity = await authorize(req, {});
    } catch (err) {
      // Banned/suspended users still need to reach the app's blocked screen
      // and appeal. authorize() rejects them at the ban gate, so fall back
      // to verifying the credential itself (same approach as
      // /api/security/appeal) and return a stripped profile below.
      if (!err || err.status !== 403) throw err;
      const headers = req.headers || {};
      const bearer = String(headers.authorization || '');
      const bearerMatch = bearer.match(/^Bearer\s+(\S+)$/i);
      if (bearerMatch) {
        const u = await checkIdToken(bearerMatch[1]);
        if (u && u.uid) identity = { uid: u.uid, via: 'google' };
      }
      if (!identity) {
        const sess = headers['x-sk-session'] || (req.query && req.query.session);
        if (sess && !/^Bearer\s+\S+$/i.test(bearer)) {
          const u = checkSession(sess);
          if (u && u.uid) identity = { uid: u.uid, via: u.provider };
        }
      }
      if (!identity) throw err;
    }
    if (!identity || !identity.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const doc = await firestore.getDocument('users', identity.uid);
    const full = doc && doc.fields ? decodeFields(doc.fields) : {};
    // Self-heal stale suspensions: strikes were reset / ban lifted but the
    // `suspended` flag was left behind (older admin actions did this). An
    // account with 0 strikes and no ban is NOT restricted — clear the flag.
    if (full.suspended === true && full.banned !== true && !(Number(full.strikes) > 0)) {
      full.suspended = false;
      firestore.patchDocument('users', identity.uid, {
        suspended: { booleanValue: false },
        suspensionReason: { stringValue: '' },
      }, ['suspended', 'suspensionReason']).catch(() => {});
    }
    const restricted = full.banned === true || (full.suspended === true && Number(full.strikes) > 0);
    // Restricted accounts get ONLY what the blocked screen + appeal flow
    // need — never the full profile.
    const user = restricted ? {
      uid: identity.uid,
      displayName: full.displayName || full.name || '',
      banned: full.banned === true,
      suspended: full.suspended === true,
      strikes: Number(full.strikes) || 0,
      suspendedUntil: Number(full.suspendedUntil) || 0,
      banReason: full.banReason || full.suspensionReason || full.strikeReason || '',
      appealStatus: full.appealStatus || 'none',
      appealedAt: Number(full.appealedAt) || 0,
      telegramVerified: full.telegramVerified === true,
    } : full;
    user.uid = identity.uid;
    user.provider = user.provider || identity.via || '';
    user.premiumActive = isPremiumActive(user);
    if (!user.premiumActive) {
      user.profileFont = 'default';
      user.nameColor = '';
      user.tickColor = '';
      user.profileEffect = 'none';
    }
    return sendJson(req, res, 200, { success: true, user });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not load profile' : 'Profile is temporarily unavailable' });
  }
};
