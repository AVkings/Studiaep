/* POST /api/ai/attach — Sallie attachments (PDFs, audio, video, text).
   The browser sends base64 in JSON (site-gate friendly). The server:
     - PDF: extracts text (lib/pdf-text) — scanned PDFs are detected & reported
     - audio/video: the CLIENT downsamples to 16 kHz mono WAV first, the
       server transcribes it (Workers AI) and keeps only the transcript
     - text: stored as-is
   Only the EXTRACT is kept (KV, 24 h, per-user key). The binary is never
   stored, and provider/model details never reach the client.
   GET  /api/ai/attach?action=list lists this user's pending attachments.
   DELETE via POST { action:'delete', id } removes one. */
'use strict';

const crypto = require('crypto');
const http = require('../../lib/http');
const verify = require('../../lib/verify');
const kv = require('../../lib/kv');
const { extractPdfText } = require('../../lib/pdf-text');
const { transcribeWav } = require('../../lib/media');
const { sendJson, sendOptions, requireMethod, rateLimit } = http;

const MAX_BODY = 32 * 1024 * 1024;         // ~24 MB binary after base64
const MAX_PDF = 10 * 1024 * 1024;
const MAX_WAV = 26 * 1024 * 1024;
const MAX_TEXT_CHARS = 120_000;
const TTL = 24 * 3600;

function b64ToBytes(b64) {
  const clean = String(b64 || '').replace(/^data:[^,]*,/, '').replace(/\s+/g, '');
  return new Uint8Array(Buffer.from(clean, 'base64'));
}

function attachmentMeta(meta, text, extra) {
  return Object.assign({
    id: meta.id, name: meta.name, mime: meta.mime, kind: meta.kind,
    chars: String(text || '').length, at: Date.now(),
  }, extra || {});
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    const who = await verify.authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const uid = String(who.uid);
    if (!rateLimit(req, res, 'ai-attach', 20, 10 * 60_000)) return;

    const body = await http.readJsonBody(req, MAX_BODY);

    if (body.action === 'list') {
      const keys = await kv.listKeys(`att_${uid}_`);
      return sendJson(req, res, 200, {
        success: true,
        attachments: keys.map((k) => k.slice(`att_${uid}_`.length)).slice(0, 20),
      });
    }
    if (body.action === 'delete') {
      const id = String(body.id || '').replace(/[^A-Za-z0-9_-]/g, '').slice(0, 64);
      if (!id) return sendJson(req, res, 400, { success: false, error: 'Attachment id required' });
      await kv.deleteKey(`att_${uid}_${id}`);
      return sendJson(req, res, 200, { success: true, deleted: id });
    }

    const name = http.sanitizeText(body.name || 'attachment', 160) || 'attachment';
    const mime = http.sanitizeText(body.mime || '', 100).toLowerCase();
    const data = String(body.data || '');
    if (!data) return sendJson(req, res, 400, { success: false, error: 'Attachment data is required' });

    const declared = String(body.kind || '').toLowerCase();
    const isPdf = declared === 'pdf' || mime === 'application/pdf' || /\.pdf$/i.test(name);
    const isWav = declared === 'audio' || declared === 'video' || mime.startsWith('audio/') || mime.startsWith('video/') || /\.(mp3|m4a|wav|ogg|webm|mp4|mov|mkv)$/i.test(name);
    const isText = declared === 'text' || mime.startsWith('text/') || /\.(txt|md|csv)$/i.test(name);
    if (!isPdf && !isWav && !isText) {
      return sendJson(req, res, 415, { success: false, error: 'Attach a PDF, a video/audio recording, or a text file' });
    }

    const bytes = b64ToBytes(data);
    const id = crypto.randomBytes(8).toString('hex');

    if (isPdf) {
      if (bytes.length > MAX_PDF) return sendJson(req, res, 413, { success: false, error: 'PDF is too large (10 MB max)' });
      const text = await extractPdfText(bytes);
      if (String(text).trim().length < 200) {
        return sendJson(req, res, 422, {
          success: false, needsText: true,
          error: 'This PDF has no selectable text (it looks like a scan). Copy-paste the part you need, or attach a photo-free text PDF.',
        });
      }
      const stored = attachmentMeta({ id, name, mime: 'application/pdf', kind: 'pdf' }, text);
      await kv.putJson(`att_${uid}_${id}`, Object.assign(stored, { text: String(text).slice(0, MAX_TEXT_CHARS) }), { ttl: TTL });
      return sendJson(req, res, 200, { success: true, attachment: stored });
    }

    if (isText) {
      const text = Buffer.from(bytes).toString('utf8');
      if (String(text).trim().length < 10) return sendJson(req, res, 400, { success: false, error: 'This text file looks empty' });
      const stored = attachmentMeta({ id, name, mime: mime || 'text/plain', kind: 'text' }, text);
      await kv.putJson(`att_${uid}_${id}`, Object.assign(stored, { text: String(text).slice(0, MAX_TEXT_CHARS) }), { ttl: TTL });
      return sendJson(req, res, 200, { success: true, attachment: stored });
    }

    /* Audio / video: the client already converted this to a 16 kHz mono WAV. */
    if (bytes.length > MAX_WAV) {
      return sendJson(req, res, 413, { success: false, error: 'Recording is too long — trim it to ~8 minutes or less' });
    }
    let transcript = '';
    try {
      const result = await transcribeWav(bytes);
      transcript = String(result.text || '').slice(0, MAX_TEXT_CHARS);
    } catch (e) {
      return sendJson(req, res, e.status || 502, { success: false, error: e.message || 'Could not transcribe this recording' });
    }
    const stored = attachmentMeta({ id, name, mime: mime || 'audio/wav', kind: 'transcript' }, transcript);
    await kv.putJson(`att_${uid}_${id}`, Object.assign(stored, { text: transcript }), { ttl: TTL });
    return sendJson(req, res, 200, { success: true, attachment: stored });
  } catch (error) {
    const status = error.status || 500;
    if (status >= 500) console.error('[AI-ATTACH]', error && error.message);
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not process the attachment' : 'Attachment service temporarily unavailable',
    });
  }
};
