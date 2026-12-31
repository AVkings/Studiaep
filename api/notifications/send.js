/* POST /api/notifications/send  (admin only)
   Body: {
     title, body, kind?, route?, image?, super?, data?,
     audience: "user"|"all"|"batch"|"premium"|"role",
     uid?, uids?, batchId?, role?, scheduleAt?
   }
   Single-user / role / premium sends create in-app notification documents and
   push immediately (capped). "all" and "batch" use FCM topics plus a broadcast
   document so a large audience is one API call instead of thousands. Scheduled
   sends are queued in notification_jobs and processed by the 5-minute cron. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
const audit = require('../../lib/audit');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let fcm = null;
try { fcm = require('../../lib/fcm'); } catch { fcm = null; }

function newId() { return `${Date.now()}_${crypto.randomBytes(6).toString('hex')}`; }

function value(f, key) {
  const v = f && f[key];
  if (!v) return undefined;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  if (v.mapValue !== undefined) return v.mapValue.fields || {};
  return undefined;
}

function notificationFields(payload, now) {
  return {
    title: { stringValue: sanitizeText(payload.title || 'StudiKitEZ', 120) },
    body: { stringValue: sanitizeText(payload.body || '', 700) },
    kind: { stringValue: sanitizeText(payload.kind || 'general', 40) },
    route: { stringValue: sanitizeText(payload.route || '', 200) },
    image: { stringValue: String(payload.image || '').slice(0, 1000) },
    super: { booleanValue: payload.super === true },
    read: { booleanValue: false },
    at: { integerValue: String(now) },
    createdAt: { integerValue: String(now) },
  };
}

function pushPayload(payload) {
  return {
    title: payload.title,
    body: payload.body,
    image: payload.image,
    type: payload.kind || 'general',
    super: payload.super === true,
    // Incoming calls must arrive data-only so Android can post its own
    // full-screen-intent notification while the app process is dead.
    call: payload.kind === 'call' || (payload.data && (payload.data.call === true || payload.data.call === 'true')),
    ttlSeconds: payload.kind === 'call' ? 60 : undefined,
    data: Object.assign({ route: payload.route || '' }, payload.data || {}),
  };
}

async function deliverToUids(uids, payload) {
  const now = Date.now();
  const unique = Array.from(new Set(uids.map(String).filter(Boolean))).slice(0, 500);
  let written = 0;
  for (const uid of unique) {
    try {
      await firestore.patchDocumentPath(`users/${uid}/notifications/${newId()}`, notificationFields(payload, now));
      written++;
    } catch { /* keep going */ }
  }
  let push = { users: 0, sent: 0, failed: 0 };
  if (fcm && unique.length) push = await fcm.sendToUsers(unique, pushPayload(payload));
  return { users: unique.length, written, push };
}

async function broadcast(payload, audience, batchId) {
  const now = Date.now();
  const id = newId();
  const fields = {
    title: { stringValue: sanitizeText(payload.title || 'StudiKitEZ', 120) },
    body: { stringValue: sanitizeText(payload.body || '', 700) },
    kind: { stringValue: sanitizeText(payload.kind || 'general', 40) },
    route: { stringValue: sanitizeText(payload.route || '', 200) },
    image: { stringValue: String(payload.image || '').slice(0, 1000) },
    audience: { stringValue: audience },
    at: { integerValue: String(now) },
    createdAt: { integerValue: String(now) },
  };
  if (batchId) fields.batchId = { stringValue: sanitizeText(batchId, 160) };
  await firestore.patchDocumentPath(`broadcasts/${id}`, fields);
  const topic = audience === 'batch' ? `batch_${String(batchId || '').replace(/[^A-Za-z0-9_.~-]/g, '_')}` : 'all';
  let push = null;
  if (fcm) push = await fcm.sendToTopic(topic, pushPayload(payload));
  return { id, topic, push };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    const actor = await requireAdmin(req, 'comms.notify');
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Notification service unavailable' });
    if (!rateLimit(req, res, 'notify-send', 60, 60_000)) return;
    const body = await readJsonBody(req);
    const payload = {
      title: sanitizeText(body.title || '', 120),
      body: sanitizeText(body.body || '', 700),
      kind: sanitizeText(body.kind || 'general', 40),
      route: sanitizeText(body.route || '', 200),
      image: String(body.image || '').slice(0, 1000),
      super: body.super === true || String(body.super) === '1',
      data: body.data && typeof body.data === 'object' ? body.data : {},
    };
    if (!payload.title) return sendJson(req, res, 400, { success: false, error: 'Title is required' });
    const audience = sanitizeText(body.audience || 'user', 20);
    const scheduleAt = Number(body.scheduleAt || 0);
    const future = scheduleAt > Date.now() + 30_000;

    if (audience === 'user') {
      const uids = Array.isArray(body.uids) ? body.uids : [body.uid];
      const clean = uids.map((u) => sanitizeText(u, 128)).filter(Boolean);
      if (!clean.length) return sendJson(req, res, 400, { success: false, error: 'A user id is required' });
      if (!future) {
        const result = await deliverToUids(clean, payload);
        await audit.writeAudit(req, actor, { action: 'notification.send', targetType: 'users', targetId: clean.join(',').slice(0, 180), reason: '', before: null, after: { title: payload.title, audience: 'user', count: clean.length, immediate: true } });
        return sendJson(req, res, 200, { success: true, immediate: true, result });
      }
      const jobId = newId();
      await firestore.patchDocumentPath(`notification_jobs/${jobId}`, {
        payload: { stringValue: JSON.stringify(payload) },
        audience: { stringValue: 'uids' },
        uids: { stringValue: JSON.stringify(clean) },
        status: { stringValue: 'pending' },
        createdAt: { integerValue: String(Date.now()) },
        scheduledAt: { integerValue: String(scheduleAt) },
      });
      await audit.writeAudit(req, actor, { action: 'notification.schedule', targetType: 'users', targetId: clean.join(',').slice(0, 180), reason: '', before: null, after: { title: payload.title, audience: 'user', count: clean.length, scheduledAt: scheduleAt } });
      return sendJson(req, res, 200, { success: true, queued: true, jobId });
    }

    if (!future && (audience === 'all' || audience === 'batch')) {
      if (audience === 'batch' && !body.batchId) {
        return sendJson(req, res, 400, { success: false, error: 'Batch id is required' });
      }
      const result = await broadcast(payload, audience, body.batchId);
      await audit.writeAudit(req, actor, { action: 'notification.broadcast', targetType: audience === 'batch' ? 'batch' : 'all', targetId: String(body.batchId || 'all').slice(0, 160), reason: '', before: null, after: { title: payload.title, audience, topic: result.topic } });
      return sendJson(req, res, 200, { success: true, immediate: true, ...result });
    }

    if (!future && (audience === 'premium' || audience === 'role')) {
      const docs = await firestore.listDocuments('users', 500);
      const wantedRole = sanitizeText(body.role || 'user', 40).toLowerCase();
      const uids = [];
      for (const doc of docs || []) {
        const f = doc.fields || {};
        const uid = String(doc.name || '').split('/').pop();
        if (!uid) continue;
        const role = String(value(f, 'role') || 'user').toLowerCase();
        if (audience === 'role' && role !== wantedRole) continue;
        if (audience === 'premium') {
          const premium = value(f, 'premiumActive') === true || role === 'admin' || role === 'owner';
          if (!premium) continue;
        }
        uids.push(uid);
      }
      const result = await deliverToUids(uids, payload);
      await audit.writeAudit(req, actor, { action: 'notification.send', targetType: audience, targetId: sanitizeText(body.role || 'premium', 40), reason: '', before: null, after: { title: payload.title, audience, count: result.users } });
      return sendJson(req, res, 200, { success: true, immediate: true, result });
    }

    const jobId = newId();
    const fields = {
      payload: { stringValue: JSON.stringify(payload) },
      audience: { stringValue: audience },
      status: { stringValue: 'pending' },
      createdAt: { integerValue: String(Date.now()) },
      scheduledAt: { integerValue: String(scheduleAt || Date.now()) },
    };
    if (audience === 'batch') fields.batchId = { stringValue: sanitizeText(body.batchId || '', 160) };
    if (audience === 'role') fields.role = { stringValue: sanitizeText(body.role || 'user', 40) };
    await firestore.patchDocumentPath(`notification_jobs/${jobId}`, fields);
    await audit.writeAudit(req, actor, { action: 'notification.schedule', targetType: audience, targetId: sanitizeText(body.role || body.batchId || 'all', 160), reason: '', before: null, after: { title: payload.title, audience, scheduledAt: scheduleAt } });
    return sendJson(req, res, 200, { success: true, queued: true, jobId });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not send notification' : 'Notification service temporarily unavailable',
    });
  }
};
