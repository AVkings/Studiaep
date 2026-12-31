/* GET /api/media/live?course_id=264&type=1
   Live/upcoming classes via Next Toppers (requires configured NEXTTOPPERS_TOKEN for now). */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch { nt = null; }

function pick(arr) { return Array.isArray(arr) ? arr : []; }

function mapItem(item) {
  if (!item || typeof item !== 'object') return item;
  const id = item.id != null && item.id !== '' ? item.id
    : (item.video_id != null && item.video_id !== '' ? item.video_id
    : (item.content_id != null ? item.content_id : (item.entity_id != null ? item.entity_id : '')));
  const url = item.url || item.file_url || item.play_url || item.m3u8 || '';
  return Object.assign({}, item, {
    id: id || '',
    video_id: item.video_id || id || '',
    content_id: item.content_id || id || '',
    title: String(item.title || item.name || 'Untitled class'),
    url,
    file_url: item.file_url || url || '',
    thumbnail: item.thumbnail || item.thumb || '',
    created_at: item.created_at || item.live_from || item.start_time || item.starts_at || '',
    is_live: item.is_live != null ? item.is_live : (item.live_status != null ? item.live_status : undefined),
  });
}

function normalize(json, courseId) {
  const j = json && typeof json === 'object' ? json : {};
  // Possible shapes: {data:[...]}, {data:{live_classes,upcoming_classes}}, {live_classes,...}
  let live = [];
  let upcoming = [];
  if (j.data && typeof j.data === 'object' && !Array.isArray(j.data)) {
    live = pick(j.data.live_classes || j.data.live || j.data.current || []).map(mapItem);
    upcoming = pick(j.data.upcoming_classes || j.data.upcoming || []).map(mapItem);
  } else if (Array.isArray(j.data)) {
    // Single list; caller filters by type.
    live = j.data.map(mapItem);
  } else {
    live = pick(j.live_classes || j.live || []).map(mapItem);
    upcoming = pick(j.upcoming_classes || j.upcoming || []).map(mapItem);
  }
  return {
    success: j.success !== false && j.ok !== false,
    course_id: String(j.course_id != null ? j.course_id : courseId),
    counts: { live: live.length, upcoming: upcoming.length },
    data: { live_classes: live, upcoming_classes: upcoming },
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    if (!nt) return sendJson(req, res, 503, { success: false, error: 'Live module missing' });
    const q = req.query || {};
    const courseId = /^[0-9]{1,12}$/.test(String(q.course_id || q.content || '')) ? String(q.course_id || q.content) : '';
    if (!courseId) return sendJson(req, res, 400, { success: false, error: 'Missing course_id' });
    if (!rateLimit(req, res, 'live', 120, 60_000)) return;

    const type = ['0', '1', '2'].includes(String(q.type || '')) ? String(q.type) : '1';
    const page = String(q.page || '1').replace(/[^0-9]/g, '') || '1';
    const r = await nt.classes({ courseId, type, page });

    if (!r.ok) {
      const status = r.needsAuth ? 200 : (r.status || 502);
      return sendJson(req, res, status, {
        success: !r.needsAuth ? false : true,
        course_id: courseId,
        counts: { live: 0, upcoming: 0 },
        data: { live_classes: [], upcoming_classes: [] },
        error: r.needsAuth ? undefined : (r.error || 'Live classes unavailable'),
        requires_auth: r.needsAuth || undefined,
        message: r.needsAuth ? 'Live classes need a configured Next Toppers session on the server.' : undefined,
      });
    }

    const out = normalize(r.json, courseId);
    // Type-specific filtering for frontend compatibility.
    if (type === '0') { out.data.live_classes = []; out.counts.live = 0; }
    else if (type === '1') { out.data.upcoming_classes = []; out.counts.upcoming = 0; }
    else if (type === '2') {
      // completed: keep whichever list came back; expose as live_classes for existing UI
      if (!out.data.live_classes.length && out.data.upcoming_classes.length) {
        out.data.live_classes = out.data.upcoming_classes;
        out.data.upcoming_classes = [];
      }
      out.counts = { live: out.data.live_classes.length, upcoming: 0 };
    }
    return sendJson(req, res, 200, out);
  } catch (err) {
    const s = err && err.status || 500;
    return sendJson(req, res, s, { success: false, error: s < 500 ? err.message || 'Live classes denied' : 'Live classes temporarily unavailable' });
  }
};
