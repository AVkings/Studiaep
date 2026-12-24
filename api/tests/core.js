/* Shared proxy for the course test engine.
   Only the stable StudiKitEZ action names are exposed:
     /api/tests/instructions  -> test_instructions
     /api/tests/data          -> test_data
     /api/tests/submit        -> test_submit       (POST only)
     /api/tests/result        -> test_result
     /api/tests/solution      -> test_solution

   The upstream host never appears in frontend code or responses. */
'use strict';

let http;
try { http = require('../../lib/http'); } catch { http = null; }

const CACHE_MS = 2 * 60 * 1000;
const cache = new Map();
const BROWSER_HEADERS = {
  'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
  Accept: 'application/json, text/plain, */*',
  'Accept-Language': 'en-US,en;q=0.9',
  'Content-Type': 'application/json',
};

function sendJson(req, res, status, body) {
  if (http && typeof http.sendJson === 'function') return http.sendJson(req, res, status, body);
  res.statusCode = status;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.end(JSON.stringify(body));
}
function sendOptions(req, res) {
  if (http && typeof http.sendOptions === 'function') return http.sendOptions(req, res);
  res.statusCode = 204;
  res.end();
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
async function fetchUpstream(url, opts) {
  if (http && typeof http.fetchUpstream === 'function') return http.fetchUpstream(url, opts);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), (opts && opts.timeout) || 10000);
  try {
    const r = await fetch(url, {
      method: (opts && opts.method) || 'GET',
      headers: (opts && opts.headers) || {},
      body: opts && opts.body,
      signal: controller.signal,
    });
    const text = await r.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* not json */ }
    return { ok: r.ok, status: r.status, text, json };
  } catch (e) {
    return { ok: false, status: 0, text: String((e && e.message) || e), json: null };
  } finally { clearTimeout(timer); }
}

function upstreamBase() {
  const explicit = String(process.env.COURSE_API_BASE || '').trim().replace(/\/+$/, '');
  if (/^https:\/\//i.test(explicit)) return explicit;
  try {
    if (http && typeof http.mediaRoutes === 'function') {
      const routes = http.mediaRoutes();
      if (routes && routes.nig) return new URL(routes.nig).origin;
    }
  } catch { /* fall through */ }
  return 'https://nt.studybeepro.site';
}

/* Upstream balances between several workers and can answer with a transient
   "fallback workers failed" / invalid-JSON response. Retry those before
   surfacing an error, but never blindly repeat a successful POST. */
function transientFailure(result) {
  if (!result || result.status === 0) return true;
  if (!result.json) return true;
  const msg = String(result.json.message || result.json.error || '');
  return result.json.success === false && /fallback workers failed|invalid json|HTTP 401/i.test(msg);
}

async function fetchUpstreamWithRetry(url, opts, tries) {
  let last = null;
  for (let i = 0; i < tries; i += 1) {
    last = await fetchUpstream(url, opts);
    if (!transientFailure(last)) return last;
    if (i < tries - 1) {
      await new Promise((resolve) => setTimeout(resolve, 300 * (i + 1)));
    }
  }
  return last;
}

function scrub(value) {
  if (typeof value === 'string') {
    return value
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*nexttoppers\.com\b[^\s"'<>]*/gi, '')
      .replace(/https?:\/\/(?:[a-z0-9-]+\.)*studybeepro\.site\b[^\s"'<>]*/gi, '')
      .replace(/\bnext\s*toppers\b/gi, 'StudiKitEZ')
      .replace(/\bstudybeepro\b/gi, 'StudiKitEZ');
  }
  if (Array.isArray(value)) return value.map(scrub);
  if (value && typeof value === 'object') {
    const out = {};
    Object.keys(value).forEach((key) => { out[key] = scrub(value[key]); });
    return out;
  }
  return value;
}

function forwardedHeaders(req) {
  const headers = Object.assign({}, BROWSER_HEADERS);
  // Upstream only accepts requests that look like they came from its own
  // course player; keep that contract server-side so the host never leaks.
  const base = upstreamBase();
  headers.Origin = base;
  headers.Referer = `${base}/content.html`;
  const h = (req && req.headers) || {};
  const ip = String(h['cf-connecting-ip'] || h['x-forwarded-for'] || h['x-real-ip'] || '').split(',')[0].trim();
  if (ip) {
    headers['X-Forwarded-For'] = ip;
    headers['X-Real-IP'] = ip;
    headers['CF-Connecting-IP'] = ip;
  }
  if (h['user-agent']) headers['User-Agent'] = String(h['user-agent']).slice(0, 200);
  return headers;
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

async function proxy(req, res, action, opts) {
  opts = opts || {};
  const method = String(req.method || 'GET').toUpperCase();
  if (opts.postOnly && method !== 'POST') {
    return sendJson(req, res, 405, { success: false, error: 'Use POST' });
  }
  const q = req.query || {};
  // POST bodies carry test_id / course_id / attempt_mode, GET requests use the query.
  let parsed = null;
  if (opts.postOnly) {
    try { parsed = await readJsonBody(req, 512 * 1024); }
    catch (e) { return sendJson(req, res, (e && e.status) || 400, { success: false, error: (e && e.message) || 'Invalid body' }); }
  }
  const testId = String(q.test_id || q.id || (parsed && parsed.test_id) || '').replace(/[^0-9]/g, '').slice(0, 20);
  if (!testId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing test_id' });
  const attemptMode = String(q.attempt_mode || (parsed && parsed.attempt_mode) || 'practice') === 'test' ? 'test' : 'practice';

  if (!rateLimit(req, res, `tests-${action}`, opts.postOnly ? 30 : 120, 60_000)) return;

  const cacheKey = `${action}:${testId}:${attemptMode}`;
  const cached = cache.get(cacheKey);
  if (!opts.postOnly && cached && Date.now() - cached.at < CACHE_MS) {
    res.setHeader('Cache-Control', 'private, max-age=30');
    return sendJson(req, res, 200, Object.assign({}, cached.json, { cached: true }));
  }

  let body;
  if (opts.postOnly) {
    const answers = cleanAnswers(parsed && parsed.answers);
    if (!answers) return sendJson(req, res, 413, { success: false, error: 'Too many answers' });
    const courseId = String((parsed && parsed.course_id) || q.course_id || '').replace(/[^0-9]/g, '').slice(0, 12);
    if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Invalid or missing course_id' });
    body = JSON.stringify({ test_id: testId, course_id: courseId, attempt_mode: attemptMode, answers });
  }

  const url = opts.postOnly
    ? `${upstreamBase()}/api.php?action=${encodeURIComponent(action)}`
    : `${upstreamBase()}/api.php?action=${encodeURIComponent(action)}&test_id=${encodeURIComponent(testId)}&attempt_mode=${encodeURIComponent(attemptMode)}`;
  const result = await fetchUpstreamWithRetry(url, {
    method: opts.postOnly ? 'POST' : 'GET',
    headers: forwardedHeaders(req),
    body,
    timeout: 40000,
  }, opts.postOnly ? 2 : 3);

  if (transientFailure(result)) {
    if (cached && !opts.postOnly) {
      res.setHeader('Cache-Control', 'private, max-age=15');
      return sendJson(req, res, 200, Object.assign({}, cached.json, { cached: true, stale: true }));
    }
    return sendJson(req, res, 502, { success: false, error: 'Test service is temporarily unavailable. Please retry.' });
  }

  const payload = scrub(result.json);
  if (!opts.postOnly && payload && payload.success) cache.set(cacheKey, { at: Date.now(), json: payload });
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
