/* Admin support inbox — one row per learner, never one row per message.
   GET  /api/admin/support                -> { rows: [...] }
   POST /api/admin/support { action }     -> meta | reply | close
   Admin auth: x-sk-session with an admin role, or a Firebase ID token. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let sallie = null;
try { sallie = require('../ai/sallie'); } catch { sallie = null; }

function value(f, key) {
  const v = f && f[key];
  if (!v) return undefined;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  return undefined;
}

function decode(doc) {
  return { id: String(doc.name || '').split('/').pop(), fields: doc.fields || {} };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    await requireAdmin(req);
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Support service unavailable' });
    if (!rateLimit(req, res, 'admin-support', 120, 60_000)) return;

    if (req.method === 'POST') {
      const body = await readJsonBody(req);
      const action = sanitizeText(body.action || 'meta', 20);
      const uid = sanitizeText(body.uid || '', 128);
      if (!uid) return sendJson(req, res, 400, { success: false, error: 'Learner id required' });

      if (action === 'reply') {
        const text = sanitizeText(body.text || '', 1200).trim();
        if (!text) return sendJson(req, res, 400, { success: false, error: 'Message required' });
        const now = Date.now();
        const mid = `${now}_${crypto.randomBytes(5).toString('hex')}`;
        const threadId = `support__${uid}`;
        await firestore.createDocumentPath(`threads/${threadId}/messages`, mid, {
          from: { stringValue: 'admin' },
          name: { stringValue: 'Studio team' },
          authorRole: { stringValue: 'admin' },
          text: { stringValue: text },
          at: { integerValue: String(now) },
          kind: { stringValue: 'support' },
        });
        const summary = {
          id: { stringValue: threadId },
          lastText: { stringValue: text.slice(0, 80) },
          lastAt: { integerValue: String(now) },
          lastBy: { stringValue: 'admin' },
          lastRole: { stringValue: 'admin' },
          kind: { stringValue: 'support' },
          uid: { stringValue: uid },
        };
        await firestore.patchDocumentPath(`threads/${threadId}`, summary, Object.keys(summary)).catch(() => {});
        return sendJson(req, res, 200, { success: true, messageId: mid });
      }

      if (action === 'summarize') {
        if (!sallie || typeof sallie.summarizeSupport !== 'function') {
          return sendJson(req, res, 503, { success: false, error: 'Summary service unavailable' });
        }
        const summary = await sallie.summarizeSupport(uid);
        if (!summary) return sendJson(req, res, 400, { success: false, error: 'No support messages to summarise yet' });
        return sendJson(req, res, 200, { success: true, summary });
      }

      const patch = { updatedAt: { integerValue: String(Date.now()) } };
      if (body.status !== undefined) patch.status = { stringValue: sanitizeText(body.status, 20) };
      if (body.assignee !== undefined) patch.assignee = { stringValue: sanitizeText(body.assignee, 120) };
      if (body.priority !== undefined) patch.priority = { stringValue: sanitizeText(body.priority, 20) };
      if (body.notes !== undefined) patch.notes = { stringValue: sanitizeText(body.notes, 2000) };
      if (body.tags !== undefined) patch.tags = { stringValue: sanitizeText(body.tags, 300) };
      await firestore.patchDocumentPath(`support_meta/${uid}`, patch, Object.keys(patch));
      return sendJson(req, res, 200, { success: true });
    }

    const threads = await firestore.listDocuments('threads', 400, 'lastAt desc');
    const support = (threads || []).map(decode).filter((t) => t.id.startsWith('support__'));
    const rows = [];
    for (const thread of support.slice(0, 150)) {
      const uid = thread.id.slice('support__'.length);
      const f = thread.fields;
      let name = String(value(f, 'name') || '');
      let banned = false, suspended = false, strikes = 0, role = 'user';
      try {
        const user = await firestore.getDocument('users', uid);
        const uf = (user && user.fields) || {};
        name = name || String(value(uf, 'displayName') || value(uf, 'name') || '');
        banned = value(uf, 'banned') === true;
        suspended = value(uf, 'suspended') === true;
        strikes = Number(value(uf, 'strikes') || 0);
        role = String(value(uf, 'role') || 'user');
      } catch { /* keep defaults */ }
      let meta = {};
      try {
        const m = await firestore.getDocument('support_meta', uid);
        const mf = (m && m.fields) || {};
        meta = {
          status: String(value(mf, 'status') || 'open'),
          assignee: String(value(mf, 'assignee') || ''),
          priority: String(value(mf, 'priority') || 'normal'),
          notes: String(value(mf, 'notes') || ''),
          tags: String(value(mf, 'tags') || ''),
          aiSummary: String(value(mf, 'aiSummary') || ''),
          aiSummaryAt: Number(value(mf, 'aiSummaryAt') || 0),
          aiPriority: String(value(mf, 'aiPriority') || ''),
          aiStatus: String(value(mf, 'aiStatus') || ''),
        };
      } catch { meta = { status: 'open', assignee: '', priority: 'normal', notes: '', tags: '', aiSummary: '', aiSummaryAt: 0, aiPriority: '', aiStatus: '' }; }
      rows.push({
        uid,
        name: name || (uid.startsWith('phone_') ? `+91 ${uid.slice(6)}` : uid),
        lastText: String(value(f, 'lastText') || ''),
        lastAt: Number(value(f, 'lastAt') || 0),
        lastBy: String(value(f, 'lastBy') || ''),
        banned,
        suspended,
        strikes,
        role,
        appealStatus: String(value(f, 'appealStatus') || ''),
        ...meta,
      });
    }
    return sendJson(req, res, 200, { success: true, rows });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not load support inbox' : 'Support service temporarily unavailable',
    });
  }
};
