/* POST /api/auth/like — toggle a profile like.
   Server-side so the client never needs write access to users.likes or the
   top-level likes collection (keeps Firestore rules strict). */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function intOf(v) { return Number((v && v.integerValue) || 0) || 0; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'like', 60, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Like service unavailable' });
    const body = req.body && typeof req.body === 'object' ? req.body : {};
    const to = String(body.to || '').trim().slice(0, 128);
    if (!to || to === who.uid) return sendJson(req, res, 400, { success: false, error: 'Invalid profile' });

    const id = who.uid + '_' + to;
    const existing = await firestore.getDocument('likes', id).catch(() => null);
    const target = await firestore.getDocument('users', to).catch(() => null);
    const fields = (target && target.fields) || {};
    const current = intOf(fields.likes);

    let liked;
    if (existing) {
      await firestore.deleteDocument('likes', id);
      liked = false;
    } else {
      await firestore.createDocument('likes', id, {
        from: { stringValue: who.uid },
        to: { stringValue: to },
        at: { integerValue: String(Date.now()) },
      });
      liked = true;
    }
    const next = Math.max(0, current + (liked ? 1 : -1));
    await firestore.patchDocument('users', to, { likes: { integerValue: String(next) } }, ['likes']);
    return sendJson(req, res, 200, { success: true, liked, likes: next });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not update like' : 'Like temporarily unavailable' });
  }
};
