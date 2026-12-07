'use strict';

const assert = require('node:assert/strict');
const Module = require('node:module');
const path = require('node:path');
const test = require('node:test');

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
  };
}

function firestoreFields(values) {
  const fields = {};
  Object.entries(values).forEach(([key, value]) => {
    if (typeof value === 'boolean') fields[key] = { booleanValue: value };
    else if (typeof value === 'number') fields[key] = { integerValue: String(value) };
    else fields[key] = { stringValue: String(value) };
  });
  return fields;
}

function customAdminHandler(created) {
  return loadWithMocks('api/courses/custom-admin.js', {
    '../../lib/http': httpMocks(),
    '../../lib/verify': { async authorize() { return { uid: 'admin_1' }; } },
    '../../lib/firestore-admin': {
      async getDocument(collection, id) {
        if (collection === 'users') return { fields: { role: { stringValue: 'admin' } } };
        if (collection === 'custom_content' && id === 'folder_1') {
          return { fields: firestoreFields({ kind: 'folder', courseId: '264' }) };
        }
        return null;
      },
      async createDocument(collection, id, fields) {
        created.push({ collection, id, fields });
      },
    },
  });
}

test('admin can publish a PDF link inside a custom course folder', async () => {
  const created = [];
  const handler = customAdminHandler(created);
  const response = {};
  await handler({
    method: 'POST',
    body: {
      action: 'create',
      courseId: '264',
      title: 'Social Science Notes',
      contentType: 'pdf',
      contentUrl: 'https://files.example.test/notes.pdf?token=short-lived',
      sourceType: 'pdf',
      parentId: 'folder_1',
    },
  }, response);

  assert.equal(response.status, 200);
  assert.equal(created.length, 1);
  const fields = created[0].fields;
  assert.equal(fields.contentType.stringValue, 'pdf');
  assert.equal(fields.fileType.integerValue, '1');
  assert.equal(fields.pdfUrl.stringValue, 'https://files.example.test/notes.pdf?token=short-lived');
  assert.equal(fields.kind.stringValue, 'pdf');
  assert.equal(fields.isLive.booleanValue, false);
  assert.equal(fields.parentId.stringValue, 'folder_1');
});

test('admin custom PDF links must use HTTPS', async () => {
  const created = [];
  const handler = customAdminHandler(created);
  const response = {};
  await handler({
    method: 'POST',
    body: {
      action: 'create',
      courseId: '264',
      title: 'Notes',
      contentType: 'pdf',
      contentUrl: 'http://files.example.test/notes.pdf',
    },
  }, response);

  assert.equal(response.status, 400);
  assert.equal(response.body.error, 'Use a valid HTTPS URL');
  assert.equal(created.length, 0);
});

test('custom course root accepts parent 0 and reports nested PDF counts', async () => {
  const docs = [
    { name: 'custom_content/folder_1', fields: firestoreFields({ courseId: '264', title: 'Notes', kind: 'folder', parentId: '', createdAt: 1 }) },
    { name: 'custom_content/pdf_1', fields: firestoreFields({ courseId: '264', title: 'PDF', kind: 'pdf', contentType: 'pdf', contentUrl: 'https://files.example.test/a.pdf', parentId: 'folder_1', createdAt: 2 }) },
    { name: 'custom_content/video_1', fields: firestoreFields({ courseId: '264', title: 'Video', kind: 'video', contentType: 'video', contentUrl: 'https://files.example.test/a.mp4', parentId: 'folder_1', createdAt: 3 }) },
  ];
  const handler = loadWithMocks('api/courses/custom.js', {
    '../../lib/http': httpMocks(),
    '../../lib/firestore-admin': {
      async listDocuments() { return docs; },
    },
  });
  const response = {};
  await handler({ method: 'GET', query: { course: '264', parent: '0' } }, response);

  assert.equal(response.status, 200);
  assert.equal(response.body.lessons.length, 1);
  assert.deepEqual(response.body.lessons[0].content_counts, { video: 1, pdf: 1 });
});

test('legacy custom PDF lessons are normalized before the player receives them', async () => {
  const handler = loadWithMocks('api/courses/custom.js', {
    '../../lib/http': httpMocks(),
    '../../lib/firestore-admin': {
      async getDocument() {
        return {
          fields: firestoreFields({
            courseId: '264',
            title: 'Archived notes',
            kind: 'video',
            videoUrl: 'https://files.example.test/archive.pdf?token=abc',
            active: true,
          }),
        };
      },
    },
  });
  const response = {};
  await handler({ method: 'GET', query: { id: 'legacy_pdf' } }, response);

  assert.equal(response.status, 200);
  assert.equal(response.body.lesson.contentType, 'pdf');
  assert.equal(response.body.lesson.fileType, 1);
  assert.equal(response.body.lesson.pdfUrl, 'https://files.example.test/archive.pdf?token=abc');
});
