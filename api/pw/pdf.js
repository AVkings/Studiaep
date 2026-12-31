/* GET /api/pw/pdf?batchId=&subjectId=&pdfId=[&url=][&name=][&stream=1] */
'use strict';
const http = require('../../lib/http');
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');

function disposition(kind, title) {
  const name = String(title || 'notes.pdf').replace(/[\\/:*?"<>|\r\n]+/g, ' ').trim().slice(0, 120) || 'notes.pdf';
  const safeName = name.endsWith('.pdf') ? name : name + '.pdf';
  const ascii = safeName.replace(/[^\x20-\x7E]/g, '_').replace(/"/g, "'");
  const encoded = encodeURIComponent(safeName);
  if (kind === 'attachment') return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
  return "inline; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET'])) return;
  if (!route.rateLimit(req, res, 'pw-pdf', 60, 60_000)) return;
  const q = route.queryOf(req);
  const batchId = pw.cleanId(q.batchId || q.batch);
  const subjectId = pw.cleanId(q.subjectId || q.subject);
  const pdfId = pw.cleanId(q.pdfId || q.pdf || q.id || q.contentId || q.content);
  if (!batchId || !pdfId) return route.fail(req, res, 400, 'PW_BAD_REQUEST', 'batchId and pdfId are required.');
  const attachment = { url: String(q.url || ''), name: String(q.name || q.title || '') };
  const resolved = await pw.resolvePdf(req, globalThis.__SK_ENV__ || process.env, batchId, subjectId, pdfId, attachment);
  if (!resolved.ok) return route.sendJson(req, res, resolved.status, resolved.body, resolved.headers);
  const info = resolved.body;
  const stream = String(q.stream || '') === '1';
  if (!stream) return route.sendJson(req, res, 200, info);
  const remote = await pw.externalRequest(info.url, { binary: true, accept: 'application/pdf,*/*', timeout: 25000 });
  if (!remote.ok || !remote.bytes || !remote.bytes.length) {
    return route.fail(req, res, remote.status === 404 ? 404 : 502, remote.status === 404 ? 'PW_NOT_FOUND' : 'PW_PDF_FETCH', remote.status === 404 ? 'PDF file was not found.' : 'PDF could not be fetched right now.');
  }
  const isPdf = /pdf/i.test(remote.contentType || '') || (remote.bytes.length > 4 && remote.bytes[0] === 0x25 && remote.bytes[1] === 0x50 && remote.bytes[2] === 0x44 && remote.bytes[3] === 0x46);
  if (!isPdf) return route.fail(req, res, 502, 'PW_PDF_INVALID', 'Returned file was not a readable PDF.');
  try { if (http && http.applyCors) http.applyCors(req, res); } catch {}
  try { if (http && http.securityHeaders) http.securityHeaders(req, res); } catch {}
  res.statusCode = 200;
  res.setHeader('Content-Type', 'application/pdf');
  res.setHeader('Content-Length', String(remote.bytes.length));
  res.setHeader('Content-Disposition', disposition(String(q.download || '') === '1' ? 'attachment' : 'inline', info.title));
  res.setHeader('Cache-Control', 'private, max-age=120');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.end(remote.bytes);
};
