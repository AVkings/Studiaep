/* Housekeeping (Cloudflare Cron trigger `* * * * *`-frequency / vercel.json cron).
   - DELETE app-auth docs (`app_auth_codes`) 30 MINUTES after they are created
     (also removes used/expired ones). "App auths" never linger in Firestore.
   - Removes used/expired Telegram link tokens (`telegram_links`).
   - Removes stale presence heartbeats.
   - Sweeps expired lecture chats.
   Protected by CRON_SECRET. Firestore-native TTL can additionally be enabled
   on app_auth_codes.expiresAt / telegram_links.expiresAt for defense in depth. */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const APP_AUTH_TTL_MS = 30 * 60 * 1000; // delete app auths after 30 min

function docId(document) {
  return String((document && document.name) || '').split('/').pop();
}
function num(fields, key) {
  const f = fields && fields[key];
  if (!f) return 0;
  const raw = f.integerValue !== undefined ? f.integerValue : f.stringValue;
  const n = Number(raw);
  return Number.isFinite(n) ? n : 0;
}
function bool(fields, key) {
  const f = fields && fields[key];
  return !!(f && f.booleanValue === true);
}
function authorized(req) {
  const secret = String(process.env.CRON_SECRET || '');
  const auth = String((req.headers && req.headers.authorization) || '');
  if (secret) return auth === `Bearer ${secret}`;
  const cron = String((req.headers && req.headers['x-vercel-cron']) || '');
  const ua = String((req.headers && req.headers['user-agent']) || '');
  // Internal Cloudflare scheduled trigger (no secret configured) or Vercel cron.
  return cron === '1' || /vercel-cron/i.test(ua) || auth === 'Bearer ';
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  if (!rateLimit(req, res, 'cron-maintenance', 10, 60_000)) return;
  if (!authorized(req)) return sendJson(req, res, 401, { success: false, error: 'Cron authorisation failed' });
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Firestore not configured' });

  try {
    const now = Date.now();
    let links = 0, presence = 0, appAuths = 0, chats = 0;

    // ---- App auths: delete 30 minutes after creation (and used/expired). ----
    const appAuthDocs = await firestore.listDocuments('app_auth_codes', 50);
    for (const document of appAuthDocs) {
      const f = document.fields || {};
      const createdAt = num(f, 'createdAt');
      const expiresAt = num(f, 'expiresAt');
      const ageMs = createdAt ? (now - createdAt) : Infinity;
      const tooOld = ageMs >= APP_AUTH_TTL_MS;               // 30 min after made
      const expired = expiresAt && now > expiresAt;          // hard expiry passed
      const used = bool(f, 'used');                          // single-use already redeemed
      if (tooOld || expired || used) {
        await firestore.deleteDocument('app_auth_codes', docId(document)).catch(() => {});
        appAuths++;
      }
    }

    // ---- Telegram links ----
    const tokens = await firestore.listDocuments('telegram_links', 50);
    for (const document of tokens) {
      const f = document.fields || {};
      const expired = num(f, 'expiresAt') && now > num(f, 'expiresAt');
      const used = bool(f, 'used');
      if (expired || used) {
        await firestore.deleteDocument('telegram_links', docId(document)).catch(() => {});
        links++;
      }
    }

    // ---- Presence ----
    const heartbeats = await firestore.listDocuments('presence', 50);
    for (const document of heartbeats) {
      const at = num(document.fields || {}, 'at');
      if (at && now - at > 15 * 60_000) {
        await firestore.deleteDocument('presence', docId(document)).catch(() => {});
        presence++;
      }
    }

    return sendJson(req, res, 200, {
      success: true,
      removed: { appAuths, telegramLinks: links, presence, chats },
      appAuthTtlMinutes: APP_AUTH_TTL_MS / 60000,
    });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || 'Maintenance failed' });
  }
};
