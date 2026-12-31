/* POST /api/auth/feedback — submit or review lecture feedback. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, rateLimit, readJsonBody } = require('../../lib/http');
const { authorize, requireAdmin } = require('../../lib/verify');
const audit = require('../../lib/audit');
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
  const result = {};
  Object.keys(fields || {}).forEach((key) => { result[key] = decodeValue(fields[key]); });
  return result;
}

function string(value, maxLength) {
  return String(value == null ? '' : value).replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, maxLength);
}

function fieldString(value) { return { stringValue: String(value) }; }

function fieldInteger(value) { return { integerValue: String(Math.trunc(value)) }; }

function feedbackId(identity, courseId, contentId) {
  return crypto.createHash('sha256')
    .update(`${identity}\n${courseId}\n${contentId}`)
    .digest('hex');
}

function guestIdentity(value) {
  const guestId = string(value, 80);
  if (!/^[A-Za-z0-9_-]{20,80}$/.test(guestId)) return '';
  return `guest_${crypto.createHash('sha256').update(guestId).digest('hex')}`;
}

async function authenticatedUser(req) {
  try { return await authorize(req, {}); } catch { return null; }
}



module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  if (!rateLimit(req, res, 'content-feedback', 80, 60_000)) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Feedback service unavailable' });

  try {
    const body = await readJsonBody(req);
    const action = string(body.action, 20);
    const user = await authenticatedUser(req);

    if (action === 'list' || action === 'delete') {
      let actor;
      try { actor = await requireAdmin(req, 'feedback.manage'); }
      catch (e) { return sendJson(req, res, e.status || 403, { success: false, error: e.status && e.status < 500 ? e.message : 'Admin access required' }); }
      if (action === 'list') {
        const docs = await firestore.listDocuments('feedback', 100, 'at desc');
        const feedback = docs.map((doc) => Object.assign(
          { id: String(doc.name || '').split('/').pop() },
          decodeFields(doc.fields || {})
        ));
        return sendJson(req, res, 200, { success: true, feedback });
      }
      const id = string(body.id, 80);
      if (!/^[A-Za-z0-9_-]+$/.test(id)) {
        return sendJson(req, res, 400, { success: false, error: 'Invalid feedback ID' });
      }
      await firestore.deleteDocument('feedback', id);
      await audit.writeAudit(req, actor, { action: 'feedback.delete', targetType: 'feedback', targetId: id, reason: '', before: null, after: { deleted: true } });
      return sendJson(req, res, 200, { success: true });
    }

    if (action !== 'status' && action !== 'submit') {
      return sendJson(req, res, 400, { success: false, error: 'Unsupported feedback action' });
    }

    const courseId = string(body.courseId, 80);
    const contentId = string(body.contentId, 120);
    if (!courseId || !contentId) {
      return sendJson(req, res, 400, { success: false, error: 'Course and content IDs are required' });
    }

    const identity = user && user.uid ? String(user.uid) : guestIdentity(body.guestId);
    if (!identity) {
      return sendJson(req, res, 401, { success: false, error: 'Sign in or reload to continue' });
    }

    const id = feedbackId(identity, courseId, contentId);
    if (action === 'status') {
      const existing = await firestore.getDocument('feedback', id);
      return sendJson(req, res, 200, { success: true, submitted: !!existing });
    }

    const rating = Number(body.rating);
    const comment = string(body.comment, 500);
    if (!Number.isInteger(rating) || rating < 1 || rating > 5) {
      return sendJson(req, res, 400, { success: false, error: 'Choose a rating from 1 to 5' });
    }
    if (comment.length < 3) {
      return sendJson(req, res, 400, { success: false, error: 'Feedback must be at least 3 characters' });
    }
    if (await firestore.getDocument('feedback', id)) {
      return sendJson(req, res, 409, { success: false, error: 'Feedback already submitted for this lesson' });
    }

    const profile = user && user.uid ? await firestore.getDocument('users', user.uid) : null;
    const profileFields = decodeFields(profile && profile.fields || {});
    await firestore.createDocument('feedback', id, {
      uid: fieldString(user && user.uid ? user.uid : 'guest'),
      name: fieldString(string(profileFields.displayName || profileFields.name || 'Guest', 60)),
      courseId: fieldString(courseId),
      contentId: fieldString(contentId),
      title: fieldString(string(body.title, 160)),
      rating: fieldInteger(rating),
      comment: fieldString(comment),
      improve: fieldString(comment),
      add: fieldString(''),
      at: fieldInteger(Date.now()),
    });
    return sendJson(req, res, 200, { success: true, submitted: true });
  } catch (error) {
    const status = error.status || 500;
    if (status >= 500) console.error('[feedback]', (error && (error.stack || error.message)) || error);
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not save feedback' : 'Feedback service unavailable',
    });
  }
};
