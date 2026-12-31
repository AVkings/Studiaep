/* Streak + study XP + activity grid.
   GET  /api/auth/streak            -> streak + xp + level + activity (last 28 days)
   POST /api/auth/streak {action}   -> 'touch' records activity today (default),
                                       'ping' reads without recording,
                                       'study' adds foreground study seconds.
   Study rule: every 10 minutes (600 s) of app study time gives 20 XP.
   XP is computed on the server from the stored seconds, so clients can't fake it.
   Stored on users/{uid}.gamification: streak, xp, xpDay, xpDayAwarded, activity
   (map dayKey -> seconds). */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
const streakLib = require('../../lib/streak');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const XP_PER_BLOCK = 20;
const BLOCK_SECONDS = 600;
const MAX_DAY_SECONDS = 12 * 3600;
const MAX_REPORT_SECONDS = 900;
const GRID_DAYS = 28;

function field(fields, key) {
  const f = fields && fields[key];
  if (!f) return undefined;
  if (f.stringValue !== undefined) return f.stringValue;
  if (f.integerValue !== undefined) return Number(f.integerValue);
  if (f.doubleValue !== undefined) return Number(f.doubleValue);
  if (f.booleanValue !== undefined) return f.booleanValue;
  if (f.mapValue) return f.mapValue.fields || {};
  return undefined;
}

function num(v) {
  if (v && typeof v === 'object' && v.integerValue !== undefined) return Number(v.integerValue) || 0;
  return Number(v) || 0;
}
function str(v) {
  if (v && typeof v === 'object' && v.stringValue !== undefined) return String(v.stringValue);
  return v == null ? '' : String(v);
}

function readState(fields) {
  const g = field(fields, 'gamification');
  const gf = g && typeof g === 'object' ? g : {};
  const streakField = gf.streak;
  const streak = {
    current: num(streakField && streakField.current),
    best: num(streakField && streakField.best),
    lastActiveDay: str(streakField && streakField.lastActiveDay),
  };
  if (!streak.lastActiveDay) {
    const mirror = field(fields, 'streak');
    if (mirror && typeof mirror === 'object') {
      streak.current = num(mirror.current);
      streak.best = num(mirror.best);
      streak.lastActiveDay = str(mirror.lastActiveDay);
    }
  }
  const xp = num(gf.xp);
  const xpDay = str(gf.xpDay);
  const xpDayAwarded = num(gf.xpDayAwarded);
  const activityRaw = gf.activity && typeof gf.activity === 'object' ? gf.activity : {};
  const activity = {};
  for (const key of Object.keys(activityRaw).slice(-60)) {
    const seconds = num(activityRaw[key]);
    if (seconds > 0) activity[key] = seconds;
  }
  return { streak, xp, xpDay, xpDayAwarded, activity };
}

function levelInfo(xp) {
  // 100 XP per level. Level 1 starts at 0 XP.
  const level = Math.floor(xp / 100) + 1;
  const into = xp % 100;
  return { level, into, next: 100, progress: into / 100 };
}

function gridOf(activity, today, tz) {
  const out = [];
  let key = today;
  const keys = [];
  for (let i = 0; i < GRID_DAYS; i++) { keys.push(key); key = streakLib.prevDayKey(key); }
  keys.reverse();
  for (const day of keys) {
    const seconds = Math.min(MAX_DAY_SECONDS, Number(activity[day]) || 0);
    const minutes = Math.floor(seconds / 60);
    out.push({ day, minutes, level: minutes === 0 ? 0 : minutes < 10 ? 1 : minutes < 25 ? 2 : minutes < 50 ? 3 : 4 });
  }
  return out;
}

function secondsToMap(activity) {
  const fields = {};
  for (const key of Object.keys(activity)) {
    fields[key] = { integerValue: String(Math.round(activity[key])) };
  }
  return { mapValue: { fields } };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    if (!rateLimit(req, res, 'streak', 180, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Streak service unavailable' });

    const body = req.method === 'POST' ? await readJsonBody(req).catch(() => ({})) : {};
    const action = String((body && body.action) || req.query.action || (req.method === 'POST' ? 'touch' : 'ping'));
    const tz = Number((body && body.tzOffsetMinutes) || req.query.tzOffsetMinutes || 330) || 330;
    const today = streakLib.dayKey(new Date(), tz);

    const doc = await firestore.getDocument('users', who.uid);
    const fields = (doc && doc.fields) || {};
    const prev = readState(fields);

    let next = Object.assign({}, prev);
    let awarded = 0;
    let recorded = false;

    if (action === 'study') {
      let seconds = Math.round(Number(body && (body.seconds != null ? body.seconds : body.sec)) || 0);
      if (!Number.isFinite(seconds) || seconds <= 0) return sendJson(req, res, 400, { success: false, error: 'Nothing to record' });
      seconds = Math.min(seconds, MAX_REPORT_SECONDS);
      const activity = Object.assign({}, prev.activity);
      const dayBefore = Number(activity[today]) || 0;
      const dayAfter = Math.min(MAX_DAY_SECONDS, dayBefore + seconds);
      activity[today] = dayAfter;
      // Drop old days so the map never grows without limit.
      const keepFrom = streakLib.prevDayKey(streakLib.prevDayKey(today));
      for (const key of Object.keys(activity)) {
        if (key < keepFrom) delete activity[key];
      }
      const blocks = Math.floor(dayAfter / BLOCK_SECONDS);
      const already = prev.xpDay === today ? prev.xpDayAwarded : 0;
      awarded = Math.max(0, blocks - already) * XP_PER_BLOCK;
      const xp = prev.xp + awarded;
      next = {
        streak: streakLib.advance(prev.streak, today),
        xp,
        xpDay: today,
        xpDayAwarded: Math.max(already, blocks),
        activity,
      };
      recorded = true;
      const streakMap = {
        mapValue: { fields: {
          current: { integerValue: String(next.streak.current) },
          best: { integerValue: String(next.streak.best) },
          lastActiveDay: { stringValue: next.streak.lastActiveDay },
        } },
      };
      await firestore.patchDocument('users', who.uid, {
        gamification: { mapValue: { fields: {
          streak: streakMap,
          xp: { integerValue: String(next.xp) },
          xpDay: { stringValue: next.xpDay },
          xpDayAwarded: { integerValue: String(next.xpDayAwarded) },
          activity: secondsToMap(next.activity),
        } } },
        streak: streakMap,
      }, ['gamification.streak', 'gamification.xp', 'gamification.xpDay', 'gamification.xpDayAwarded', 'gamification.activity', 'streak']);
    } else if (action === 'touch' || action === 'ping-touch') {
      next.streak = streakLib.advance(prev.streak, today);
      recorded = true;
      await firestore.patchDocument('users', who.uid, {
        gamification: { mapValue: { fields: {
          streak: { mapValue: { fields: {
            current: { integerValue: String(next.streak.current) },
            best: { integerValue: String(next.streak.best) },
            lastActiveDay: { stringValue: next.streak.lastActiveDay },
          } } },
        } } },
        streak: { mapValue: { fields: {
          current: { integerValue: String(next.streak.current) },
          best: { integerValue: String(next.streak.best) },
          lastActiveDay: { stringValue: next.streak.lastActiveDay },
        } } },
      }, ['gamification.streak', 'streak']);
    }

    const effective = streakLib.effectiveCurrent(next.streak, today);
    const secondsToday = Math.min(MAX_DAY_SECONDS, Number(next.activity[today]) || 0);
    const level = levelInfo(next.xp);
    return sendJson(req, res, 200, {
      success: true,
      streak: next.streak,
      effective,
      current: effective,
      best: next.streak.best,
      lastActiveDay: next.streak.lastActiveDay,
      recorded,
      today,
      xp: next.xp,
      level: level.level,
      levelInto: level.into,
      levelNext: level.next,
      levelProgress: level.progress,
      minutesToday: Math.floor(secondsToday / 60),
      secondsToday,
      nextXpInSeconds: Math.max(0, BLOCK_SECONDS - (secondsToday % BLOCK_SECONDS)),
      awardedThisCall: awarded,
      activity: gridOf(next.activity, today, tz),
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Streak failed' : 'Streak service temporarily unavailable' });
  }
};
