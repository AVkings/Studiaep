/* GET /api/courses/custom — public read of admin-published custom lessons.
   Uses the service account so Firestore rules can stay strict. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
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
function isPdfLesson(lesson) {
  if (lesson.contentType === 'pdf' || lesson.kind === 'pdf' || lesson.sourceType === 'pdf' || Number(lesson.fileType) === 1) return true;
  const rawUrl = lesson.contentUrl || lesson.pdfUrl || lesson.videoUrl || '';
  try { return new URL(rawUrl).pathname.toLowerCase().endsWith('.pdf'); } catch { return false; }
}
function normalizeLesson(id, data) {
  const lesson = Object.assign({ id }, data);
  if (isPdfLesson(lesson)) {
    lesson.contentType = 'pdf';
    lesson.fileType = 1;
    lesson.pdfUrl = lesson.pdfUrl || lesson.contentUrl || lesson.videoUrl || '';
    lesson.contentUrl = lesson.contentUrl || lesson.pdfUrl;
  }
  return lesson;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    if (!rateLimit(req, res, 'custom-content', 90, 60_000)) return;
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Content service unavailable' });

    const id = String((req.query && req.query.id) || '').slice(0, 80);
    if (id) {
      const doc = await firestore.getDocument('custom_content', id);
      if (!doc) return sendJson(req, res, 404, { success: false, error: 'Lesson not found' });
      const data = decodeFields(doc.fields || {});
      if (data.active === false) return sendJson(req, res, 404, { success: false, error: 'Lesson not found' });
      return sendJson(req, res, 200, { success: true, lesson: normalizeLesson(id, data) });
    }

    const course = String((req.query && req.query.course) || '').slice(0, 80);
    const requestedParent = String((req.query && req.query.parent) || '').slice(0, 80);
    const parent = requestedParent === '0' ? '' : requestedParent;
    const includeNested = String((req.query && req.query.all) || '') === '1';
    const docs = await firestore.listDocuments('custom_content', 500, 'createdAt desc');
    const allLessons = (docs || [])
      .map((d) => normalizeLesson(idOf(d), decodeFields(d.fields || {})))
      .filter((d) => d.active !== false && (!course || String(d.courseId) === course));
    const childrenByFolder = new Map();
    allLessons.forEach((lesson) => {
      const key = `${String(lesson.courseId)}:${String(lesson.parentId || '')}`;
      const children = childrenByFolder.get(key) || [];
      children.push(lesson);
      childrenByFolder.set(key, children);
    });
    const lessons = allLessons
      .filter((d) => includeNested || String(d.parentId || '') === parent)
      .sort((a, b) => (Number(b.createdAt) || 0) - (Number(a.createdAt) || 0));
    const withCounts = lessons.map((lesson) => {
      if (lesson.kind !== 'folder') return lesson;
      const children = childrenByFolder.get(`${String(lesson.courseId)}:${lesson.id}`) || [];
      return Object.assign({}, lesson, {
        content_counts: {
          video: children.filter((child) => {
            const url = String(child.contentUrl || child.videoUrl || child.pdfUrl || '').toLowerCase();
            return child.kind !== 'folder' && child.contentType !== 'pdf' && child.fileType !== 1 && !url.endsWith('.pdf');
          }).length,
          pdf: children.filter((child) => {
            const url = String(child.contentUrl || child.videoUrl || child.pdfUrl || '').toLowerCase();
            return child.kind !== 'folder' && (child.contentType === 'pdf' || child.fileType === 1 || url.endsWith('.pdf'));
          }).length,
        },
      });
    });
    return sendJson(req, res, 200, { success: true, lessons: withCounts });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not load lessons' : 'Content temporarily unavailable' });
  }
};
