'use strict';

/* Partner auth primitives: token signing, media tickets, host rules, allowlist. */
const test = require('node:test');
const assert = require('node:assert');

process.env.SESSION_SECRET = process.env.SESSION_SECRET || 'test-secret';

const partner = require('../lib/partner');

function sampleClient() {
  return {
    clientId: 'skc_0123456789abcdef',
    tokenVersion: 3,
    hosts: ['partner.com'],
    status: 'active',
    quota: 20000,
    contentAllowlist: [],
  };
}

test('mints and parses a partner token bound to client, user, host and version', () => {
  const token = partner.mintToken(sampleClient(), 'abc123uid', 'partner.com');
  const parsed = partner.parseToken(token);
  assert.ok(parsed);
  assert.strictEqual(parsed.clientId, 'skc_0123456789abcdef');
  assert.strictEqual(parsed.uid, 'abc123uid');
  assert.strictEqual(parsed.host, 'partner.com');
  assert.strictEqual(parsed.version, 3);
});

test('rejects tampered partner tokens', () => {
  const token = partner.mintToken(sampleClient(), 'abc123uid', 'partner.com');
  const tampered = token.slice(0, -2) + (token.endsWith('aa') ? 'bb' : 'aa');
  assert.strictEqual(partner.parseToken(tampered), null);
});

test('media tickets are scoped to course and content', () => {
  const ticket = partner.mintMediaTicket(sampleClient(), 'abc123uid', '123', '456');
  const ok = partner.verifyMediaTicket(ticket, { courseId: '123', contentId: '456' });
  assert.ok(ok);
  assert.strictEqual(ok.uid, 'abc123uid');
  assert.strictEqual(partner.verifyMediaTicket(ticket, { courseId: '123', contentId: '999' }), null);
});

test('host matching is exact, allows localhost only for testing', () => {
  const client = sampleClient();
  assert.strictEqual(partner.hostAllowed(client, 'partner.com'), true);
  assert.strictEqual(partner.hostAllowed(client, 'www.partner.com'), false);
  assert.strictEqual(partner.hostAllowed(client, 'localhost:5173'), true);
  assert.strictEqual(partner.hostAllowed(client, '127.0.0.1:3000'), true);
});

test('empty allowlist serves the whole catalogue; otherwise only listed batches', () => {
  const client = sampleClient();
  assert.strictEqual(partner.contentAllowed(client, '999'), true);
  client.contentAllowlist = ['123'];
  assert.strictEqual(partner.contentAllowed(client, '123'), true);
  assert.strictEqual(partner.contentAllowed(client, '999'), false);
});
