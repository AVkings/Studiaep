/* Admin appeals queue.
   GET  /api/admin/appeals                      -> pending/handled appeals
   POST /api/admin/appeals { id, action, note } -> warn | unban | uphold */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
const audit = require('../../lib/audit');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function value(f, key) {
  const v = f && f[key];
  if (!v) return undefined;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  return undefined;
}

function decode(doc) {
  const f = doc.fields || {};
  return {
    id: String(doc.name || '').split('/').pop(),
    uid: String(value(f, 'uid') || ''),
    name: String(value(f, 'name') || ''),
    message: String(value(f, 'message') || ''),
    reason: String(value(f, 'reason') || ''),
    strikes: Number(value(f, 'strikes') || 0),
    banned: value(f, 'banned') === true,
    status: String(value(f, 'status') || 'pending'),
    note: String(value(f, 'adminNote') || ''),
    at: Number(value(f, 'at') || 0),
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    const actor = await requireAdmin(req, req.method === 'POST' ? 'appeals.manage' : 'appeals.view');
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Appeals service unavailable' });
    if (!rateLimit(req, res, 'admin-appeals', 90, 60_000)) return;

    if (req.method === 'POST') {
      const body = await readJsonBody(req);
      const id = sanitizeText(body.id || '', 160);
      const action = sanitizeText(body.action || '', 20);
      const note = sanitizeText(body.note || '', 800);
      if (!id || !['warn', 'unban', 'uphold'].includes(action)) {
        return sendJson(req, res, 400, { success: false, error: 'Valid appeal id and action are required' });
      }
      const doc = await firestore.getDocument('appeals', id);
      if (!doc) return sendJson(req, res, 404, { success: false, error: 'Appeal not found' });
      const appeal = decode(doc);
      const now = Date.now();
      const userPatch = {
        appealStatus: { stringValue: action === 'unban' ? 'accepted' : action === 'warn' ? 'warned' : 'rejected' },
        appealReviewedAt: { integerValue: String(now) },
      };
      if (action === 'unban') {
        userPatch.banned = { booleanValue: false };
        userPatch.suspended = { booleanValue: false };
        userPatch.strikes = { integerValue: '0' };
        userPatch.unbannedAt = { integerValue: String(now) };
      } else if (action === 'warn') {
        userPatch.banned = { booleanValue: false };
        userPatch.suspended = { booleanValue: false };
        userPatch.warnedAt = { integerValue: String(now) };
      }
      await firestore.patchDocument('users', appeal.uid, userPatch, Object.keys(userPatch));
      await firestore.patchDocument('appeals', id, {
        status: { stringValue: action === 'uphold' ? 'rejected' : 'accepted' },
        adminAction: { stringValue: action },
        adminNote: { stringValue: note },
        reviewedAt: { integerValue: String(now) },
      }, ['status', 'adminAction', 'adminNote', 'reviewedAt']);

      try {
        const threadId = `support__${appeal.uid}`;
        const mid = `${now}_${crypto.randomBytes(5).toString('hex')}`;
        const text = action === 'unban'
          ? `Appeal accepted. Your account has been restored.${note ? ` Note: ${note}` : ''}`
          : action === 'warn'
            ? `Appeal reviewed. Your account is restored with a warning.${note ? ` Note: ${note}` : ''}`
            : `Appeal reviewed and declined.${note ? ` Note: ${note}` : ''}`;
        await firestore.createDocumentPath(`threads/${threadId}/messages`, mid, {
          from: { stringValue: 'admin' },
          name: { stringValue: 'Studio team' },
          authorRole: { stringValue: 'admin' },
          text: { stringValue: text },
          at: { integerValue: String(now) },
          kind: { stringValue: 'appeal' },
        });
        await firestore.patchDocumentPath(`threads/${threadId}`, {
          lastText: { stringValue: text.slice(0, 80) },
          lastAt: { integerValue: String(now) },
          lastBy: { stringValue: 'admin' },
          lastRole: { stringValue: 'admin' },
        }, ['lastText', 'lastAt', 'lastBy', 'lastRole']).catch(() => {});
      } catch { /* decision is already stored */ }
      await audit.writeAudit(req, actor, {
        action: 'appeal.' + action, targetType: 'appeal', targetId: id, reason: note,
        before: { status: appeal.status, banned: appeal.banned, strikes: appeal.strikes },
        after: { status: action === 'uphold' ? 'rejected' : 'accepted', adminAction: action, uid: appeal.uid },
      });

      return sendJson(req, res, 200, { success: true, action });
    }

    const docs = await firestore.listDocuments('appeals', 120, 'at desc');
    const appeals = (docs || []).map(decode).filter((a) => a.id);
    return sendJson(req, res, 200, {
      success: true,
      appeals,
      pending: appeals.filter((a) => a.status === 'pending').length,
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not load appeals' : 'Appeals service temporarily unavailable',
    });
  }
};
