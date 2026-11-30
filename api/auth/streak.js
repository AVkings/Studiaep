/* Streak counter.
   GET  /api/auth/streak            -> { success, streak:{current,best,lastActiveDay}, effective, ... }
   POST /api/auth/streak {action}   -> 'touch' records activity today (default),
                                       'ping' reads without recording.
   Server-side, service-account backed; clients can't fake streak numbers. */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
const streakLib = require('../../lib/streak');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function field(fields, key) {
  const f = fields && fields[key];
  if (!f) return undefined;
  if (f.stringValue !== undefined) return f.stringValue;
  if (f.integerValue !== undefined) return Number(f.integerValue);
  if (f.booleanValue !== undefined) return f.booleanValue;
  if (f.mapValue) return f.mapValue.fields || {};
  return undefined;
}

function readStreak(fields) {
  const g = field(fields, 'gamification');
  const gfields = g && typeof g === 'object' ? g : {};
  let s = null;
  if (gfields.streak && gfields.streak.mapValue) s = gfields.streak.mapValue.fields || {};
  else if (gfields.streak) s = gfields.streak;
  // mirror at users/{uid}.streak
  if (!s || Object.keys(s || {}).length === 0) {
    const m = field(fields, 'streak');
    if (m && typeof m === 'object') s = m;
  }
  const decode = (v) => (v && (v.stringValue !== undefined ? v.stringValue : v.integerValue !== undefined ? Number(v.integerValue) : v)) ;
  const current = Number(decode(s && s.current) || 0) || 0;
  const best = Number(decode(s && s.best) || 0) || 0;
  const lastActiveDay = String(decode(s && s.lastActiveDay) || '');
  return { current, best, lastActiveDay };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    if (!rateLimit(req, res, 'streak', 120, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Streak service unavailable' });

    const body = req.method === 'POST' ? await readJsonBody(req).catch(() => ({})) : {};
    const action = String((body && body.action) || req.query.action || (req.method === 'POST' ? 'touch' : 'ping'));
    const tz = Number((body && body.tzOffsetMinutes) || req.query.tzOffsetMinutes || 330) || 330;

    const doc = await firestore.getDocument('users', who.uid);
    const fields = (doc && doc.fields) || {};
    const prev = readStreak(fields);
    const today = streakLib.dayKey(new Date(), tz);

    let next = prev;
    let recorded = false;
    if (action === 'touch' || action === 'ping-touch') {
      next = streakLib.advance(prev, today);
      recorded = true;
      // Persist under gamification.streak (merge) + mirror users/{uid}.streak.
      await patchStreak(firestore, who.uid, next);
    }

    const effective = streakLib.effectiveCurrent(next, today);
    return sendJson(req, res, 200, {
      success: true,
      streak: next,
      effective,
      current: effective,
      best: next.best,
      lastActiveDay: next.lastActiveDay,
      recorded,
      today,
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Streak failed' : 'Streak service temporarily unavailable' });
  }
};

async function patchStreak(firestore, uid, next) {
  const streakMap = {
    mapValue: {
      fields: {
        current: { integerValue: String(next.current) },
        best: { integerValue: String(next.best) },
        lastActiveDay: { stringValue: next.lastActiveDay },
      },
    },
  };
  // Patch ONLY gamification.streak + streak; never clobber gamification.xp etc.
  await firestore.patchDocument('users', uid, {
    gamification: { mapValue: { fields: { streak: streakMap } } },
    streak: streakMap,
  }, ['gamification.streak', 'streak']);
}

/* Rebuild gamification Firestore-map preserving unknown keys. */
function rebuildGamification(fields, next) {
  const existing = fields.gamification && fields.gamification.mapValue ? (fields.gamification.mapValue.fields || {}) : {};
  const out = { ...existing };
  out.streak = {
    mapValue: {
      fields: {
        current: { integerValue: String(next.current) },
        best: { integerValue: String(next.best) },
        lastActiveDay: { stringValue: next.lastActiveDay },
      },
    },
  };
  return { mapValue: { fields: out } };
}
