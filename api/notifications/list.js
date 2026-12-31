/* GET  /api/notifications            -> recent in-app notifications
   POST /api/notifications { id }     -> mark one read
   POST /api/notifications { all:1 }  -> mark all read */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function value(f, key) {
  const v = f && f[key];
  if (!v) return undefined;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.doubleValue !== undefined) return Number(v.doubleValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  if (v.timestampValue !== undefined) return Date.parse(v.timestampValue) || 0;
  return undefined;
}

function decode(doc) {
  const f = (doc && doc.fields) || {};
  return {
    id: String(doc.name || '').split('/').pop(),
    title: value(f, 'title') || '',
    body: value(f, 'body') || '',
    kind: value(f, 'kind') || 'general',
    route: value(f, 'route') || '',
    image: value(f, 'image') || '',
    read: value(f, 'read') === true,
    at: Number(value(f, 'at') || value(f, 'createdAt') || 0),
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Notifications unavailable' });
    if (!rateLimit(req, res, 'notifications-list', 120, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });

    if (req.method === 'POST') {
      const body = await readJsonBody(req);
      const id = sanitizeText(body.id || '', 160);
      const all = body.all === true || String(body.all) === '1';
      if (all) {
        const docs = await firestore.listDocuments(`users/${who.uid}/notifications`, 100, 'at desc');
        await Promise.all((docs || []).map((doc) => {
          const nid = String(doc.name || '').split('/').pop();
          return firestore.patchDocumentPath(`users/${who.uid}/notifications/${nid}`, {
            read: { booleanValue: true },
            readAt: { integerValue: String(Date.now()) },
          });
        }));
        return sendJson(req, res, 200, { success: true, readAll: true });
      }
      if (!id) return sendJson(req, res, 400, { success: false, error: 'Notification id required' });
      await firestore.patchDocumentPath(`users/${who.uid}/notifications/${id}`, {
        read: { booleanValue: true },
        readAt: { integerValue: String(Date.now()) },
      });
      return sendJson(req, res, 200, { success: true });
    }

    const docs = await firestore.listDocuments(`users/${who.uid}/notifications`, 60, 'at desc');
    const items = (docs || []).map(decode).filter((n) => n.id);

    // Broadcasts: one document for an audience (all / batch) instead of one
    // copy per user. They are merged into the same notification centre.
    try {
      const userDoc = await firestore.getDocument('users', who.uid);
      const uf = (userDoc && userDoc.fields) || {};
      const onb = uf.onboarding && uf.onboarding.mapValue && uf.onboarding.mapValue.fields;
      const batchValues = onb && onb.batches && onb.batches.arrayValue && onb.batches.arrayValue.values;
      const myBatches = new Set((batchValues || []).map((v) => String((v && (v.stringValue || v.integerValue)) || '')));
      const bdocs = await firestore.listDocuments('broadcasts', 30, 'at desc');
      for (const doc of bdocs || []) {
        const f = doc.fields || {};
        const audience = value(f, 'audience') || 'all';
        const batchId = value(f, 'batchId') || '';
        if (audience === 'batch' && batchId && !myBatches.has(String(batchId))) continue;
        items.push({
          id: String(doc.name || '').split('/').pop(),
          title: value(f, 'title') || '',
          body: value(f, 'body') || '',
          kind: value(f, 'kind') || 'announcement',
          route: value(f, 'route') || '',
          image: value(f, 'image') || '',
          read: false,
          at: Number(value(f, 'at') || 0),
          broadcast: true,
        });
      }
    } catch { /* broadcasts are optional */ }

    items.sort((a, b) => (b.at || 0) - (a.at || 0));

    // Announcements: a separate, admin-authored list (announcements collection).
    const announcements = [];
    try {
      const adocs = await firestore.listDocuments('announcements', 30, 'createdAt desc');
      for (const doc of adocs || []) {
        const f = doc.fields || {};
        if (value(f, 'active') === false) continue;
        announcements.push({
          id: String(doc.name || '').split('/').pop(),
          title: value(f, 'title') || '',
          body: value(f, 'body') || '',
          kind: 'announcement',
          route: value(f, 'route') || '',
          image: value(f, 'image') || '',
          link: value(f, 'link') || '',
          read: true,
          at: Number(value(f, 'createdAt') || value(f, 'updatedAt') || 0),
          announcement: true,
        });
      }
      announcements.sort((a, b) => (b.at || 0) - (a.at || 0));
    } catch { /* announcements are optional */ }

    return sendJson(req, res, 200, {
      success: true,
      notifications: items.slice(0, 80),
      announcements: announcements.slice(0, 30),
      unread: items.filter((n) => !n.read).length,
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not load notifications' : 'Notifications temporarily unavailable',
    });
  }
};
