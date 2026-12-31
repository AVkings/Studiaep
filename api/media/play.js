/* GET /api/media/play?course_id=&content_id=&key=&device_id=&vdc_id=&title=
   Returns a playable StudiKitEZ media URL for the requested Next Toppers content.
   - Public MP4 downloads: served via signed /api/media/stream decrypt proxy.
   - Authenticated content-details (PDF/HLS): resolved when NEXTTOPPERS_TOKEN is configured.
   Response shape stays compatible with the frontend: {success,file_url,token,file_type,title,is_drm,vdc_id}. */
'use strict';

let http = null;
try { http = require('../../lib/http'); } catch (e) { http = null; }
let verify = null;
try { verify = require('../../lib/verify'); } catch (e) { verify = null; }
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch (e) { nt = null; }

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
function requireMethod(req, res, methods) {
  if (http && typeof http.requireMethod === 'function') return http.requireMethod(req, res, methods);
  if (!methods.includes(req.method)) { sendJson(req, res, 405, { success: false, error: 'Method not allowed' }); return false; }
  return true;
}
function rateLimit(req, res, key, max, windowMs) {
  if (http && typeof http.rateLimit === 'function') return http.rateLimit(req, res, key, max, windowMs);
  return true;
}
function asId(v, max) {
  if (http && typeof http.asId === 'function') return http.asId(v, max);
  const s = String(v == null ? '' : v).trim();
  if (!s || s.length > max) return '';
  return s.replace(/[^A-Za-z0-9_\-]/g, '').slice(0, max);
}
function validAppKey(key, deviceId) {
  if (verify && typeof verify.validAppKey === 'function') return verify.validAppKey(key, deviceId);
  return !!(key && deviceId);
}
async function authorize(req, ctx) {
  if (verify && typeof verify.authorize === 'function') return verify.authorize(req, ctx);
  return null;
}

const VIDEO_EXT = /\.(m3u8|mp4|mpd|webm|m4v|mov)(\?|#|$)/i;
const PDF_EXT = /\.pdf(\?|#|$)/i;
function inferType(url, fallback) {
  if (fallback === 1 || fallback === 2) return fallback;
  const u = String(url || '');
  if (PDF_EXT.test(u)) return 1;
  if (VIDEO_EXT.test(u)) return 2;
  return 2;
}
function cleanTitle(v) {
  return String(v || '').replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, 200);
}
function isYoutubeId(v) { return /^[A-Za-z0-9_-]{11}$/.test(String(v || '').trim()); }

function buildStreamUrl(req, sourceUrl, vdcId, contentType) {
  const ticket = nt.signStreamTicket({ url: sourceUrl, vdc_id: String(vdcId || ''), contentType: contentType || 'video/mp4' }, 6 * 60 * 60 * 1000);
  const proto = String((req.headers && (req.headers['x-forwarded-proto'] || req.headers['x-forwarded-protocol'])) || 'https').split(',')[0].trim();
  const host = String((req.headers && (req.headers['x-forwarded-host'] || req.headers.host)) || '').split(',')[0].trim();
  if (host) return `${proto}://${host}/api/media/stream?ticket=${encodeURIComponent(ticket)}`;
  return `/api/media/stream?ticket=${encodeURIComponent(ticket)}`;
}

function pickFromItemData(item) {
  const d = item && item.data && typeof item.data === 'object' ? item.data : {};
  return {
    file_type: Number(d.file_type) || 0,
    video_type: Number(d.video_type) || 0,
    vdc_id: String(d.vdc_id || ''),
    is_drm: Number(d.is_drm) === 1 ? 1 : 0,
    title: cleanTitle(d.title || item.title || ''),
    file_url: typeof d.file_url === 'string' ? d.file_url : '',
    download_urls: d.download_urls,
    yt_id: typeof d.yt_id === 'string' ? d.yt_id : '',
  };
}

async function legacyVendorFallback(params) {
  // Safety fallback to old vendor when direct NextToppers cannot resolve.
  try {
    const base = 'https://api.studybeepro.cc';
    const qs = `content_id=${encodeURIComponent(params.contentId)}&course_id=${encodeURIComponent(params.courseId)}`;
    const urls = [
      `${base}/ntplay.php?${qs}`,
    ];
    for (const url of urls) {
      const ctrl = new AbortController();
      const timer = setTimeout(() => ctrl.abort('timeout'), 10000);
      try {
        const r = await fetch(url, { headers: { 'Accept': 'application/json', 'User-Agent': 'Mozilla/5.0', 'Origin': 'https://nt.studybeepro.cc', 'Referer': 'https://nt.studybeepro.cc/' }, signal: ctrl.signal });
        const j = await r.json().catch(() => null);
        const d = j && (j.decryptedData || j.data || j);
        const fileUrl = d && (d.file_url || d.url);
        if (fileUrl && /^https?:\/\//i.test(String(fileUrl))) {
          return {
            success: true,
            file_url: String(fileUrl),
            token: String(d.token || ''),
            file_type: Number(d.file_type) || inferType(fileUrl, 2),
            title: cleanTitle(d.title || params.title || 'Lecture'),
            is_drm: Number(d.is_drm) === 1 ? 1 : 0,
            vdc_id: String(d.vdc_id || params.vdcId || ''),
            source: 'legacy-vendor',
          };
        }
      } finally { clearTimeout(timer); }
    }
  } catch {}
  return null;
}

async function resolveMedia(req, params) {
  const courseId = params.courseId;
  const contentId = params.contentId;
  const hintedTitle = params.title;
  const vdcHint = params.vdcId;
  let item = null;
  let itemSource = '';

  // Fast path: cached item from content listing.
  if (nt && contentId) {
    item = nt.getCachedItem(courseId, contentId);
    if (item) itemSource = 'cache';
  }
  // Public tree lookup (bounded).
  if (!item && nt && contentId) {
    item = await nt.findContentItem(courseId, contentId).catch(() => null);
    if (item) itemSource = 'tree';
  }

  const itemInfo = item ? pickFromItemData(item) : { file_type: 0, video_type: 0, vdc_id: vdcHint || '', is_drm: 0, title: hintedTitle, file_url: '', download_urls: null, yt_id: '' };
  const vdcId = itemInfo.vdc_id || vdcHint || '';
  const title = itemInfo.title || hintedTitle || 'Lecture';

  // 1) Public encrypted MP4 download (works without Next Toppers token).
  if (nt && item && !itemInfo.is_drm) {
    const dl = nt.pickDownloadUrl(item);
    if (dl && dl.url && vdcId && nt.isAllowedDownloadUrl(dl.url)) {
      return {
        success: true,
        file_url: buildStreamUrl(req, dl.url, vdcId, 'video/mp4'),
        token: '',
        file_type: 2,
        title,
        is_drm: 0,
        vdc_id: vdcId,
        source: 'download-proxy',
        quality: dl.title || '',
      };
    }
  }

  // 2) YouTube.
  if (itemInfo.video_type === 1) {
    const y = itemInfo.yt_id || itemInfo.file_url || '';
    if (isYoutubeId(y) || /youtu\.?be/i.test(y)) {
      return { success: true, file_url: String(y), token: '', file_type: 2, title, is_drm: 0, vdc_id: vdcId, source: 'youtube' };
    }
  }

  // 3) Authenticated content-details (PDFs, HLS, etc.) when token is configured.
  if (nt) {
    const det = await nt.contentDetails({ contentId, courseId, token: nt.overrideFromReq(req) }).catch(() => null);
    if (det && det.ok && det.data) {
      const d = det.data || {};
      const fileUrl = String(d.file_url || d.url || '').trim();
      const fileType = Number(d.file_type) || inferType(fileUrl, itemInfo.file_type || 0);
      if (fileUrl) {
        return {
          success: true,
          file_url: fileUrl,
          token: String(d.token || ''),
          file_type: fileType,
          title: cleanTitle(d.title || title),
          is_drm: Number(d.is_drm) === 1 ? 1 : 0,
          vdc_id: String(d.vdc_id || vdcId || ''),
          source: 'content-details',
        };
      }
    }
    if (det && det.needsAuth) {
      // Before surfacing auth error, try old vendor fallback.
      const legacy = await legacyVendorFallback({ courseId, contentId, vdcId, title });
      if (legacy) return legacy;
      return {
        success: false,
        status: 503,
        error: 'This content needs a Next Toppers session on the server. Login with OTP to continue.',
        needsAuth: true,
      };
    }
  }

  // 4) Direct file_url from listing (rare).
  if (itemInfo.file_url && /^https?:\/\//i.test(itemInfo.file_url)) {
    return {
      success: true,
      file_url: itemInfo.file_url,
      token: '',
      file_type: inferType(itemInfo.file_url, itemInfo.file_type || 0),
      title,
      is_drm: itemInfo.is_drm ? 1 : 0,
      vdc_id: vdcId,
      source: 'listing',
    };
  }

  // 5) Legacy vendor fallback.
  const legacy = await legacyVendorFallback({ courseId, contentId, vdcId, title });
  if (legacy) return legacy;

  return { success: false, status: 404, error: 'No playable source found for this lesson yet.' };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    if (!nt) return sendJson(req, res, 503, { success: false, error: 'Playback module missing' });
    const q = req.query || {};
    const courseId = /^[0-9]+$/.test(String(q.course_id || '')) ? String(q.course_id) : '';
    const contentId = /^[0-9]+$/.test(String(q.content_id || '')) ? String(q.content_id) : '';
    const key = asId(q.key, 64);
    const deviceId = asId(q.device_id, 128);
    const vdcId = String(q.vdc_id || '').trim().slice(0, 120);
    const title = cleanTitle(q.title || '');

    if (!key || !deviceId || !validAppKey(key, deviceId)) {
      return sendJson(req, res, 400, { success: false, error: 'Missing playback parameters' });
    }
    if (!courseId || !contentId) {
      return sendJson(req, res, 400, { success: false, error: 'Missing course_id or content_id' });
    }
    if (!rateLimit(req, res, 'play', 30, 60_000)) return;

    let auth = null;
    let authError = null;
    try {
      auth = await authorize(req, { courseId, contentId });
    } catch (e) {
      authError = e;
    }
    const forceLegacy = String(q.legacy || '') === '1';
    let media = null;
    if (forceLegacy) {
      media = await legacyVendorFallback({ courseId, contentId, vdcId, title });
    }
    if (!media) media = await resolveMedia(req, { courseId, contentId, vdcId, title });
    if (!media.success) {
      if (authError) {
        const status = (authError && authError.status) || 401;
        return sendJson(req, res, status, { success: false, error: authError.message || 'Playback denied', needsAuth: !!media.needsAuth });
      }
      return sendJson(req, res, media.status || 502, { success: false, error: media.error || 'Lecture source unavailable', needsAuth: !!media.needsAuth });
    }

    // Preview/free-content mode: allow non-DRM media when no payment gate is active.
    if (authError) {
      const isFreePublic = !media.is_drm;
      if (!isFreePublic) {
        const status = (authError && authError.status) || 401;
        return sendJson(req, res, status, { success: false, error: authError.message || 'Playback denied' });
      }
      auth = { via: 'free-preview' };
    }

    return sendJson(req, res, 200, {
      success: true,
      file_url: media.file_url,
      token: media.token || '',
      file_type: media.file_type || 2,
      title: media.title || title || 'Lecture',
      is_drm: media.is_drm ? 1 : 0,
      vdc_id: media.vdc_id || vdcId || '',
      source: media.source || 'nexttoppers',
      via: auth && auth.preview ? 'preview' : 'verified',
      issuedAt: Date.now(),
    });
  } catch (err) {
    console.error('[PLAY] handler error:', err && err.message, err && err.stack);
    const status = (err && err.status) || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Playback denied') : 'Playback temporarily unavailable. Please retry.',
    });
  }
};
