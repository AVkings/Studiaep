/* Daily study streak (CommonJS, no deps).
   One touch per day counts. `lastActiveDay` uses a day key. Streak counts
   consecutive calendar days ending today (or "yesterday still alive" if not
   yet active today). `best` keeps the personal record. Stored on
   users/{uid}.gamification.streak = { current, best, lastActiveDay } and a
   mirrored users/{uid}.streak. */
'use strict';

function pad(n) { return String(n).padStart(2, '0'); }

/* Day key in UTC by default; pass tzOffsetMinutes (minutes to add to UTC,
   e.g. India +330) to bucket by local day. */
function dayKey(date, tzOffsetMinutes = 330) {
  const d = date instanceof Date ? date : new Date(date == null ? Date.now() : date);
  const shifted = new Date(d.getTime() + (Number(tzOffsetMinutes) || 0) * 60000);
  return shifted.getUTCFullYear() + '-' + pad(shifted.getUTCMonth() + 1) + '-' + pad(shifted.getUTCDate());
}

function prevDayKey(key) {
  const [y, m, d] = String(key).split('-').map(Number);
  const dt = new Date(Date.UTC(y, (m || 1) - 1, d || 1));
  dt.setUTCDate(dt.getUTCDate() - 1);
  return dt.getUTCFullYear() + '-' + pad(dt.getUTCMonth() + 1) + '-' + pad(dt.getUTCDate());
}

/* Compute next streak from previous state + today key. */
function advance(prev, todayKey) {
  const p = prev || {};
  const current0 = Number(p.current) || 0;
  const best0 = Number(p.best) || 0;
  const last = String(p.lastActiveDay || '');
  let current;
  if (last === todayKey) current = current0;               // already counted today
  else if (last === prevDayKey(todayKey)) current = current0 + 1; // consecutive
  else current = 1;                                        // gap or first ever
  const best = Math.max(best0, current);
  return { current, best, lastActiveDay: todayKey };
}

/* Streak "alive" today? current kept, but if last day < yesterday it will reset
   on next touch. `effective` shows 0 when the chain is already broken. */
function effectiveCurrent(streak, todayKey) {
  const s = streak || {};
  const last = String(s.lastActiveDay || '');
  const current = Number(s.current) || 0;
  if (last === todayKey || last === prevDayKey(todayKey)) return current;
  return 0;
}

module.exports = { dayKey, prevDayKey, advance, effectiveCurrent, pad };
