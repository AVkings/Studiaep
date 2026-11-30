/* GET /api/qr?data=<text>&size=<px>&format=svg|png
   QR system for sharing info on our own site. Public read-only, origin-checked
   (worker gate), rate-limited. Returns image/svg+xml (default) or image/png.
   `data` max 2000 chars. Backend-generated so no client library is needed. */
'use strict';

const { sendJson, sendOptions, requireMethod, sanitizeText, rateLimit } = require('../lib/http');

let QRCode = null;
try { QRCode = require('qrcode/lib/server.js'); } catch { try { QRCode = require('qrcode'); } catch { QRCode = null; } }

const SITE_ORIGIN = process.env.SITE_URL || 'https://studikitesz.pages.dev';

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    if (!rateLimit(req, res, 'qr', 60, 60_000)) return;
    const q = req.query || {};
    let data = sanitizeText(q.data || q.text || q.url || '', 2000);
    // Convenience: share an on-site page. `path=/dashboard` -> absolute URL.
    if (!data && q.path) {
      const p = String(q.path || '');
      data = p.startsWith('http') ? p.slice(0, 2000) : (SITE_ORIGIN.replace(/\/+$/, '') + (p.startsWith('/') ? p : '/' + p)).slice(0, 2000);
    }
    if (!data) data = SITE_ORIGIN;
    const size = Math.max(128, Math.min(1024, parseInt(q.size || '320', 10) || 320));
    const format = String(q.format || q.f || 'svg').toLowerCase();
    const margin = Math.max(0, Math.min(8, parseInt(q.margin ?? q.quiet ?? '2', 10) || 2));
    const dark = sanitizeText(q.dark || '#000000', 20);
    const light = sanitizeText(q.light || '#ffffff', 20);

    if (!QRCode) return sendJson(req, res, 503, { success: false, error: 'QR engine unavailable' });

    if (format === 'png') {
      const buf = await QRCode.toBuffer(data, {
        type: 'png', width: size, margin,
        color: { dark, light }, errorCorrectionLevel: 'M',
      });
      res.statusCode = 200;
      res.setHeader('Content-Type', 'image/png');
      res.setHeader('Cache-Control', 'public, max-age=300');
      // security headers + CORS applied by caller (sendJson not used for binary)
      if (typeof res.setHeader === 'function') {
        res.setHeader('X-Content-Type-Options', 'nosniff');
        res.setHeader('Content-Disposition', 'inline; filename="studikitez-qr.png"');
      }
      res.end(buf);
      return;
    }

    const svg = await QRCode.toString(data, {
      type: 'svg', width: size, margin,
      color: { dark, light }, errorCorrectionLevel: 'M',
    });
    res.statusCode = 200;
    res.setHeader('Content-Type', 'image/svg+xml; charset=utf-8');
    res.setHeader('Cache-Control', 'public, max-age=300');
    if (typeof res.setHeader === 'function') {
      res.setHeader('X-Content-Type-Options', 'nosniff');
      res.setHeader('Content-Disposition', 'inline; filename="studikitez-qr.svg"');
    }
    res.end(svg);
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || 'QR generation failed' });
  }
};
