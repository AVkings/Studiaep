/* Runtime config served ONLY to known first-party callers (origin allowlist +
   signed `sk_site` cookie enforced by lib/site-gate in the worker, plus rate
   limiting here). NO hardcoded Firebase credentials in source: values come
   from backend env (secrets). NEVER expose admin allowlists or server secrets
   (SESSION_SECRET / FIREBASE_SERVICE_ACCOUNT_JSON / CRON_SECRET /
   TELEGRAM_BOT_SECRET / XKIRO_API_KEY / SK_SITE_SECRET) here.
   Firebase *web* keys are public identifiers, but hiding them from unknown
   machines + Firestore rules + Firebase API-key referrer restrictions +
   Firebase App Check are the real protection. */
'use strict';
const { BRAND, VERSION, sendJson, sendOptions, requireMethod, rateLimit } = require('../lib/http');

const SAFE_DEFAULTS = {
  SMEXGOD: { authDomain: 'smexgod.firebaseapp.com', projectId: 'smexgod', storageBucket: 'smexgod.firebasestorage.app' },
  STUDIKI: { authDomain: 'studiki.firebaseapp.com', projectId: 'studiki', storageBucket: 'studiki.firebasestorage.app' },
  SITE_URL: 'https://studikitesz.pages.dev',
  TELEGRAM_URL: 'https://t.me/studikitesz',
};

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'config', 120, 60_000)) return;
  try {
    const e = process.env;
    const pick = (v, d) => (v === undefined || v === '' ? (d === undefined ? '' : d) : v);
    const config = {
      SMEXGOD: {
        apiKey: pick(e.FIREBASE_SMEXGOD_API_KEY, ''),
        authDomain: pick(e.FIREBASE_SMEXGOD_AUTH_DOMAIN, SAFE_DEFAULTS.SMEXGOD.authDomain),
        projectId: pick(e.FIREBASE_SMEXGOD_PROJECT_ID, SAFE_DEFAULTS.SMEXGOD.projectId),
        storageBucket: pick(e.FIREBASE_SMEXGOD_STORAGE_BUCKET, SAFE_DEFAULTS.SMEXGOD.storageBucket),
        messagingSenderId: pick(e.FIREBASE_SMEXGOD_SENDER_ID, ''),
        appId: pick(e.FIREBASE_SMEXGOD_APP_ID, ''),
      },
      STUDIKI: {
        apiKey: pick(e.FIREBASE_STUDIKI_API_KEY, ''),
        authDomain: pick(e.FIREBASE_STUDIKI_AUTH_DOMAIN, SAFE_DEFAULTS.STUDIKI.authDomain),
        projectId: pick(e.FIREBASE_STUDIKI_PROJECT_ID, SAFE_DEFAULTS.STUDIKI.projectId),
        storageBucket: pick(e.FIREBASE_STUDIKI_STORAGE_BUCKET, SAFE_DEFAULTS.STUDIKI.storageBucket),
        messagingSenderId: pick(e.FIREBASE_STUDIKI_SENDER_ID, ''),
        appId: pick(e.FIREBASE_STUDIKI_APP_ID, ''),
        measurementId: pick(e.FIREBASE_STUDIKI_MEASUREMENT_ID, ''),
        databaseURL: pick(e.FIREBASE_STUDIKI_DATABASE_URL, ''),
      },
      SITE_URL: pick(e.SITE_URL, SAFE_DEFAULTS.SITE_URL),
      TELEGRAM_URL: pick(e.TELEGRAM_URL, SAFE_DEFAULTS.TELEGRAM_URL),
      TELEGRAM_BOT: pick(e.TELEGRAM_BOT_USERNAME, 'Studikitesbot'),
      BATCHES_URL: pick(e.BATCHES_URL, 'https://nt.studybeepro.site/batches.json'),
      BRAND: { name: BRAND, engine: `${BRAND} Engine`, version: VERSION },
      ADSENSE_CLIENT: pick(e.ADSENSE_CLIENT, 'ca-pub-7694333485336687'),
      ADSENSE_SLOTS: {
        banner: pick(e.ADSENSE_SLOT_BANNER, '1840322518'),
        feed: pick(e.ADSENSE_SLOT_FEED, '3696329666'),
        inarticle: pick(e.ADSENSE_SLOT_INARTICLE, '6026979535'),
        multiplex: pick(e.ADSENSE_SLOT_MULTIPLEX, '7502133723'),
      },
      ADSENSE_FEED_KEY: pick(e.ADSENSE_FEED_KEY, '-fb+5w+4e-db+86'),
    };
    return sendJson(req, res, 200, config);
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: 'Config unavailable' });
  }
};
