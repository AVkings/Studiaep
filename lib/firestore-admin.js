'use strict';

const crypto = require('crypto');

// ---- Token cache ----
// Note: Vercel serverless functions may run in parallel, so a simple in-memory
// cache is per-instance, not global. We keep the expiry check to avoid
// re-minting on every call within the same warm instance. Tokens are cached per
// OAuth scope (Firestore vs Firebase Cloud Messaging).
const tokenCache = new Map();

function credentials() {
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  if (!raw) {
    throw Object.assign(new Error('Firebase server access is not configured (FIREBASE_SERVICE_ACCOUNT_JSON missing)'), { status: 503 });
  }
  let account;
  try {
    account = JSON.parse(raw);
  } catch {
    throw Object.assign(new Error('Firebase server access is misconfigured (invalid JSON)'), { status: 503 });
  }
  const expectedProject = process.env.FIREBASE_STUDIKI_PROJECT_ID || 'studiki';
  if (!account.client_email || !account.private_key || account.project_id !== expectedProject) {
    throw Object.assign(new Error('Firebase server access is misconfigured (missing fields or wrong project)'), { status: 503 });
  }
  return account;
}

function base64url(value) {
  return Buffer.from(value).toString('base64url');
}

/* RS256 JWT signing. Cloudflare Workers' node:crypto polyfill does not
   implement createSign, so prefer Web Crypto (available in Workers and modern
   Node) and fall back to createSign only on older Node runtimes. */
async function rsaSign(unsigned, privateKeyPem) {
  const pem = String(privateKeyPem || '').replace(/\\n/g, '\n');
  let subtle = null;
  try { subtle = (typeof crypto !== 'undefined' && crypto.subtle) || null; } catch { subtle = null; }
  if (!subtle) {
    try { subtle = require('crypto').webcrypto && require('crypto').webcrypto.subtle; } catch { subtle = null; }
  }
  if (!subtle) {
    const signer = crypto.createSign('RSA-SHA256');
    signer.update(unsigned);
    signer.end();
    return signer.sign(pem, 'base64url');
  }
  const body = pem
    .replace(/-----BEGIN [A-Z ]*PRIVATE KEY-----/, '')
    .replace(/-----END [A-Z ]*PRIVATE KEY-----/, '')
    .replace(/\s+/g, '');
  const der = Buffer.from(body, 'base64');
  const key = await subtle.importKey(
    'pkcs8',
    der,
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const signature = await subtle.sign(
    'RSASSA-PKCS1-v1_5',
    key,
    new TextEncoder().encode(unsigned)
  );
  return Buffer.from(new Uint8Array(signature)).toString('base64url');
}

async function accessToken(account, scope = 'https://www.googleapis.com/auth/datastore') {
  const cacheKey = String(scope);
  const cached = tokenCache.get(cacheKey);
  if (cached && cached.expiresAt > Date.now() + 60_000) return cached.value;

  const now = Math.floor(Date.now() / 1000);
  const header = base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = base64url(JSON.stringify({
    iss: account.client_email,
    scope,
    aud: 'https://oauth2.googleapis.com/token',
    iat: now,
    exp: now + 3600,
  }));
  const unsigned = `${header}.${claim}`;
  const signature = await rsaSign(unsigned, account.private_key);
  const assertion = `${unsigned}.${signature}`;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
        assertion,
      }),
      signal: controller.signal,
    });
    const result = await response.json().catch(() => null);
    if (!response.ok || !result || !result.access_token) {
      throw Object.assign(new Error('Firebase server authorization failed'), { status: 503 });
    }
    tokenCache.set(cacheKey, {
      value: result.access_token,
      expiresAt: Date.now() + Number(result.expires_in || 3600) * 1000,
    });
    return result.access_token;
  } catch (error) {
    if (error && error.status) throw error;
    throw Object.assign(new Error('Firebase server authorization failed'), { status: 503 });
  } finally {
    clearTimeout(timer);
  }
}

function documentUrl(path, account) {
  const parts = String(path || '').split('/');
  if ((parts.length !== 2 && parts.length !== 4) || parts.some((part) => !/^[A-Za-z0-9_-]+$/.test(part))) {
    throw Object.assign(new Error('Invalid document path'), { status: 400 });
  }
  return `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(account.project_id)}/databases/(default)/documents/${parts.map(encodeURIComponent).join('/')}`;
}

async function firestoreRequest(url, method, body, updateMask, expectedUpdateTime) {
  const account = credentials();
  const token = await accessToken(account);
  const target = new URL(url);
  (updateMask || []).forEach((field) => target.searchParams.append('updateMask.fieldPaths', field));
  if (expectedUpdateTime) target.searchParams.set('currentDocument.updateTime', expectedUpdateTime);

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch(target, {
      method,
      headers: {
        Authorization: `Bearer ${token}`,
        Accept: 'application/json',
        ...(body ? { 'Content-Type': 'application/json' } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    });
    if (response.status === 404) return null;
    const result = await response.json().catch(() => null);
    if (!response.ok) {
      throw Object.assign(new Error('Firebase document request failed'), {
        status: response.status === 409 ? 409 : 503,
      });
    }
    return result;
  } catch (error) {
    if (error && error.status) throw error;
    throw Object.assign(new Error('Firebase document request failed'), { status: 503 });
  } finally {
    clearTimeout(timer);
  }
}

async function getDocument(collection, id) {
  const account = credentials();
  return firestoreRequest(documentUrl(`${collection}/${id}`, account), 'GET');
}

async function createDocument(collection, id, fields) {
  return createDocumentPath(collection, id, fields);
}

async function createDocumentPath(collectionPath, id, fields) {
  const parts = String(collectionPath || '').split('/');
  if ((parts.length !== 1 && parts.length !== 3) ||
      parts.some((part) => !/^[A-Za-z0-9_-]+$/.test(part)) ||
      !/^[A-Za-z0-9_-]+$/.test(id)) {
    throw Object.assign(new Error('Invalid document path'), { status: 400 });
  }
  const account = credentials();
  const url = new URL(`https://firestore.googleapis.com/v1/projects/${encodeURIComponent(account.project_id)}/databases/(default)/documents/${parts.map(encodeURIComponent).join('/')}`);
  url.searchParams.set('documentId', id);
  return firestoreRequest(url.toString(), 'POST', { fields });
}

async function patchDocument(collection, id, fields, updateMask, expectedUpdateTime) {
  const account = credentials();
  return firestoreRequest(
    documentUrl(`${collection}/${id}`, account),
    'PATCH',
    { fields },
    updateMask,
    expectedUpdateTime
  );
}

async function getDocumentPath(path) {
  const account = credentials();
  return firestoreRequest(documentUrl(path, account), 'GET');
}

async function patchDocumentPath(path, fields, updateMask) {
  const account = credentials();
  return firestoreRequest(documentUrl(path, account), 'PATCH', { fields }, updateMask);
}

async function listDocumentPage(path, pageSize, orderBy, pageToken) {
  const parts = String(path || '').split('/');
  if ((parts.length !== 1 && parts.length !== 3) || parts.some((part) => !/^[A-Za-z0-9_-]+$/.test(part))) {
    throw Object.assign(new Error('Invalid collection path'), { status: 400 });
  }
  const account = credentials();
  const url = new URL(`https://firestore.googleapis.com/v1/projects/${encodeURIComponent(account.project_id)}/databases/(default)/documents/${parts.map(encodeURIComponent).join('/')}`);
  url.searchParams.set('pageSize', String(Math.max(1, Math.min(1000, Number(pageSize) || 30))));
  if (orderBy) url.searchParams.set('orderBy', orderBy);
  if (pageToken) url.searchParams.set('pageToken', pageToken);

  const token = await accessToken(account);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch(url, {
      headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
      signal: controller.signal,
    });
    if (!response.ok) throw Object.assign(new Error('Firebase document request failed'), { status: 503 });
    const result = await response.json().catch(() => null);
    return {
      documents: result && Array.isArray(result.documents) ? result.documents : [],
      nextPageToken: result && result.nextPageToken ? String(result.nextPageToken) : '',
    };
  } catch (error) {
    if (error && error.status) throw error;
    throw Object.assign(new Error('Firebase document request failed'), { status: 503 });
  } finally {
    clearTimeout(timer);
  }
}

async function listDocuments(path, pageSize, orderBy) {
  const result = await listDocumentPage(path, pageSize, orderBy);
  return result.documents;
}

async function listAllDocuments(path, maxDocuments, orderBy) {
  const limit = Math.max(1, Math.min(10000, Number(maxDocuments) || 10000));
  const documents = [];
  let pageToken = '';
  do {
    const remaining = limit - documents.length;
    const page = await listDocumentPage(path, Math.min(1000, remaining), orderBy, pageToken);
    documents.push(...page.documents);
    pageToken = page.nextPageToken;
  } while (pageToken && documents.length < limit);
  if (pageToken) {
    throw Object.assign(new Error('Too many custom items to delete in one request'), { status: 413 });
  }
  return documents;
}

async function deleteDocumentPath(path) {
  const parts = String(path || '').split('/');
  if ((parts.length !== 2 && parts.length !== 4) || parts.some((part) => !/^[A-Za-z0-9_-]+$/.test(part))) {
    throw Object.assign(new Error('Invalid document path'), { status: 400 });
  }
  const account = credentials();
  const url = documentUrl(path, account);
  const token = await accessToken(account);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const response = await fetch(url, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}`, Accept: 'application/json' },
      signal: controller.signal,
    });
    if (!response.ok && response.status !== 404) {
      throw Object.assign(new Error('Firebase delete failed'), { status: 503 });
    }
    return true;
  } catch (error) {
    if (error && error.status) throw error;
    throw Object.assign(new Error('Firebase delete failed'), { status: 503 });
  } finally {
    clearTimeout(timer);
  }
}

async function deleteDocument(collection, id) {
  return deleteDocumentPath(`${collection}/${id}`);
}

/* Mint a Firebase Auth custom token for a backend-signed user. Custom tokens
   are RS256 JWTs signed by the service-account private key; no OAuth exchange
   is required. The app redeems this at
   identitytoolkit.googleapis.com/v1/accounts:signInWithCustomToken so Firebase
   Auth (and Firestore security rules) share one identity with the website. */
async function mintCustomToken(uid, extraClaims) {
  const cleanUid = String(uid || '').trim();
  if (!/^[A-Za-z0-9_.-]{1,128}$/.test(cleanUid)) {
    throw Object.assign(new Error('Invalid user id'), { status: 400 });
  }
  const account = credentials();
  const now = Math.floor(Date.now() / 1000);
  const header = base64url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const payload = {
    iss: account.client_email,
    sub: account.client_email,
    aud: 'https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit',
    iat: now,
    exp: now + 3600,
    uid: cleanUid,
  };
  if (extraClaims && typeof extraClaims === 'object') payload.claims = extraClaims;
  const unsigned = `${header}.${base64url(JSON.stringify(payload))}`;
  const signature = await rsaSign(unsigned, account.private_key);
  return `${unsigned}.${signature}`;
}

module.exports = {
  credentials,
  accessToken,
  mintCustomToken,
  getDocument,
  getDocumentPath,
  listDocuments,
  listAllDocuments,
  createDocument,
  createDocumentPath,
  patchDocument,
  patchDocumentPath,
  deleteDocument,
  deleteDocumentPath,
};