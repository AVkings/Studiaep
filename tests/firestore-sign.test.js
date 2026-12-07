'use strict';

/* The Worker runtime cannot use node:crypto createSign, so lib/firestore-admin
   signs service-account assertions with Web Crypto. This test stubs Google's
   OAuth endpoint and verifies the resulting RS256 JWT against the public key. */
const test = require('node:test');
const assert = require('node:assert');
const crypto = require('node:crypto');

const { publicKey, privateKey } = crypto.generateKeyPairSync('rsa', {
  modulusLength: 2048,
  publicKeyEncoding: { type: 'spki', format: 'pem' },
  privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
});

test('firestore-admin signs OAuth assertions with web crypto', async () => {
  process.env.FIREBASE_STUDIKI_PROJECT_ID = 'studiki';
  process.env.FIREBASE_SERVICE_ACCOUNT_JSON = JSON.stringify({
    client_email: 'svc@studiki.iam.gserviceaccount.com',
    private_key: privateKey,
    project_id: 'studiki',
  });

  const firestore = require('../lib/firestore-admin');
  const realFetch = global.fetch;
  let assertion = '';

  global.fetch = async (url, opts) => {
    const u = String(url);
    if (u.includes('oauth2.googleapis.com/token')) {
      assertion = new URLSearchParams(opts.body).get('assertion');
      return { ok: true, status: 200, json: async () => ({ access_token: 'tok_test', expires_in: 3600 }) };
    }
    if (u.includes('firestore.googleapis.com')) {
      return { ok: true, status: 200, json: async () => ({ name: 'projects/studiki/databases/(default)/documents/users/abc' }) };
    }
    throw new Error('unexpected fetch ' + u);
  };

  try {
    await firestore.getDocument('users', 'abc123');
  } finally {
    global.fetch = realFetch;
  }

  assert.ok(assertion, 'captured an OAuth assertion');
  const [header, claim, signature] = assertion.split('.');
  const verifier = crypto.createVerify('RSA-SHA256');
  verifier.update(`${header}.${claim}`);
  verifier.end();
  assert.ok(verifier.verify(publicKey, Buffer.from(signature, 'base64url')), 'JWT signature verifies');

  const payload = JSON.parse(Buffer.from(claim, 'base64url').toString('utf8'));
  assert.strictEqual(payload.iss, 'svc@studiki.iam.gserviceaccount.com');
  assert.strictEqual(payload.scope, 'https://www.googleapis.com/auth/datastore');
  assert.strictEqual(payload.exp - payload.iat, 3600);
});
