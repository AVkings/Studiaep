/* POST /api/admin/deploy-rules  (one-time bootstrap, inert by default)
   Publishes Firestore security rules from the request body (raw rules text)
   via the Firebase Rules Management API, using the Worker's service
   account. Guarded by the RULES_DEPLOY_TOKEN secret: with no such secret
   configured every request is rejected, so this endpoint is dead once the
   bootstrap token is rotated/deleted. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod } = require('../../lib/http');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function safeEqual(a, b) {
  const x = Buffer.from(String(a || ''));
  const y = Buffer.from(String(b || ''));
  if (x.length !== y.length || x.length === 0) return false;
  try { return crypto.timingSafeEqual(x, y); } catch { return false; }
}

async function rulesFetch(token, method, url, body) {
  const res = await fetch(url, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* ignore */ }
  return { status: res.status, ok: res.ok, json, text };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    const configured = String(process.env.RULES_DEPLOY_TOKEN || '');
    const provided = String((req.headers && (req.headers.authorization || req.headers.Authorization)) || '')
      .replace(/^Bearer\s+/i, '');
    if (!configured || !safeEqual(configured, provided)) {
      return sendJson(req, res, 401, { success: false, error: 'Not authorized' });
    }
    if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Service account unavailable' });

    const content = typeof req.body === 'string'
      ? req.body
      : String((req.body && req.body.rules) || '');
    if (!content.includes('rules_version') || content.length < 200) {
      return sendJson(req, res, 400, { success: false, error: 'Rules text required' });
    }

    const account = firestore.credentials();
    const project = String(account.project_id || 'studiki');
    const token = await firestore.accessToken(account, 'https://www.googleapis.com/auth/firebase');
    const base = `https://firebaserules.googleapis.com/v1/projects/${project}`;

    const created = await rulesFetch(token, 'POST', `${base}/rulesets`, {
      source: { files: [{ name: 'firestore.rules', content }] },
    });
    if (!created.ok || !created.json || !created.json.name) {
      return sendJson(req, res, 502, {
        success: false,
        error: 'Ruleset creation failed',
        status: created.status,
        detail: String((created.json && created.json.error && created.json.error.message) || created.text || '').slice(0, 300),
      });
    }
    const rulesetName = created.json.name;

    const listed = await rulesFetch(token, 'GET', `${base}/releases`, null);
    const releases = (listed.json && listed.json.releases) || [];
    const release = releases.find((r) => /firestore/i.test(String(r.name || ''))) || releases[0];
    if (!release || !release.name) {
      return sendJson(req, res, 502, { success: false, error: 'No Firestore release found', ruleset: rulesetName });
    }

    const patched = await rulesFetch(token, 'PATCH', `https://firebaserules.googleapis.com/v1/${release.name}`, {
      release: { name: release.name, rulesetName },
      updateMask: 'rulesetName',
    });
    if (!patched.ok) {
      return sendJson(req, res, 502, {
        success: false,
        error: 'Release update failed',
        status: patched.status,
        ruleset: rulesetName,
        release: release.name,
        detail: String((patched.json && patched.json.error && patched.json.error.message) || patched.text || '').slice(0, 300),
      });
    }

    return sendJson(req, res, 200, { success: true, ruleset: rulesetName, release: release.name });
  } catch (err) {
    return sendJson(req, res, 500, { success: false, error: 'Deploy failed', detail: String(err && err.message || '').slice(0, 300) });
  }
};
