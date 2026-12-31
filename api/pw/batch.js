/* GET /api/pw/batch?batchId=&type=subjects|announcement */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET'])) return;
  if (!route.rateLimit(req, res, 'pw-batch', 90, 60_000)) return;
  const q = route.queryOf(req);
  const batchId = pw.cleanId(q.batchId || q.batch || q.id);
  if (!batchId) return route.fail(req, res, 400, 'PW_BAD_REQUEST', 'A valid batchId is required.');
  const type = String(q.type || 'subjects');
  try {
    const r = await pw.getBatchDetail(req, globalThis.__SK_ENV__ || process.env, batchId, type);
    return route.sendJson(req, res, r.status, r.body, r.headers);
  } catch (e) {
    return route.fail(req, res, 502, 'PW_UPSTREAM', 'PW batch details are temporarily unavailable. Please try again.');
  }
};
