/* Immutable admin audit trail. Every privileged mutation writes one entry to
   the server-only `admin_audit` collection. Clients can never read or write it
   directly (see firestore.rules); admins read it via /api/admin/console. */
'use strict';

const crypto = require('crypto');
let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }
let http = null;
try { http = require('./http'); } catch { http = null; }

function str(value, max) {
  return String(value == null ? '' : value).replace(/[\u0000-\u001f\u007f]/g, ' ').trim().slice(0, max || 300);
}

function safeJson(value, max) {
  let text = '';
  try { text = JSON.stringify(value == null ? null : value); } catch { text = 'null'; }
  if (text.length > (max || 1200)) {
    try {
      text = JSON.stringify({ truncated: true, preview: text.slice(0, (max || 1200) - 40) });
    } catch { text = '"truncated"'; }
  }
  return text;
}

function actorOf(actor) {
  return {
    uid: str(actor && actor.uid, 128),
    email: str(actor && actor.email, 160),
    role: str(actor && actor.role, 20),
  };
}

/* Write one audit entry. A failure to write is logged but never swallowed
   silently by callers: we return false so critical endpoints can decide. */
async function writeAudit(req, actor, entry) {
  if (!firestore) return false;
  try {
    const now = Date.now();
    const id = `aud_${now.toString(36)}_${crypto.randomBytes(6).toString('hex')}`;
    const a = actorOf(actor);
    const headers = (req && req.headers) || {};
    const requestId = str((http && http.requestId && http.requestId(req)) || headers['x-request-id'] || '', 100);
    const data = {
      actorUid: { stringValue: a.uid },
      actorEmail: { stringValue: a.email },
      actorRole: { stringValue: a.role },
      action: { stringValue: str(entry && entry.action, 80) },
      targetType: { stringValue: str(entry && entry.targetType, 60) },
      targetId: { stringValue: str(entry && entry.targetId, 180) },
      reason: { stringValue: str(entry && entry.reason, 500) },
      before: { stringValue: safeJson(entry && entry.before, 1200) },
      after: { stringValue: safeJson(entry && entry.after, 1200) },
      requestId: { stringValue: requestId },
      at: { integerValue: String(now) },
    };
    await firestore.createDocument('admin_audit', id, data);
    return true;
  } catch (error) {
    console.error('[AUDIT] failed:', error && error.message);
    return false;
  }
}

function decodeValue(v) {
  if (!v || typeof v !== 'object') return null;
  if ('stringValue' in v) return v.stringValue;
  if ('integerValue' in v) return Number(v.integerValue);
  if ('doubleValue' in v) return Number(v.doubleValue);
  if ('booleanValue' in v) return v.booleanValue;
  if ('timestampValue' in v) return v.timestampValue;
  if ('nullValue' in v) return null;
  if (v.mapValue) return decodeFields(v.mapValue.fields || {});
  if (v.arrayValue) return (v.arrayValue.values || []).map(decodeValue);
  return null;
}

function decodeFields(fields) {
  const out = {};
  Object.keys(fields || {}).forEach((k) => { out[k] = decodeValue(fields[k]); });
  return out;
}

function decodeAudit(doc) {
  const row = decodeFields(doc && doc.fields);
  row.id = String((doc && doc.name) || '').split('/').pop();
  for (const key of ['before', 'after']) {
    try { row[key] = row[key] ? JSON.parse(row[key]) : null; } catch { /* keep raw */ }
  }
  return row;
}

module.exports = { writeAudit, decodeAudit, decodeFields, decodeValue, str, safeJson };
