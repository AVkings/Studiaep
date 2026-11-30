/* GET /api/media/live?course_id=249&_t=...
   Public live-class schedule. Proxies the upstream `livex.php` feed and
   normalizes to:
     { success, course_id, counts:{live,upcoming}, data:{live_classes, upcoming_classes} }
   Cache-busted (`_t`); mirror fallback; rate-limited; origin-checked by gate.
   `type` (1 live / 0 upcoming / 2 completed) filters which list is returned
   when present; without it both lists are returned. `key`/`device_id`, when
   supplied, are forwarded to upstream for any premium gating. */
const { sendJson, sendOptions, requireMethod, asId, rateLimit, fetchUpstream, mirrorNig, assertHttpsUrl } = require('../../lib/http');

const DEFAULT_LIVE_UPSTREAM = 'https://nt.studybeepro.site/livex.php';

function liveUpstream() {
  return assertHttpsUrl(process.env.LIVE_UPSTREAM || DEFAULT_LIVE_UPSTREAM, 'LIVE_UPSTREAM');
}

function pick(arr) { return Array.isArray(arr) ? arr : []; }

function normalize(json, courseId) {
  const j = json && typeof json === 'object' ? json : {};
  const data = (j.data && typeof j.data === 'object') ? j.data : {};
  const live = pick(data.live_classes || j.live_classes || data.live || j.live);
  const upcoming = pick(data.upcoming_classes || j.upcoming_classes || data.upcoming || j.upcoming);
  const counts = (j.counts && typeof j.counts === 'object') ? j.counts : {};
  return {
    success: j.success !== false,
    course_id: String(j.course_id != null ? j.course_id : courseId),
    counts: {
      live: Number(counts.live != null ? counts.live : live.length) || 0,
      upcoming: Number(counts.upcoming != null ? counts.upcoming : upcoming.length) || 0,
    },
    data: { live_classes: live, upcoming_classes: upcoming },
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    const q = req.query || {};
    const courseId = /^[0-9]{1,12}$/.test(String(q.course_id || q.content || '')) ? String(q.course_id || q.content) : '';
    if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Missing course_id' });
    if (!rateLimit(req, res, 'live', 120, 60_000)) return;

    const key = asId(q.key, 64);
    const deviceId = asId(q.device_id, 128);
    const type = ['0', '1', '2'].includes(String(q.type || '')) ? String(q.type) : '';

    const params = new URLSearchParams({ course_id: courseId, _t: String(Date.now()) });
    if (key) params.set('key', key);
    if (deviceId) params.set('device_id', deviceId);
    if (q._t) params.set('_t', String(q._t).slice(0, 20));

    const upstreamBase = liveUpstream();
    let json = null, status = 0;
    try {
      const r = await fetchUpstream(`${upstreamBase}?${params.toString()}`);
      json = r.json; status = r.status;
    } catch { json = null; }

    // Mirror fallback.
    if (!json) {
      try {
        const mirror = mirrorNig().replace(/\/+$/, '');
        const m = await fetchUpstream(`${mirror}/livex.php?${params.toString()}`);
        if (m.json) { json = m.json; status = m.status; }
      } catch { /* ignore */ }
    }

    if (!json) return sendJson(req, res, status || 502, { success: false, course_id: courseId, counts: { live: 0, upcoming: 0 }, data: { live_classes: [], upcoming_classes: [] }, error: 'Live server unreachable' });

    const out = normalize(json, courseId);

    if (type === '1') { out.data.upcoming_classes = []; out.counts.upcoming = 0; }
    else if (type === '0') { out.data.live_classes = []; out.counts.live = 0; }
    else if (type === '2') {
      const done = pick(json.data && json.data.completed_classes || json.completed_classes || json.data && json.data.completed || json.completed);
      out.data = { live_classes: done, upcoming_classes: [] };
      out.counts = { live: done.length, upcoming: 0 };
    }

    return sendJson(req, res, 200, out);
  } catch (err) {
    const s = err.status || 500;
    return sendJson(req, res, s, { success: false, error: s < 500 ? err.message || 'Live classes denied' : 'Live classes temporarily unavailable' });
  }
};
