/* GET  /api/app/design  -> { themes, effects, icons, policy, updatedAt }
   POST /api/app/design  -> admin upsert (themes/effects/icons/policy)

   The catalog is stored as one JSON document so admins can publish new themes,
   name effects and icon packs from the website without an APK update. The app
   merges these with its built-in 13 themes by id. */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const DEFAULT_POLICY = {
  maxStrikes: 3,
  screenshotStrike: true,
  usbGraceSeconds: 60,
  forceSecure: true,
  allowAppeal: true,
};

function str(f, key) {
  const v = f && f[key];
  return v && v.stringValue !== undefined ? v.stringValue : '';
}

function parseJson(raw, fallback) {
  try { return raw ? JSON.parse(raw) : fallback; } catch { return fallback; }
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  try {
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Design service unavailable' });
    if (!rateLimit(req, res, 'app-design', 60, 60_000)) return;

    if (req.method === 'POST') {
      await requireAdmin(req);
      const body = await readJsonBody(req);
      const current = await firestore.getDocument('app_design', 'catalog').catch(() => null);
      const cf = (current && current.fields) || {};
      const existing = parseJson(str(cf, 'json'), {});
      const next = {
        themes: Array.isArray(body.themes) ? body.themes : existing.themes || [],
        effects: Array.isArray(body.effects) ? body.effects : existing.effects || [],
        icons: Array.isArray(body.icons) ? body.icons : existing.icons || [],
        policy: Object.assign({}, DEFAULT_POLICY, existing.policy || {}, body.policy && typeof body.policy === 'object' ? body.policy : {}),
        updatedAt: Date.now(),
      };
      await firestore.patchDocumentPath('app_design/catalog', {
        json: { stringValue: JSON.stringify(next) },
        updatedAt: { integerValue: String(next.updatedAt) },
        updatedBy: { stringValue: sanitizeText(body.updatedBy || 'admin', 120) },
      }, ['json', 'updatedAt', 'updatedBy']);
      return sendJson(req, res, 200, { success: true, design: next });
    }

    const doc = await firestore.getDocument('app_design', 'catalog').catch(() => null);
    const f = (doc && doc.fields) || {};
    const catalog = parseJson(str(f, 'json'), {});
    let effects = Array.isArray(catalog.effects) ? catalog.effects : [];
    try {
      const docs = await firestore.listDocuments('profile_effects', 100, 'createdAt desc');
      const fromCollection = (docs || []).map((d) => {
        const x = d.fields || {};
        return {
          id: String(d.name || '').split('/').pop(),
          name: str(x, 'name'),
          startColor: str(x, 'startColor'),
          highlightColor: str(x, 'highlightColor'),
          endColor: str(x, 'endColor'),
          animation: str(x, 'animation') || 'shimmer',
          active: x.active ? x.active.booleanValue !== false : true,
        };
      }).filter((e) => e.id && e.name && e.active !== false);
      const seen = new Set(effects.map((e) => e.id));
      effects = effects.concat(fromCollection.filter((e) => !seen.has(e.id)));
    } catch { /* collection is optional */ }

    return sendJson(req, res, 200, {
      success: true,
      themes: Array.isArray(catalog.themes) ? catalog.themes : [],
      effects,
      icons: Array.isArray(catalog.icons) ? catalog.icons : [],
      policy: Object.assign({}, DEFAULT_POLICY, catalog.policy || {}),
      updatedAt: Number(str(f, 'updatedAt')) || Date.now(),
    });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? err.message || 'Could not load design catalog' : 'Design service temporarily unavailable',
    });
  }
};
