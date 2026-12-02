/* GET lists app users for admins; POST records an authenticated app heartbeat. */
'use strict';

const {
  sendJson,
  sendOptions,
  requireMethod,
  readJsonBody,
  rateLimit,
  sanitizeText,
} = require('../../lib/http');
const { authorize, requireAdmin } = require('../../lib/verify');
const { hasAppKey } = require('../../lib/site-gate');
const firestore = require('../../lib/firestore-admin');

const ONLINE_WINDOW_MS = 180_000;

function decodeValue(value) {
  if (!value || typeof value !== 'object') return null;
  if (value.stringValue !== undefined) return value.stringValue;
  if (value.integerValue !== undefined) return Number(value.integerValue);
  if (value.doubleValue !== undefined) return Number(value.doubleValue);
  if (value.booleanValue !== undefined) return value.booleanValue;
  if (value.timestampValue !== undefined) return value.timestampValue;
  if (value.nullValue !== undefined) return null;
  return null;
}

function fieldString(value) {
  return { stringValue: String(value == null ? '' : value) };
}

function fieldInteger(value) {
  return { integerValue: String(Math.trunc(value)) };
}

function decodeFields(fields) {
  const result = {};
  Object.keys(fields || {}).forEach((key) => { result[key] = decodeValue(fields[key]); });
  return result;
}

function stringField(fields, key) {
  const value = fields && fields[key];
  return value && typeof value.stringValue === 'string' ? value.stringValue : '';
}

function integerField(fields, key) {
  const value = fields && fields[key];
  return Number(value && (value.integerValue || value.doubleValue)) || 0;
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  if (!rateLimit(req, res, 'app-presence', req.method === 'GET' ? 30 : 120, 60_000)) return;

  try {
    if (req.method === 'GET') {
      await requireAdmin(req);
      const docs = await firestore.listDocuments('app_presence', 200, 'lastSeenAt desc');
      const now = Date.now();
      const users = docs.map((doc) => {
        const values = decodeFields(doc.fields || {});
        const lastSeenAt = Number(values.lastSeenAt) || 0;
        return {
          uid: String(doc.name || '').split('/').pop(),
          displayName: sanitizeText(values.displayName, 60),
          email: sanitizeText(values.email, 120),
          mobile: sanitizeText(values.mobile, 24),
          provider: sanitizeText(values.provider, 20),
          platform: 'Android',
          appVersion: sanitizeText(values.appVersion, 32),
          firstSeenAt: Number(values.firstSeenAt) || 0,
          lastSeenAt,
          online: lastSeenAt > 0 && now - lastSeenAt < ONLINE_WINDOW_MS,
        };
      });
      return sendJson(req, res, 200, {
        success: true,
        users,
        onlineCount: users.filter((user) => user.online).length,
        totalCount: users.length,
      });
    }

    if (!hasAppKey(req)) {
      return sendJson(req, res, 403, { success: false, error: 'StudiKitEZ app required' });
    }
    const identity = await authorize(req, {});
    if (!identity || !/^[A-Za-z0-9_-]{1,128}$/.test(String(identity.uid || ''))) {
      return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    }

    const body = await readJsonBody(req);
    const profile = await firestore.getDocument('users', identity.uid);
    const profileFields = profile && profile.fields || {};
    const existing = await firestore.getDocument('app_presence', identity.uid);
    const now = Date.now();
    const firstSeenAt = integerField(existing && existing.fields, 'firstSeenAt') || now;
    const displayName = stringField(profileFields, 'displayName') ||
      stringField(profileFields, 'name') ||
      stringField(profileFields, 'email') ||
      identity.uid;
    const appVersion = sanitizeText(body && body.appVersion, 32);

    await firestore.patchDocument('app_presence', identity.uid, {
      uid: fieldString(identity.uid),
      displayName: fieldString(displayName),
      email: fieldString(stringField(profileFields, 'email')),
      mobile: fieldString(stringField(profileFields, 'mobile')),
      provider: fieldString(identity.via || ''),
      appVersion: fieldString(appVersion),
      firstSeenAt: fieldInteger(firstSeenAt),
      lastSeenAt: fieldInteger(now),
    }, ['uid', 'displayName', 'email', 'mobile', 'provider', 'appVersion', 'firstSeenAt', 'lastSeenAt']);

    return sendJson(req, res, 200, { success: true, firstSeenAt, lastSeenAt: now });
  } catch (error) {
    const status = error.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not record app activity' : 'App activity is temporarily unavailable',
    });
  }
};
