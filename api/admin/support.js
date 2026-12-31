/* Admin support inbox — one row per learner, never one row per message.
   GET  /api/admin/support                -> { rows: [...] }
   POST /api/admin/support { action }     -> meta | reply | close
   Admin auth: x-sk-session with an admin role, or a Firebase ID token. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
const audit = require('../../lib/audit');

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
    const actor = await requireAdmin(req, req.method === 'POST' ? 'support.manage' : 'support.manage');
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
        await audit.writeAudit(req, actor, { action: 'support.reply', targetType: 'learner', targetId: uid, reason: '', before: null, after: { messageId: mid, preview: text.slice(0, 120) } });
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

      /* Explicit admin delete (confirmation is done in the UI). Deletes the
         thread, every message and the meta. Server role check is above. */
      if (action === 'delete' || body.delete === true) {
        const threadId = `support__${uid}`;
        let removed = 0;
        try {
          const msgs = await firestore.listAllDocuments(`threads/${threadId}/messages`, 1000).catch(() => []);
          for (const m of msgs || []) {
            const mid = String((m && m.name) || '').split('/').pop();
            if (mid) { await firestore.deleteDocumentPath(`threads/${threadId}/messages/${mid}`).catch(() => {}); removed++; }
          }
          await firestore.deleteDocumentPath(`threads/${threadId}`).catch(() => {});
          await firestore.deleteDocumentPath(`support_meta/${uid}`).catch(() => {});
        } catch { /* best-effort per doc */ }
        await audit.writeAudit(req, actor, {
          action: 'support.delete', targetType: 'learner', targetId: uid, reason: '',
          before: null, after: { deleted: true, messages: removed },
        });
        return sendJson(req, res, 200, { success: true, deleted: true });
      }

      /* Resolve / reopen / close-with-timer lifecycle.
         - resolved: saves resolved_at (UTC) and sets expires_at = +15h.
           The learner sees a notice that the chat will be deleted after 15 hours.
         - open (reopen): clears the timer so the chat stays.
         - closed: legacy alias => resolve (timer) rather than instant delete. */
      const requestedStatus = body.status !== undefined ? sanitizeText(body.status, 20) : '';
      if (requestedStatus === 'resolved' || requestedStatus === 'closed') {
        const now = Date.now();
        const expiresAt = now + (15 * 60 * 60 * 1000);
        const patch = {
          status: { stringValue: 'resolved' },
          resolvedAt: { integerValue: String(now) },
          expiresAt: { integerValue: String(expiresAt) },
          updatedAt: { integerValue: String(now) },
        };
        await firestore.patchDocumentPath(`support_meta/${uid}`, patch, Object.keys(patch));
        await firestore.patchDocumentPath(`threads/support__${uid}`, {
          status: { stringValue: 'resolved' },
          expiresAt: { integerValue: String(expiresAt) },
          resolvedAt: { integerValue: String(now) },
          updatedAt: { integerValue: String(now) },
        }, ['status', 'expiresAt', 'resolvedAt', 'updatedAt']).catch(() => {});
        /* Tell the learner in the thread (one clear notice). */
        const mid = `${now}_${crypto.randomBytes(4).toString('hex')}`;
        await firestore.createDocumentPath(`threads/support__${uid}/messages`, mid, {
          from: { stringValue: 'admin' }, name: { stringValue: 'Studio team' },
          authorRole: { stringValue: 'admin' },
          text: { stringValue: 'This support chat is marked as resolved. It will be deleted automatically after 15 hours. Reply here if you still need help and we will reopen it.' },
          at: { integerValue: String(now) }, kind: { stringValue: 'system' },
        }).catch(() => {});
        await audit.writeAudit(req, actor, {
          action: 'support.resolve', targetType: 'learner', targetId: uid, reason: '',
          before: null, after: { status: 'resolved', resolvedAt: now, expiresAt },
        });
        return sendJson(req, res, 200, { success: true, status: 'resolved', resolvedAt: now, expiresAt });
      }
      if (requestedStatus === 'open') {
        const now = Date.now();
        const patch = {
          status: { stringValue: 'open' },
          resolvedAt: { integerValue: '0' },
          expiresAt: { integerValue: '0' },
          updatedAt: { integerValue: String(now) },
        };
        await firestore.patchDocumentPath(`support_meta/${uid}`, patch, Object.keys(patch));
        await firestore.patchDocumentPath(`threads/support__${uid}`, {
          status: { stringValue: 'open' }, expiresAt: { integerValue: '0' }, resolvedAt: { integerValue: '0' }, updatedAt: { integerValue: String(now) },
        }, ['status', 'expiresAt', 'resolvedAt', 'updatedAt']).catch(() => {});
        await audit.writeAudit(req, actor, { action: 'support.reopen', targetType: 'learner', targetId: uid, reason: '', before: null, after: { status: 'open' } });
        return sendJson(req, res, 200, { success: true, status: 'open' });
      }

      const patch = { updatedAt: { integerValue: String(Date.now()) } };
      if (body.status !== undefined) patch.status = { stringValue: sanitizeText(body.status, 20) };
      if (body.assignee !== undefined) patch.assignee = { stringValue: sanitizeText(body.assignee, 120) };
      if (body.priority !== undefined) patch.priority = { stringValue: sanitizeText(body.priority, 20) };
      if (body.notes !== undefined) patch.notes = { stringValue: sanitizeText(body.notes, 2000) };
      if (body.tags !== undefined) patch.tags = { stringValue: sanitizeText(body.tags, 300) };
      await firestore.patchDocumentPath(`support_meta/${uid}`, patch, Object.keys(patch));
      await audit.writeAudit(req, actor, {
        action: 'support.update', targetType: 'learner', targetId: uid, reason: '',
        before: null, after: { status: body.status, assignee: body.assignee, priority: body.priority, tags: body.tags, notesUpdated: body.notes !== undefined },
      });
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
      const row = {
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
      };
      /* Hide expired resolved chats immediately in every read query. */
      const resolvedAt = Number(row.resolvedAt || 0);
      const expiresAt = Number(row.expiresAt || 0) || (resolvedAt ? resolvedAt + 15 * 60 * 60 * 1000 : 0);
      row.resolvedAt = resolvedAt;
      row.expiresAt = expiresAt;
      if (expiresAt && expiresAt <= Date.now()) continue;
      rows.push(row);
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
