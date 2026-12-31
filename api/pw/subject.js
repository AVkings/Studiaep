/* GET /api/pw/subject?batchId=&subjectId=&page= */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET'])) return;
  if (!route.rateLimit(req, res, 'pw-subject', 90, 60_000)) return;
  const q = route.queryOf(req);
  const batchId = pw.cleanId(q.batchId || q.batch);
  const subjectId = pw.cleanId(q.subjectId || q.subject);
  if (!batchId || !subjectId) return route.fail(req, res, 400, 'PW_BAD_REQUEST', 'batchId and subjectId are required.');
  try {
    const r = await pw.getSubject(req, globalThis.__SK_ENV__ || process.env, batchId, subjectId, q.page || 1);
    return route.sendJson(req, res, r.status, r.body, r.headers);
  } catch (e) {
    return route.fail(req, res, 502, 'PW_UPSTREAM', 'PW subject content is temporarily unavailable. Please try again.');
  }
};
