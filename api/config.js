/* Runtime config served ONLY to known first-party callers (origin allowlist +
   signed `sk_site` cookie enforced by lib/site-gate in the worker, plus rate
   limiting here). Returns the minimum Firebase web identifiers the client
   SDKs need — nothing else. No internal brands, provider details, analytics
   ids, database URLs or server configuration are exposed. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../lib/http');

const DEFAULTS = {
  SMEXGOD: { authDomain: 'smexgod.firebaseapp.com', projectId: 'smexgod', storageBucket: 'smexgod.firebasestorage.app' },
  STUDIKI: { authDomain: 'studiki.firebaseapp.com', projectId: 'studiki', storageBucket: 'studiki.firebasestorage.app' },
};

function webConfig(pick, e, prefix, fallback) {
  return {
    apiKey: pick(e[prefix + '_API_KEY'], ''),
    authDomain: pick(e[prefix + '_AUTH_DOMAIN'], fallback.authDomain),
    projectId: pick(e[prefix + '_PROJECT_ID'], fallback.projectId),
    storageBucket: pick(e[prefix + '_STORAGE_BUCKET'], fallback.storageBucket),
    messagingSenderId: pick(e[prefix + '_SENDER_ID'], ''),
    appId: pick(e[prefix + '_APP_ID'], ''),
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'config', 120, 60_000)) return;
  try {
    const e = process.env || {};
    const pick = (v, d) => (v === undefined || v === '' ? (d === undefined ? '' : d) : v);
    const config = {
      SMEXGOD: webConfig(pick, e, 'FIREBASE_SMEXGOD', DEFAULTS.SMEXGOD),
      STUDIKI: webConfig(pick, e, 'FIREBASE_STUDIKI', DEFAULTS.STUDIKI),
    };
    return sendJson(req, res, 200, config);
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: 'Config unavailable' });
  }
};
