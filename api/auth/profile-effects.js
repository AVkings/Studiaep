/* GET active premium name effects; POST admin-managed safe effect presets.
   Effects are either classic animated colours or safe declarative "scripts"
   (preset + colours + layers + speed/intensity). No code is stored or run:
   the script is parsed into a small whitelisted schema and rendered by the
   web / Android clients. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');
const { requireAdmin } = require('../../lib/verify');
const audit = require('../../lib/audit');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

const HEX = /^#[0-9a-fA-F]{6}$/;
const ANIMATIONS = new Set(['shimmer', 'glow', 'static', 'sweep', 'pulse', 'flicker', 'wave', 'ripple', 'drift', 'rise', 'script']);
const LAYERS = new Set(['waves', 'bubbles', 'shimmer', 'flames', 'sparks', 'petals', 'sun', 'rain', 'stars', 'ripple', 'glow', 'leaves', 'slash']);
const PRESETS = {
  water: { colors: ['#38bdf8', '#e0f2fe', '#0369a1'], animation: 'wave', layers: ['waves', 'bubbles', 'shimmer'] },
  fire: { colors: ['#f97316', '#fde047', '#dc2626'], animation: 'flicker', layers: ['flames', 'sparks', 'glow'] },
  japanese: { colors: ['#f472b6', '#fce7f3', '#be123c'], animation: 'drift', layers: ['petals', 'sun', 'shimmer'] },
  onepiece: { colors: ['#ef4444', '#fde68a', '#f59e0b'], animation: 'wave', layers: ['waves', 'sparks', 'sun'] },
  aurora: { colors: ['#34d399', '#a7f3d0', '#6366f1'], animation: 'glow', layers: ['waves', 'stars', 'shimmer'] },
  sakura: { colors: ['#fb7185', '#ffe4e6', '#9f1239'], animation: 'drift', layers: ['petals', 'shimmer'] },
  lightning: { colors: ['#facc15', '#fef9c3', '#7c3aed'], animation: 'flicker', layers: ['slash', 'sparks', 'stars'] },
  ocean: { colors: ['#0ea5e9', '#bae6fd', '#075985'], animation: 'wave', layers: ['waves', 'bubbles', 'ripple'] },
  storm: { colors: ['#64748b', '#e2e8f0', '#1e293b'], animation: 'flicker', layers: ['rain', 'slash', 'sparks'] },
  leaves: { colors: ['#22c55e', '#dcfce7', '#15803d'], animation: 'rise', layers: ['leaves', 'glow'] },
};
const ALIASES = {
  anime: 'japanese', japan: 'japanese', waterflow: 'water', flame: 'fire', flames: 'fire',
  pirate: 'onepiece', 'one-piece': 'onepiece', one_piece: 'onepiece', sea: 'ocean',
  thunder: 'lightning', electric: 'lightning', cherry: 'sakura', blossom: 'sakura',
  nature: 'leaves', leaf: 'leaves',
};
const ALLOWED_KEYS = new Set(['preset', 'style', 'animation', 'speed', 'intensity', 'layers', 'colors', 'color', 'startcolor', 'highlightcolor', 'endcolor']);

function bad(message) { return Object.assign(new Error(message), { status: 400 }); }

function decodeValue(value) {
  if (!value || typeof value !== 'object') return null;
  if ('stringValue' in value) return value.stringValue;
  if ('integerValue' in value) return Number(value.integerValue);
  if ('doubleValue' in value) return Number(value.doubleValue);
  if ('booleanValue' in value) return value.booleanValue;
  if ('arrayValue' in value) return (value.arrayValue.values || []).map(decodeValue);
  if ('mapValue' in value) return decodeFields(value.mapValue.fields || {});
  return null;
}

function decodeFields(fields) {
  const result = {};
  Object.entries(fields || {}).forEach(([key, value]) => { result[key] = decodeValue(value); });
  return result;
}

function effectFromDocument(document) {
  const effect = Object.assign({ id: String(document.name || '').split('/').pop() }, decodeFields(document.fields || {}));
  if (typeof effect.layers === 'string') {
    try { effect.layers = JSON.parse(effect.layers); } catch { effect.layers = effect.layers.split(',').filter(Boolean); }
  }
  return effect;
}

function validId(id) { return /^[A-Za-z0-9_-]{1,80}$/.test(String(id || '')); }
function hex(value) {
  const v = String(value || '').trim();
  if (!HEX.test(v)) return '';
  return v.toLowerCase();
}
function parseColors(list, fallback) {
  const raw = Array.isArray(list) ? list : String(list || '').split(/[,\s]+/);
  const out = raw.map(hex).filter(Boolean);
  if (!out.length) return fallback.slice();
  while (out.length < 3) out.push(fallback[out.length] || out[out.length - 1]);
  return out.slice(0, 3);
}
function parseLayers(list, fallback) {
  const raw = Array.isArray(list) ? list : String(list || '').split(/[,\s]+/);
  const source = raw.map((x) => String(x || '').trim().toLowerCase()).filter(Boolean);
  const out = [];
  for (const layer of (source.length ? source : fallback)) {
    if (!LAYERS.has(layer)) throw bad(`Unsupported effect layer "${String(layer).slice(0, 24)}"`);
    if (!out.includes(layer)) out.push(layer);
  }
  return out.slice(0, 8);
}
function parseNumber(value, min, max, fallback, label) {
  if (value === undefined || value === null || value === '') return fallback;
  const n = Number(value);
  if (!Number.isFinite(n) || n < min || n > max) throw bad(`${label} must be between ${min} and ${max}`);
  return Math.round(n * 100) / 100;
}
function normalizePreset(value) {
  const key = String(value || '').trim().toLowerCase().replace(/\s+/g, '');
  if (!key) return '';
  const resolved = ALIASES[key] || key;
  return PRESETS[resolved] ? resolved : '';
}

/* Parses the admin's declarative effect script. Accepts JSON, `key=value;`
   lines or a bare preset name. Returns null when no script was supplied. */
function parseScript(body) {
  let raw = body && body.script;
  if (raw && typeof raw === 'object') raw = JSON.stringify(raw);
  raw = String(raw || '').replace(/[\u0000-\u001f]+/g, ' ').trim().slice(0, 2400);
  const spec = {};
  if (raw) {
    if (raw.startsWith('{')) {
      let parsed;
      try { parsed = JSON.parse(raw); } catch { throw bad('Effect script is not valid JSON'); }
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw bad('Effect script must be a JSON object');
      Object.entries(parsed).forEach(([k, v]) => { spec[String(k).toLowerCase()] = v; });
    } else {
      const parts = raw.split(/[;\n]+/).map((x) => x.trim()).filter(Boolean);
      let sawKey = false;
      for (const part of parts) {
        const m = part.match(/^([A-Za-z][A-Za-z0-9_]*)\s*[:=]\s*(.+)$/);
        if (m) { sawKey = true; spec[m[1].toLowerCase()] = m[2].trim(); continue; }
        const preset = normalizePreset(part);
        if (preset) { spec.preset = preset; continue; }
        throw bad(`Unknown effect script statement "${part.slice(0, 32)}"`);
      }
      if (!sawKey && !spec.preset) throw bad('Effect script needs a preset or key=value fields');
    }
  }
  for (const key of Object.keys(spec)) {
    if (!ALLOWED_KEYS.has(key)) throw bad(`Unsupported effect script field "${String(key).slice(0, 24)}"`);
  }
  const hasScript = !!raw;
  const explicitPreset = spec.preset !== undefined ? spec.preset : (body && body.preset);
  let preset = '';
  if (explicitPreset !== undefined && String(explicitPreset).trim() !== '') {
    const cleaned = String(explicitPreset).trim().toLowerCase();
    if (cleaned === 'classic' || cleaned === 'none' || cleaned === 'custom') preset = cleaned;
    else {
      preset = normalizePreset(cleaned);
      if (!preset) throw bad(`Unsupported effect preset "${cleaned.slice(0, 24)}"`);
    }
  }
  if (!preset) {
    if (hasScript) {
      // A script with only colours/layers still needs a renderer preset.
      preset = 'aurora';
    } else {
      preset = 'classic';
    }
  }
  const base = PRESETS[preset] || { colors: ['#6d5ef8', '#e0e7ff', '#22d3ee'], animation: 'shimmer', layers: ['shimmer'] };
  const colors = parseColors(
    spec.colors ?? spec.color ?? [spec.startcolor ?? spec.startColor, spec.highlightcolor ?? spec.highlightColor, spec.endcolor ?? spec.endColor].filter(Boolean),
    parseColors([body && body.startColor, body && body.highlightColor, body && body.endColor], base.colors),
  );
  if (spec.colors !== undefined || spec.color !== undefined) {
    const listed = Array.isArray(spec.colors ?? spec.color)
      ? (spec.colors ?? spec.color)
      : String(spec.colors ?? spec.color).split(/[,\s]+/).filter(Boolean);
    if (listed.some((x) => !hex(x))) throw bad('Effect script colours must be six-digit hex values');
  }
  const layerFallback = PRESETS[preset] ? PRESETS[preset].layers : ['shimmer'];
  const layers = parseLayers(spec.layers !== undefined ? spec.layers : (body && body.layers), layerFallback);
  const animationRaw = String(spec.animation ?? (body && body.animation) ?? base.animation ?? 'shimmer').trim().toLowerCase();
  if (!ANIMATIONS.has(animationRaw)) throw bad(`Unsupported effect animation "${animationRaw.slice(0, 24)}"`);
  const speed = parseNumber(spec.speed ?? (body && body.speed), 0.2, 4, 1, 'Effect speed');
  const intensity = parseNumber(spec.intensity ?? (body && body.intensity), 0.2, 2, 1, 'Effect intensity');
  const style = hasScript || (preset && preset !== 'classic') ? 'script' : 'classic';
  const animation = animationRaw === 'script' ? (base.animation || 'shimmer') : animationRaw;
  return {
    style, preset, colors, layers, animation, speed, intensity,
    script: JSON.stringify({ preset, colors, layers, animation, speed, intensity }),
  };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  if (!rateLimit(req, res, 'profile-effects', 40, 60_000)) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Profile effects service unavailable' });

  try {
    if (req.method === 'GET') {
      const includeInactive = String((req.query && req.query.all) || '') === '1';
      if (includeInactive) await requireAdmin(req, 'content.manage');
      const documents = await firestore.listDocuments('profile_effects', 100, 'createdAt desc');
      const effects = (documents || []).map(effectFromDocument)
        .filter((effect) => includeInactive || effect.active !== false);
      return sendJson(req, res, 200, { success: true, effects });
    }

    const actor = await requireAdmin(req, 'content.manage');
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
      await audit.writeAudit(req, actor, { action: 'effect.set-active', targetType: 'profile_effect', targetId: id, reason: '', before: { active: !body.active }, after: { active: body.active } });
      return sendJson(req, res, 200, { success: true, id, active: body.active });
    }

    if (body.action === 'update-script') {
      const id = String(body.id || '').trim();
      if (!validId(id)) return sendJson(req, res, 400, { success: false, error: 'Valid effect ID required' });
      const current = await firestore.getDocument('profile_effects', id);
      if (!current) return sendJson(req, res, 404, { success: false, error: 'Effect not found' });
      const parsed = parseScript(Object.assign({}, effectFromDocument(current), body, { preset: body.preset !== undefined ? body.preset : undefined }));
      const patch = fieldsFor(parsed, Date.now(), false);
      await firestore.patchDocument('profile_effects', id, patch, Object.keys(patch));
      await audit.writeAudit(req, actor, { action: 'effect.update-script', targetType: 'profile_effect', targetId: id, reason: '', before: null, after: { preset: parsed.preset, animation: parsed.animation } });
      return sendJson(req, res, 200, { success: true, effect: Object.assign({ id }, decodeFields(patch)) });
    }

    if (body.action !== 'create') {
      return sendJson(req, res, 400, { success: false, error: 'Unknown effect action' });
    }

    const name = String(body.name || '').replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, 40);
    if (name.length < 2) return sendJson(req, res, 400, { success: false, error: 'Effect name must be at least 2 characters' });
    const parsed = parseScript(body);
    const id = crypto.randomUUID();
    const now = Date.now();
    const fields = fieldsFor(parsed, now, true);
    Object.assign(fields, { name: { stringValue: name } });
    await firestore.createDocument('profile_effects', id, fields);
    await audit.writeAudit(req, actor, { action: 'effect.create', targetType: 'profile_effect', targetId: id, reason: '', before: null, after: { name } });
    return sendJson(req, res, 200, { success: true, effect: effectFromDocument({ name: `profile_effects/${id}`, fields }) });
  } catch (error) {
    const status = error.status || 500;
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not manage profile effects' : 'Profile effects service unavailable',
    });
  }
};

function fieldsFor(parsed, now, create) {
  const fields = {
    style: { stringValue: parsed.style },
    preset: { stringValue: parsed.preset },
    script: { stringValue: parsed.script },
    startColor: { stringValue: parsed.colors[0] },
    highlightColor: { stringValue: parsed.colors[1] },
    endColor: { stringValue: parsed.colors[2] },
    animation: { stringValue: parsed.animation },
    speed: { doubleValue: parsed.speed },
    intensity: { doubleValue: parsed.intensity },
    layers: { stringValue: JSON.stringify(parsed.layers) },
    updatedAt: { integerValue: String(now) },
  };
  if (create) {
    fields.active = { booleanValue: true };
    fields.createdAt = { integerValue: String(now) };
  }
  return fields;
}

module.exports.parseScript = parseScript;
