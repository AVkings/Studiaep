/* POST /api/auth/referral
   Referrer-side reward claiming. The client used to write users/{by}.freeUntil
   and referral_claims.granted directly; Firestore rules now deny both, so the
   grant is validated and written here (service account). */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit } = require('../../lib/http');
const verify = require('../../lib/verify');
const audit = require('../../lib/audit');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function decodeValue(v) {
  if (!v || typeof v !== 'object') return null;
  if ('stringValue' in v) return v.stringValue;
  if ('integerValue' in v) return Number(v.integerValue);
  if ('booleanValue' in v) return v.booleanValue;
  if ('doubleValue' in v) return Number(v.doubleValue);
  return null;
}
function rowOf(doc) {
  const out = { id: String((doc && doc.name) || '').split('/').pop() };
  const fields = (doc && doc.fields) || {};
  Object.keys(fields).forEach((k) => { out[k] = decodeValue(fields[k]); });
  return out;
}

const DAY = 24 * 3600 * 1000;

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Referral service unavailable' });
  if (!rateLimit(req, res, 'referral-claim', 12, 60_000)) return;

  try {
    const who = await verify.authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const uid = String(who.uid);

    const body = await readJsonBody(req, 4 * 1024);
    if (String(body.action || 'claim') !== 'claim') {
      return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
    }

    /* Find this referrer's pending claims: claim docs created by NEW users
       whose "by" points at the caller. Max 5 rewards per request. */
    const docs = await firestore.listDocuments('referral_claims', 300).catch(() => []);
    const pending = (docs || [])
      .map(rowOf)
      .filter((c) => c.by === uid && c.granted !== true && c.id && c.id !== uid)
      .slice(0, 5);
    if (!pending.length) return sendJson(req, res, 200, { success: true, granted: 0, freeDays: 0 });

    let granted = 0;
    const userDoc = await firestore.getDocument('users', uid).catch(() => null);
    const row = userDoc ? rowOf(userDoc) : {};
    const now = Date.now();
    let freeUntil = Math.max(Number(row.referralFreeUntil || 0), Number(row.freeUntil || 0), now);
    for (const claim of pending) {
      /* The claimed user must actually exist and be someone else. */
      const newUser = await firestore.getDocument('users', claim.id).catch(() => null);
      if (!newUser) continue;
      freeUntil += DAY;
      granted += 1;
      await firestore.patchDocument('referral_claims', claim.id, {
        granted: { booleanValue: true },
        grantedAt: { integerValue: String(now) },
        grantedTo: { stringValue: uid },
      }, ['granted', 'grantedAt', 'grantedTo']).catch(() => {});
    }
    if (!granted) return sendJson(req, res, 200, { success: true, granted: 0, freeDays: 0 });

    await firestore.patchDocument('users', uid, {
      referralFreeUntil: { integerValue: String(freeUntil) },
    }, ['referralFreeUntil']);
    await audit.writeAudit(req, { uid, email: who.email || '', role: 'user' }, {
      action: 'referral.self-grant', targetType: 'user', targetId: uid,
      reason: '', before: { referralFreeUntil: row.referralFreeUntil || 0 }, after: { referralFreeUntil: freeUntil, granted },
    }).catch(() => {});
    return sendJson(req, res, 200, {
      success: true,
      granted,
      freeDays: Math.max(0, Math.ceil((freeUntil - now) / DAY)),
    });
  } catch (error) {
    const status = error.status || 500;
    if (status >= 500) console.error('[REFERRAL]', error && error.message);
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not claim rewards' : 'Referral service temporarily unavailable',
    });
  }
};
