'use strict';

const assert = require('node:assert/strict');
const Module = require('node:module');
const path = require('node:path');
const test = require('node:test');

function loadHandler(mocks) {
  const file = path.resolve(__dirname, '..', 'api/auth/profile-effects.js');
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
  };
}

test('admin can create a custom name effect using validated style values', async () => {
  const created = [];
  const handler = loadHandler({
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async requireAdmin() { return { uid: 'admin_1' }; } },
    '../../lib/firestore-admin': {
      async createDocument(collection, id, fields) { created.push({ collection, id, fields }); },
    },
  });
  const response = {};
  await handler({
    method: 'POST',
    body: {
      action: 'create',
      name: 'Aurora',
      startColor: '#1427b8',
      highlightColor: '#c4f2ff',
      endColor: '#7242d9',
      animation: 'shimmer',
      code: 'alert(1)',
    },
  }, response);

  assert.equal(response.status, 200);
  assert.equal(created.length, 1);
  assert.equal(created[0].collection, 'profile_effects');
  assert.equal(created[0].fields.name.stringValue, 'Aurora');
  assert.equal(created[0].fields.startColor.stringValue, '#1427b8');
  assert.equal(created[0].fields.animation.stringValue, 'shimmer');
  assert.equal(Object.prototype.hasOwnProperty.call(created[0].fields, 'code'), false);
});

test('custom profile effects reject non-preset animations and invalid colours', async () => {
  const created = [];
  const handler = loadHandler({
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async requireAdmin() { return { uid: 'admin_1' }; } },
    '../../lib/firestore-admin': {
      async createDocument(collection, id, fields) { created.push({ collection, id, fields }); },
    },
  });
  const response = {};
  await handler({
    method: 'POST',
    body: {
      action: 'create',
      name: 'Unsafe',
      startColor: 'red; background:url(javascript:alert(1))',
      highlightColor: '#ffffff',
      endColor: '#000000',
      animation: 'custom-code',
    },
  }, response);

  assert.equal(response.status, 400);
  assert.equal(response.body.error, 'Choose valid six-digit hex colours');
  assert.equal(created.length, 0);
});
