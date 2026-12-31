/* GET /api/pw/batches?page=1&q= */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET'])) return;
  if (!route.rateLimit(req, res, 'pw-batches', 90, 60_000)) return;
  const q = route.queryOf(req);
  const page = route.pageOf(q.page);
  const query = String(q.q || q.query || q.search || '').replace(/\s+/g, ' ').trim().slice(0, 100);
  const refresh = route.isRefresh(q);
  try {
    const r = await pw.listBatches(req, globalThis.__SK_ENV__ || process.env, { q: query, page, refresh });
    return route.sendJson(req, res, r.status, r.body, r.headers);
  } catch (e) {
    return route.fail(req, res, 502, 'PW_UPSTREAM', 'PW batches are temporarily unavailable. Please try again.');
  }
};
