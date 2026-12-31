/* AI usage ledger for StudiKitEZ Sallie.
   PRIVACY-FIRST storage (metadata only):
     ai_usage/{uid}       -> per-learner running totals + per-day / per-version / per-mode buckets
     ai_logs/{logId}      -> one slim event row per AI request (admin live log;
                             detail rows are deleted after 30 days by the cron)
     ai_daily/{YYYY-MM-DD}-> permanent daily totals + per provider/key/model
                             breakdowns (survive the 30-day detail cleanup)
   Rows contain ONLY: time, feature, provider id, key label, model, status,
   error class, latency, token counts and attempt number. NEVER prompts,
   answers, searches, PDF text, names, emails or IP addresses. Learners only
   ever see Sallie version names; provider/model details stay admin-side.
   Every write is best-effort: usage tracking must never break a learner's reply. */
'use strict';

const crypto = require('crypto');
const fsutil = require('./fsutil');

let firestore = null;
try { firestore = require('./firestore-admin'); } catch { firestore = null; }

const DAY_MS = 86400000;
const KEEP_DAYS = 30;

function cleanId(v) {
  const s = String(v == null ? '' : v).trim();
  return /^[A-Za-z0-9_.:-]{1,180}$/.test(s) ? s : '';
}
function cleanWord(v, max) {
  return String(v == null ? '' : v).replace(/[^A-Za-z0-9 _.:/-]/g, '').trim().slice(0, max || 40);
}
function dayKey(at) {
  return new Date(at || Date.now()).toISOString().slice(0, 10);
}
function estimateTokens(text) {
  if (typeof text === 'number') {
    /* Character-count path: no text ever reaches this ledger. */
    return text > 0 ? Math.max(1, Math.round(text / 4)) : 0;
  }
  const s = String(text == null ? '' : text);
  if (!s) return 0;
  return Math.max(1, Math.round(s.length / 4));
}
function num(v) {
  const n = Number(v);
  return Number.isFinite(n) && n > 0 ? Math.round(n) : 0;
}
/* Normalise the many token-usage shapes upstream providers use. */
function normalizeUsage(usage, promptText, replyText) {
  const u = usage && typeof usage === 'object' ? usage : {};
  let tin = num(u.prompt_tokens ?? u.input_tokens ?? u.promptTokens ?? u.inputTokens ?? u.input);
  let tout = num(u.completion_tokens ?? u.output_tokens ?? u.completionTokens ?? u.outputTokens ?? u.output);
  let total = num(u.total_tokens ?? u.totalTokens ?? u.total);
  const estimated = !(tin || tout || total);
  if (estimated) {
    tin = estimateTokens(promptText);
    tout = estimateTokens(replyText);
    total = tin + tout;
  } else {
    if (!tin && total && tout) tin = Math.max(0, total - tout);
    if (!tout && total && tin) tout = Math.max(0, total - tin);
    if (!total) total = tin + tout;
  }
  return { tokensIn: tin, tokensOut: tout, tokens: total, estimated };
}

function readMap(value) {
  if (value && typeof value === 'object' && !Array.isArray(value)) return value;
  if (typeof value === 'string') {
    try {
      const parsed = JSON.parse(value);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) return parsed;
    } catch { /* ignore */ }
  }
  return {};
}

function dayTs(key) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(String(key || ''))) return 0;
  const t = Date.parse(key + 'T00:00:00.000Z');
  return Number.isFinite(t) ? t : 0;
}
function pruneDays(days, now) {
  const cutoff = now - KEEP_DAYS * DAY_MS;
  const out = {};
  Object.keys(days || {}).forEach((k) => {
    const ts = dayTs(k);
    if (ts && ts >= cutoff) out[k] = days[k];
  });
  return out;
}

function decodeUsage(doc) {
  const row = doc && doc.fields ? fsutil.decodeFields(doc.fields) : (doc || {});
  const days = pruneDays(readMap(row.days), Date.now());
  let todayRequests = 0, todayTokens = 0;
  const today = days[dayKey(Date.now())] || {};
  if (typeof today === 'number') { todayRequests = num(today); todayTokens = 0; }
  else { todayRequests = num(today.requests); todayTokens = num(today.tokens); }
  return {
    uid: String(row.uid || ''),
    requests: num(row.requests),
    ok: num(row.ok),
    failed: num(row.failed),
    tokensIn: num(row.tokensIn),
    tokensOut: num(row.tokensOut),
    tokens: num(row.tokens),
    chars: num(row.chars),
    ms: num(row.ms),
    failovers: num(row.failovers),
    firstAt: num(row.firstAt),
    lastAt: num(row.lastAt),
    lastMode: String(row.lastMode || ''),
    lastVersion: String(row.lastVersion || ''),
    versions: readMap(row.versions),
    modes: readMap(row.modes),
    days,
    todayRequests,
    todayTokens,
  };
}

/* ------------------------------------------------------------------ */
/* PRIVACY: the ledger stores METADATA ONLY — time, feature, provider, */
/* key label, model, status, error class, latency, token counts and    */
/* attempt number. Prompts, answers, searches, PDF text, names, emails */
/* and IP addresses are NEVER stored, logged or echoed anywhere.      */
/* ------------------------------------------------------------------ */
const LOG_FIELD_MAX = { provider: 40, keyLabel: 48, model: 160, errorCode: 24 };
function buildLogFields(entry) {
  const e = entry && typeof entry === 'object' ? entry : {};
  const now = num(e.at) || Date.now();
  const tok = normalizeUsage(e.usage, num(e.promptChars), num(e.replyChars));
  const chars = num(e.promptChars) + num(e.replyChars);
  const row = {
    uid: cleanId(e.uid) || 'system',
    at: now,
    kind: cleanWord(e.kind || 'chat', 20) || 'chat',
    mode: cleanWord(e.mode || 'chat', 24) || 'chat',
    version: cleanWord(e.version || 'v1', 8) || 'v1',
    provider: cleanWord(e.providerId || '', LOG_FIELD_MAX.provider),
    keyLabel: cleanWord(e.keyLabel || '', LOG_FIELD_MAX.keyLabel),
    model: cleanWord(e.model || '', LOG_FIELD_MAX.model),
    tokensIn: tok.tokensIn,
    tokensOut: tok.tokensOut,
    tokens: tok.tokens,
    estimated: tok.estimated,
    chars,
    ms: num(e.ms),
    ok: e.ok !== false,
    attempt: Math.max(1, Math.min(50, num(e.attempt) || 1)),
    failover: e.failover === true,
    errorCode: cleanWord(e.errorCode || '', LOG_FIELD_MAX.errorCode),
  };
  /* Hard allowlist: nothing else (and never any text) reaches storage. */
  return row;
}

/* One row per request (admin live log) + per-user aggregate + daily totals
   (ai_daily/{day} survives the 30-day detail-row cleanup). Never throws. */
async function record(entry) {
  if (!firestore) return null;
  try {
    const e = entry && typeof entry === 'object' ? entry : {};
    const row = buildLogFields(e);
    const now = row.at;
    const today = dayKey(now);

    // 1) event row for the admin live log
    const logId = `${now}_${crypto.randomBytes(4).toString('hex')}`;
    const logFields = fsutil.encodeFields(row);
    await firestore.createDocumentPath('ai_logs', logId, logFields).catch(() => {});

    // 2) per-user running aggregate (drives the daily quota)
    const prevDoc = await firestore.getDocument('ai_usage', row.uid).catch(() => null);
    const prev = prevDoc ? decodeUsage(prevDoc) : decodeUsage({});

    const versions = Object.assign({}, prev.versions);
    versions[row.version] = num(versions[row.version]) + 1;
    const modes = Object.assign({}, prev.modes);
    modes[row.mode] = num(modes[row.mode]) + 1;
    const days = pruneDays(prev.days, now);
    const curDay = days[today] && typeof days[today] === 'object'
      ? { requests: num(days[today].requests), tokens: num(days[today].tokens), chars: num(days[today].chars) }
      : { requests: 0, tokens: 0, chars: 0 };
    curDay.requests += 1;
    curDay.tokens += row.tokens;
    curDay.chars += row.chars;
    days[today] = curDay;

    const next = {
      uid: row.uid,
      requests: prev.requests + 1,
      ok: prev.ok + (row.ok ? 1 : 0),
      failed: prev.failed + (row.ok ? 0 : 1),
      tokensIn: prev.tokensIn + row.tokensIn,
      tokensOut: prev.tokensOut + row.tokensOut,
      tokens: prev.tokens + row.tokens,
      chars: prev.chars + row.chars,
      ms: prev.ms + row.ms,
      failovers: prev.failovers + (row.failover ? 1 : 0),
      firstAt: prev.firstAt || now,
      lastAt: now,
      lastMode: row.mode,
      lastVersion: row.version,
      versions,
      modes,
      days,
      updatedAt: now,
    };
    const fields = fsutil.encodeFields(next);
    await firestore.patchDocumentPath(`ai_usage/${row.uid}`, fields, Object.keys(fields)).catch(() => {});

    // 3) daily totals (kept forever; detail rows are pruned after 30 days)
    const dailyId = today;
    const prevDaily = await readDaily(dailyId);
    const daily = mergeDaily(prevDaily, row);
    const dailyFields = fsutil.encodeFields(daily);
    await firestore.patchDocumentPath(`ai_daily/${dailyId}`, dailyFields, Object.keys(dailyFields)).catch(() => {});
    return { uid: row.uid, tokens: row.tokens, tokensIn: row.tokensIn, tokensOut: row.tokensOut, ok: row.ok, at: now };
  } catch {
    return null;
  }
}

/* ---- daily totals (ai_daily/{YYYY-MM-DD}) ---- */
function emptyDaily(day) {
  return {
    day,
    requests: 0, ok: 0, failed: 0, ms: 0,
    tokensIn: 0, tokensOut: 0, tokens: 0, failovers: 0, users: 0,
    byProvider: {}, byKey: {}, byModel: {},
  };
}
function bumpMap(map, key, row, ok) {
  const k = String(key || 'unknown').slice(0, 80);
  const cur = map[k] || { requests: 0, ok: 0, failed: 0, tokens: 0, ms: 0 };
  cur.requests += 1;
  if (ok) cur.ok += 1; else cur.failed += 1;
  cur.tokens += row.tokens;
  cur.ms += row.ms;
  map[k] = cur;
  return map;
}
function mergeDaily(prev, row) {
  const day = prev && prev.day ? prev.day : dayKey(row.at);
  const daily = Object.assign(emptyDaily(day), prev || {});
  daily.requests = num(daily.requests) + 1;
  if (row.ok) daily.ok = num(daily.ok) + 1; else daily.failed = num(daily.failed) + 1;
  daily.ms = num(daily.ms) + row.ms;
  daily.tokensIn = num(daily.tokensIn) + row.tokensIn;
  daily.tokensOut = num(daily.tokensOut) + row.tokensOut;
  daily.tokens = num(daily.tokens) + row.tokens;
  daily.failovers = num(daily.failovers) + (row.failover ? 1 : 0);
  daily.users = num(daily.users);
  daily.byProvider = bumpMap(readMap(daily.byProvider), row.provider || 'unknown', row, row.ok);
  daily.byKey = bumpMap(readMap(daily.byKey), (row.provider ? row.provider + ' · ' : '') + (row.keyLabel || 'default'), row, row.ok);
  daily.byModel = bumpMap(readMap(daily.byModel), (row.provider ? row.provider + ' · ' : '') + (row.model || 'default'), row, row.ok);
  return daily;
}
async function readDaily(day) {
  try {
    const doc = await firestore.getDocument('ai_daily', day);
    const row = doc && doc.fields ? fsutil.decodeFields(doc.fields) : {};
    return Object.assign(emptyDaily(day), row, {
      byProvider: readMap(row.byProvider), byKey: readMap(row.byKey), byModel: readMap(row.byModel),
    });
  } catch {
    return emptyDaily(day);
  }
}
/* Pure aggregator for the admin dashboard (today / 7d / 30d). */
function aggregateDaily(docs) {
  const out = {
    requests: 0, ok: 0, failed: 0, ms: 0, tokensIn: 0, tokensOut: 0, tokens: 0,
    failovers: 0, days: 0,
    byProvider: {}, byKey: {}, byModel: {},
  };
  for (const doc of (Array.isArray(docs) ? docs : [])) {
    const d = doc && typeof doc === 'object' ? doc : {};
    out.requests += num(d.requests);
    out.ok += num(d.ok);
    out.failed += num(d.failed);
    out.ms += num(d.ms);
    out.tokensIn += num(d.tokensIn);
    out.tokensOut += num(d.tokensOut);
    out.tokens += num(d.tokens);
    out.failovers += num(d.failovers);
    if (num(d.requests) > 0) out.days += 1;
    for (const mapName of ['byProvider', 'byKey', 'byModel']) {
      const src = readMap(d[mapName]);
      const dst = out[mapName];
      Object.keys(src).forEach((k) => {
        const cur = dst[k] || { requests: 0, ok: 0, failed: 0, tokens: 0, ms: 0 };
        const s = src[k] && typeof src[k] === 'object' ? src[k] : {};
        cur.requests += num(s.requests);
        cur.ok += num(s.ok);
        cur.failed += num(s.failed);
        cur.tokens += num(s.tokens);
        cur.ms += num(s.ms);
        dst[k] = cur;
      });
    }
  }
  out.successRate = out.requests ? Math.round((out.ok / out.requests) * 1000) / 10 : 100;
  out.avgMs = out.requests ? Math.round(out.ms / out.requests) : 0;
  return out;
}
/* Read ai_daily docs for the last N days and build the dashboard summary. */
async function statsSummary(daysBack) {
  if (!firestore) return aggregateDaily([]);
  const span = Math.max(1, Math.min(90, Math.floor(Number(daysBack) || 30)));
  const docs = [];
  const now = Date.now();
  for (let i = 0; i < span; i++) {
    const key = dayKey(now - i * DAY_MS);
    try {
      const doc = await firestore.getDocument('ai_daily', key);
      if (doc && doc.fields) {
        const row = fsutil.decodeFields(doc.fields);
        docs.push(Object.assign(row, {
          byProvider: readMap(row.byProvider), byKey: readMap(row.byKey), byModel: readMap(row.byModel),
        }));
      }
    } catch { /* best effort */ }
  }
  return aggregateDaily(docs);
}

async function getForUser(uid) {
  const id = cleanId(uid);
  if (!id || !firestore) return decodeUsage({});
  try {
    const doc = await firestore.getDocument('ai_usage', id);
    return decodeUsage(doc || {});
  } catch {
    return decodeUsage({});
  }
}

function decodeLog(doc) {
  const row = doc && doc.fields ? fsutil.decodeFields(doc.fields) : (doc || {});
  return {
    id: String((doc && doc.name) || '').split('/').pop(),
    uid: String(row.uid || ''),
    at: num(row.at),
    kind: String(row.kind || 'chat'),
    mode: String(row.mode || 'chat'),
    version: String(row.version || 'v1'),
    provider: String(row.provider || ''),
    keyLabel: String(row.keyLabel || ''),
    model: String(row.model || ''),
    tokensIn: num(row.tokensIn),
    tokensOut: num(row.tokensOut),
    tokens: num(row.tokens),
    estimated: row.estimated === true,
    chars: num(row.chars),
    ms: num(row.ms),
    ok: row.ok !== false,
    attempt: num(row.attempt) || 1,
    failover: row.failover === true,
    errorCode: String(row.errorCode || ''),
  };
}

/* Admin read: one row per learner with usage, newest active first. */
async function listUsers(limit) {
  if (!firestore) return [];
  const max = Math.max(1, Math.min(Number(limit) || 200, 1000));
  let docs = [];
  try { docs = await firestore.listDocuments('ai_usage', max, 'lastAt desc'); } catch {
    try { docs = await firestore.listDocuments('ai_usage', max); } catch { docs = []; }
  }
  return (docs || []).map((doc) => {
    const row = decodeUsage(doc);
    if (!row.uid) row.uid = String((doc && doc.name) || '').split('/').pop();
    return row;
  }).filter((row) => row.uid).sort((a, b) => b.lastAt - a.lastAt);
}

/* Admin read: recent slim AI event rows, optionally only one user. */
async function listLogs(opts) {
  if (!firestore) return [];
  const o = opts && typeof opts === 'object' ? opts : {};
  const max = Math.max(1, Math.min(Number(o.limit) || 60, 200));
  const uid = cleanId(o.uid);
  let docs = [];
  try { docs = await firestore.listDocuments('ai_logs', uid ? Math.min(max * 5, 500) : max, 'at desc'); } catch {
    try { docs = await firestore.listDocuments('ai_logs', uid ? Math.min(max * 5, 500) : max); } catch { docs = []; }
  }
  return (docs || []).map(decodeLog)
    .filter((row) => !uid || row.uid === uid)
    .sort((a, b) => b.at - a.at)
    .slice(0, max);
}

function summarize(rows) {
  const out = {
    users: 0, requests: 0, ok: 0, failed: 0, tokensIn: 0, tokensOut: 0, tokens: 0,
    chars: 0, ms: 0, failovers: 0, todayRequests: 0, todayTokens: 0, activeToday: 0,
  };
  for (const r of (Array.isArray(rows) ? rows : [])) {
    out.users += 1;
    out.requests += num(r.requests);
    out.ok += num(r.ok);
    out.failed += num(r.failed);
    out.tokensIn += num(r.tokensIn);
    out.tokensOut += num(r.tokensOut);
    out.tokens += num(r.tokens);
    out.chars += num(r.chars);
    out.ms += num(r.ms);
    out.failovers += num(r.failovers);
    out.todayRequests += num(r.todayRequests);
    out.todayTokens += num(r.todayTokens);
    if (num(r.todayRequests) > 0) out.activeToday += 1;
  }
  return out;
}

/* Clear today's counter for one learner (admin supervision). */
async function resetToday(uid) {
  const id = cleanId(uid);
  if (!id || !firestore) return false;
  try {
    const doc = await firestore.getDocument('ai_usage', id);
    if (!doc) return true;
    const row = decodeUsage(doc);
    delete row.days[dayKey(Date.now())];
    const fields = fsutil.encodeFields({ days: row.days, updatedAt: Date.now() });
    await firestore.patchDocumentPath(`ai_usage/${id}`, fields, Object.keys(fields));
    return true;
  } catch {
    return false;
  }
}

module.exports = {
  record, getForUser, listUsers, listLogs, summarize, resetToday,
  decodeUsage, decodeLog, normalizeUsage, estimateTokens, dayKey, readMap, num, cleanId,
  buildLogFields, aggregateDaily, statsSummary, readDaily, emptyDaily, mergeDaily, KEEP_DAYS,
};
