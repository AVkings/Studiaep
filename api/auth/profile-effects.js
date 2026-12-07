/* GET active premium name effects; POST admin-managed safe effect presets. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const HEX = /^#[0-9a-fA-F]{6}$/;
const ANIMATIONS = new Set(['shimmer', 'glow', 'static']);

function decodeValue(value) {
  if (!value || typeof value !== 'object') return null;
  if ('stringValue' in value) return value.stringValue;
  if ('integerValue' in value) return Number(value.integerValue);
  if ('booleanValue' in value) return value.booleanValue;
  return null;
}

function decodeFields(fields) {
  const result = {};
  Object.entries(fields || {}).forEach(([key, value]) => { result[key] = decodeValue(value); });
  return result;
}

function effectFromDocument(document) {
  return Object.assign({ id: String(document.name || '').split('/').pop() }, decodeFields(document.fields || {}));
}

function validId(id) { return /^[A-Za-z0-9_-]{1,80}$/.test(String(id || '')); }

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  if (!rateLimit(req, res, 'profile-effects', 40, 60_000)) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Profile effects service unavailable' });

  try {
    if (req.method === 'GET') {
      const includeInactive = String((req.query && req.query.all) || '') === '1';
      if (includeInactive) await requireAdmin(req);
      const documents = await firestore.listDocuments('profile_effects', 100, 'createdAt desc');
      const effects = (documents || []).map(effectFromDocument)
        .filter((effect) => includeInactive || effect.active !== false);
      return sendJson(req, res, 200, { success: true, effects });
    }

    await requireAdmin(req);
    const body = req.body && typeof req.body === 'object' ? req.body : {};
    if (body.action === 'set-active') {
      const id = String(body.id || '').trim();
      if (!validId(id) || typeof body.active !== 'boolean') {
        return sendJson(req, res, 400, { success: false, error: 'Effect ID and active state are required' });
      }
      const current = await firestore.getDocument('profile_effects', id);
      if (!current) return sendJson(req, res, 404, { success: false, error: 'Effect not found' });
      await firestore.patchDocument('profile_effects', id, {
        active: { booleanValue: body.active },
        updatedAt: { integerValue: String(Date.now()) },
      }, ['active', 'updatedAt']);
      return sendJson(req, res, 200, { success: true, id, active: body.active });
    }

    if (body.action !== 'create') {
      return sendJson(req, res, 400, { success: false, error: 'Unknown effect action' });
    }

    const name = String(body.name || '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, 40);
    const startColor = String(body.startColor || '').trim();
    const highlightColor = String(body.highlightColor || '').trim();
    const endColor = String(body.endColor || '').trim();
    const animation = String(body.animation || 'shimmer').trim();
    if (name.length < 2) return sendJson(req, res, 400, { success: false, error: 'Effect name must be at least 2 characters' });
    if (![startColor, highlightColor, endColor].every((color) => HEX.test(color))) {
      return sendJson(req, res, 400, { success: false, error: 'Choose valid six-digit hex colours' });
    }
    if (!ANIMATIONS.has(animation)) {
      return sendJson(req, res, 400, { success: false, error: 'Choose a supported animation' });
    }

    const id = crypto.randomUUID();
    const now = Date.now();
    const fields = {
      name: { stringValue: name },
      startColor: { stringValue: startColor.toLowerCase() },
      highlightColor: { stringValue: highlightColor.toLowerCase() },
      endColor: { stringValue: endColor.toLowerCase() },
      animation: { stringValue: animation },
      active: { booleanValue: true },
      createdAt: { integerValue: String(now) },
      updatedAt: { integerValue: String(now) },
    };
    await firestore.createDocument('profile_effects', id, fields);
    return sendJson(req, res, 200, { success: true, effect: Object.assign({ id }, decodeFields(fields)) });
  } catch (error) {
    const status = error.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not manage profile effects' : 'Profile effects service unavailable',
    });
  }
};
