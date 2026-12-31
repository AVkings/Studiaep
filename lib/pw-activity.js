/* PW activity log. Records what learners open inside the PW section
   (login, batches, subjects, chapters, notes/PDFs and videos) so admins can
   observe usage from the admin console. Firestore is the primary store;
   Workers KV is a best-effort fallback when Firestore is unavailable. */
'use strict';

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }
let fsutil = null;
try { fsutil = require('./fsutil'); } catch { fsutil = null; }

const COLLECTION = 'pw_activity';
const KV_PREFIX = 'pw_activity:';
const MAX_TTL_SECONDS = 60 * 60 * 24 * 60; // 60 days

function envOf(env) {
  return env || (typeof globalThis !== 'undefined' && globalThis.__SK_ENV__) ||
    (typeof process !== 'undefined' && process.env) || {};
}

function kvOf(env) {
  const e = envOf(env);
  return e.VENDOR_STATE || e.SESSIONS_KV || null;
}

function clean(value, max) {
  return String(value == null ? '' : value)
    .replace(/[\u0000-\u001f\u007f]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, max || 200);
}

function cleanIdPart(value, max) {
  const s = clean(value, max || 120);
  return /^[A-Za-z0-9._:-]+$/.test(s) ? s : '';
}

function cleanDigits(value, max) {
  const s = String(value == null ? '' : value).replace(/\D+/g, '');
  return s.slice(0, max || 16);
}

function randomHex(bytes) {
  try {
    const buf = new Uint8Array(bytes || 6);
    crypto.getRandomValues(buf);
    let out = '';
    for (let i = 0; i < buf.length; i += 1) out += buf[i].toString(16).padStart(2, '0');
    return out;
  } catch {
    return Math.random().toString(16).slice(2, 2 + (bytes || 6) * 2);
  }
}

function encodeRow(row) {
  if (fsutil && typeof fsutil.encodeFields === 'function') return fsutil.encodeFields(row);
  const out = {};
  for (const k of Object.keys(row)) {
    const v = row[k];
    if (typeof v === 'number') out[k] = Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
    else if (typeof v === 'boolean') out[k] = { booleanValue: v };
    else if (v == null) out[k] = { nullValue: null };
    else out[k] = { stringValue: String(v) };
  }
  return out;
}

function normalizeEntry(input) {
  const src = input && typeof input === 'object' ? input : {};
  const at = Number(src.at) > 0 ? Math.floor(Number(src.at)) : Date.now();
  return {
    at,
    event: clean(src.event || 'view', 40) || 'view',
    phone: cleanDigits(src.phone, 15),
    name: clean(src.name, 80),
    uid: cleanIdPart(src.uid, 128),
    batchId: cleanIdPart(src.batchId, 120),
    subjectId: cleanIdPart(src.subjectId, 120),
    topicId: cleanIdPart(src.topicId, 120),
    contentId: cleanIdPart(src.contentId, 120),
    title: clean(src.title, 200),
    query: clean(src.query, 120),
    detail: clean(src.detail, 200),
  };
}

async function putKv(env, id, row) {
  const kv = kvOf(env);
  if (!kv || typeof kv.put !== 'function') return false;
  try {
    await kv.put(KV_PREFIX + id, JSON.stringify(row), { expirationTtl: MAX_TTL_SECONDS });
    return true;
  } catch {
    try { await kv.put(KV_PREFIX + id, JSON.stringify(row)); return true; } catch { return false; }
  }
}

async function record(env, input) {
  const row = normalizeEntry(input);
  const id = 'p' + row.at + '_' + randomHex(5);
  const stored = Object.assign({ id }, row);
  if (firestore && typeof firestore.createDocument === 'function') {
    try {
      await firestore.createDocument(COLLECTION, id, encodeRow(stored));
      return true;
    } catch { /* fall through to KV */ }
  }
  return putKv(env, id, stored);
}

function decodeRow(doc) {
  if (!doc) return null;
  let row;
  if (fsutil && typeof fsutil.rowOf === 'function') row = fsutil.rowOf(doc);
  else {
    const id = String(doc.name || '').split('/').pop();
    row = { id };
    const fields = doc.fields || {};
    for (const k of Object.keys(fields)) {
      const f = fields[k] || {};
      row[k] = f.stringValue !== undefined ? f.stringValue
        : f.integerValue !== undefined ? Number(f.integerValue)
        : f.doubleValue !== undefined ? Number(f.doubleValue)
        : f.booleanValue !== undefined ? f.booleanValue
        : null;
    }
  }
  // Sanitize + coerce numeric timestamp.
  const out = normalizeEntry(row);
  out.id = cleanIdPart(row.id, 160);
  out.at = Number(row.at) > 0 ? Math.floor(Number(row.at)) : out.at;
  return out;
}

async function listFromKv(env, limit) {
  const kv = kvOf(env);
  if (!kv || typeof kv.list !== 'function') return [];
  try {
    const listed = await kv.list({ prefix: KV_PREFIX, limit: Math.min(Math.max(limit * 2, 50), 1000) });
    const keys = (listed && Array.isArray(listed.keys) ? listed.keys : []).map((k) => k && k.name).filter(Boolean);
    const rows = [];
    for (const key of keys.slice(-limit * 2)) {
      try {
        const raw = typeof kv.get === 'function' ? await kv.get(key) : null;
        if (raw) {
          const parsed = typeof raw === 'string' ? JSON.parse(raw) : raw;
          if (parsed && typeof parsed === 'object') rows.push(decodeRow({ name: 'x/' + String(key).slice(KV_PREFIX.length), fields: encodeRow(parsed) }));
        }
      } catch { /* skip corrupt entry */ }
    }
    return rows;
  } catch { return []; }
}

async function list(env, opts) {
  const options = opts || {};
  const limit = Math.max(1, Math.min(Number(options.limit) || 300, 1000));
  const q = clean(options.q, 120).toLowerCase();
  const event = clean(options.event, 40).toLowerCase();
  let rows = [];
  if (firestore && typeof firestore.listDocuments === 'function') {
    try {
      const docs = await firestore.listDocuments(COLLECTION, Math.min(Math.max(limit * 2, 100), 1000), 'at desc');
      rows = (docs || []).map(decodeRow).filter(Boolean);
    } catch { rows = []; }
  }
  if (!rows.length) {
    rows = (await listFromKv(env, limit)).filter(Boolean);
  }
  rows.sort((a, b) => Number(b.at || 0) - Number(a.at || 0));
  if (event) rows = rows.filter((r) => String(r.event || '').toLowerCase() === event);
  if (q) {
    rows = rows.filter((r) => {
      const hay = [r.phone, r.name, r.uid, r.title, r.event, r.batchId, r.subjectId, r.topicId, r.contentId, r.query, r.detail]
        .join(' ').toLowerCase();
      return hay.indexOf(q) >= 0;
    });
  }
  return rows.slice(0, limit);
}

module.exports = { record, list, normalizeEntry };
