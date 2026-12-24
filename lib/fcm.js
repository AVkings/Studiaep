/* Firebase Cloud Messaging HTTP v1 sender.
   Uses the same service-account secret as Firestore. Tokens are stored under
   devices/{uid}/tokens/{sha256(token)} by /api/devices/register.

   Normal notifications include a system `notification` block so Android can
   display them even when the app process is dead. "Super" notifications and
   incoming calls are DATA-ONLY high-priority messages so PushService can build
   a full-screen-intent notification with custom sound/vibration. */
'use strict';

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const MESSAGING_SCOPE = 'https://www.googleapis.com/auth/firebase.messaging';

function projectId() {
  return String(process.env.FIREBASE_STUDIKI_PROJECT_ID || 'studiki');
}

function stringifyData(data) {
  const out = {};
  if (!data || typeof data !== 'object') return out;
  for (const [k, v] of Object.entries(data)) {
    if (v === undefined || v === null) continue;
    const key = String(k).replace(/[^A-Za-z0-9_]/g, '_').slice(0, 64);
    out[key] = typeof v === 'string' ? v.slice(0, 1800) : String(v).slice(0, 1800);
  }
  return out;
}

async function sendRaw(message) {
  if (!firestore) throw Object.assign(new Error('Messaging is not configured'), { status: 503 });
  const account = firestore.credentials();
  const token = await firestore.accessToken(account, MESSAGING_SCOPE);
  const url = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId())}/messages:send`;
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 10000);
  try {
    const response = await fetch(url, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ message }),
      signal: controller.signal,
    });
    const result = await response.json().catch(() => null);
    if (response.ok) return { ok: true, id: result && result.name };
    const code = result && result.error && result.error.status;
    const invalid = code === 'UNREGISTERED' || code === 'INVALID_ARGUMENT' || response.status === 404;
    return { ok: false, status: response.status, code, invalid, error: (result && result.error && result.error.message) || `HTTP ${response.status}` };
  } catch (error) {
    return { ok: false, status: 0, code: 'NETWORK', invalid: false, error: error.message || 'Network error' };
  } finally {
    clearTimeout(timer);
  }
}

/**
 * @param {string} fcmToken
 * @param {object} payload
 *   title, body, image, type, data, channelId, super, call, ttlSeconds
 */
/* Android notification channel for each backend notification kind. */
function channelForKind(kind) {
  const k = String(kind || 'general').toLowerCase();
  if (k === 'call' || k === 'incoming_call' || k === 'calls') return 'calls';
  if (k === 'super' || k === 'critical' || k === 'urgent' || k === 'alert') return 'super';
  if (k === 'reminder' || k === 'reminders' || k === 'study_reminder') return 'reminders';
  if (k === 'message' || k === 'chat' || k === 'dm' || k === 'group' || k === 'mention' || k === 'sallie') return 'messages';
  if (['lecture', 'video', 'pdf', 'test', 'quiz', 'course', 'learning', 'content', 'notes', 'flashcards'].includes(k)) return 'learning';
  if (['announcement', 'notice', 'broadcast', 'offer'].includes(k)) return 'announcements';
  if (['update', 'app_update', 'maintenance', 'release'].includes(k)) return 'updates';
  return 'general';
}

async function sendToToken(fcmToken, payload = {}) {
  const token = String(fcmToken || '').trim();
  if (!token) return { ok: false, invalid: true, error: 'Empty token' };
  const data = stringifyData(Object.assign({ type: payload.type || 'general' }, payload.data || {}));
  const isDataOnly = payload.super === true || payload.call === true || payload.type === 'call' || payload.dataOnly === true;
  const message = { token, data };
  if (!isDataOnly) {
    const title = String(payload.title || 'StudiKitEZ').slice(0, 120);
    const body = String(payload.body || '').slice(0, 600);
    message.notification = { title, body };
    if (payload.image) message.notification.image = String(payload.image).slice(0, 1000);
    message.android = {
      priority: 'HIGH',
      notification: {
        channel_id: String(payload.channelId || (payload.call ? 'calls' : payload.super ? 'super' : channelForKind(payload.kind || payload.type))),
        sound: 'default',
        default_vibrate_timings: true,
        ...(payload.image ? { image: String(payload.image).slice(0, 1000) } : {}),
        ...(payload.call ? { click_action: 'OPEN_CALL' } : payload.super ? { click_action: 'OPEN_SUPER' } : {}),
      },
    };
  } else {
    message.android = { priority: 'HIGH', ttl: `${Math.max(30, Number(payload.ttlSeconds) || 3600)}s` };
  }
  return sendRaw(message);
}

async function sendToTopic(topic, payload = {}) {
  const clean = String(topic || '').replace(/[^A-Za-z0-9_.~-]/g, '_').slice(0, 200);
  if (!clean) return { ok: false, error: 'Empty topic' };
  const isDataOnly = payload.super === true || payload.call === true || payload.dataOnly === true;
  const message = { topic: clean, data: stringifyData(Object.assign({ type: payload.type || 'general' }, payload.data || {})) };
  if (!isDataOnly) {
    message.notification = { title: String(payload.title || 'StudiKitEZ').slice(0, 120), body: String(payload.body || '').slice(0, 600) };
    if (payload.image) message.notification.image = String(payload.image).slice(0, 1000);
    message.android = { priority: 'HIGH', notification: { channel_id: String(payload.channelId || channelForKind(payload.kind || payload.type)), sound: 'default', default_vibrate_timings: true } };
  } else {
    message.android = { priority: 'HIGH' };
  }
  return sendRaw(message);
}

async function listUserTokens(uid) {
  if (!firestore) return [];
  try {
    const docs = await firestore.listDocuments(`devices/${uid}/tokens`, 100);
    return (docs || []).map((doc) => {
      const name = doc.name || '';
      const id = name.split('/').pop();
      const fields = doc.fields || {};
      return {
        id,
        token: (fields.token && fields.token.stringValue) || '',
        platform: (fields.platform && fields.platform.stringValue) || 'android',
      };
    }).filter((x) => x.token);
  } catch {
    return [];
  }
}

async function removeToken(uid, id) {
  if (!firestore) return;
  try { await firestore.deleteDocumentPath(`devices/${uid}/tokens/${id}`); } catch { /* best effort */ }
}

async function sendToUser(uid, payload = {}) {
  const tokens = await listUserTokens(uid);
  const results = [];
  for (const item of tokens) {
    const result = await sendToToken(item.token, payload);
    if (result.invalid) await removeToken(uid, item.id);
    results.push(result);
  }
  return { sent: results.filter((r) => r.ok).length, failed: results.filter((r) => !r.ok).length, total: tokens.length };
}

async function sendToUsers(uids, payload = {}) {
  const unique = Array.from(new Set((uids || []).map(String).filter(Boolean)));
  let sent = 0, failed = 0;
  const queue = unique.slice();
  const workers = Array.from({ length: Math.min(6, queue.length || 1) }, async () => {
    while (queue.length) {
      const uid = queue.shift();
      const result = await sendToUser(uid, payload);
      sent += result.sent;
      failed += result.failed;
    }
  });
  await Promise.all(workers);
  return { users: unique.length, sent, failed };
}

module.exports = { sendToToken, sendToUser, sendToUsers, sendToTopic, listUserTokens };
