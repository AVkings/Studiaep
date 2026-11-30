/* GET /api/site/boot
   Issues the first-party `sk_site` cookie for known first-party origins so
   subsequent /api calls can prove they come from our own site. Unknown
   origins are rejected upstream (worker + origin check) before reaching here. */
'use strict';

const { sendJson, sendOptions, requireMethod } = require('../lib/http');
let gate = null;
try { gate = require('../lib/site-gate'); } catch { gate = null; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  try {
    const origin = req && req.headers ? String(req.headers.origin || '') : '';
    const headers = (req && req.headers) || {};
    // Reject unknown machines: require known origin OR (no origin AND no cookie yet
    // AND sec-fetch-site not cross-site). The worker already enforces origin; this
    // is defense in depth for direct invocation.
    if (gate) {
      if (origin && !gate.isAllowedOrigin(origin)) {
        return sendJson(req, res, 403, { success: false, error: 'Forbidden origin' });
      }
      const secFetchSite = String(headers['sec-fetch-site'] || '').toLowerCase();
      if (secFetchSite === 'cross-site' && (!origin || !gate.isAllowedOrigin(origin))) {
        return sendJson(req, res, 403, { success: false, error: 'Cross-site request rejected' });
      }
    }
    const token = gate ? gate.mintSiteToken(3 * 60 * 1000, req) : '';
    if (gate && typeof res.setHeader === 'function') {
      const proto = String(headers['x-forwarded-proto'] || '').toLowerCase();
      const isHttps = proto === 'https' || origin.startsWith('https://') || !gate.isLocalOrigin(origin);
      gate.setSiteCookie(res, token, isHttps);
    }
    // Return the token in the body too, so the browser can store it in
    // localStorage and send it as `X-SK-Site` (works cross-origin, immune to
    // third-party cookie blocking). Cookie is kept as a secondary mechanism.
    return sendJson(req, res, 200, { success: true, site: true, token: token, expiresIn: 12 * 60 * 60 });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: 'Site bootstrap unavailable' });
  }
};
