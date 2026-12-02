/* POST /api/auth/trial — grant a one-time 7-day free premium trial.
   Server-side only (service account) so clients cannot self-grant premium.
   Idempotent: only granted once per uid. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'trial', 20, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Trial service unavailable' });
    const doc = await firestore.getDocument('users', who.uid);
    const f = (doc && doc.fields) || {};
    const already = String(f.trialGranted && f.trialGranted.booleanValue) === 'true' || !!(f.subscription && f.subscription.mapValue);
    if (already) {
      return sendJson(req, res, 200, { success: true, granted: false, trial: f.subscription || null });
    }
    const now = Date.now();
    const trial = {
      active: { booleanValue: true },
      plan: { stringValue: 'trial' },
      startedAt: { integerValue: String(now) },
      expiry: { integerValue: String(now + 7 * 86400000) },
    };
    await firestore.patchDocument('users', who.uid, {
      trialGranted: { booleanValue: true },
      subscription: { mapValue: { fields: trial } },
    }, ['trialGranted', 'subscription']);
    return sendJson(req, res, 200, { success: true, granted: true, days: 7 });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Trial failed' : 'Trial temporarily unavailable' });
  }
};
