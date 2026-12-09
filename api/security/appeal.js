/* POST /api/security/appeal
   Body: { message }
   Works while an account is suspended OR permanently banned: identity is
   verified without the ban gate. The appeal is written to the admin support
   thread for this learner (so it appears in the normal support inbox) and to
   the appeals collection for the admin dashboard. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { checkSession, checkIdToken } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let fcm = null;
try { fcm = require('../../lib/fcm'); } catch { fcm = null; }

function field(fields, key) {
  const f = fields && fields[key];
  if (!f) return undefined;
  if (f.stringValue !== undefined) return f.stringValue;
  if (f.integerValue !== undefined) return Number(f.integerValue);
  if (f.booleanValue !== undefined) return f.booleanValue;
  return undefined;
}

async function identify(req) {
  const headers = req.headers || {};
  const bearer = String(headers.authorization || '');
  if (/^Bearer\s+\S+$/i.test(bearer)) {
    const u = await checkIdToken(bearer.replace(/^Bearer\s+/i, ''));
    return u && u.uid ? { uid: u.uid, provider: 'google' } : null;
  }
  const sess = headers['x-sk-session'] || (req.query && req.query.session);
  if (!sess) return null;
  const u = checkSession(sess);
  return u && u.uid ? { uid: u.uid, provider: u.provider || 'phone' } : null;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Appeal service unavailable' });
    if (!rateLimit(req, res, 'appeal', 10, 10 * 60_000)) return;
    const who = await identify(req);
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const body = await readJsonBody(req);
    const message = sanitizeText(body.message || '', 1500).trim();
    if (message.length < 10) return sendJson(req, res, 400, { success: false, error: 'Please write at least 10 characters' });

    const userDoc = await firestore.getDocument('users', who.uid);
    const fields = (userDoc && userDoc.fields) || {};
    const now = Date.now();
    const lastAppeal = Number(field(fields, 'appealedAt') || 0);
    if (lastAppeal && now - lastAppeal < 12 * 3600 * 1000) {
      return sendJson(req, res, 429, { success: false, error: 'You already appealed recently. Please wait for a reply.' });
    }

    const name = String(field(fields, 'displayName') || field(fields, 'name') || '').slice(0, 60)
      || (who.provider === 'phone' ? 'Phone learner' : 'Learner');
    const strikes = Number(field(fields, 'strikes') || 0);
    const reason = String(field(fields, 'suspensionReason') || field(fields, 'banReason') || 'Security violation');
    const appealId = `${now}_${crypto.randomBytes(5).toString('hex')}`;

    await firestore.patchDocumentPath(`appeals/${appealId}`, {
      uid: { stringValue: who.uid },
      name: { stringValue: name },
      message: { stringValue: message },
      reason: { stringValue: reason },
      strikes: { integerValue: String(strikes) },
      banned: { booleanValue: field(fields, 'banned') === true },
      status: { stringValue: 'pending' },
      at: { integerValue: String(now) },
    });

    const threadId = `support__${who.uid}`;
    const mid = `${now}_${crypto.randomBytes(5).toString('hex')}`;
    const text = `APPEAL: ${message}`;
    try {
      await firestore.createDocumentPath(`threads/${threadId}/messages`, mid, {
        from: { stringValue: who.uid },
        name: { stringValue: name },
        authorRole: { stringValue: 'user' },
        text: { stringValue: text },
        at: { integerValue: String(now) },
        kind: { stringValue: 'appeal' },
      });
      const summary = {
        id: { stringValue: threadId },
        lastText: { stringValue: text.slice(0, 80) },
        lastAt: { integerValue: String(now) },
        lastBy: { stringValue: who.uid },
        lastRole: { stringValue: 'user' },
        kind: { stringValue: 'support' },
        uid: { stringValue: who.uid },
        name: { stringValue: name },
      };
      await firestore.patchDocumentPath(`threads/${threadId}`, summary, Object.keys(summary)).catch(() => {});
    } catch { /* appeal is still recorded in the appeals collection */ }

    await firestore.patchDocument('users', who.uid, {
      appealStatus: { stringValue: 'pending' },
      appealedAt: { integerValue: String(now) },
      appealReason: { stringValue: reason },
    }, ['appealStatus', 'appealedAt', 'appealReason']);

    if (fcm) {
      try {
        const users = await firestore.listDocuments('users', 300, 'role asc');
        const admins = (users || []).filter((doc) => {
          const f = doc.fields || {};
          const r = String(field(f, 'role') || '').toLowerCase();
          return r === 'admin' || r === 'owner';
        }).map((doc) => String(doc.name || '').split('/').pop()).filter(Boolean);
        if (admins.length) {
          await fcm.sendToUsers(admins, {
            title: 'New appeal',
            body: `${name} appealed a ${strikes >= 3 ? 'ban' : 'suspension'}.`,
            type: 'appeal',
            data: { route: 'admin:appeals', uid: who.uid },
          });
        }
      } catch { /* push is best effort */ }
    }

    return sendJson(req, res, 200, { success: true, appealId });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not submit appeal' : 'Appeal service temporarily unavailable',
    });
  }
};
