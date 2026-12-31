/* RBAC-enforced admin console API.
   Every privileged read and mutation from admin.html goes through here so the
   client never needs direct Firestore write access. Every mutation writes an
   immutable admin_audit entry. Capabilities are defined in lib/rbac.js. */
'use strict';

const crypto = require('crypto');
const {
  sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText, validEmail,
} = require('../../lib/http');
const verify = require('../../lib/verify');
const rbac = require('../../lib/rbac');
const audit = require('../../lib/audit');
const fsutil = require('../../lib/fsutil');
const ai = require('../../lib/ai');
const aiUsage = require('../../lib/ai-usage');
const aiAccess = require('../../lib/ai-access');
const pwActivity = require('../../lib/pw-activity');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const { rowOf, idOf, encodeValue } = fsutil;

function number(v) {
  if (typeof v === 'number' && Number.isFinite(v)) return v;
  if (typeof v === 'string' && v.trim() && /^-?\d+(\.\d+)?$/.test(v.trim())) return Number(v);
  if (v && typeof v === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(v)) { const t = Date.parse(v); if (Number.isFinite(t)) return t; }
  return 0;
}

async function listSafe(path, limit, orderBy) {
  try {
    if (orderBy) return (await firestore.listDocuments(path, limit, orderBy)) || [];
    return (await firestore.listDocuments(path, limit)) || [];
  } catch {
    try { return (await firestore.listDocuments(path, limit)) || []; } catch { return []; }
  }
}

function writeField(value) {
  if (value && typeof value === 'object' && !Array.isArray(value) && Object.keys(value).length === 1) {
    const k = Object.keys(value)[0];
    if (['stringValue', 'integerValue', 'doubleValue', 'booleanValue', 'mapValue', 'arrayValue', 'nullValue', 'timestampValue'].includes(k)) return value;
  }
  return encodeValue(value);
}
function fieldsToEncoded(obj) {
  const out = {};
  for (const k of Object.keys(obj)) out[k] = writeField(obj[k]);
  return out;
}

function cleanId(v, max) {
  const s = String(v == null ? '' : v).trim();
  return /^[A-Za-z0-9_.:-]{1,180}$/.test(s) ? s.slice(0, max || 128) : '';
}
function safeUrl(v, allowRelative) {
  const s = String(v == null ? '' : v).trim().slice(0, 1000);
  if (!s) return '';
  if (allowRelative && /^\/(?!\/)/.test(s)) return s;
  try {
    const u = new URL(s);
    return u.protocol === 'https:' || u.protocol === 'http:' ? u.toString() : '';
  } catch { return ''; }
}
function roleRank(role) {
  return { owner: 4, admin: 3, moderator: 2, support: 1, user: 0 }[rbac.normalizeRole(role)] || 0;
}

function userFromDoc(doc, pres) {
  const row = rowOf(doc);
  const uid = idOf(doc);
  const sub = row.subscription && typeof row.subscription === 'object' ? row.subscription : null;
  return {
    id: uid,
    uid,
    email: String(row.email || ''),
    mobile: String(row.mobile || ''),
    displayName: String(row.displayName || row.name || ''),
    banned: row.banned === true,
    suspended: row.suspended === true,
    suspendedUntil: number(row.suspendedUntil),
    banReason: String(row.banReason || ''),
    suspensionReason: String(row.suspensionReason || ''),
    strikes: Number(row.strikes || 0),
    role: rbac.normalizeRole(row.role),
    leaderboardSuspended: row.leaderboardSuspended === true,
    subscription: sub,
    freeUntil: number(row.freeUntil),
    lastActive: Math.max(number(row.lastLoginAt), number(row.activityAt), number(row.lastActive), pres ? number(pres[uid]) : 0),
    createdAt: number(row.createdAt),
  };
}

async function getPresenceMap() {
  const docs = await listSafe('presence', 1000);
  const map = {};
  for (const d of docs) {
    const row = rowOf(d);
    map[idOf(d)] = number(row.at);
  }
  return map;
}

async function loadUsers(q) {
  let docs = await listSafe('users', q ? 1000 : 300, q ? undefined : 'lastLoginAt desc');
  if (q) {
    const needle = q.toLowerCase();
    docs = docs.filter((doc) => {
      const row = rowOf(doc);
      return [idOf(doc), row.email, row.displayName, row.name, row.mobile].some((v) => String(v || '').toLowerCase().includes(needle));
    });
  }
  const pres = await getPresenceMap();
  return docs.map((doc) => userFromDoc(doc, pres));
}

async function getTargetUser(uid) {
  const doc = await firestore.getDocument('users', uid).catch(() => null);
  if (!doc) throw Object.assign(new Error('User not found'), { status: 404 });
  return { doc, row: rowOf(doc) };
}

async function assertCanModerate(actor, targetUid) {
  if (actor.uid === targetUid) throw Object.assign(new Error('You cannot moderate your own account'), { status: 400 });
  const { row } = await getTargetUser(targetUid);
  const targetRole = rbac.normalizeRole(row.role);
  if (roleRank(actor.role) <= roleRank(targetRole)) {
    throw Object.assign(new Error('You cannot moderate a staff member at or above your role'), { status: 403 });
  }
  return { row, targetRole };
}

async function auditWrite(req, actor, action, targetType, targetId, before, after, reason) {
  return audit.writeAudit(req, actor, {
    action, targetType, targetId, before, after, reason: sanitizeText(reason || '', 500),
  });
}

async function usersAction(req, res, actor) {
  const q = sanitizeText((req.query && req.query.q) || '', 80);
  const users = await loadUsers(q);
  const online = users.filter((u) => Date.now() - u.lastActive < 180_000).length;
  return sendJson(req, res, 200, {
    success: true,
    users,
    stats: {
      total: users.length,
      online,
      banned: users.filter((u) => u.banned).length,
      subscriptions: users.filter((u) => u.subscription && u.subscription.active === true && (!number(u.subscription.expiry) || number(u.subscription.expiry) > Date.now())).length,
    },
  });
}

async function presenceAction(req, res) {
  const docs = await listSafe('presence', 120, 'at desc');
  const now = Date.now();
  const rows = docs.map((d) => {
    const row = rowOf(d);
    return {
      uid: idOf(d),
      name: String(row.name || row.displayName || ''),
      page: String(row.page || ''),
      action: String(row.action || ''),
      at: number(row.at),
      online: now - number(row.at) < 180_000,
    };
  });
  const live = rows.filter((r) => r.online);
  return sendJson(req, res, 200, { success: true, rows, live, onlineCount: live.length });
}

async function forceAction(req, res) {
  const docs = await listSafe('forceMsgs', 150);
  const now = Date.now();
  const rows = [];
  for (const doc of docs) {
    const uid = idOf(doc);
    const row = rowOf(doc);
    let name = String(row.name || '');
    let email = String(row.email || '');
    if (!name || !email) {
      try {
        const userDoc = await firestore.getDocument('users', uid);
        const uf = userDoc ? rowOf(userDoc) : {};
        name = name || String(uf.displayName || uf.name || '');
        email = email || String(uf.email || uf.mobile || '');
      } catch { /* ignore */ }
    }
    let votes = {};
    let total = 0;
    try {
      const voteDocs = await listSafe(`forceMsgs/${uid}/votes`, 1000);
      for (const v of voteDocs) {
        const val = rowOf(v);
        const option = String(val.optionId || val.option || '');
        if (option) { votes[option] = (votes[option] || 0) + 1; total += 1; }
      }
    } catch { /* ignore */ }
    const active = row.active === true && !(number(row.expiresAt) > 0 && number(row.expiresAt) < now);
    rows.push(Object.assign({}, row, {
      uid, name, email,
      active,
      pollVotes: votes,
      pollTotal: total,
      views: number(row.views),
    }));
  }
  return sendJson(req, res, 200, { success: true, rows });
}

async function announcementsAction(req, res) {
  const docs = await listSafe('announcements', 50, 'createdAt desc');
  return sendJson(req, res, 200, { success: true, announcements: docs.map(rowOf) });
}

async function noticesAction(req, res) {
  const docs = await listSafe('notices', 50, 'createdAt desc');
  return sendJson(req, res, 200, { success: true, notices: docs.map(rowOf) });
}

async function moderationAction(req, res) {
  const [reportsDocs, postsDocs] = await Promise.all([
    listSafe('post_reports', 30, 'at desc'),
    listSafe('posts', 20, 'at desc'),
  ]);
  return sendJson(req, res, 200, {
    success: true,
    reports: reportsDocs.map(rowOf),
    posts: postsDocs.map(rowOf),
  });
}

async function contactsAction(req, res) {
  const docs = await listSafe('contact_messages', 50, 'at desc');
  return sendJson(req, res, 200, { success: true, messages: docs.map(rowOf) });
}

async function versionsAction(req, res) {
  const docs = await listSafe('app', 50, 'createdAt desc');
  return sendJson(req, res, 200, { success: true, versions: docs.map(rowOf) });
}

async function referralsAction(req, res) {
  const docs = await listSafe('referral_claims', 50, 'at desc');
  const rows = docs.map(rowOf);
  const result = [];
  for (const c of rows) {
    if (!c || c.granted === true) continue;
    let user = null;
    try {
      if (c.by) {
        const ud = await firestore.getDocument('users', String(c.by));
        if (ud) {
          const uf = rowOf(ud);
          user = { displayName: String(uf.displayName || uf.name || ''), email: String(uf.email || uf.mobile || ''), freeUntil: number(uf.freeUntil) };
        }
      }
    } catch { /* ignore */ }
    result.push(Object.assign({}, c, { user }));
  }
  return sendJson(req, res, 200, { success: true, claims: result });
}

async function auditAction(req, res, actor) {
  const docs = await listSafe('admin_audit', 200, 'at desc');
  const q = sanitizeText((req.query && req.query.q) || '', 100).toLowerCase();
  let rows = docs.map((d) => audit.decodeAudit(d));
  if (q) {
    rows = rows.filter((r) => [r.actorEmail, r.action, r.targetId, r.targetType, r.reason].some((v) => String(v || '').toLowerCase().includes(q)));
  }
  return sendJson(req, res, 200, { success: true, entries: rows, actorRole: actor.role });
}

/* ------------------------------- mutations ------------------------------- */

async function userMutation(req, res, actor, body, action) {
  const uid = cleanId(body.uid || body.id, 128);
  if (!uid) return sendJson(req, res, 400, { success: false, error: 'Valid user id required' });
  const reason = sanitizeText(body.reason || '', 500);

  if (action === 'user.ban' || action === 'user.unban' || action === 'user.suspend' || action === 'user.restore' || action === 'user.reset-strikes') {
    const { row } = await assertCanModerate(actor, uid);
    const now = Date.now();
    let patch;
    let auditAction = action;
    let after = {};
    if (action === 'user.ban') {
      const banned = body.banned !== false;
      patch = { banned, banReason: banned ? reason : '', bannedAt: banned ? now : 0, bannedBy: banned ? actor.uid : '' };
      if (!banned) Object.assign(patch, { suspended: false, suspensionReason: '', appealStatus: 'none' });
      after = { banned, reason: banned ? reason : '' };
    } else if (action === 'user.unban') {
      patch = { banned: false, suspended: false, suspensionReason: '', banReason: '', appealStatus: 'none' };
      after = { banned: false };
    } else if (action === 'user.suspend') {
      const suspended = body.suspended !== false;
      const hours = Math.max(1, Math.min(24 * 365 * 2, Number(body.hours) || 24));
      patch = { suspended, suspensionReason: suspended ? reason : '', suspendedUntil: suspended ? now + hours * 3600_000 : 0, suspendedBy: suspended ? actor.uid : '' };
      after = { suspended, hours: suspended ? hours : 0, reason: suspended ? reason : '' };
    } else {
      // restore / reset-strikes: clear bans, suspensions and strikes
      patch = {
        strikes: 0, banned: false, suspended: false, suspendedUntil: 0, banReason: '', suspensionReason: '', strikeReason: '',
        appealStatus: 'none', lastStrikeAt: 0, unbannedAt: now,
      };
      after = { banned: false, suspended: false, strikes: 0 };
    }
    await firestore.patchDocument('users', uid, fieldsToEncoded(patch), Object.keys(patch));
    await auditWrite(req, actor, auditAction, 'user', uid, { banned: row.banned === true, suspended: row.suspended === true, strikes: Number(row.strikes || 0), role: row.role }, after, reason);
    return sendJson(req, res, 200, { success: true, uid, patch: Object.assign({}, row, patch) });
  }

  if (action === 'user.role') {
    if (actor.role !== 'owner') return sendJson(req, res, 403, { success: false, error: 'Only the owner can change staff roles' });
    const nextRole = rbac.normalizeRole(body.role);
    if (!rbac.ROLES.includes(String(body.role || '').toLowerCase())) return sendJson(req, res, 400, { success: false, error: 'Unknown role' });
    if (uid === actor.uid && nextRole !== 'owner') return sendJson(req, res, 400, { success: false, error: 'Transfer ownership to another owner before changing your own role' });
    const { row } = await getTargetUser(uid);
    const prevRole = rbac.normalizeRole(row.role);
    if (prevRole === nextRole) return sendJson(req, res, 200, { success: true, uid, role: prevRole, unchanged: true });
    if (prevRole === 'owner' && nextRole !== 'owner') {
      const all = await listSafe('users', 2000);
      const owners = all.filter((d) => rbac.normalizeRole(rowOf(d).role) === 'owner');
      if (owners.length <= 1) return sendJson(req, res, 400, { success: false, error: 'At least one owner must remain' });
    }
    await firestore.patchDocument('users', uid, fieldsToEncoded({ role: nextRole, roleUpdatedAt: Date.now(), roleUpdatedBy: actor.uid }), ['role', 'roleUpdatedAt', 'roleUpdatedBy']);
    await auditWrite(req, actor, 'user.role', 'user', uid, { role: prevRole }, { role: nextRole }, reason);
    return sendJson(req, res, 200, { success: true, uid, role: nextRole });
  }

  if (action === 'user.message') {
    const text = sanitizeText(body.text || '', 1000).trim();
    if (!text) return sendJson(req, res, 400, { success: false, error: 'Message text required' });
    const { row } = await getTargetUser(uid);
    const now = Date.now();
    const mid = `${now}_${crypto.randomBytes(6).toString('hex')}`;
    const tid = [actor.uid, uid].sort().join('__');
    const display = row.displayName || row.name || row.email || '';
    const authorName = 'Studio team';
    await firestore.createDocumentPath(`users/${uid}/inbox`, mid, fieldsToEncoded({
      from: actor.uid, fromName: authorName, authorRole: actor.role === 'user' ? 'admin' : actor.role,
      text: text.slice(0, 500), at: now, read: false, kind: 'general', thread: tid,
    }));
    await firestore.createDocumentPath(`threads/${tid}/messages`, mid, fieldsToEncoded({
      from: actor.uid, name: authorName, authorRole: 'admin', text, at: now,
    }));
    const threadFields = {
      id: tid, lastText: text.slice(0, 80), lastAt: now, lastBy: actor.uid, lastRole: 'admin', lastByName: authorName,
      community: false,
    };
    await firestore.patchDocumentPath(`threads/${tid}`, fieldsToEncoded(threadFields), Object.keys(threadFields)).catch(() => {});
    await auditWrite(req, actor, 'user.message', 'user', uid, null, { thread: tid, preview: text.slice(0, 80) }, reason);
    return sendJson(req, res, 200, { success: true, messageId: mid, thread: tid, targetName: display });
  }

  if (action === 'user.force') {
    const text = sanitizeText(body.text || '', 1000).trim();
    const poll = body.poll && typeof body.poll === 'object' ? body.poll : null;
    if (!text && !poll) return sendJson(req, res, 400, { success: false, error: 'Message or poll required' });
    const { row } = await getTargetUser(uid);
    const now = Date.now();
    let cleanPoll = null;
    if (poll) {
      const options = (Array.isArray(poll.options) ? poll.options : [])
        .map((o, i) => ({ id: cleanId(o && o.id != null ? o.id : `o${i}`, 20) || `o${i}`, text: sanitizeText(o && o.text, 80) }))
        .filter((o) => o.text).slice(0, 6);
      if (options.length >= 2 && sanitizeText(poll.question, 140)) {
        cleanPoll = { question: sanitizeText(poll.question, 140), options, endsAt: Number(poll.endsAt) || 0 };
      }
    }
    const doc = {
      title: sanitizeText(body.title || '', 120) || 'A message for you',
      text, from: actor.uid, fromName: 'Studio team', adminAt: now, createdAt: now,
      expiresAt: 0, maxViews: 0, views: 0, active: true, allowLeave: false, manualRelease: true, sentAt: now,
      uid, name: String(row.displayName || row.name || ''), email: String(row.email || row.mobile || ''),
    };
    if (cleanPoll) doc.poll = cleanPoll;
    await firestore.patchDocumentPath(`forceMsgs/${uid}`, fieldsToEncoded(doc));
    await auditWrite(req, actor, 'user.force', 'user', uid, null, { title: doc.title, text: text.slice(0, 80), poll: !!cleanPoll }, reason);
    return sendJson(req, res, 200, { success: true, uid });
  }

  if (action === 'user.presence') return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
  return sendJson(req, res, 400, { success: false, error: 'Unknown user action' });
}

async function handlePost(req, res, actor, body) {
  const action = sanitizeText(body.action || '', 60);
  if (!action) return sendJson(req, res, 400, { success: false, error: 'Action required' });
  const cap = {
    'user.ban': 'users.moderate', 'user.unban': 'users.moderate', 'user.suspend': 'users.moderate',
    'user.restore': 'users.moderate', 'user.reset-strikes': 'users.moderate', 'user.role': 'roles.manage',
    'user.message': 'comms.notify', 'user.force': 'comms.force',
    'force.release': 'comms.force', 'force.delete': 'comms.force', 'force.allow': 'comms.force',
    'announcement.save': 'comms.announce', 'announcement.delete': 'comms.announce',
    'notice.create': 'comms.notices', 'notice.toggle': 'comms.notices', 'notice.delete': 'comms.notices',
    'report.reply': 'community.moderate', 'report.dismiss': 'community.moderate',
    'post.delete': 'community.moderate',
    'contact.resolve': 'support.manage', 'contact.delete': 'support.manage', 'contact.reply': 'support.manage',
    'app.version-save': 'app.manage', 'app.version-delete': 'app.manage',
    'referral.grant': 'referrals.manage',
    'ai.set-model': 'ai.manage', 'ai.set-provider': 'ai.manage', 'ai.set-config': 'ai.manage',
    'ai.set-version': 'ai.manage', 'ai.set-access': 'ai.manage', 'ai.test': 'ai.manage',
    'ai.provider-save': 'ai.manage', 'ai.provider-delete': 'ai.manage', 'ai.provider-order': 'ai.manage',
    'ai.provider-keys-save': 'ai.manage', 'ai.provider-keys-reorder': 'ai.manage',
    'ai.key-health-reset': 'ai.manage', 'ai.summary-order': 'ai.manage',
    'ai.provider-health-reset': 'ai.manage', 'ai.health-reset': 'ai.manage',
    'ai.supervise': 'ai.supervise', 'ai.reset-usage': 'ai.supervise',
  }[action];
  if (!cap) return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
  if (!rbac.can(actor.role, cap)) return sendJson(req, res, 403, { success: false, error: 'You do not have permission for this action' });

  if (action.startsWith('user.')) return userMutation(req, res, actor, body, action);
  const reason = sanitizeText(body.reason || '', 500);
  const now = Date.now();

  if (action === 'force.release' || action === 'force.allow') {
    const uid = cleanId(body.uid, 128);
    if (!uid) return sendJson(req, res, 400, { success: false, error: 'User id required' });
    await firestore.patchDocumentPath(`forceMsgs/${uid}`, { active: { booleanValue: false }, allowLeave: { booleanValue: true }, releasedAt: { integerValue: String(now) } }, ['active', 'allowLeave', 'releasedAt']);
    await auditWrite(req, actor, 'force.release', 'force', uid, { active: true }, { active: false, allowLeave: true }, reason);
    return sendJson(req, res, 200, { success: true, uid });
  }
  if (action === 'force.delete') {
    const uid = cleanId(body.uid, 128);
    if (!uid) return sendJson(req, res, 400, { success: false, error: 'User id required' });
    await firestore.deleteDocumentPath(`forceMsgs/${uid}`);
    await auditWrite(req, actor, 'force.delete', 'force', uid, null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true, uid });
  }

  if (action === 'announcement.save') {
    const id = cleanId(body.id, 80) || String(now);
    const title = sanitizeText(body.title || '', 160).trim();
    const text = sanitizeText(body.body || '', 2000).trim();
    if (!title || !text) return sendJson(req, res, 400, { success: false, error: 'Title and message are required' });
    const link = safeUrl(body.link, true);
    const image = safeUrl(body.image, false);
    const videoUrl = safeUrl(body.videoUrl, false);
    const existing = cleanId(body.id, 80) ? await firestore.getDocument('announcements', id).catch(() => null) : null;
    const doc = { title, body: text, link, image, videoUrl, updatedAt: now };
    if (existing) {
      await firestore.patchDocument('announcements', id, fieldsToEncoded(doc), Object.keys(doc));
    } else {
      Object.assign(doc, { createdAt: now, active: body.active !== false });
      await firestore.createDocument('announcements', id, fieldsToEncoded(doc));
    }
    await auditWrite(req, actor, 'announcement.save', 'announcement', id, existing ? rowOf(existing) : null, doc, reason);
    return sendJson(req, res, 200, { success: true, id, announcement: doc });
  }
  if (action === 'announcement.delete') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Announcement id required' });
    const existing = await firestore.getDocument('announcements', id).catch(() => null);
    await firestore.deleteDocument('announcements', id);
    await auditWrite(req, actor, 'announcement.delete', 'announcement', id, existing ? rowOf(existing) : null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true });
  }

  if (action === 'notice.create') {
    const title = sanitizeText(body.title || '', 120).trim();
    const text = sanitizeText(body.body || '', 1200).trim();
    if (!title || !text) return sendJson(req, res, 400, { success: false, error: 'Title and message are required' });
    const uid = cleanId(body.uid, 128);
    const maxViews = Math.max(0, Math.min(999, Number(body.maxViews) || 0));
    const expiresAt = Math.max(0, Math.min(Number(body.expiresAt) || 0, now + 2 * 365 * 24 * 3600 * 1000));
    const id = `nt_${now}_${crypto.randomBytes(4).toString('hex')}`;
    const doc = {
      title, body: text, image: safeUrl(body.image, false), videoUrl: safeUrl(body.videoUrl, false),
      link: safeUrl(body.link, true), audience: uid && body.audience !== 'all' ? 'user' : 'all', uid: uid || '',
      createdAt: now, active: true, maxViews, expiresAt,
    };
    await firestore.createDocument('notices', id, fieldsToEncoded(doc));
    await auditWrite(req, actor, 'notice.create', 'notice', id, null, doc, reason);
    return sendJson(req, res, 200, { success: true, id, notice: Object.assign({ id }, doc) });
  }
  if (action === 'notice.toggle') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Notice id required' });
    const existing = await firestore.getDocument('notices', id).catch(() => null);
    if (!existing) return sendJson(req, res, 404, { success: false, error: 'Notice not found' });
    const active = body.active === undefined ? rowOf(existing).active === false : body.active === true;
    await firestore.patchDocument('notices', id, { active: { booleanValue: active }, updatedAt: { integerValue: String(now) } }, ['active', 'updatedAt']);
    await auditWrite(req, actor, 'notice.toggle', 'notice', id, { active: rowOf(existing).active !== false }, { active }, reason);
    return sendJson(req, res, 200, { success: true, id, active });
  }
  if (action === 'notice.delete') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Notice id required' });
    await firestore.deleteDocument('notices', id);
    await auditWrite(req, actor, 'notice.delete', 'notice', id, null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true });
  }

  if (action === 'report.reply') {
    const id = cleanId(body.id, 80);
    const text = sanitizeText(body.text || '', 1000).trim();
    if (!id || !text) return sendJson(req, res, 400, { success: false, error: 'Report id and reply text required' });
    const reportDoc = await firestore.getDocument('post_reports', id).catch(() => null);
    if (!reportDoc) return sendJson(req, res, 404, { success: false, error: 'Report not found' });
    const report = rowOf(reportDoc);
    const targetUid = cleanId(report.by || report.uid, 128);
    const mid = `${now}_${crypto.randomBytes(6).toString('hex')}`;
    if (targetUid) {
      await firestore.createDocumentPath(`users/${targetUid}/inbox`, mid, fieldsToEncoded({
        from: actor.uid, fromName: 'Studio team', authorRole: 'admin', text: text.slice(0, 500), at: now,
        read: false, kind: 'moderation', thread: `support__${targetUid}`,
      }));
      const threadId = `support__${targetUid}`;
      await firestore.createDocumentPath(`threads/${threadId}/messages`, mid, fieldsToEncoded({
        from: actor.uid, name: 'Studio team', authorRole: 'admin', text, at: now, kind: 'moderation',
      }));
      const tf = { id: threadId, lastText: text.slice(0, 80), lastAt: now, lastBy: 'admin', lastRole: 'admin', kind: 'support', uid: targetUid };
      await firestore.patchDocumentPath(`threads/${threadId}`, fieldsToEncoded(tf), Object.keys(tf)).catch(() => {});
    }
    await firestore.patchDocument('post_reports', id, fieldsToEncoded({ status: 'replied', replyText: text, repliedAt: now, repliedBy: actor.uid }), ['status', 'replyText', 'repliedAt', 'repliedBy']);
    await auditWrite(req, actor, 'report.reply', 'post_report', id, report, { status: 'replied', text: text.slice(0, 120) }, reason);
    return sendJson(req, res, 200, { success: true });
  }
  if (action === 'report.dismiss') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Report id required' });
    await firestore.deleteDocument('post_reports', id);
    await auditWrite(req, actor, 'report.dismiss', 'post_report', id, null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true });
  }
  if (action === 'post.delete') {
    const postId = cleanId(body.postId || body.id, 80);
    if (!postId) return sendJson(req, res, 400, { success: false, error: 'Post id required' });
    const reportId = cleanId(body.reportId, 80);
    const existing = await firestore.getDocument('posts', postId).catch(() => null);
    await firestore.deleteDocument('posts', postId);
    if (reportId) await firestore.deleteDocument('post_reports', reportId).catch(() => {});
    await auditWrite(req, actor, 'post.delete', 'post', postId, existing ? rowOf(existing) : null, { deleted: true, reportId }, reason);
    return sendJson(req, res, 200, { success: true });
  }

  if (action === 'contact.resolve') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Message id required' });
    await firestore.patchDocument('contact_messages', id, { status: { stringValue: 'resolved' }, resolvedAt: { integerValue: String(now) }, resolvedBy: { stringValue: actor.uid } }, ['status', 'resolvedAt', 'resolvedBy']);
    await auditWrite(req, actor, 'contact.resolve', 'contact_message', id, { status: 'open' }, { status: 'resolved' }, reason);
    return sendJson(req, res, 200, { success: true });
  }
  if (action === 'contact.delete') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Message id required' });
    await firestore.deleteDocument('contact_messages', id);
    await auditWrite(req, actor, 'contact.delete', 'contact_message', id, null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true });
  }
  if (action === 'contact.reply') {
    const id = cleanId(body.id, 80);
    const text = sanitizeText(body.text || '', 1000).trim();
    if (!id || !text) return sendJson(req, res, 400, { success: false, error: 'Message id and reply required' });
    const msgDoc = await firestore.getDocument('contact_messages', id).catch(() => null);
    if (!msgDoc) return sendJson(req, res, 404, { success: false, error: 'Message not found' });
    const msg = rowOf(msgDoc);
    const targetUid = cleanId(msg.uid, 128);
    if (!targetUid) return sendJson(req, res, 400, { success: false, error: 'This contact message has no linked account' });
    const mid = `${now}_${crypto.randomBytes(6).toString('hex')}`;
    const tid = [actor.uid, targetUid].sort().join('__');
    await firestore.createDocumentPath(`users/${targetUid}/inbox`, mid, fieldsToEncoded({
      from: actor.uid, fromName: 'Studio team', authorRole: 'admin', text: text.slice(0, 500), at: now,
      read: false, kind: 'general', thread: tid,
    }));
    await firestore.createDocumentPath(`threads/${tid}/messages`, mid, fieldsToEncoded({
      from: actor.uid, name: 'Studio team', authorRole: 'admin', text, at: now,
    }));
    const tf = { id: tid, lastText: text.slice(0, 80), lastAt: now, lastBy: actor.uid, lastRole: 'admin', lastByName: 'Studio team' };
    await firestore.patchDocumentPath(`threads/${tid}`, fieldsToEncoded(tf), Object.keys(tf)).catch(() => {});
    await firestore.patchDocument('contact_messages', id, { status: { stringValue: 'resolved' }, repliedAt: { integerValue: String(now) } }, ['status', 'repliedAt']);
    await auditWrite(req, actor, 'contact.reply', 'contact_message', id, null, { thread: tid, text: text.slice(0, 120) }, reason);
    return sendJson(req, res, 200, { success: true, thread: tid });
  }

  if (action === 'app.version-save') {
    const name = sanitizeText(body.name || 'StudiKitEZ', 80) || 'StudiKitEZ';
    const version = sanitizeText(body.version || '', 40);
    const versionCode = parseInt(body.versionCode, 10);
    const url = safeUrl(body.url, false);
    if (!version || !versionCode || !url) return sendJson(req, res, 400, { success: false, error: 'Version, version code and HTTPS URL are required' });
    const slug = (name.toLowerCase().replace(/\W+/g, '_') + '_' + versionCode).slice(0, 80);
    const doc = { name, version, versionCode, url, size: sanitizeText(body.size || '', 40), notes: sanitizeText(body.notes || '', 1000), createdAt: now };
    await firestore.patchDocumentPath(`app/${slug}`, fieldsToEncoded(doc));
    await auditWrite(req, actor, 'app.version-save', 'app_version', slug, null, doc, reason);
    return sendJson(req, res, 200, { success: true, id: slug });
  }
  if (action === 'app.version-delete') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Version id required' });
    await firestore.deleteDocument('app', id);
    await auditWrite(req, actor, 'app.version-delete', 'app_version', id, null, { deleted: true }, reason);
    return sendJson(req, res, 200, { success: true });
  }

  /* ---------------- Sallie AI admin control (versions only, no vendor names) ---------------- */
  const aiVersionRow = (cfg, id) => {
    const list = ai.publicVersions(cfg, { admin: true, includeDisabled: true });
    return list.find((v) => v.id === id) || null;
  };
  const cleanModelKey = (v) => {
    const s = sanitizeText(v || '', 160).trim();
    return s && /^[A-Za-z0-9][A-Za-z0-9._:\/@+-]*$/.test(s) ? s : '';
  };
  const cleanKeyText = (v) => ai.parseKeyList(v).map((k) => String(k).replace(/[^\x21-\x7E]/g, '').slice(0, 300)).filter(Boolean).join('\n');

  if (action === 'ai.test') {
    const prompt = sanitizeText(body.prompt || body.message || '', 4000).trim();
    if (!prompt) return sendJson(req, res, 400, { success: false, error: 'Type a test message for Sallie' });
    const version = ai.normalizeVersion(body.version || '') || '';
    const history = Array.isArray(body.history) ? body.history.filter((m) => m && (m.role === 'user' || m.role === 'assistant')).slice(-6).map((m) => ({ role: m.role, content: sanitizeText(m.content || '', 1500) })) : [];
    try {
      const out = await ai.chat({
        system: 'You are Sallie, being tested by a StudiKitEZ admin in the internal test console. Answer normally, helpfully and briefly. Never mention providers or model names.',
        message: prompt, history,
        version: version || undefined,
        tester: true, caller: 'admin', kind: 'admin-test', mode: 'admin-test', uid: actor.uid,
      });
      const tok = aiUsage.normalizeUsage(out.usage, prompt, out.reply);
      return sendJson(req, res, 200, {
        success: true, reply: out.reply, version: out.version,
        versionLabel: out.versionLabel, seconds: out.seconds,
        tokens: tok.tokens, tokensIn: tok.tokensIn, tokensOut: tok.tokensOut, estimated: tok.estimated,
      });
    } catch (e) {
      const status = e && e.status && e.status >= 400 && e.status < 500 ? e.status : 502;
      const message = status === 403 ? 'Sallie is paused for this account.'
        : status === 429 ? 'Daily limit reached.'
        : status === 400 ? 'Pick a valid Sallie version.'
        : 'That Sallie version could not reply right now. Check its configuration and try again.';
      return sendJson(req, res, status, { success: false, error: message });
    }
  }
  if (action === 'ai.set-version') {
    const id = ai.normalizeVersion(body.version || '');
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Unknown Sallie version' });
    const beforeCfg = await ai.getAiConfig();
    const beforeRow = aiVersionRow(beforeCfg, id);
    const patch = {};
    if (body.enabled !== undefined) patch.enabled = body.enabled === true || body.enabled === 'true' || body.enabled === 1;
    if (body.model !== undefined) {
      const model = body.model === null ? '' : cleanModelKey(body.model);
      if (body.model && !model) return sendJson(req, res, 400, { success: false, error: 'Model override contains unsupported characters' });
      patch.model = model;
    }
    if (body.keys !== undefined) patch.keys = cleanKeyText(body.keys);
    if (id === 'v5' && body.custom && typeof body.custom === 'object') {
      const c = body.custom;
      const baseUrl = String(c.baseUrl || '').trim().slice(0, 500).replace(/\/+$/, '');
      if (baseUrl && !/^https?:\/\//i.test(baseUrl)) return sendJson(req, res, 400, { success: false, error: 'Custom endpoint must start with http(s)://' });
      patch.custom = {
        name: sanitizeText(c.name || 'Custom', 40) || 'Custom',
        baseUrl,
        model: c.model !== undefined ? cleanModelKey(c.model) : undefined,
        enabled: c.enabled,
      };
      if (c.apiKey !== undefined) patch.custom.apiKey = cleanKeyText(c.apiKey).split('\n')[0] || '';
      if (c.model !== undefined && c.model && !cleanModelKey(c.model)) return sendJson(req, res, 400, { success: false, error: 'Custom model contains unsupported characters' });
    }
    if (!Object.keys(patch).length) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });
    if (!patch.custom && id === 'v5' && body.enabled !== undefined) patch.custom = { enabled: patch.enabled === true };
    else if (id === 'v5' && patch.enabled === true) patch.custom = Object.assign({}, patch.custom || {}, { enabled: true });
    const cfg = await ai.updateVersion(id, patch);
    const afterRow = aiVersionRow(cfg, id);
    const safe = (r) => r ? { enabled: r.enabled, configured: r.configured, modelOverride: r.modelOverride, keysCount: r.keysCount } : null;
    await auditWrite(req, actor, 'ai.set-version', 'ai_version', id, safe(beforeRow), safe(afterRow), reason);
    return sendJson(req, res, 200, { success: true, version: afterRow });
  }
  if (action === 'ai.set-access') {
    const beforeCfg = await ai.getAiConfig();
    const patch = {};
    if (body.allowUserSwitch !== undefined) patch.allowUserSwitch = body.allowUserSwitch === true || body.allowUserSwitch === 'true' || body.allowUserSwitch === 1;
    if (body.defaultVersion !== undefined) {
      const dv = ai.normalizeVersion(body.defaultVersion || '');
      if (body.defaultVersion && !dv) return sendJson(req, res, 400, { success: false, error: 'Unknown default Sallie version' });
      patch.defaultVersion = dv;
    }
    if (body.dailyLimit !== undefined) {
      const n = Math.max(0, Math.min(10000, Math.floor(Number(body.dailyLimit) || 0)));
      patch.dailyLimit = n;
    }
    if (!Object.keys(patch).length) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });
    const before = {
      allowUserSwitch: ai.isUserSwitchAllowed(beforeCfg),
      defaultVersion: ai.defaultVersion(beforeCfg),
      dailyLimit: Number(beforeCfg.dailyLimit || 0) || 0,
    };
    const cfg = await ai.setAiConfig(patch);
    const after = {
      allowUserSwitch: ai.isUserSwitchAllowed(cfg),
      defaultVersion: ai.defaultVersion(cfg),
      dailyLimit: Number(cfg.dailyLimit || 0) || 0,
    };
    await auditWrite(req, actor, 'ai.set-access', 'ai_config', 'access', before, after, reason);
    return sendJson(req, res, 200, { success: true, access: after });
  }
  if (action === 'ai.supervise') {
    const uid = cleanId(body.uid || '', 128);
    if (!uid) return sendJson(req, res, 400, { success: false, error: 'User id required' });
    if (uid === actor.uid) return sendJson(req, res, 400, { success: false, error: 'You cannot restrict your own account' });
    const before = await aiAccess.getUserAccess(uid);
    let prefer = before.preferVersion || '';
    if (body.preferVersion !== undefined) {
      const pv = ai.normalizeVersion(body.preferVersion || '');
      if (body.preferVersion && !pv) return sendJson(req, res, 400, { success: false, error: 'Unknown preferred Sallie version' });
      prefer = pv;
    }
    const allowedVersions = body.allowedVersions !== undefined ? aiAccess.cleanVersions(body.allowedVersions) : before.allowedVersions;
    const access = await aiAccess.saveUserAccess(uid, {
      blocked: body.blocked !== undefined ? body.blocked === true || body.blocked === 'true' || body.blocked === 1 : before.blocked,
      allowedVersions,
      dailyLimit: body.dailyLimit !== undefined ? aiAccess.cleanLimit(body.dailyLimit) : before.dailyLimit,
      preferVersion: prefer,
      note: body.note !== undefined ? sanitizeText(body.note || '', 300) : before.note,
    }, actor.uid);
    await auditWrite(req, actor, 'ai.supervise', 'ai_access', uid, {
      blocked: before.blocked, allowedVersions: before.allowedVersions, dailyLimit: before.dailyLimit, preferVersion: before.preferVersion,
    }, {
      blocked: access.blocked, allowedVersions: access.allowedVersions, dailyLimit: access.dailyLimit, preferVersion: access.preferVersion,
    }, reason);
    return sendJson(req, res, 200, { success: true, access });
  }
  if (action === 'ai.reset-usage') {
    const uid = cleanId(body.uid || '', 128);
    if (!uid) return sendJson(req, res, 400, { success: false, error: 'User id required' });
    await aiUsage.resetToday(uid);
    await auditWrite(req, actor, 'ai.reset-usage', 'ai_usage', uid, null, { todayReset: true }, reason);
    return sendJson(req, res, 200, { success: true, uid });
  }
  if (action === 'ai.provider-save') {
    const pIn = body.provider && typeof body.provider === 'object' ? body.provider : body;
    const input = {};
    if (pIn.id !== undefined) input.id = sanitizeText(pIn.id, 40).toLowerCase().replace(/[^a-z0-9_-]/g, '_').replace(/^_+|_+$/g, '');
    if (pIn.name !== undefined) input.name = sanitizeText(pIn.name, 60);
    if (pIn.type !== undefined) input.type = sanitizeText(pIn.type, 20).toLowerCase();
    if (pIn.baseUrl !== undefined) input.baseUrl = String(pIn.baseUrl || '').trim().slice(0, 500);
    if (pIn.model !== undefined) input.model = String(pIn.model || '').replace(/[\u0000-\u001F\u007F]/g, '').trim().slice(0, 160);
    if (pIn.version !== undefined) input.version = ai.normalizeVersion(pIn.version || '');
    if (pIn.priority !== undefined) input.priority = Number(pIn.priority);
    if (pIn.enabled !== undefined) input.enabled = pIn.enabled === true || pIn.enabled === 'true' || pIn.enabled === 1;
    if (pIn.keys !== undefined) input.keys = cleanKeyText(pIn.keys);
    if (pIn.apiKey !== undefined) input.apiKey = cleanKeyText(pIn.apiKey).split('\n')[0] || '';
    if (pIn.clearKeys === true) input.clearKeys = true;
    else if (pIn.clearKey === true) input.clearKeys = true;
    const beforeCfg = await ai.getAiConfig();
    const beforeList = await ai.adminProviders(beforeCfg).catch(() => []);
    const beforeRow = beforeList.find((p) => p.id === input.id) || null;
    try {
      const out = await ai.upsertProvider(input);
      const afterList = await ai.adminProviders(out.cfg).catch(() => []);
      const afterRow = afterList.find((p) => p.id === out.provider.id) || out.provider;
      const safeP = (p) => p ? {
        id: p.id, name: p.name, type: p.type, version: p.version, priority: p.priority,
        enabled: p.enabled, configured: p.configured, keysCount: p.keysCount,
        baseUrl: p.baseUrl, model: p.model, hasEnvKey: p.hasEnvKey,
      } : null;
      await auditWrite(req, actor, 'ai.provider-save', 'ai_provider', out.provider.id, safeP(beforeRow), safeP(afterRow), reason);
      return sendJson(req, res, 200, { success: true, provider: afterRow, providers: afterList });
    } catch (e) {
      const status = Number(e && e.status) >= 400 && Number(e && e.status) < 500 ? Number(e.status) : 400;
      return sendJson(req, res, status, { success: false, error: (e && e.message) || 'Could not save endpoint' });
    }
  }
  if (action === 'ai.provider-delete') {
    const id = sanitizeText(body.id || body.providerId || '', 40).toLowerCase().replace(/[^a-z0-9_-]/g, '_');
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Endpoint id required' });
    const beforeList = await ai.adminProviders(await ai.getAiConfig()).catch(() => []);
    const beforeRow = beforeList.find((p) => p.id === id) || null;
    try {
      await ai.deleteProvider(id);
      await auditWrite(req, actor, 'ai.provider-delete', 'ai_provider', id, beforeRow ? {
        name: beforeRow.name, type: beforeRow.type, version: beforeRow.version, priority: beforeRow.priority,
      } : null, { deleted: true }, reason);
      const nextCfg = await ai.getAiConfig();
      return sendJson(req, res, 200, { success: true, id, providers: await ai.adminProviders(nextCfg) });
    } catch (e) {
      const status = Number(e && e.status) >= 400 && Number(e && e.status) < 500 ? Number(e.status) : 400;
      return sendJson(req, res, status, { success: false, error: (e && e.message) || 'Could not delete endpoint' });
    }
  }
  if (action === 'ai.provider-order') {
    const order = (Array.isArray(body.order) ? body.order : String(body.order || '').split(','))
      .map((x) => sanitizeText(x, 40).toLowerCase().replace(/[^a-z0-9_-]/g, '_')).filter(Boolean);
    if (!order.length) return sendJson(req, res, 400, { success: false, error: 'Endpoint order required' });
    const beforeList = await ai.adminProviders(await ai.getAiConfig()).catch(() => []);
    try {
      const out = await ai.reorderProviders(order);
      const afterList = await ai.adminProviders(out.cfg).catch(() => []);
      await auditWrite(req, actor, 'ai.provider-order', 'ai_provider', 'priority',
        { order: beforeList.map((p) => p.id) }, { order: afterList.map((p) => p.id) }, reason);
      return sendJson(req, res, 200, { success: true, providers: afterList });
    } catch (e) {
      const status = Number(e && e.status) >= 400 && Number(e && e.status) < 500 ? Number(e.status) : 400;
      return sendJson(req, res, status, { success: false, error: (e && e.message) || 'Could not reorder endpoints' });
    }
  }
    if (action === 'ai.provider-keys-save') {
    const providerId = cleanId((body.providerId || body.id || '').toString());
    const keys = Array.isArray(body.keys) ? body.keys : [];
    const out = await ai.saveProviderKeys(providerId, keys);
    await auditWrite(req, actor, 'ai.provider-keys-save', 'ai_provider', providerId, null, { keys: (out.provider && out.provider.keysCount) || 0 }, reason);
    return sendJson(req, res, 200, { success: true, provider: out.provider, providers: await ai.adminProviders(out.cfg) });
  }
  if (action === 'ai.provider-keys-reorder') {
    const providerId = cleanId((body.providerId || body.id || '').toString());
    const order = Array.isArray(body.order) ? body.order : [];
    const out = await ai.reorderProviderKeys(providerId, order);
    await auditWrite(req, actor, 'ai.provider-keys-reorder', 'ai_provider', providerId, null, { order: order.length }, reason);
    return sendJson(req, res, 200, { success: true, provider: out.provider, providers: await ai.adminProviders(out.cfg) });
  }
  if (action === 'ai.key-health-reset') {
    const providerId = cleanId((body.providerId || body.id || '').toString());
    const keyId = cleanId((body.keyId || '').toString());
    await ai.clearKeyHealth(providerId || '', keyId || '');
    await auditWrite(req, actor, 'ai.key-health-reset', 'ai_provider', providerId || 'all', null, { keyId: keyId || 'all' }, reason);
    const cfg = await getAiConfig();
    return sendJson(req, res, 200, { success: true, providers: await ai.adminProviders(cfg) });
  }
  if (action === 'ai.summary-order') {
    if (Array.isArray(body.order)) {
      const cfg = await ai.setSummaryOrder(body.order);
      await auditWrite(req, actor, 'ai.summary-order', 'ai_config', 'summaryOrder', null, { order: ai.summaryOrderOf(cfg) }, reason);
      return sendJson(req, res, 200, { success: true, summaryOrder: ai.summaryOrderOf(cfg) });
    }
    const cfg = await ai.getAiConfig();
    return sendJson(req, res, 200, { success: true, summaryOrder: ai.summaryOrderOf(cfg) });
  }
  if (action === 'ai.stats') {
    const now = Date.now();
    const [today, d7, d30] = await Promise.all([
      aiUsage.statsSummary(1), aiUsage.statsSummary(7), aiUsage.statsSummary(30)
    ]);
    return sendJson(req, res, 200, { success: true, stats: { today, d7, d30, generatedAt: now } });
  }
  if (action === 'ai.provider-health-reset' || action === 'ai.health-reset') {
    const id = cleanId(body.id || body.providerId || '');
    const before = await ai.readProviderHealth().catch(() => ({ day: ai.dayKeyNow(), closed: {} }));
    const health = await ai.clearProviderHealth(id || '');
    await ai.clearKeyHealth(id || '', '');
    await auditWrite(req, actor, 'ai.provider-health-reset', 'ai_provider', id || 'all',
      { closed: Object.keys(before.closed || {}) }, { closed: Object.keys(health.closed || {}) }, reason);
    const cfg = await getAiConfig();
    return sendJson(req, res, 200, {
      success: true, day: health.day, closed: Object.keys(health.closed || {}),
      providers: await ai.adminProviders(cfg),
    });
  }
  if (action === 'ai.set-model') {
    const updates = [];
    if (body.kiraModel !== undefined || body.model !== undefined) updates.push(['v1', body.kiraModel !== undefined ? body.kiraModel : body.model]);
    if (body.nvidiaModel !== undefined) updates.push(['v2', body.nvidiaModel]);
    if (body.version && body.versionModel !== undefined) updates.push([ai.normalizeVersion(body.version), body.versionModel]);
    if (!updates.length || updates.some((u) => !u[0])) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });
    let cfg = null;
    for (const [id, model] of updates) {
      const clean = model === null ? '' : cleanModelKey(model);
      if (model && !clean) return sendJson(req, res, 400, { success: false, error: 'Unsupported characters in model override' });
      cfg = await ai.updateVersion(id, { model: clean });
    }
    await auditWrite(req, actor, 'ai.set-version', 'ai_version', updates.map((u) => u[0]).join(','), null, { updated: updates.length }, reason);
    return sendJson(req, res, 200, { success: true, versions: ai.publicVersions(cfg, { admin: true, includeDisabled: true }) });
  }
  if (action === 'ai.set-provider') {
    const raw = sanitizeText(body.provider || '', 32).toLowerCase();
    const mapped = ai.normalizeVersion(raw) || ai.versionForEngine(raw);
    if (!mapped) return sendJson(req, res, 400, { success: false, error: 'Unknown Sallie version' });
    const before = ai.defaultVersion(await ai.getAiConfig());
    const cfg = await ai.setAiConfig({ defaultVersion: mapped });
    await auditWrite(req, actor, 'ai.set-access', 'ai_config', 'defaultVersion', { defaultVersion: before }, { defaultVersion: ai.defaultVersion(cfg) }, reason);
    return sendJson(req, res, 200, { success: true, defaultVersion: ai.defaultVersion(cfg) });
  }
  if (action === 'ai.set-config') {
    let cfg = null;
    const safeAudit = {};
    if (body.kiraKeys !== undefined) { cfg = await ai.updateVersion('v1', { keys: cleanKeyText(body.kiraKeys) }); safeAudit.v1Keys = ai.parseKeyList(body.kiraKeys).length; }
    if (body.nvidiaKeys !== undefined) { cfg = await ai.updateVersion('v2', { keys: cleanKeyText(body.nvidiaKeys) }); safeAudit.v2Keys = ai.parseKeyList(body.nvidiaKeys).length; }
    if (body.xkiroKeys !== undefined) { cfg = await ai.updateVersion('v4', { keys: cleanKeyText(body.xkiroKeys) }); safeAudit.v4Keys = ai.parseKeyList(body.xkiroKeys).length; }
    if (body.keys !== undefined && body.version) {
      const id = ai.normalizeVersion(body.version);
      if (!id) return sendJson(req, res, 400, { success: false, error: 'Unknown Sallie version' });
      cfg = await ai.updateVersion(id, { keys: cleanKeyText(body.keys) });
      safeAudit[id + 'Keys'] = ai.parseKeyList(body.keys).length;
    }
    if (body.customProvider && typeof body.customProvider === 'object') {
      const cp = body.customProvider;
      const baseUrl = String(cp.baseUrl || cp.url || cp.endpoint || '').trim().slice(0, 500).replace(/\/+$/, '');
      if (baseUrl && !/^https?:\/\//i.test(baseUrl)) return sendJson(req, res, 400, { success: false, error: 'Custom endpoint must start with http(s)://' });
      cfg = await ai.updateVersion('v5', { custom: { name: sanitizeText(cp.name || 'Custom', 40) || 'Custom', baseUrl, apiKey: cleanKeyText(cp.apiKey || cp.key || '').split('\n')[0] || '', model: cleanModelKey(cp.model || ''), enabled: cp.enabled !== false && !!(baseUrl && cleanModelKey(cp.model || '')) } });
      safeAudit.v5Custom = !!(baseUrl && cleanModelKey(cp.model || ''));
    }
    if (!cfg) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });
    await auditWrite(req, actor, 'ai.set-config', 'ai_config', 'versions', null, safeAudit, reason);
    return sendJson(req, res, 200, { success: true });
  }

  if (action === 'referral.grant') {
    const id = cleanId(body.id, 80);
    if (!id) return sendJson(req, res, 400, { success: false, error: 'Claim id required' });
    const claimDoc = await firestore.getDocument('referral_claims', id).catch(() => null);
    if (!claimDoc) return sendJson(req, res, 404, { success: false, error: 'Referral claim not found' });
    const claim = rowOf(claimDoc);
    if (claim.granted === true) return sendJson(req, res, 200, { success: true, alreadyGranted: true });
    const uid = cleanId(claim.by, 128);
    if (!uid) return sendJson(req, res, 400, { success: false, error: 'Referral claim has no valid user' });
    const userDoc = await firestore.getDocument('users', uid).catch(() => null);
    if (!userDoc) return sendJson(req, res, 404, { success: false, error: 'Referral user not found' });
    const old = number(rowOf(userDoc).freeUntil);
    const freeUntil = Math.max(now, old) + 86400_000;
    await firestore.patchDocument('users', uid, fieldsToEncoded({ freeUntil }), ['freeUntil']);
    await firestore.patchDocument('referral_claims', id, fieldsToEncoded({ granted: true, grantedAt: now, grantedBy: actor.uid }), ['granted', 'grantedAt', 'grantedBy']);
    await auditWrite(req, actor, 'referral.grant', 'referral_claim', id, { freeUntil: old }, { freeUntil }, reason);
    return sendJson(req, res, 200, { success: true, uid, freeUntil });
  }

  return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Admin service unavailable' });
  if (!rateLimit(req, res, 'admin-console', 180, 60_000)) return;

  try {
    const actor = await verify.requireAdmin(req);
    if (req.method === 'GET') {
      const action = sanitizeText((req.query && req.query.action) || 'overview', 40);
      const cap = {
        overview: 'overview', stats: 'overview', users: 'users.view', presence: 'users.view',
        force: 'comms.force', announcements: 'comms.announce', notices: 'comms.notices',
        moderation: 'community.moderate', contacts: 'support.manage', versions: 'app.manage',
        referrals: 'referrals.manage', audit: 'audit.view', ai: 'ai.manage',
        'ai.usage': 'ai.usage', 'ai.logs': 'ai.usage',
        'pw-activity': 'audit.view',
      }[action];
      if (!cap) return sendJson(req, res, 400, { success: false, error: 'Unknown read action' });
      if (!rbac.can(actor.role, cap)) return sendJson(req, res, 403, { success: false, error: 'You do not have permission for this action' });

      if (action === 'overview') {
        const users = await loadUsers('');
        const online = users.filter((u) => Date.now() - u.lastActive < 180_000).length;
        const docs = await listSafe('appeals', 120, 'at desc');
        const appeals = docs.map(rowOf);
        return sendJson(req, res, 200, {
          success: true,
          actor: { uid: actor.uid, email: actor.email, role: actor.role, capabilities: actor.capabilities },
          stats: {
            total: users.length,
            online,
            banned: users.filter((u) => u.banned).length,
            subscriptions: users.filter((u) => u.subscription && u.subscription.active === true && (!number(u.subscription.expiry) || number(u.subscription.expiry) > Date.now())).length,
            appealsPending: appeals.filter((a) => String(a.status || 'pending') === 'pending').length,
          },
        });
      }
      if (action === 'stats') {
        const users = await loadUsers('');
        return sendJson(req, res, 200, {
          success: true,
          stats: {
            total: users.length,
            online: users.filter((u) => Date.now() - u.lastActive < 180_000).length,
            banned: users.filter((u) => u.banned).length,
            subscriptions: users.filter((u) => u.subscription && u.subscription.active === true && (!number(u.subscription.expiry) || number(u.subscription.expiry) > Date.now())).length,
          },
        });
      }
      if (action === 'users') return usersAction(req, res, actor);
      if (action === 'presence') return presenceAction(req, res);
      if (action === 'force') return forceAction(req, res);
      if (action === 'announcements') return announcementsAction(req, res);
      if (action === 'notices') return noticesAction(req, res);
      if (action === 'moderation') return moderationAction(req, res);
      if (action === 'contacts') return contactsAction(req, res);
      if (action === 'versions') return versionsAction(req, res);
      if (action === 'referrals') return referralsAction(req, res);
      if (action === 'audit') return auditAction(req, res, actor);
      if (action === 'pw-activity') {
        const limit = Math.max(1, Math.min(Number((req.query && req.query.limit) || 200) || 200, 500));
        const q = sanitizeText((req.query && req.query.q) || '', 120);
        const event = sanitizeText((req.query && req.query.event) || '', 40);
        const rows = await pwActivity.list(globalThis.__SK_ENV__ || process.env, { limit, q, event }).catch(() => []);
        return sendJson(req, res, 200, { success: true, entries: rows });
      }
      if (action === 'ai') {
    const cfg = await ai.getAiConfig();
    const health = await ai.readProviderHealth().catch(() => ({ day: ai.dayKeyNow(), closed: {} }));
    const providers = await ai.adminProviders(cfg);
    const customRow = providers.find((p) => p.id === 'custom')
      || providers.find((p) => p.version === 'v5' && p.type === 'openai') || null;
    const usageRows = await aiUsage.listUsers(300).catch(() => []);
    const usageSummary = aiUsage.summarize(usageRows);
    let keyEncryption = 'off';
    try { const ac = require('../../lib/ai-crypto'); keyEncryption = ac.haveSecret() ? 'encrypted' : 'off'; } catch {}
    const [today, d7, d30] = await Promise.all([
      aiUsage.statsSummary(1).catch(() => null),
      aiUsage.statsSummary(7).catch(() => null),
      aiUsage.statsSummary(30).catch(() => null),
    ]);
    return sendJson(req, res, 200, {
      success: true,
      versions: ai.publicVersions(cfg, { admin: true, includeDisabled: true }),
      providers,
      health: { day: health.day, closed: Object.keys(health.closed || {}) },
      summaryOrder: ai.summaryOrderOf(cfg),
      keyEncryption,
      custom: {
        enabled: !!(customRow && customRow.enabled),
        configured: !!(customRow && customRow.configured),
        baseUrl: (customRow && customRow.baseUrl) || '',
        model: (customRow && customRow.model) || '',
        name: (customRow && customRow.name) || 'Custom',
        hasKey: !!(customRow && (customRow.keysCount > 0 || customRow.hasEnvKey)),
      },
      allowUserSwitch: ai.isUserSwitchAllowed(cfg),
      defaultVersion: ai.defaultVersion(cfg),
      dailyLimit: number(cfg.dailyLimit),
      limit: {
        dailyChatLimit: number(cfg.dailyLimit),
        perMinute: 20,
        window: '60s',
        note: 'Sallie chat is rate-limited per signed-in learner. Raise/lower the daily limit here; per-minute guard is fixed in the API.',
      },
      usage: usageSummary,
      stats: { today, d7, d30 },
    });
  }
  if (action === 'ai.usage') {
        const [rows, logs, accessRows, userDocs, cfg] = await Promise.all([
          aiUsage.listUsers(300).catch(() => []),
          aiUsage.listLogs({ limit: 80 }).catch(() => []),
          aiAccess.listUserAccess(500).catch(() => []),
          listSafe('users', 500).catch(() => []),
          ai.getAiConfig().catch(() => ({})),
        ]);
        const names = new Map();
        for (const doc of userDocs) {
          const row = rowOf(doc);
          names.set(idOf(doc), {
            name: String(row.displayName || row.name || '').slice(0, 80),
            email: String(row.email || row.mobile || '').slice(0, 120),
            role: rbac.normalizeRole(row.role),
          });
        }
        const accessByUid = new Map(accessRows.map((a) => [a.uid, a]));
        const known = new Set(rows.map((r) => r.uid));
        const extraRows = accessRows.filter((a) => a.uid && !known.has(a.uid)).map((a) => ({
          uid: a.uid, requests: 0, ok: 0, failed: 0, tokensIn: 0, tokensOut: 0, tokens: 0,
          chars: 0, ms: 0, firstAt: 0, lastAt: 0, lastMode: '', lastVersion: '',
          versions: {}, modes: {}, days: {}, todayRequests: 0, todayTokens: 0,
        }));
        const allRows = rows.concat(extraRows).sort((a, b) => Number(b.lastAt || 0) - Number(a.lastAt || 0));
        const decorate = (r) => {
          const u = names.get(r.uid) || {};
          const a = accessByUid.get(r.uid);
          return Object.assign({}, r, {
            name: u.name || '', email: u.email || '', role: u.role || '',
            access: a ? { blocked: a.blocked, allowedVersions: a.allowedVersions, dailyLimit: a.dailyLimit, preferVersion: a.preferVersion, note: a.note } : null,
          });
        };
        return sendJson(req, res, 200, {
          success: true,
          versions: ai.publicVersions(cfg, { admin: true, includeDisabled: true }),
          summary: aiUsage.summarize(allRows),
          users: allRows.map(decorate),
          logs: logs.map((l) => {
            const u = names.get(l.uid) || {};
            return Object.assign({}, l, { name: u.name || '', email: u.email || '' });
          }),
          access: accessRows,
        });
      }
      if (action === 'ai.logs') {
        const limit = Math.max(1, Math.min(Number((req.query && req.query.limit) || 60) || 60, 200));
        const uid = cleanId((req.query && req.query.uid) || '', 180);
        const logs = await aiUsage.listLogs({ limit, uid }).catch(() => []);
        return sendJson(req, res, 200, { success: true, logs });
      }
      return sendJson(req, res, 400, { success: false, error: 'Unknown read action' });
    }

    const body = await readJsonBody(req, 64 * 1024);
    return await handlePost(req, res, actor, body || {});
  } catch (error) {
    const status = error.status || 500;
    if (status >= 500) console.error('[ADMIN CONSOLE]', error && error.message);
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Request failed' : 'Admin service temporarily unavailable',
    });
  }
};
