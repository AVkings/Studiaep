/* Housekeeping (Cloudflare Cron trigger `* * * * *`-frequency / vercel.json cron).
   - DELETE app-auth docs (`app_auth_codes`) 30 MINUTES after they are created
     (also removes used/expired ones). "App auths" never linger in Firestore.
   - Removes used/expired Telegram link tokens (`telegram_links`).
   - Removes stale presence heartbeats.
   - Sweeps expired lecture chats.
   - Deletes support conversations 15 hours after they were resolved
     (learner is warned; replies reopen the ticket and cancel the timer).
   - Deletes ai_logs detail rows older than 30 days (daily totals are kept).
   - Backfills `members` on legacy DM threads for the tightened Firestore rules.
   Protected by CRON_SECRET (fail closed). A separate scheduled Worker
   (cloudflare/janitor.js) calls this endpoint every 15 minutes so support
   chats are removed promptly; the daily trigger is the safety net. */
'use strict';

const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let fcm = null;
try { fcm = require('../../lib/fcm'); } catch { fcm = null; }
let janitor = null;
try { janitor = require('../../lib/support-janitor'); } catch { janitor = null; }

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
function str(fields, key) {
  const f = fields && fields[key];
  return f && f.stringValue !== undefined ? String(f.stringValue) : '';
}
function safeEqual(a, b) {
  const crypto = require('crypto');
  const x = Buffer.from(String(a || ''));
  const y = Buffer.from(String(b || ''));
  if (!x.length || x.length !== y.length) return false;
  try { return crypto.timingSafeEqual(x, y); } catch { return false; }
}
function authorized(req) {
  const secret = String(process.env.CRON_SECRET || '');
  // Fail closed: with no CRON_SECRET configured this endpoint is disabled.
  // (The previous fallback trusted a User-Agent header or an empty Bearer
  // token, which let anyone trigger maintenance + scheduled notifications.)
  if (!secret) return false;
  const auth = String((req.headers && req.headers.authorization) || '');
  return safeEqual(auth, `Bearer ${secret}`);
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

    // ---- Support lifecycle + AI log retention (see lib/support-janitor.js).
    //      A separate scheduled Worker hits this endpoint every 15 minutes;
    //      the daily trigger here is the safety net.
    let sweeps = { supportSwept: 0, supportMessages: 0, aiLogsRemoved: 0, threadMembersBackfilled: 0 };
    if (janitor) {
      try { sweeps = await janitor.runAllSweeps(now); } catch { /* best effort */ }
    }

    // ---- Scheduled notification jobs ----
    let jobsDone = 0;
    try {
      const jobs = await firestore.listDocuments('notification_jobs', 20, 'createdAt asc');
      for (const document of jobs || []) {
        const f = document.fields || {};
        if (str(f, 'status') !== 'pending') continue;
        const scheduledAt = num(f, 'scheduledAt');
        if (scheduledAt && scheduledAt > now) continue;
        let payload = {};
        try { payload = JSON.parse(str(f, 'payload') || '{}'); } catch { payload = {}; }
        if (!payload || !payload.title) continue;
        const audience = str(f, 'audience') || 'all';
        const jobId = docId(document);
        try {
          const push = {
            title: payload.title,
            body: payload.body || '',
            image: payload.image || '',
            type: payload.kind || 'general',
            super: payload.super === true,
            data: Object.assign({ route: payload.route || '' }, payload.data || {}),
          };
          const notifFields = {
            title: { stringValue: String(payload.title).slice(0, 120) },
            body: { stringValue: String(payload.body || '').slice(0, 700) },
            kind: { stringValue: String(payload.kind || 'general').slice(0, 40) },
            route: { stringValue: String(payload.route || '').slice(0, 200) },
            image: { stringValue: String(payload.image || '').slice(0, 1000) },
            super: { booleanValue: payload.super === true },
            read: { booleanValue: false },
            at: { integerValue: String(now) },
            createdAt: { integerValue: String(now) },
          };

          if (audience === 'all' || audience === 'batch') {
            const batchId = str(f, 'batchId');
            const broadcastId = `${now}_${require('crypto').randomBytes(6).toString('hex')}`;
            const bFields = {
              title: notifFields.title, body: notifFields.body, kind: notifFields.kind,
              route: notifFields.route, image: notifFields.image,
              audience: { stringValue: audience },
              at: { integerValue: String(now) },
              createdAt: { integerValue: String(now) },
            };
            if (batchId) bFields.batchId = { stringValue: batchId };
            await firestore.patchDocumentPath(`broadcasts/${broadcastId}`, bFields);
            if (fcm) {
              const topic = audience === 'batch' ? `batch_${batchId.replace(/[^A-Za-z0-9_.~-]/g, '_')}` : 'all';
              await fcm.sendToTopic(topic, push);
            }
          } else {
            let uids = [];
            if (audience === 'uids') {
              try { uids = JSON.parse(str(f, 'uids') || '[]'); } catch { uids = []; }
            } else {
              const users = await firestore.listDocuments('users', 500);
              const wantedRole = str(f, 'role').toLowerCase() || 'user';
              uids = (users || []).filter((u) => {
                const uf = u.fields || {};
                const role = str(uf, 'role').toLowerCase() || 'user';
                if (audience === 'role') return role === wantedRole;
                if (audience === 'premium') return bool(uf, 'premiumActive') || role === 'admin' || role === 'owner';
                return true;
              }).map((u) => docId(u)).filter(Boolean);
            }
            uids = Array.from(new Set(uids.map(String).filter(Boolean))).slice(0, 500);
            for (const uid of uids) {
              const nid = `${now}_${require('crypto').randomBytes(6).toString('hex')}`;
              await firestore.patchDocumentPath(`users/${uid}/notifications/${nid}`, notifFields).catch(() => {});
            }
            if (fcm && uids.length) await fcm.sendToUsers(uids, push);
          }
          await firestore.patchDocument('notification_jobs', jobId, {
            status: { stringValue: 'done' },
            doneAt: { integerValue: String(now) },
          }, ['status', 'doneAt']);
          jobsDone++;
        } catch (jobError) {
          await firestore.patchDocument('notification_jobs', jobId, {
            status: { stringValue: 'failed' },
            error: { stringValue: String(jobError.message || 'failed').slice(0, 300) },
            doneAt: { integerValue: String(now) },
          }, ['status', 'error', 'doneAt']).catch(() => {});
        }
      }
    } catch { /* notification jobs are best effort */ }

    return sendJson(req, res, 200, {
      success: true,
      removed: { appAuths, telegramLinks: links, presence, chats },
      sweeps,
      notifications: { jobsDone },
      appAuthTtlMinutes: APP_AUTH_TTL_MS / 60000,
    });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || 'Maintenance failed' });
  }
};
