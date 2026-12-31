/* Support-ticket lifecycle + AI log retention sweeps.
   Shared by the cron maintenance endpoint (/api/cron/maintenance), which a
   separate scheduled Worker (cloudflare/janitor.js, cron every 15 minutes)
   triggers. Cloudflare Pages itself has no cron, so the deletion really
   happens here, server-side.

   Rules:
   - A resolved ticket saves resolved_at (UTC). The learner is told the chat
     deletes 15 hours later; replies to the thread cancel the timer (reopen).
   - Once resolved_at + 15h has passed, the conversation is expired: read
     queries hide it immediately and this sweep hard-deletes the messages,
     the thread doc and the support meta (best effort, retried next run).
   - ai_logs detail rows older than 30 days are deleted; ai_daily totals and
     per-user ai_usage aggregates are kept.
   - DM thread docs missing a `members` array are backfilled so the tightened
     Firestore rules keep old direct messages readable/listable. */
'use strict';

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const RETENTION_MS = 15 * 60 * 60 * 1000; // 15 hours after resolve
const LOG_KEEP_MS = 30 * 86400 * 1000;   // 30 days of detail rows

function docId(document) {
  return String((document && document.name) || '').split('/').pop();
}
function fnum(fields, key) {
  const f = fields && fields[key];
  if (!f) return 0;
  const raw = f.integerValue !== undefined ? f.integerValue : f.stringValue;
  const n = Number(raw);
  return Number.isFinite(n) ? n : 0;
}
function fstr(fields, key) {
  const f = fields && fields[key];
  return f && f.stringValue !== undefined ? String(f.stringValue) : '';
}

function isExpiredTicket(metaFields, threadFields, now) {
  const nowMs = Number.isFinite(now) ? now : Date.now();
  let resolvedAt = fnum(metaFields, 'resolvedAt');
  if (!resolvedAt) resolvedAt = fnum(threadFields, 'resolvedAt');
  let expiresAt = fnum(metaFields, 'expiresAt');
  if (!expiresAt) expiresAt = fnum(threadFields, 'expiresAt');
  if (expiresAt) return expiresAt <= nowMs;
  if (resolvedAt) return resolvedAt + RETENTION_MS <= nowMs;
  return false;
}

async function deleteSupportThread(uid) {
  const threadId = `support__${uid}`;
  let removed = 0;
  try {
    const msgs = await firestore.listAllDocuments(`threads/${threadId}/messages`, 1000).catch(() => []);
    for (const m of msgs || []) {
      const mid = docId(m);
      if (mid) { await firestore.deleteDocumentPath(`threads/${threadId}/messages/${mid}`).catch(() => {}); removed++; }
    }
  } catch { /* best effort */ }
  await firestore.deleteDocumentPath(`threads/${threadId}`).catch(() => {});
  await firestore.deleteDocumentPath(`support_meta/${uid}`).catch(() => {});
  return removed;
}

/* Delete support conversations whose resolve timer ran out. */
async function sweepExpiredSupport(now) {
  if (!firestore) return { swept: 0, messages: 0 };
  const nowMs = Number.isFinite(now) ? now : Date.now();
  let swept = 0, messages = 0;
  try {
    const metas = await firestore.listDocuments('support_meta', 300).catch(() => []);
    for (const doc of metas || []) {
      const uid = docId(doc);
      if (!uid) continue;
      if (isExpiredTicket(doc.fields || {}, {}, nowMs)) {
        messages += await deleteSupportThread(uid);
        swept++;
      }
    }
    /* Safety net: thread docs with expiresAt but no meta row. */
    const threads = await firestore.listDocuments('threads', 400, 'lastAt desc').catch(() => []);
    for (const doc of threads || []) {
      const id = docId(doc);
      if (!id || id.indexOf('support__') !== 0) continue;
      const uid = id.slice('support__'.length);
      if (!uid) continue;
      if (isExpiredTicket({}, doc.fields || {}, nowMs)) {
        messages += await deleteSupportThread(uid);
        swept++;
      }
    }
  } catch { /* best effort */ }
  return { swept, messages };
}

/* Delete ai_logs detail rows older than 30 days (daily totals stay). */
async function trimAiLogs(now) {
  if (!firestore) return 0;
  const nowMs = Number.isFinite(now) ? now : Date.now();
  let removed = 0;
  try {
    const docs = await firestore.listDocuments('ai_logs', 300).catch(() => []);
    for (const doc of docs || []) {
      const at = fnum(doc.fields || {}, 'at');
      if (at && nowMs - at > LOG_KEEP_MS) {
        await firestore.deleteDocumentPath(`ai_logs/${docId(doc)}`).catch(() => {});
        removed++;
      }
    }
  } catch { /* best effort */ }
  return removed;
}

/* Backfill `members` on DM/support thread docs so the tightened Firestore
   rules keep listing them (rules + queries both rely on the array). */
async function backfillThreadMembers() {
  if (!firestore) return 0;
  let patched = 0;
  try {
    const threads = await firestore.listDocuments('threads', 400, 'lastAt desc').catch(() => []);
    for (const doc of threads || []) {
      const id = docId(doc);
      if (!id || id === 'community' || id.indexOf('grp_') === 0) continue;
      const fields = doc.fields || {};
      if (fields.members) continue;
      const parts = id.split('__');
      if (parts.length !== 2 || !parts[0] || !parts[1]) continue;
      const patch = { members: { arrayValue: { values: [{ stringValue: parts[0] }, { stringValue: parts[1] }] } } };
      await firestore.patchDocumentPath(`threads/${id}`, patch, ['members']).catch(() => {});
      patched++;
    }
  } catch { /* best effort */ }
  return patched;
}

async function runAllSweeps(now) {
  const support = await sweepExpiredSupport(now);
  const logs = await trimAiLogs(now);
  const backfill = await backfillThreadMembers().catch(() => 0);
  return {
    supportSwept: support.swept,
    supportMessages: support.messages,
    aiLogsRemoved: logs,
    threadMembersBackfilled: backfill,
  };
}

module.exports = {
  RETENTION_MS,
  LOG_KEEP_MS,
  isExpiredTicket,
  sweepExpiredSupport,
  trimAiLogs,
  backfillThreadMembers,
  runAllSweeps,
};
