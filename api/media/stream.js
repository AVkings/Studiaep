/* /api/media/stream?ticket=...
   Decrypts Next Toppers encrypted MP4 downloads (AES-128-CBC, key derived from vdc_id)
   and proxies bytes with Range support. Auth is a signed ticket minted by /api/media/play. */
'use strict';

let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch { nt = null; }

const CORS = {
  'Access-Control-Allow-Methods': 'GET, HEAD, OPTIONS',
  'Access-Control-Allow-Headers': 'Range, Content-Type, Accept',
  'Access-Control-Expose-Headers': 'Content-Length, Content-Range, Accept-Ranges, Content-Type',
};

function cors(req) {
  const origin = String((req && req.headers && (req.headers.origin || req.headers.Origin)) || '');
  const h = Object.assign({}, CORS);
  if (origin) { h['Access-Control-Allow-Origin'] = origin; h['Access-Control-Allow-Credentials'] = 'true'; }
  else { h['Access-Control-Allow-Origin'] = '*'; }
  h['Vary'] = 'Origin, Range';
  return h;
}
function web(req, status, body, headers) {
  return new Response(body, { status, headers: Object.assign({}, cors(req), headers || {}) });
}
function nodeSend(req, res, status, headers, body) {
  res.statusCode = status;
  const h = Object.assign({}, cors(req), headers || {});
  for (const k of Object.keys(h)) try { res.setHeader(k, h[k]); } catch {}
  if (body === null || body === undefined) return res.end();
  return res.end(body);
}

function parseRange(rangeHeader, total) {
  if (!rangeHeader) return null;
  const m = String(rangeHeader).match(/^bytes=(\d*)-(\d*)$/i);
  if (!m) return null;
  let start = m[1] === '' ? null : Number(m[1]);
  let end = m[2] === '' ? null : Number(m[2]);
  if (start === null && end === null) return null;
  if (start === null) {
    const suffix = Math.min(end || 0, total || 0);
    start = Math.max(0, (total || 0) - suffix);
    end = (total || 0) - 1;
  } else {
    if (end === null || (total && end >= total)) end = total ? total - 1 : end;
  }
  if (!Number.isFinite(start) || !Number.isFinite(end) || start < 0 || end < start) return null;
  if (total && start >= total) return { unsatisfiable: true, total };
  if (total && end >= total) end = total - 1;
  return { start, end, total: total || null };
}

function parseTotalFromContentRange(cr) {
  const m = String(cr || '').match(/\/(\d+)\s*$/);
  return m ? Number(m[1]) : null;
}
function contentTypeFor(url) {
  const u = String(url || '').toLowerCase();
  if (u.includes('.m3u8')) return 'application/vnd.apple.mpegurl';
  if (u.includes('.pdf')) return 'application/pdf';
  return 'video/mp4';
}

async function fetchHead(url) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort('timeout'), 15000);
  try { return await fetch(url, { method: 'HEAD', headers: { 'User-Agent': 'Mozilla/5.0' }, signal: ctrl.signal, redirect: 'follow' }); }
  finally { clearTimeout(timer); }
}
async function fetchRange(url, headers) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort('timeout'), 45000);
  try { return await fetch(url, { method: 'GET', headers, signal: ctrl.signal, redirect: 'follow' }); }
  finally { clearTimeout(timer); }
}

function makeDecipher(keyBuf, ivBuf) {
  const crypto = require('crypto');
  const d = crypto.createDecipheriv('aes-128-cbc', keyBuf, ivBuf);
  d.setAutoPadding(false);
  return d;
}

module.exports = async function handler(req, res) {
  const method = String((req && req.method) || 'GET').toUpperCase();
  const isNode = res && typeof res.end === 'function' && typeof res.write === 'function';
  const wantsWeb = !isNode || (typeof process !== 'undefined' && process.env && process.env.CF_WORKER);

  if (method === 'OPTIONS') {
    if (isNode && !wantsWeb) return nodeSend(req, res, 204, { 'Access-Control-Max-Age': '86400' }, '');
    return web(req, 204, '', { 'Access-Control-Max-Age': '86400' });
  }
  if (method !== 'GET' && method !== 'HEAD') {
    const body = JSON.stringify({ success: false, error: 'Method not allowed' });
    if (isNode && !wantsWeb) return nodeSend(req, res, 405, { 'Content-Type': 'application/json' }, body);
    return web(req, 405, body, { 'Content-Type': 'application/json' });
  }

  try {
    if (!nt) throw Object.assign(new Error('Stream module missing'), { status: 503 });
    const q = (req && req.query) || {};
    const payload = nt.verifyStreamTicket(String(q.ticket || ''));
    if (!payload || !payload.url || !payload.vdc_id) {
      const body = JSON.stringify({ success: false, error: 'Invalid or expired stream ticket' });
      if (isNode && !wantsWeb) return nodeSend(req, res, 403, { 'Content-Type': 'application/json' }, body);
      return web(req, 403, body, { 'Content-Type': 'application/json' });
    }
    if (!nt.isAllowedDownloadUrl(payload.url)) {
      const body = JSON.stringify({ success: false, error: 'Stream source not allowed' });
      if (isNode && !wantsWeb) return nodeSend(req, res, 403, { 'Content-Type': 'application/json' }, body);
      return web(req, 403, body, { 'Content-Type': 'application/json' });
    }
    const keyIv = nt.deriveDownloadKey(payload.vdc_id);
    if (!keyIv) {
      const body = JSON.stringify({ success: false, error: 'Stream key unavailable' });
      if (isNode && !wantsWeb) return nodeSend(req, res, 502, { 'Content-Type': 'application/json' }, body);
      return web(req, 502, body, { 'Content-Type': 'application/json' });
    }

    const reqHeaders = (req && req.headers) || {};
    const rangeHeader = String(reqHeaders.range || reqHeaders.Range || '');
    let total = Number(payload.size) || 0;
    if (!total || rangeHeader) {
      const hr = await fetchHead(payload.url);
      total = parseTotalFromContentRange(hr.headers.get('content-range')) || Number(hr.headers.get('content-length')) || total;
    }

    const baseHeaders = {
      'Accept-Ranges': 'bytes',
      'Content-Type': payload.contentType || contentTypeFor(payload.url),
      'Cache-Control': 'no-store',
    };

    if (method === 'HEAD') {
      if (total) baseHeaders['Content-Length'] = String(total);
      if (isNode && !wantsWeb) return nodeSend(req, res, 200, baseHeaders, '');
      return new Response(null, { status: 200, headers: Object.assign({}, cors(req), baseHeaders) });
    }

    const range = rangeHeader ? parseRange(rangeHeader, total) : null;
    if (range && range.unsatisfiable) {
      const h = { 'Content-Range': `bytes */${range.total || 0}` };
      if (isNode && !wantsWeb) return nodeSend(req, res, 416, h, '');
      return web(req, 416, '', h);
    }

    const MAX_RANGE = 2 * 1024 * 1024; // 2MB per request (Worker memory safe)
    let start = range ? range.start : 0;
    let end = range ? range.end : (total ? total - 1 : null);
    // Clamp open/huge ranges so Workers don't buffer whole files.
    if (end === null || !Number.isFinite(end)) end = start + MAX_RANGE - 1;
    if ((end - start + 1) > MAX_RANGE) end = start + MAX_RANGE - 1;
    if (total && end >= total) end = total - 1;

    // AES-CBC works on whole 16-byte blocks. Fetch full blocks covering
    // [start..end] (extending the end to its block boundary), decrypt, then
    // slice exactly [start..end] back out. This keeps tiny probe ranges like
    // `bytes=0-1` correct instead of returning empty/malformed responses.
    const BLOCK = 16;
    const blockStart = Math.floor(start / BLOCK) * BLOCK;
    const blockEnd = total
      ? Math.min(total - 1, (Math.floor(end / BLOCK) + 1) * BLOCK - 1)
      : (Math.floor(end / BLOCK) + 1) * BLOCK - 1;
    const prefixTrim = start - blockStart;
    const ivFromPrevBlock = blockStart >= BLOCK;
    const fetchStart = ivFromPrevBlock ? blockStart - BLOCK : 0;

    const upHeaders = { 'User-Agent': 'Mozilla/5.0' };
    upHeaders.Range = `bytes=${fetchStart}-${blockEnd}`;

    const upstream = await fetchRange(payload.url, upHeaders);
    if (!upstream.ok && upstream.status !== 206) {
      const body = JSON.stringify({ success: false, error: 'Upstream stream unavailable', upstreamStatus: upstream.status });
      if (isNode && !wantsWeb) return nodeSend(req, res, 502, { 'Content-Type': 'application/json' }, body);
      return web(req, 502, body, { 'Content-Type': 'application/json' });
    }

    const keyBuf = Buffer.from(keyIv.key, 'utf8');
    const upstreamBuf = Buffer.from(await upstream.arrayBuffer());
    let cipherBuf = upstreamBuf;
    let ivBuf = Buffer.from(keyIv.iv, 'utf8');
    if (ivFromPrevBlock) {
      if (upstreamBuf.length < BLOCK) throw new Error('Upstream range too small for IV');
      ivBuf = upstreamBuf.slice(0, BLOCK);
      cipherBuf = upstreamBuf.slice(BLOCK);
    }

    const decryptLen = cipherBuf.length - (cipherBuf.length % BLOCK);
    const decryptBuf = decryptLen > 0 ? cipherBuf.slice(0, decryptLen) : Buffer.alloc(0);
    let plain = Buffer.alloc(0);
    if (decryptBuf.length > 0) {
      const decipher = makeDecipher(keyBuf, ivBuf);
      plain = Buffer.concat([decipher.update(decryptBuf), decipher.final()]);
    }

    // plain now maps to [blockStart .. blockStart + plain.length - 1].
    const wanted = end - start + 1; // exact byte count the client asked for
    const sliceEnd = Math.min(prefixTrim + wanted, plain.length);
    const out = plain.slice(prefixTrim, sliceEnd);

    const outHeaders = Object.assign({}, baseHeaders);
    outHeaders['Content-Length'] = String(out.length);
    let status = 200;
    if (range || total) {
      const totalForRange = total || 0;
      const actualEnd = start + out.length - 1;
      outHeaders['Content-Range'] = totalForRange
        ? `bytes ${start}-${actualEnd}/${totalForRange}`
        : `bytes ${start}-${actualEnd}/*`;
      status = 206;
    }

    if (isNode && !wantsWeb) {
      res.statusCode = status;
      const h = Object.assign({}, cors(req), outHeaders);
      for (const k of Object.keys(h)) try { res.setHeader(k, h[k]); } catch {}
      if (method === 'HEAD') return res.end();
      return res.end(out);
    }
    return new Response(method === 'HEAD' ? null : out, { status, headers: Object.assign({}, cors(req), outHeaders) });
  } catch (err) {
    const body = JSON.stringify({ success: false, error: (err && err.message) || 'Stream failed' });
    if (isNode && !wantsWeb) return nodeSend(req, res, 500, { 'Content-Type': 'application/json' }, body);
    return web(req, 500, body, { 'Content-Type': 'application/json' });
  }
};
