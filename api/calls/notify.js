/* POST /api/calls/notify  (signed-in caller only)
   Body: { callId, toUids?, threadId?, video? }
   Sends a data-only, high-priority FCM "incoming call" push to every
   recipient of calls/{callId} so the Android PushService can post a
   full-screen-intent notification even when the app is closed. The call
   document itself is the source of truth: the caller must own it and it
   must still be ringing, and only its recorded recipients are notified. */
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
    if (!firestore || !fcm) return sendJson(req, res, 503, { success: false, error: 'Call notification service unavailable' });
    if (!rateLimit(req, res, 'calls-notify', 60, 60_000)) return;
    const identity = await authorize(req, {});
    if (!identity || !identity.uid) {
      return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    }
    const body = await readJsonBody(req);
    const callId = sanitizeText(body && body.callId, 128);
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(callId)) {
      return sendJson(req, res, 400, { success: false, error: 'A valid callId is required' });
    }

    const doc = await firestore.getDocument('calls', callId);
    if (!doc) return sendJson(req, res, 404, { success: false, error: 'Call not found' });
    const call = fieldsOf(doc);
    if (String(call.from || '') !== String(identity.uid)) {
      return sendJson(req, res, 403, { success: false, error: 'Only the caller can ring the recipients' });
    }
    if (call.state && call.state !== 'ringing') {
      return sendJson(req, res, 200, { success: true, skipped: call.state, sent: 0 });
    }

    const recorded = []
      .concat(Array.isArray(call.toUids) ? call.toUids : [])
      .concat(call.to ? [call.to] : []);
    const requested = Array.isArray(body.toUids) ? body.toUids.map((u) => sanitizeText(u, 128)) : [];
    // Only ever ring people recorded on the call document.
    const recipients = Array.from(new Set(
      (requested.length ? requested.filter((u) => recorded.includes(u)) : recorded)
        .map(String).filter(Boolean),
    )).filter((uid) => uid !== String(identity.uid)).slice(0, 50);
    if (!recipients.length) return sendJson(req, res, 200, { success: true, sent: 0, failed: 0 });

    const video = call.video !== false && !(body && body.video === false);
    const fromName = sanitizeText(call.fromName || body.fromName || 'Someone', 80);
    const group = call.group === true;
    const result = await fcm.sendToUsers(recipients, {
      call: true,
      type: 'call',
      title: fromName,
      body: video ? `Incoming ${group ? 'group ' : ''}video call…` : `Incoming ${group ? 'group ' : ''}voice call…`,
      ttlSeconds: 60,
      data: {
        type: 'call',
        call: 'true',
        callId,
        from: String(identity.uid),
        fromName,
        title: fromName,
        body: video ? 'Incoming video call' : 'Incoming voice call',
        video: video ? 'true' : 'false',
        group: group ? 'true' : 'false',
        threadId: sanitizeText((body && body.threadId) || call.threadId || '', 200),
      },
    });
    return sendJson(req, res, 200, { success: true, sent: result.sent || 0, failed: result.failed || 0, users: recipients.length });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not ring the recipients' : 'Call notification service temporarily unavailable',
    });
  }
};
