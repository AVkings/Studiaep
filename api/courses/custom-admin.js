/* POST /api/courses/custom-admin — list/create/delete custom lessons.
   Admin-only, uses the service account so Firestore rules stay strict. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function decodeValue(value) {
  if (!value || typeof value !== 'object') return null;
  if ('stringValue' in value) return value.stringValue;
  if ('integerValue' in value) return Number(value.integerValue);
  if ('doubleValue' in value) return Number(value.doubleValue);
  if ('booleanValue' in value) return value.booleanValue;
  if ('timestampValue' in value) return value.timestampValue;
  if ('nullValue' in value) return null;
  if (value.mapValue) return decodeFields(value.mapValue.fields || {});
  if (value.arrayValue) return (value.arrayValue.values || []).map(decodeValue);
  return null;
}
function decodeFields(fields) {
  const out = {};
  Object.keys(fields || {}).forEach((k) => { out[k] = decodeValue(fields[k]); });
  return out;
}
function idOf(doc) { return String((doc && doc.name) || '').split('/').pop(); }

async function requireAdmin(req, res, who) {
  const doc = await firestore.getDocument('users', who.uid).catch(() => null);
  const role = doc && doc.fields && doc.fields.role && doc.fields.role.stringValue;
  if (role !== 'admin') {
    sendJson(req, res, 403, { success: false, error: 'Admin access required' });
    return false;
  }
  return true;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'custom-admin', 60, 60_000)) return;
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Content service unavailable' });
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!(await requireAdmin(req, res, who))) return;

    const body = req.body && typeof req.body === 'object' ? req.body : {};
    const action = String(body.action || 'list');

    if (action === 'list') {
      const docs = await firestore.listDocuments('custom_content', 50, 'createdAt desc').catch(() => []);
      const lessons = (docs || []).map((d) => Object.assign({ id: idOf(d) }, decodeFields(d.fields || {})));
      return sendJson(req, res, 200, { success: true, lessons });
    }

    if (action === 'delete') {
      const id = String(body.id || '').slice(0, 80);
      if (!id) return sendJson(req, res, 400, { success: false, error: 'Missing lesson id' });
      await firestore.deleteDocument('custom_content', id);
      return sendJson(req, res, 200, { success: true });
    }

    if (action === 'create') {
      const courseId = String(body.courseId || '').trim().slice(0, 80);
      const title = String(body.title || '').trim().slice(0, 160);
      const videoUrl = String(body.videoUrl || '').trim().slice(0, 600);
      const kind = body.kind === 'live' ? 'live' : 'video';
      if (!courseId || !title || !videoUrl) return sendJson(req, res, 400, { success: false, error: 'Batch, title and URL are required' });
      if (!/^https?:\/\//i.test(videoUrl)) return sendJson(req, res, 400, { success: false, error: 'Enter a valid http(s) URL' });
      const id = Date.now().toString();
      await firestore.createDocument('custom_content', id, {
        courseId: { stringValue: courseId },
        title: { stringValue: title },
        videoUrl: { stringValue: videoUrl },
        kind: { stringValue: kind },
        active: { booleanValue: true },
        createdAt: { integerValue: String(Date.now()) },
      });
      return sendJson(req, res, 200, { success: true, id });
    }

    return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Request failed' : 'Content temporarily unavailable' });
  }
};
