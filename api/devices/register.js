/* POST /api/devices/register
   Body: { action?: "register"|"unregister", token, deviceId?, appVersion? }
   Stores / removes the FCM token for the signed-in user. Tokens are keyed by
   SHA-256 so a leaked document id never reveals the token. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { authorize } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function tokenId(token) {
  return crypto.createHash('sha256').update(String(token)).digest('hex').slice(0, 48);
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Device service unavailable' });
    if (!rateLimit(req, res, 'device-register', 60, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    const body = await readJsonBody(req);
    const action = sanitizeText(body.action || 'register', 20);
    const token = String(body.token || '').trim();
    if (!token || token.length < 20 || token.length > 4096) {
      return sendJson(req, res, 400, { success: false, error: 'Invalid device token' });
    }
    const id = tokenId(token);
    const path = `devices/${who.uid}/tokens/${id}`;
    if (action === 'unregister') {
      await firestore.deleteDocumentPath(path).catch(() => {});
      return sendJson(req, res, 200, { success: true, removed: true });
    }
    const now = Date.now();
    await firestore.patchDocumentPath(path, {
      token: { stringValue: token },
      platform: { stringValue: sanitizeText(body.platform || 'android', 20) },
      deviceId: { stringValue: sanitizeText(body.deviceId || '', 120) },
      appVersion: { stringValue: sanitizeText(body.appVersion || '', 40) },
      updatedAt: { integerValue: String(now) },
      createdAt: { integerValue: String(now) },
    });
    return sendJson(req, res, 200, { success: true, registered: true });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Device registration failed' : 'Device service temporarily unavailable',
    });
  }
};
