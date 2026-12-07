/* POST /api/auth/customize — save limited profile customisation.
   Runs server-side (service account) so clients cannot touch privileged
   fields. Premium-only styles are gated on an active subscription/trial.
   Accepts: profileColor, bio, username (all users);
            profileFont, nameColor, tickColor, profileEffect (premium only). */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { authorize } = require('../../lib/verify');
const { decodeFirestoreValue, isPremiumActive } = require('../../lib/subscription');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const FONTS = ['default', 'jakarta', 'inter', 'mono', 'serif', 'rounded', 'display'];
const PROFILE_EFFECTS = ['none', 'gold', 'ice', 'rose'];
const EFFECT_ID = /^[A-Za-z0-9_-]{1,80}$/;
const HEX = /^#[0-9a-fA-F]{6}$/;

function clean(value, max) {
  return String(value == null ? '' : value).replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, max);
}
function hex(value) {
  const v = String(value || '').trim();
  return HEX.test(v) ? v.toLowerCase() : '';
}
function fieldString(v) { return { stringValue: String(v) }; }
const PREMIUM_STYLE_DEFAULTS = {
  profileFont: fieldString('default'),
  nameColor: fieldString(''),
  tickColor: fieldString(''),
  profileEffect: fieldString('none'),
};

function hasPremiumStyle(profile) {
  return (profile.profileFont && profile.profileFont !== 'default') ||
    !!profile.nameColor || !!profile.tickColor ||
    (profile.profileEffect && profile.profileEffect !== 'none');
}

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
    const profile = decodeFirestoreValue({ mapValue: { fields: f } }) || {};
    const subActive = isPremiumActive(profile);
    const premiumStyleRequested = body.profileFont !== undefined || body.nameColor !== undefined ||
      body.tickColor !== undefined || body.profileEffect !== undefined;
    if (!subActive && hasPremiumStyle(profile)) {
      await firestore.patchDocument('users', who.uid, PREMIUM_STYLE_DEFAULTS, Object.keys(PREMIUM_STYLE_DEFAULTS));
    }
    if (!subActive && premiumStyleRequested) {
      return sendJson(req, res, 403, { success: false, error: 'Premium is required for profile fonts, colours, and effects' });
    }

    const fields = {};
    const mask = [];

    if (body.displayName !== undefined) {
      const displayName = clean(body.displayName, 40).replace(/\s+/g, ' ');
      if (displayName.length < 2) return sendJson(req, res, 400, { success: false, error: 'Name must be at least 2 characters' });
      fields.displayName = fieldString(displayName);
      fields.name = fieldString(displayName);
      mask.push('displayName', 'name');
    }

    const color = hex(body.profileColor);
    if (color) { fields.profileColor = fieldString(color); mask.push('profileColor'); }

    const bio = clean(body.bio, 160);
    if (body.bio !== undefined) { fields.bio = fieldString(bio); mask.push('bio'); }

    if (body.username !== undefined) {
      const username = clean(body.username, 30).toLowerCase().replace(/[^a-z0-9._-]+/g, '-').replace(/^[-.]+|[-.]+$/g, '');
      if (username.length < 3) return sendJson(req, res, 400, { success: false, error: 'Username needs at least 3 characters' });
      fields.username = fieldString(username); mask.push('username');
    }

    if (body.profileFont !== undefined) {
      const font = FONTS.indexOf(clean(body.profileFont, 20)) >= 0 ? clean(body.profileFont, 20) : 'default';
      fields.profileFont = fieldString(font); mask.push('profileFont');
    }
    if (body.nameColor !== undefined) {
      const raw = clean(body.nameColor, 16);
      const nameColor = raw ? hex(raw) : '';
      if (raw && !nameColor) return sendJson(req, res, 400, { success: false, error: 'Choose a valid name colour' });
      fields.nameColor = fieldString(nameColor); mask.push('nameColor');
    }
    if (body.tickColor !== undefined) {
      const raw = clean(body.tickColor, 16);
      const tickColor = raw ? hex(raw) : '';
      if (raw && !tickColor) return sendJson(req, res, 400, { success: false, error: 'Choose a valid verified-tick colour' });
      fields.tickColor = fieldString(tickColor); mask.push('tickColor');
    }
    if (body.profileEffect !== undefined) {
      const effect = clean(body.profileEffect, 80);
      if (!PROFILE_EFFECTS.includes(effect)) {
        if (!EFFECT_ID.test(effect)) return sendJson(req, res, 400, { success: false, error: 'Choose a supported profile effect' });
        const effectDocument = await firestore.getDocument('profile_effects', effect);
        const effectData = effectDocument && effectDocument.fields
          ? decodeFirestoreValue({ mapValue: { fields: effectDocument.fields } }) || {}
          : null;
        if (!effectData || effectData.active === false) {
          return sendJson(req, res, 400, { success: false, error: 'Choose an available profile effect' });
        }
      }
      fields.profileEffect = fieldString(effect);
      mask.push('profileEffect');
    }

    if (!mask.length) return sendJson(req, res, 400, { success: false, error: 'Nothing to save' });

    await firestore.patchDocument('users', who.uid, fields, mask);
    return sendJson(req, res, 200, { success: true, saved: mask, premium: subActive });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not save' : 'Profile temporarily unavailable' });
  }
};
