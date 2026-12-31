/* POST /api/messages/notify  (signed-in sender only)
   Body: { threadId, text?, fromName? }

   Sends a high-priority FCM push to every other member of the thread so a
   new chat message arrives (with sound + vibration) even when the app is
   closed or in the background. The thread document is the source of truth:
   only members recorded on it can be notified, and the caller must be one
   of them. The message body is capped because FCM data payloads are small. */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let fcm = null;
try { fcm = require('../../lib/fcm'); } catch { fcm = null; }

function value(field) {
  if (!field || typeof field !== 'object') return undefined;
  if (field.stringValue !== undefined) return field.stringValue;
  if (field.integerValue !== undefined) return Number(field.integerValue);
  if (field.booleanValue !== undefined) return field.booleanValue;
  if (field.arrayValue !== undefined) {
    return (field.arrayValue.values || []).map((v) => value(v)).filter((v) => v !== undefined);
  }
  return undefined;
}

function fieldsOf(doc) {
  const out = {};
  const fields = (doc && doc.fields) || {};
  Object.keys(fields).forEach((key) => { out[key] = value(fields[key]); });
  return out;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!firestore || !fcm) {
      return sendJson(req, res, 503, { success: false, error: 'Message notification service unavailable' });
    }
    if (!rateLimit(req, res, 'messages-notify', 120, 60_000)) return;
    const identity = await authorize(req, {});
    if (!identity || !identity.uid) {
      return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    }
    const body = await readJsonBody(req);
    const threadId = sanitizeText(body && body.threadId, 160);
    if (!/^[A-Za-z0-9_.:-]{1,160}$/.test(threadId)) {
      return sendJson(req, res, 400, { success: false, error: 'A valid threadId is required' });
    }

    const doc = await firestore.getDocument('threads', threadId).catch(() => null);
    if (!doc) return sendJson(req, res, 404, { success: false, error: 'Thread not found' });
    const thread = fieldsOf(doc);
    const recorded = []
      .concat(Array.isArray(thread.members) ? thread.members : [])
      .concat(threadId.includes('__') ? threadId.split('__') : [])
      .map(String)
      .filter(Boolean);
    if (!recorded.includes(String(identity.uid))) {
      return sendJson(req, res, 403, { success: false, error: 'Not a member of this thread' });
    }
    const recipients = Array.from(new Set(recorded)).filter((uid) => uid !== String(identity.uid) && uid !== 'sallie').slice(0, 50);
    if (!recipients.length) return sendJson(req, res, 200, { success: true, sent: 0, failed: 0 });

    const text = sanitizeText((body && body.text) || thread.lastText || 'New message', 300);
    const fromName = sanitizeText(
      (body && body.fromName) || thread.lastByName || identity.name || 'New message',
      80,
    );
    const group = thread.kind === 'group' || recorded.length > 2;
    const title = group && thread.title ? `${fromName} · ${sanitizeText(thread.title, 60)}` : fromName;
    const result = await fcm.sendToUsers(recipients, {
      type: 'message',
      kind: 'message',
      title,
      body: text,
      data: {
        type: 'message',
        kind: 'message',
        route: 'chat',
        threadId,
        from: String(identity.uid),
        fromName,
        title,
        body: text,
      },
    });
    return sendJson(req, res, 200, {
      success: true,
      sent: (result && result.sent) || 0,
      failed: (result && result.failed) || 0,
      users: recipients.length,
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not notify the recipients' : 'Message notification service temporarily unavailable',
    });
  }
};
