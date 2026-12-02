/* POST /api/auth/customize — save limited profile customisation.
   Runs server-side (service account) so clients cannot touch privileged
   fields. Premium-only styles are gated on an active subscription/trial.
   Accepts: profileColor, bio, username (all users);
            profileFont, nameColor, tickColor (premium only). */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const FONTS = ['default', 'jakarta', 'inter', 'mono', 'serif', 'rounded', 'display'];
const HEX = /^#[0-9a-fA-F]{6}$/;

function clean(value, max) {
  return String(value == null ? '' : value).replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, max);
}
function hex(value) {
  const v = String(value || '').trim();
  return HEX.test(v) ? v.toLowerCase() : '';
}
function fieldString(v) { return { stringValue: String(v) }; }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'customize', 40, 60_000)) return;
    const who = await authorize(req, {});
    if (!who || !who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Profile service unavailable' });

    const body = req.body && typeof req.body === 'object' ? req.body : {};
    const doc = await firestore.getDocument('users', who.uid);
    const f = (doc && doc.fields) || {};
    const role = String((f.role && f.role.stringValue) || '');
    const sub = (f.subscription && f.subscription.mapValue && f.subscription.mapValue.fields) || null;
    const subActive = role === 'admin' || !!(sub && sub.active && sub.active.booleanValue === true && (!sub.expiry || Number(sub.expiry.integerValue || 0) > Date.now()));

    const fields = {};
    const mask = [];

    const color = hex(body.profileColor);
    if (color) { fields.profileColor = fieldString(color); mask.push('profileColor'); }

    const bio = clean(body.bio, 160);
    if (body.bio !== undefined) { fields.bio = fieldString(bio); mask.push('bio'); }

    if (body.username !== undefined) {
      const username = clean(body.username, 30).toLowerCase().replace(/[^a-z0-9._-]+/g, '-').replace(/^[-.]+|[-.]+$/g, '');
      if (username.length < 3) return sendJson(req, res, 400, { success: false, error: 'Username needs at least 3 characters' });
      fields.username = fieldString(username); mask.push('username');
    }

    if (!subActive && (body.profileFont !== undefined || body.nameColor !== undefined || body.tickColor !== undefined)) {
      return sendJson(req, res, 403, { success: false, error: 'Premium is required for fonts and colours' });
    }

    if (body.profileFont !== undefined) {
      const font = FONTS.indexOf(clean(body.profileFont, 20)) >= 0 ? clean(body.profileFont, 20) : 'default';
      fields.profileFont = fieldString(font); mask.push('profileFont');
    }
    const nameColor = hex(body.nameColor);
    if (nameColor) { fields.nameColor = fieldString(nameColor); mask.push('nameColor'); }
    const tickColor = hex(body.tickColor);
    if (tickColor) { fields.tickColor = fieldString(tickColor); mask.push('tickColor'); }

    if (!mask.length) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });

    await firestore.patchDocument('users', who.uid, fields, mask);
    return sendJson(req, res, 200, { success: true, saved: mask, premium: subActive });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not save' : 'Profile temporarily unavailable' });
  }
};
