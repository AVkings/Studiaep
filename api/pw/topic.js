/* GET /api/pw/topic?batchId=&subjectId=&topicId=&contentType=all|notes|videos|exercises */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return route.sendOptions(req, res);
  if (!route.requireGet(req, res, ['GET'])) return;
  if (!route.rateLimit(req, res, 'pw-topic', 120, 60_000)) return;
  const q = route.queryOf(req);
  const batchId = pw.cleanId(q.batchId || q.batch);
  const subjectId = pw.cleanId(q.subjectId || q.subject);
  const topicId = pw.cleanId(q.topicId || q.topic || q.chapterId);
  const contentType = String(q.contentType || q.type || 'all').toLowerCase();
  if (!batchId || !subjectId || !topicId) return route.fail(req, res, 400, 'PW_BAD_REQUEST', 'batchId, subjectId and topicId are required.');
  try {
    const r = await pw.getTopic(req, globalThis.__SK_ENV__ || process.env, batchId, subjectId, topicId, contentType, q.page || 1);
    return route.sendJson(req, res, r.status, r.body, r.headers);
  } catch (e) {
    return route.fail(req, res, 502, 'PW_UPSTREAM', 'PW chapter content is temporarily unavailable. Please try again.');
  }
};
