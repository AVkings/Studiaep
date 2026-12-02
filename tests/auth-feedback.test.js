'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const Module = require('node:module');
const path = require('node:path');
const test = require('node:test');
const { isPremiumActive } = require('../lib/subscription');

function loadWithMocks(relativePath, mocks) {
  const file = path.resolve(__dirname, '..', relativePath);
  delete require.cache[file];
  const originalLoad = Module._load;
  Module._load = function (request, parent, isMain) {
    if (parent && parent.filename === file && Object.prototype.hasOwnProperty.call(mocks, request)) {
      return mocks[request];
    }
    return originalLoad.call(this, request, parent, isMain);
  };
  try {
    return require(file);
  } finally {
    Module._load = originalLoad;
  }
}

function httpMocks() {
  return {
    sendJson(_req, res, status, body) {
      res.status = status;
      res.body = body;
      return body;
    },
    sendOptions() {},
    requireMethod() { return true; },
    rateLimit() { return true; },
    readJsonBody(req) { return req.body; },
    sanitizeText(value, maxLength) { return String(value || '').trim().slice(0, maxLength); },
  };
}

test('feedback is stored once per authenticated viewer and lesson', async () => {
  const documents = new Map();
  const firestore = {
    async getDocument(collection, id) {
      if (collection === 'users') return { fields: { displayName: { stringValue: 'A Learner' } } };
      return documents.get(`${collection}/${id}`) || null;
    },
    async createDocument(collection, id, fields) {
      documents.set(`${collection}/${id}`, { name: `${collection}/${id}`, fields });
    },
  };
  const handler = loadWithMocks('api/auth/feedback.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async authorize() { return { uid: 'user_123' }; } },
    '../../lib/firestore-admin': firestore,
  });

  const req = {
    method: 'POST',
    body: { action: 'submit', courseId: '176', contentId: '33856', title: 'Lesson', rating: 5, comment: 'Very clear' },
  };
  const first = {};
  await handler(req, first);
  assert.equal(first.status, 200);
  assert.equal(first.body.submitted, true);

  const second = {};
  await handler(req, second);
  assert.equal(second.status, 409);
  assert.equal(documents.size, 1);
});

test('leaderboard profile update cannot change the user name', async () => {
  let patchedFields;
  const handler = loadWithMocks('api/auth/leaderboard.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async authorize() { return { uid: 'user_123' }; }, async requireAdmin() {} },
    '../../lib/firestore-admin': {
      async patchDocument(_collection, _id, fields) { patchedFields = fields; },
    },
  });
  const response = {};
  await handler({
    method: 'POST',
    body: { action: 'update', displayName: 'Changed elsewhere', hidden: true },
  }, response);

  assert.equal(response.status, 200);
  assert.equal(response.body.hidden, true);
  assert.deepEqual(Object.keys(patchedFields).sort(), ['leaderboardHidden', 'updatedAt']);
});

test('feedback deletion uses a valid Firestore document path', async (t) => {
  const originalFetch = global.fetch;
  const originalAccount = process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
  const originalProject = process.env.FIREBASE_STUDIKI_PROJECT_ID;
  const { privateKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
  process.env.FIREBASE_STUDIKI_PROJECT_ID = 'studiki';
  process.env.FIREBASE_SERVICE_ACCOUNT_JSON = JSON.stringify({
    client_email: 'test@example.invalid',
    private_key: privateKey.export({ type: 'pkcs8', format: 'pem' }),
    project_id: 'studiki',
  });

  let deleteUrl = '';
  global.fetch = async (input, init) => {
    const url = String(input);
    if (url === 'https://oauth2.googleapis.com/token') {
      return { ok: true, status: 200, async json() { return { access_token: 'test-token', expires_in: 3600 }; } };
    }
    deleteUrl = url;
    assert.equal(init.method, 'DELETE');
    return { ok: true, status: 200, async json() { return {}; } };
  };
  t.after(() => {
    global.fetch = originalFetch;
    if (originalAccount === undefined) delete process.env.FIREBASE_SERVICE_ACCOUNT_JSON;
    else process.env.FIREBASE_SERVICE_ACCOUNT_JSON = originalAccount;
    if (originalProject === undefined) delete process.env.FIREBASE_STUDIKI_PROJECT_ID;
    else process.env.FIREBASE_STUDIKI_PROJECT_ID = originalProject;
  });

  const firestore = require('../lib/firestore-admin');
  await firestore.deleteDocument('feedback', 'feedback_123');
  assert.match(new URL(deleteUrl).pathname, /\/documents\/feedback\/feedback_123$/);
});

test('app presence is linked to the authenticated user and includes first-seen time', async () => {
  let path;
  let fields;
  const handler = loadWithMocks('api/auth/app-presence.js', {
    '../../lib/http': Object.assign(httpMocks(), {
      readJsonBody(req) { return req.body; },
      sanitizeText(value, maxLength) { return String(value || '').trim().slice(0, maxLength); },
    }),
    '../../lib/verify': {
      async authorize() { return { uid: 'user_123', via: 'google' }; },
      async requireAdmin() {},
    },
    '../../lib/site-gate': { hasAppKey() { return true; } },
    '../../lib/firestore-admin': {
      async getDocument(collection) {
        if (collection === 'users') {
          return { fields: { displayName: { stringValue: 'A Learner' }, email: { stringValue: 'learner@example.test' } } };
        }
        return null;
      },
      async patchDocument(collection, id, newFields) {
        path = `${collection}/${id}`;
        fields = newFields;
      },
    },
  });
  const response = {};
  await handler({
    method: 'POST',
    headers: {},
    body: { appVersion: '1.14', uid: 'attacker', displayName: 'Forged name' },
  }, response);

  assert.equal(response.status, 200);
  assert.equal(path, 'app_presence/user_123');
  assert.equal(fields.displayName.stringValue, 'A Learner');
  assert.equal(fields.appVersion.stringValue, '1.14');
  assert.ok(Number(fields.firstSeenAt.integerValue) > 0);
  assert.ok(Number(fields.lastSeenAt.integerValue) >= Number(fields.firstSeenAt.integerValue));
});

test('app presence listing requires admin authorization', async () => {
  let queried = false;
  const handler = loadWithMocks('api/auth/app-presence.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': {
      async authorize() { return { uid: 'user_123' }; },
      async requireAdmin() { throw Object.assign(new Error('Admin access required'), { status: 403 }); },
    },
    '../../lib/site-gate': { hasAppKey() { return false; } },
    '../../lib/firestore-admin': {
      async listDocuments() { queried = true; return []; },
    },
  });
  const response = {};
  await handler({ method: 'GET', headers: {}, query: {} }, response);

  assert.equal(response.status, 403);
  assert.equal(queried, false);
});

test('premium access requires an active, unexpired subscription', () => {
  const now = 1_800_000_000_000;
  assert.equal(isPremiumActive({ subscription: { active: true, expiry: now + 60_000 } }, now), true);
  assert.equal(isPremiumActive({ subscription: { active: false, expiry: now + 60_000 } }, now), false);
  assert.equal(isPremiumActive({ subscription: { active: true, expiry: now - 1 } }, now), false);
  assert.equal(isPremiumActive({ subscription: { active: true, expiry: 1_800_000_060 } }, now), true);
  assert.equal(isPremiumActive({ subscription: { active: true, expiry: new Date(now + 60_000).toISOString() } }, now), true);
  assert.equal(isPremiumActive({ subscription: { active: true, expiry: 'not-a-date' } }, now), false);
  assert.equal(isPremiumActive({ role: 'admin', subscription: { active: false } }, now), true);
});

test('admin subscription revocation clears premium profile styles', async () => {
  let patched;
  const handler = loadWithMocks('api/auth/subscription-admin.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': {
      async requireAdmin() { return { uid: 'admin_1', email: 'admin@example.test' }; },
    },
    '../../lib/firestore-admin': {
      async getDocument() {
        return {
          fields: {
            role: { stringValue: 'user' },
            subscription: {
              mapValue: {
                fields: {
                  active: { booleanValue: true },
                  plan: { stringValue: 'monthly' },
                  expiry: { integerValue: String(Date.now() + 60_000) },
                },
              },
            },
            profileEffect: { stringValue: 'gold' },
            nameColor: { stringValue: '#c5a24a' },
          },
        };
      },
      async patchDocument(collection, id, fields, updateMask) {
        patched = { collection, id, fields, updateMask };
      },
    },
  });
  const response = {};
  await handler({ method: 'POST', body: { uid: 'learner_1', plan: '__revoke__' } }, response);

  assert.equal(response.status, 200);
  assert.equal(patched.collection, 'users');
  assert.equal(patched.id, 'learner_1');
  assert.equal(patched.fields.subscription.mapValue.fields.active.booleanValue, false);
  assert.equal(patched.fields.profileFont.stringValue, 'default');
  assert.equal(patched.fields.profileEffect.stringValue, 'none');
  assert.equal(patched.fields.nameColor.stringValue, '');
  assert.equal(patched.fields.tickColor.stringValue, '');
});

test('expired or revoked users cannot retain stored profile styles through customize', async () => {
  let patched;
  const handler = loadWithMocks('api/auth/customize.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async authorize() { return { uid: 'learner_1' }; } },
    '../../lib/firestore-admin': {
      async getDocument() {
        return {
          fields: {
            role: { stringValue: 'user' },
            subscription: {
              mapValue: {
                fields: {
                  active: { booleanValue: false },
                  plan: { stringValue: 'monthly' },
                  expiry: { integerValue: String(Date.now() + 60_000) },
                },
              },
            },
            profileEffect: { stringValue: 'gold' },
          },
        };
      },
      async patchDocument(_collection, _id, fields) { patched = fields; },
    },
  });
  const response = {};
  await handler({ method: 'POST', body: { profileEffect: 'rose' } }, response);

  assert.equal(response.status, 403);
  assert.equal(patched.profileFont.stringValue, 'default');
  assert.equal(patched.profileEffect.stringValue, 'none');
});
