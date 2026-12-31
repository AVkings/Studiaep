/* Per-learner Sallie access overrides (admin supervision).
   Stored outside the user profile so chat writes never touch it:
     ai_access/{uid} = {
       blocked: boolean,
       allowedVersions: ["v1", "v2"]  (empty = all enabled versions),
       dailyLimit: number            (0 = use global default),
       preferVersion: "v2"           (optional default for this learner),
       note, updatedAt, updatedBy
     }
   Reads are best-effort and never throw. */
'use strict';

const fsutil = require('./fsutil');

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const VALID_VERSIONS = ['v1', 'v2', 'v3', 'v4', 'v5'];

function cleanId(v) {
  const s = String(v == null ? '' : v).trim();
  return /^[A-Za-z0-9_.:-]{1,180}$/.test(s) ? s : '';
}
function cleanVersions(list) {
  const source = Array.isArray(list) ? list : (typeof list === 'string' ? list.split(/[\s,]+/) : []);
  const out = [];
  for (const raw of source) {
    const s = String(raw || '').trim().toLowerCase().replace(/^sallie\s*/, '');
    const id = /^\d+$/.test(s) ? 'v' + s : s;
    if (VALID_VERSIONS.includes(id) && !out.includes(id)) out.push(id);
  }
  return out;
}
function cleanLimit(v) {
  const n = Number(v);
  if (!Number.isFinite(n) || n <= 0) return 0;
  return Math.min(10000, Math.floor(n));
}
function normalizeAccess(row, uid) {
  const r = row && typeof row === 'object' ? row : {};
  return {
    uid: String(r.uid || uid || ''),
    blocked: r.blocked === true,
    allowedVersions: cleanVersions(r.allowedVersions),
    dailyLimit: cleanLimit(r.dailyLimit),
    preferVersion: VALID_VERSIONS.includes(String(r.preferVersion || '')) ? String(r.preferVersion) : '',
    note: String(r.note || '').slice(0, 300),
    updatedAt: Number(r.updatedAt || 0) || 0,
    updatedBy: String(r.updatedBy || ''),
  };
}

async function getUserAccess(uid) {
  const id = cleanId(uid);
  if (!id || !firestore) return normalizeAccess({}, id);
  try {
    const doc = await firestore.getDocument('ai_access', id);
    const row = doc && doc.fields ? fsutil.decodeFields(doc.fields) : {};
    return normalizeAccess(Object.assign({ uid: id }, row), id);
  } catch {
    return normalizeAccess({}, id);
  }
}

async function saveUserAccess(uid, patch, actorUid) {
  const id = cleanId(uid);
  if (!id) throw Object.assign(new Error('Valid user id required'), { status: 400 });
  if (!firestore) throw Object.assign(new Error('Storage not configured'), { status: 503 });
  const prev = await getUserAccess(id);
  const p = patch && typeof patch === 'object' ? patch : {};
  const next = normalizeAccess({
    uid: id,
    blocked: p.blocked !== undefined ? p.blocked === true : prev.blocked,
    allowedVersions: p.allowedVersions !== undefined ? cleanVersions(p.allowedVersions) : prev.allowedVersions,
    dailyLimit: p.dailyLimit !== undefined ? cleanLimit(p.dailyLimit) : prev.dailyLimit,
    preferVersion: p.preferVersion !== undefined ? String(p.preferVersion || '') : prev.preferVersion,
    note: p.note !== undefined ? String(p.note || '').slice(0, 300) : prev.note,
    updatedAt: Date.now(),
    updatedBy: cleanId(actorUid) || 'admin',
  }, id);
  const fields = fsutil.encodeFields(next);
  await firestore.patchDocumentPath(`ai_access/${id}`, fields, Object.keys(fields));
  return next;
}

/* Admin read helper: every learner that currently has an override row. */
async function listUserAccess(limit) {
  if (!firestore) return [];
  const max = Math.max(1, Math.min(Number(limit) || 300, 1000));
  let docs = [];
  try { docs = await firestore.listDocuments('ai_access', max); } catch { docs = []; }
  return (docs || []).map((doc) => {
    const id = String((doc && doc.name) || '').split('/').pop();
    const row = doc && doc.fields ? fsutil.decodeFields(doc.fields) : {};
    return normalizeAccess(Object.assign({ uid: id }, row), id);
  }).filter((row) => row.uid);
}

module.exports = { VALID_VERSIONS, cleanVersions, cleanLimit, normalizeAccess, getUserAccess, saveUserAccess, listUserAccess };
