/* POST /api/security/event
   Body: { type: "screenshot"|"usb_debug"|"root"|"tamper"|"probe", detail? }
   Server-authoritative strike policy. A strike immediately suspends the
   account (user's chosen policy: strike = ban + appeal). Three strikes is a
   permanent ban. Admins are exempt. Duplicate reports for the same type within
   10 minutes are ignored so a retry loop cannot ban a user repeatedly. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const MAX_STRIKES = 3;
const DEDUPE_MS = 10 * 60 * 1000;

function field(fields, key) {
  const f = fields && fields[key];
  if (!f) return undefined;
  if (f.stringValue !== undefined) return f.stringValue;
  if (f.integerValue !== undefined) return Number(f.integerValue);
  if (f.booleanValue !== undefined) return f.booleanValue;
  return undefined;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Security service unavailable' });
    if (!rateLimit(req, res, 'security-event', 30, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const body = await readJsonBody(req);
    const type = sanitizeText(body.type || 'probe', 24).toLowerCase();
    const allowed = new Set(['screenshot', 'usb_debug', 'root', 'tamper', 'probe']);
    if (!allowed.has(type)) return sendJson(req, res, 400, { success: false, error: 'Unknown security event' });

    const doc = await firestore.getDocument('users', who.uid);
    const fields = (doc && doc.fields) || {};
    const role = String(field(fields, 'role') || '').toLowerCase();
    if (role === 'admin' || role === 'owner') {
      return sendJson(req, res, 200, { success: true, ignored: true, strikes: 0, suspended: false, banned: false });
    }

    const now = Date.now();
    const lastType = String(field(fields, 'lastSecurityType') || '');
    const lastAt = Number(field(fields, 'lastSecurityAt') || 0);
    if (type !== 'probe' && lastType === type && now - lastAt < DEDUPE_MS) {
      return sendJson(req, res, 200, {
        success: true,
        duplicate: true,
        strikes: Number(field(fields, 'strikes') || 0),
        suspended: field(fields, 'suspended') === true,
        banned: field(fields, 'banned') === true,
        maxStrikes: MAX_STRIKES,
      });
    }

    const eventId = `${now}_${crypto.randomBytes(5).toString('hex')}`;
    const reason = type === 'screenshot' ? 'Screenshot attempt'
      : type === 'usb_debug' ? 'USB debugging enabled'
      : type === 'root' ? 'Rooted / tampered device'
      : type === 'tamper' ? 'App integrity check failed'
      : 'Security probe';

    await firestore.patchDocumentPath(`security_events/${eventId}`, {
      uid: { stringValue: who.uid },
      type: { stringValue: type },
      detail: { stringValue: sanitizeText(body.detail || '', 300) },
      reason: { stringValue: reason },
      appVersion: { stringValue: sanitizeText(body.appVersion || '', 40) },
      deviceId: { stringValue: sanitizeText(body.deviceId || '', 120) },
      at: { integerValue: String(now) },
    });

    if (type === 'probe') {
      return sendJson(req, res, 200, {
        success: true,
        strikes: Number(field(fields, 'strikes') || 0),
        suspended: field(fields, 'suspended') === true,
        banned: field(fields, 'banned') === true,
        maxStrikes: MAX_STRIKES,
      });
    }

    const strikes = (Number(field(fields, 'strikes')) || 0) + 1;
    const banned = strikes >= MAX_STRIKES;
    const patch = {
      strikes: { integerValue: String(strikes) },
      lastStrikeAt: { integerValue: String(now) },
      lastSecurityType: { stringValue: type },
      lastSecurityAt: { integerValue: String(now) },
      strikeReason: { stringValue: reason },
      suspended: { booleanValue: true },
      suspendedAt: { integerValue: String(now) },
      suspensionReason: { stringValue: reason },
      appealStatus: { stringValue: 'none' },
    };
    if (banned) {
      patch.banned = { booleanValue: true };
      patch.banReason = { stringValue: `Automatic: ${reason} (${strikes} strikes)` };
      patch.bannedAt = { integerValue: String(now) };
    }
    await firestore.patchDocument('users', who.uid, patch, Object.keys(patch));

    return sendJson(req, res, 200, {
      success: true,
      strikes,
      suspended: true,
      banned,
      reason,
      maxStrikes: MAX_STRIKES,
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Security event failed' : 'Security service temporarily unavailable',
    });
  }
};
