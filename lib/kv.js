/* Small KV helper shared by Cloudflare Worker handlers.
   The Worker sets globalThis.__SK_ENV__ to its bindings; in a plain Node /
   Vercel runtime there is no KV binding so helpers fail soft (null). */
'use strict';

function env() {
  try { return globalThis.__SK_ENV__ || {}; } catch { return {}; }
}

function kv(name) {
  const e = env();
  const binding = e[name || 'AI_STATE'];
  return binding && typeof binding.get === 'function' ? binding : null;
}

async function getJson(key, name) {
  const store = kv(name);
  if (!store) return null;
  try {
    const value = await store.get(key, { type: 'json' });
    return value == null ? null : value;
  } catch {
    return null;
  }
}

async function putJson(key, value, opts) {
  const store = kv(opts && opts.binding);
  if (!store) return false;
  try {
    const ttl = Number(opts && opts.ttl);
    const options = Number.isFinite(ttl) && ttl > 0 ? { expirationTtl: Math.max(60, Math.round(ttl)) } : {};
    await store.put(key, JSON.stringify(value), options);
    return true;
  } catch {
    return false;
  }
}

async function deleteKey(key, name) {
  const store = kv(name);
  if (!store) return false;
  try { await store.delete(key); return true; } catch { return false; }
}

async function listKeys(prefix, name) {
  const store = kv(name);
  if (!store || typeof store.list !== 'function') return [];
  const out = [];
  let cursor = '';
  try {
    for (let i = 0; i < 20; i++) {
      const page = await store.list({ prefix, cursor, limit: 1000 });
      for (const key of (page && page.keys) || []) out.push(key.name);
      if (!page || page.list_complete || !page.cursor) break;
      cursor = page.cursor;
    }
  } catch { /* return what we have */ }
  return out;
}

module.exports = { env, kv, getJson, putJson, deleteKey, listKeys };
