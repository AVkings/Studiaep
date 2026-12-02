/* POST /api/auth/subscription-admin — set or revoke a user's subscription. */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
const { decodeFirestoreValue, isPremiumActive } = require('../../lib/subscription');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const PLAN_DURATIONS = { trial: 86400000, monthly: 2592000000, lifetime: 0 };
const PREMIUM_STYLE_DEFAULTS = {
  profileFont: { stringValue: 'default' },
  nameColor: { stringValue: '' },
  tickColor: { stringValue: '' },
  profileEffect: { stringValue: 'none' },
};

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  if (!rateLimit(req, res, 'subscription-admin', 30, 60_000)) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Subscription service unavailable' });

  try {
    const admin = await requireAdmin(req);
    const body = await readJsonBody(req);
    const uid = sanitizeText(body.uid, 128);
    const plan = sanitizeText(body.plan, 20);
    if (!/^[A-Za-z0-9_-]+$/.test(uid)) {
      return sendJson(req, res, 400, { success: false, error: 'Invalid user ID' });
    }
    if (plan !== '__revoke__' && !Object.prototype.hasOwnProperty.call(PLAN_DURATIONS, plan)) {
      return sendJson(req, res, 400, { success: false, error: 'Choose a supported plan or revoke access' });
    }

    const document = await firestore.getDocument('users', uid);
    if (!document || !document.fields) {
      return sendJson(req, res, 404, { success: false, error: 'User not found' });
    }
    const user = decodeFirestoreValue({ mapValue: { fields: document.fields } }) || {};
    if (String(user.role || '').toLowerCase() === 'admin') {
      return sendJson(req, res, 403, { success: false, error: 'Administrator access cannot be changed here' });
    }

    const now = Date.now();
    const wasActive = isPremiumActive(user, now);
    const revoked = plan === '__revoke__';
    const subscription = revoked
      ? {
          active: false,
          plan: String((user.subscription && user.subscription.plan) || 'monthly'),
          expiry: now,
          revokedAt: now,
          revokedBy: admin.email || admin.uid || 'admin',
        }
      : {
          active: true,
          plan,
          expiry: plan === 'lifetime' ? null : now + PLAN_DURATIONS[plan],
          startedAt: now,
          grantedBy: admin.email || admin.uid || 'admin',
        };
    const encodedSubscription = {};
    for (const [key, value] of Object.entries(subscription)) {
      encodedSubscription[key] = value == null
        ? { nullValue: null }
        : typeof value === 'boolean'
          ? { booleanValue: value }
          : typeof value === 'number'
            ? { integerValue: String(value) }
            : { stringValue: String(value) };
    }
    const fields = {
      subscription: { mapValue: { fields: encodedSubscription } },
      updatedAt: { integerValue: String(now) },
    };
    const updateMask = ['subscription', 'updatedAt'];

    if (revoked || !wasActive) {
      Object.assign(fields, PREMIUM_STYLE_DEFAULTS);
      updateMask.push(...Object.keys(PREMIUM_STYLE_DEFAULTS));
    }

    await firestore.patchDocument('users', uid, fields, updateMask);
    return sendJson(req, res, 200, { success: true, uid, subscription });
  } catch (error) {
    const status = error.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not update subscription' : 'Subscription service unavailable',
    });
  }
};
