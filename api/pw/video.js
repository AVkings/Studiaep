/* POST /api/pw/video */
'use strict';
const http = require('../../lib/http');
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
async function readBody(req) {
  if (req.body !== undefined) return req.body && typeof req.body === 'object' ? req.body : {};
  if (http && typeof http.readJsonBody === 'function') { try { return await http.readJsonBody(req, 16 * 1024); } catch { return {}; } }
  return {};
}
module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET', 'POST'])) return;
  if (!route.rateLimit(req, res, 'pw-video', 45, 60_000)) return;
  const q = route.queryOf(req);
  const body = req.method === 'POST' ? await readBody(req) : {};
  const src = Object.assign({}, q, body);
  const r = await pw.resolveVideo(req, globalThis.__SK_ENV__ || process.env, src);
  return route.sendJson(req, res, r.status, r.body, r.headers);
};
