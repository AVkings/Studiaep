/* POST /api/courses/custom-admin — manage custom course content.
   Admin-only, uses the service account so Firestore rules stay strict. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize, requireAdmin: requireStaff } = require('../../lib/verify');
const audit = require('../../lib/audit');
const crypto = require('crypto');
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
function isYoutubeUrl(value) {
  try {
    const url = new URL(value);
    return ['youtube.com', 'www.youtube.com', 'm.youtube.com', 'youtu.be', 'www.youtube-nocookie.com'].includes(url.hostname.toLowerCase());
  } catch { return false; }
}
function isHttpsUrl(value) {
  try { return new URL(value).protocol === 'https:'; } catch { return false; }
}
function fieldValue(fields, name) {
  const field = fields && fields[name];
  if (!field) return '';
  if (field.stringValue !== undefined) return String(field.stringValue);
  if (field.booleanValue !== undefined) return field.booleanValue;
  return '';
}

async function deleteTree(id, courseId, seen, allDocuments) {
  if (seen.has(id)) return 0;
  seen.add(id);
  const doc = await firestore.getDocument('custom_content', id);
  if (!doc) return 0;
  const data = decodeFields(doc.fields || {});
  if (courseId && String(data.courseId || '') !== courseId) return 0;

  let deleted = 0;
  if (data.kind === 'folder') {
    allDocuments = allDocuments || await firestore.listAllDocuments('custom_content', 10000, 'createdAt desc');
    const children = allDocuments.filter((child) => {
      const fields = decodeFields(child.fields || {});
      return String(fields.courseId || '') === String(data.courseId || '') && String(fields.parentId || '') === id;
    });
    for (const child of children) deleted += await deleteTree(idOf(child), String(data.courseId || ''), seen, allDocuments);
  }
  await firestore.deleteDocument('custom_content', id);
  return deleted + 1;
}

function storedFields(courseId, title, contentType, sourceType, isLive, fallbackUrl, parentId) {
  return {
    courseId: { stringValue: courseId },
    title: { stringValue: title },
    contentType: { stringValue: contentType },
    fileType: { integerValue: contentType === 'pdf' ? '1' : '2' },
    sourceType: { stringValue: sourceType },
    isLive: { booleanValue: isLive },
    fallbackUrl: { stringValue: fallbackUrl },
    parentId: { stringValue: parentId },
    kind: { stringValue: isLive ? 'live' : contentType },
    liveState: { stringValue: isLive ? 'live' : 'none' },
    active: { booleanValue: true },
    createdAt: { integerValue: String(Date.now()) },
  };
}

async function checkAdmin(req, res) {
  try {
    return await requireStaff(req, 'content.manage');
  } catch (e) {
    sendJson(req, res, e.status || 403, { success: false, error: e.status && e.status < 500 ? e.message : 'Admin access required' });
    return null;
  }
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'custom-admin', 60, 60_000)) return;
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Content service unavailable' });
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const actor = await checkAdmin(req, res);
    if (!actor) return;

    const body = req.body && typeof req.body === 'object' ? req.body : {};
    const action = String(body.action || 'list');

    if (action === 'list') {
      const docs = await firestore.listDocuments('custom_content', 500, 'createdAt desc');
      const lessons = (docs || []).map((d) => Object.assign({ id: idOf(d) }, decodeFields(d.fields || {})));
      return sendJson(req, res, 200, { success: true, lessons });
    }

    if (action === 'delete') {
      const id = String(body.id || '').slice(0, 80);
      if (!id) return sendJson(req, res, 400, { success: false, error: 'Missing lesson id' });
      const deleted = await deleteTree(id, '', new Set());
      if (!deleted) return sendJson(req, res, 404, { success: false, error: 'Custom content not found' });
      await audit.writeAudit(req, actor, { action: 'content.delete', targetType: 'custom_content', targetId: id, reason: '', before: null, after: { deleted } });
      return sendJson(req, res, 200, { success: true, deleted });
    }

    if (action === 'delete-course') {
      const courseId = String(body.courseId || '').trim().slice(0, 80);
      if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Batch / course ID is required' });
      const docs = await firestore.listAllDocuments('custom_content', 10000, 'createdAt desc');
      const courseItems = docs.filter((item) => {
        const fields = decodeFields(item.fields || {});
        return String(fields.courseId || '') === courseId;
      });
      let deleted = 0;
      const seen = new Set();
      for (const item of courseItems) deleted += await deleteTree(idOf(item), courseId, seen, docs);
      await audit.writeAudit(req, actor, { action: 'content.delete-course', targetType: 'course', targetId: courseId, reason: '', before: null, after: { deleted } });
      return sendJson(req, res, 200, { success: true, deleted });
    }

    if (action === 'create-folder') {
      const courseId = String(body.courseId || '').trim().slice(0, 80);
      const title = String(body.title || '').trim().slice(0, 160);
      const parentId = String(body.parentId || '').trim().slice(0, 80);
      if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Batch / course ID is required' });
      if (!title) return sendJson(req, res, 400, { success: false, error: 'Folder name is required' });
      if (parentId) {
        const parent = await firestore.getDocument('custom_content', parentId);
        const parentFields = parent && parent.fields || {};
        if (!parent || fieldValue(parentFields, 'kind') !== 'folder' || String(fieldValue(parentFields, 'courseId')) !== courseId) {
          return sendJson(req, res, 400, { success: false, error: 'Choose a folder in this batch as the parent' });
        }
      }
      const id = crypto.randomUUID();
      await firestore.createDocument('custom_content', id, {
        courseId: { stringValue: courseId },
        title: { stringValue: title },
        kind: { stringValue: 'folder' },
        parentId: { stringValue: parentId },
        active: { booleanValue: true },
        createdAt: { integerValue: String(Date.now()) },
      });
      await audit.writeAudit(req, actor, { action: 'content.create-folder', targetType: 'custom_content', targetId: id, reason: '', before: null, after: { courseId, title, parentId } });
      return sendJson(req, res, 200, { success: true, id });
    }

    if (action === 'set-live') {
      const id = String(body.id || '').slice(0, 80);
      if (!id || typeof body.isLive !== 'boolean') {
        return sendJson(req, res, 400, { success: false, error: 'Lesson id and live state are required' });
      }
      const doc = await firestore.getDocument('custom_content', id);
      if (!doc) return sendJson(req, res, 404, { success: false, error: 'Custom lesson not found' });
      const previous = decodeFields(doc.fields || {});
      if (previous.kind === 'folder') return sendJson(req, res, 400, { success: false, error: 'Folders cannot be marked live' });
      if (previous.contentType === 'pdf' || Number(previous.fileType) === 1) {
        return sendJson(req, res, 400, { success: false, error: 'PDF notes cannot be marked live' });
      }
      const kind = body.isLive ? 'live' : 'video';
      const wasLive = previous.isLive === true || previous.kind === 'live';
      const liveState = body.isLive ? 'live' : (wasLive ? 'completed' : (previous.liveState || 'none'));
      await firestore.patchDocument('custom_content', id, {
        isLive: { booleanValue: body.isLive },
        kind: { stringValue: kind },
        liveState: { stringValue: liveState },
      }, ['isLive', 'kind', 'liveState']);
      await audit.writeAudit(req, actor, { action: 'content.set-live', targetType: 'custom_content', targetId: id, reason: '', before: { isLive: wasLive }, after: { isLive: body.isLive, liveState } });
      return sendJson(req, res, 200, { success: true, isLive: body.isLive, liveState });
    }

    if (action === 'create') {
      const courseId = String(body.courseId || '').trim().slice(0, 80);
      const title = String(body.title || '').trim().slice(0, 160);
      const contentType = body.contentType === 'pdf' ? 'pdf' : 'video';
      const contentUrl = String(body.contentUrl || body.videoUrl || body.pdfUrl || '').trim().slice(0, 600);
      const fallbackUrl = String(body.fallbackUrl || '').trim().slice(0, 600);
      const parentId = String(body.parentId || '').trim().slice(0, 80);
      const isLive = contentType === 'video' && body.isLive === true;
      const sourceType = contentType === 'pdf' ? 'pdf' : (body.sourceType === 'youtube' || body.sourceType === 'other'
        ? body.sourceType
        : (isYoutubeUrl(contentUrl) ? 'youtube' : 'other'));
      if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Batch / course ID is required' });
      if (!title) return sendJson(req, res, 400, { success: false, error: contentType === 'pdf' ? 'PDF title is required' : 'Lesson title is required' });
      if (!contentUrl) return sendJson(req, res, 400, { success: false, error: contentType === 'pdf' ? 'PDF URL is required' : 'Video URL is required' });
      if (!isHttpsUrl(contentUrl)) return sendJson(req, res, 400, { success: false, error: 'Use a valid HTTPS URL' });
      if (contentType === 'video' && fallbackUrl && !isHttpsUrl(fallbackUrl)) return sendJson(req, res, 400, { success: false, error: 'Fallback URL must use HTTPS' });
      if (contentType === 'video' && sourceType === 'youtube' && !isYoutubeUrl(contentUrl)) {
        return sendJson(req, res, 400, { success: false, error: 'Select Other source for non-YouTube links' });
      }
      if (contentType === 'video' && sourceType === 'other' && isYoutubeUrl(contentUrl)) {
        return sendJson(req, res, 400, { success: false, error: 'Select YouTube for YouTube links' });
      }
      if (parentId) {
        const parent = await firestore.getDocument('custom_content', parentId);
        const parentFields = parent && parent.fields || {};
        if (!parent || fieldValue(parentFields, 'kind') !== 'folder' || String(fieldValue(parentFields, 'courseId')) !== courseId) {
          return sendJson(req, res, 400, { success: false, error: 'Choose a folder in this batch' });
        }
      }
      const id = crypto.randomUUID();
      await firestore.createDocument('custom_content', id, {
        contentUrl: { stringValue: contentUrl },
        ...(contentType === 'pdf'
          ? { pdfUrl: { stringValue: contentUrl } }
          : { videoUrl: { stringValue: contentUrl } }),
        ...storedFields(courseId, title, contentType, sourceType, isLive, contentType === 'pdf' ? '' : fallbackUrl, parentId),
      });
      await audit.writeAudit(req, actor, { action: 'content.create', targetType: 'custom_content', targetId: id, reason: '', before: null, after: { courseId, title, contentType, sourceType, isLive } });
      return sendJson(req, res, 200, { success: true, id });
    }

    return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Request failed' : 'Content temporarily unavailable' });
  }
};
