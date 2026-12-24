/* GET /api/avkings — lightweight public identity/health probe.
   No secrets, no internal engine/provider details. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../lib/http');

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'avkings', 60, 60_000)) return;
  return sendJson(req, res, 200, {
    ok: true,
    product: 'StudiKitEZ',
    time: new Date().toISOString(),
  });
};
