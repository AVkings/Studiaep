/* /api/vendor/status — admin view of the self-healing vendor adapter.
   GET  -> masked config + probe status + fingerprint (never raw secrets)
   POST { action: "sync" } -> force an immediate discovery/probe cycle */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const vendor = require('../../lib/vendor');

const { sendJson, sendOptions, requireMethod } = http;

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try { await verify.requireAdmin(req); }
  catch (e) { return sendJson(req, res, e.status || 403, { success: false, error: 'Admin access required' }); }
  if (!http.rateLimit(req, res, 'vendor-status', 40, 60_000)) return;

  try {
    if (req.method === 'POST') {
      let body = {};
      try { body = await http.readJsonBody(req, 8 * 1024); } catch { body = {}; }
      const action = String((body && body.action) || (req.query && req.query.action) || 'sync');
      if (action !== 'sync' && action !== 'refresh') return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
      const result = await vendor.watch({ force: true });
      const status = await vendor.publicStatus();
      return sendJson(req, res, 200, Object.assign({ success: true, synced: !!result.ok, changed: !!result.changed }, status));
    }
    const status = await vendor.publicStatus();
    return sendJson(req, res, 200, status);
  } catch (e) {
    return sendJson(req, res, 500, { success: false, error: String((e && e.message) || e) });
  }
};
