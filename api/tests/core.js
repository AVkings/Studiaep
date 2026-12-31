/* Shared proxy for the Next Toppers test engine.
   Stable StudiKitEZ action names:
     /api/tests/instructions  -> test_instructions
     /api/tests/data          -> test_data
     /api/tests/submit        -> test_submit
     /api/tests/result        -> test_result
     /api/tests/solution      -> test_solution */
'use strict';

let http = null;
try { http = require('../../lib/http'); } catch { http = null; }
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch { nt = null; }

const CACHE_MS = 2 * 60 * 1000;
const cache = new Map();

function sendJson(req, res, status, body) {
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.end(JSON.stringify(body));
}
function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204; res.end();
}
function rateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return true;
}
function readJsonBody(req, limit) {
  if (http && typeof http.readJsonBody === 'function') return http.readJsonBody(req, limit);
  if (req.body && typeof req.body === 'object') return Promise.resolve(req.body);
  return Promise.resolve({});
}

function scrub(value) {
  if (nt && typeof nt.scrubVendor === 'function') return nt.scrubVendor(value);
  if (typeof value === 'string') {
    return value
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*nexttoppers\.com\b[^\s"'<>]*/gi, '')
      .replace(/\bnext\s*toppers\b/gi, 'StudiKitEZ');
  }
  if (Array.isArray(value)) return value.map(scrub);
  if (value && typeof value === 'object') {
    const out = {};
    for (const k of Object.keys(value)) out[k] = scrub(value[k]);
    return out;
  }
  return value;
}

function cleanAnswers(input) {
  const answers = Array.isArray(input) ? input : [];
  if (answers.length > 500) return null;
  const out = [];
  for (const answer of answers) {
    if (!answer || typeof answer !== 'object') continue;
    const questionId = String(answer.question_id || '').replace(/[^0-9]/g, '').slice(0, 20);
    if (!questionId) continue;
    const selected = Array.isArray(answer.selected_answers)
      ? answer.selected_answers.map((v) => String(v || '').slice(0, 120)).filter(Boolean).slice(0, 10)
      : [];
    out.push({
      question_id: questionId,
      selected_answers: selected,
      time_spent: String(Number(answer.time_spent) || 0),
      status: String(answer.status || (selected.length ? '2' : '1')).replace(/[^0-9]/g, '').slice(0, 2) || '1',
    });
  }
  return out;
}

function normalizeAttemptMode(v) {
  const s = String(v || '').trim().toLowerCase();
  if (s === 'practice' || s === '0') return { frontend: 'practice', upstream: 'practice', isPractice: true };
  // Frontend uses "test"; NextToppers app uses "live" for non-practice.
  return { frontend: 'test', upstream: 'live', isPractice: false };
}

async function legacyVendorTestFallback(action, params, body) {
  try {
    const base = 'https://api.studybeepro.cc';
    const mode = normalizeAttemptMode(params.attemptMode);
    const q = new URLSearchParams();
    q.set('action', action);
    q.set('test_id', params.testId);
    q.set('attempt_mode', mode.frontend);
    const url = `${base}/ntapi.php?${q.toString()}`;
    const opts = {
      method: action === 'test_submit' ? 'POST' : 'GET',
      headers: { 'Accept': 'application/json', 'Content-Type': 'application/json', 'User-Agent': 'Mozilla/5.0', 'Origin': 'https://nt.studybeepro.cc', 'Referer': 'https://nt.studybeepro.cc/content.html' },
      timeout: 40000,
    };
    if (action === 'test_submit') {
      opts.method = 'POST';
      opts.body = JSON.stringify({ test_id: params.testId, course_id: params.courseId, attempt_mode: mode.frontend, answers: (body && body.answers) || [] });
    }
    // Use nt.request-like fetch directly
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort('timeout'), 40000);
    try {
      const r = await fetch(url, { method: opts.method, headers: opts.headers, body: opts.body, signal: ctrl.signal });
      const text = await r.text();
      let json = null; try { json = JSON.parse(text); } catch {}
      if (json) return { ok: r.ok, status: r.status, json, source: 'legacy-vendor' };
    } finally { clearTimeout(timer); }
  } catch {}
  return null;
}

async function callUpstream(action, params, body, token) {
  if (!nt) return { ok: false, status: 503, json: { success: false, message: 'Test module missing' } };
  const mode = normalizeAttemptMode(params.attemptMode);
  const testId = params.testId;
  const courseId = params.courseId;

  let path = '';
  let method = 'GET';
  let query = undefined;
  let reqBody = undefined;

  if (action === 'test_instructions') {
    path = '/test/get-test-instructions';
    query = { test_id: testId, attempt_mode: mode.upstream };
  } else if (action === 'test_data') {
    path = '/test/get-test-data';
    query = { test_id: testId, attempt_mode: mode.upstream };
  } else if (action === 'test_result') {
    path = mode.isPractice ? '/test/practice-result' : '/test/result';
    query = { test_id: testId };
    if (!mode.isPractice) query.attempt_mode = mode.upstream;
  } else if (action === 'test_solution') {
    path = mode.isPractice ? '/test/practice-solution' : '/test/solution';
    query = { test_id: testId };
    if (!mode.isPractice) query.attempt_mode = mode.upstream;
  } else if (action === 'test_submit') {
    path = '/test/submit';
    method = 'POST';
    reqBody = {
      test_id: testId,
      course_id: courseId,
      attempt_mode: mode.upstream,
      answers: body.answers || [],
    };
  } else {
    return { ok: false, status: 400, json: { success: false, message: 'Unknown test action' } };
  }

  const primary = await nt.testRequest(path, { method, query, body: reqBody, timeout: 40000, token });
  if (primary && primary.ok && primary.json) return Object.assign({ source: 'nexttoppers' }, primary);
  // Fallback to old vendor if NextToppers is unavailable/auth-gated.
  const legacy = await legacyVendorTestFallback(action, params, body);
  if (legacy && legacy.json) return legacy;
  return primary;
}

async function proxy(req, res, action, opts) {
  opts = opts || {};
  const method = String(req.method || 'GET').toUpperCase();
  if (opts.postOnly && method !== 'POST') {
    return sendJson(req, res, 405, { success: false, error: 'Use POST' });
  }
  const q = req.query || {};
  let parsed = null;
  if (opts.postOnly) {
    try { parsed = await readJsonBody(req, 512 * 1024); }
    catch (e) { return sendJson(req, res, (e && e.status) || 400, { success: false, error: (e && e.message) || 'Invalid body' }); }
  }
  const testId = String(q.test_id || q.id || (parsed && parsed.test_id) || '').replace(/[^0-9]/g, '').slice(0, 20);
  if (!testId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing test_id' });
  const mode = normalizeAttemptMode(q.attempt_mode || (parsed && parsed.attempt_mode) || 'practice');
  const courseId = String(q.course_id || (parsed && parsed.course_id) || '').replace(/[^0-9]/g, '').slice(0, 12);

  if (!rateLimit(req, res, `tests-${action}`, opts.postOnly ? 30 : 120, 60_000)) return;

  const cacheKey = `${action}:${testId}:${mode.frontend}`;
  const cached = cache.get(cacheKey);
  if (!opts.postOnly && cached && Date.now() - cached.at < CACHE_MS) {
    res.setHeader('Cache-Control', 'private, max-age=30');
    return sendJson(req, res, 200, Object.assign({}, cached.json, { cached: true }));
  }

  let submitBody = null;
  if (opts.postOnly) {
    const answers = cleanAnswers(parsed && parsed.answers);
    if (!answers) return sendJson(req, res, 413, { success: false, error: 'Too many answers' });
    if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing course_id' });
    submitBody = { answers };
  }

  const result = await callUpstream(action, { testId, courseId, attemptMode: mode.frontend }, submitBody, nt && nt.overrideFromReq ? nt.overrideFromReq(req) : '');

  if (!result.json) {
    if (cached && !opts.postOnly) {
      res.setHeader('Cache-Control', 'private, max-age=15');
      return sendJson(req, res, 200, Object.assign({}, cached.json, { cached: true, stale: true }));
    }
    const status = result.needsAuth ? 200 : (result.status || 502);
    return sendJson(req, res, status, {
      success: false,
      error: result.needsAuth ? 'Test requires a configured Next Toppers session on the server.' : 'Test service is temporarily unavailable. Please retry.',
      requires_auth: result.needsAuth || undefined,
    });
  }

  const payload = scrub(result.json) || {};
  if (result.source && !payload.source) payload.source = result.source;
  const ok = payload && (payload.success === true || payload.ok === true || payload.data);
  if (!opts.postOnly && ok) cache.set(cacheKey, { at: Date.now(), json: payload });
  res.setHeader('Cache-Control', opts.postOnly ? 'no-store' : 'private, max-age=30');
  return sendJson(req, res, result.status || 200, payload);
}

function makeHandler(action, opts) {
  return async function handler(req, res) {
    if (req.method === 'OPTIONS') return sendOptions(req, res);
    try { return await proxy(req, res, action, opts); }
    catch (err) {
      const status = (err && err.status) || 500;
      return sendJson(req, res, status, {
        success: false,
        error: status < 500 ? (err && err.message) || 'Request rejected' : 'Test service is temporarily unavailable.',
      });
    }
  };
}

module.exports = { makeHandler };
