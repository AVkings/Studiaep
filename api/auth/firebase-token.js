/* POST /api/auth/firebase-token
   Exchanges a valid backend session (x-sk-session, Firebase ID token, or
   first-party cookie) for a Firebase Auth custom token. The app and website use
   this so phone and Google users share ONE identity across Firestore, the
   website and the Android app. */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST', 'GET'])) return;
  try {
    if (!firestore) throw Object.assign(new Error('Firebase is not configured'), { status: 503 });
    if (!rateLimit(req, res, 'firebase-token', 30, 60_000)) return;
    const identity = await authorize(req, {});
    const uid = String(identity && identity.uid || '');
    if (!uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const customToken = await firestore.mintCustomToken(uid, {
      provider: identity.via || 'session',
    });
    return sendJson(req, res, 200, { success: true, uid, customToken });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not create Firebase token' : 'Firebase is temporarily unavailable',
    });
  }
};
