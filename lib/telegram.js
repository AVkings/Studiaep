/* Telegram account linking (CommonJS, no deps).
   A signed-in learner mints a short random token; the bot redeems it after
   the learner proves group membership. Tokens are single-use, expire in
   15 minutes, and are stored in Firestore so they survive serverless cold
   starts.

   IMMUNITY (no fooling / no cross-account hijack):
   - token: 256-bit random, single-use, 15-min TTL, bound to the issuing uid;
   - redeemer identity comes ONLY from Telegram `from.id`, never the client;
   - group membership is verified by the bot AND re-verified server-side
     against the Telegram Bot API when TELEGRAM_BOT_TOKEN is set;
   - BIDIRECTIONAL UNIQUENESS: one StudiKitEZ account <-> one Telegram id.
     `telegram_users/{tgId}` reverse map is service-account only; a second
     account (e.g. another user sharing the same number/Telegram) cannot
     "verify" onto an already-linked identity; re-link requires /signout;
   - /signout (/unlink) removes the link from BOTH sides. */
'use strict';

const crypto = require('crypto');
let firestore = null;
try { firestore = require('./firestore-admin'); } catch (e) { firestore = null; }

const TTL_MS = 15 * 60 * 1000;

function enabled() {
  return !!(firestore && typeof firestore.createDocument === 'function');
}

function randomToken() {
  /* 32 random bytes -> 43 base64url chars (fits Telegram's 64-char start param
     together with the "skv1_" prefix). */
  return crypto.randomBytes(32).toString('base64url');
}

function asLong(value) {
  const n = Number(value);
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 0;
}

function fieldString(fields, key) {
  const f = fields && fields[key];
  if (!f) return '';
  if (typeof f.stringValue === 'string') return f.stringValue;
  if (typeof f.integerValue === 'number') return String(f.integerValue);
  if (typeof f.integerValue === 'string') return f.integerValue;
  if (f.booleanValue !== undefined) return String(f.booleanValue);
  return '';
}

function encStr(s) { return { stringValue: String(s) }; }

async function createLink(uid) {
  if (!enabled()) {
    throw Object.assign(new Error('Telegram linking is not configured (FIREBASE_SERVICE_ACCOUNT_JSON missing)'), { status: 503 });
  }
  const cleanUid = String(uid || '').slice(0, 128);
  if (!cleanUid) throw Object.assign(new Error('Missing user'), { status: 400 });
  const token = randomToken();
  const now = Date.now();
  const expiresAt = now + TTL_MS;
  await firestore.createDocument('telegram_links', token, {
    uid: { stringValue: cleanUid },
    createdAt: { integerValue: String(now) },
    expiresAt: { integerValue: String(expiresAt) },
    used: { booleanValue: false },
  });
  return { token, expiresAt };
}

/* ---------------- Telegram membership re-verification ---------------- */
const MEMBER_STATES = ['creator', 'administrator', 'member', 'restricted'];

async function verifyGroupMember(tgId) {
  const token = String(process.env.TELEGRAM_BOT_TOKEN || '');
  if (!token) return null; // can't check server-side; trust bot layer
  const groupId = String(process.env.TELEGRAM_GROUP_ID || '@studikitesz');
  const userId = String(tgId || '');
  if (!/^\d{4,20}$/.test(userId)) return false;
  try {
    const url = `https://api.telegram.org/bot${token}/getChatMember?chat_id=${encodeURIComponent(groupId)}&user_id=${encodeURIComponent(userId)}`;
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 8000);
    try {
      const res = await fetch(url, { signal: controller.signal });
      const j = await res.json().catch(() => null);
      if (!res.ok || !j || j.ok !== true || !j.result) return false;
      const m = j.result;
      const status = m.status || '';
      const present = m.is_member !== false;
      return present && MEMBER_STATES.indexOf(status) >= 0;
    } finally { clearTimeout(timer); }
  } catch { return false; }
}

async function redeemLink(token, telegram) {
  if (!enabled()) {
    throw Object.assign(new Error('Telegram linking is not configured'), { status: 503 });
  }
  const clean = String(token || '');
  if (!/^[A-Za-z0-9_-]{43}$/.test(clean)) {
    throw Object.assign(new Error('Invalid verification token'), { status: 400 });
  }
  const doc = await firestore.getDocument('telegram_links', clean);
  if (!doc) throw Object.assign(new Error('This verification link has expired'), { status: 404 });
  const fields = doc.fields || {};
  const used = String(fieldString(fields, 'used')) === 'true';
  if (used) throw Object.assign(new Error('This verification link has already been used'), { status: 403 });
  const expiresAt = asLong(fieldString(fields, 'expiresAt'));
  if (expiresAt && Date.now() > expiresAt) {
    throw Object.assign(new Error('This verification link has expired'), { status: 410 });
  }
  const uid = fieldString(fields, 'uid');
  if (!uid) throw Object.assign(new Error('This verification link is invalid'), { status: 404 });

  /* Redeemer identity comes ONLY from Telegram `from.id`. */
  const tgId = String(telegram && telegram.id || '');
  if (!/^\d{4,20}$/.test(tgId)) throw Object.assign(new Error('Invalid Telegram account'), { status: 400 });
  const username = String((telegram && telegram.username) || '').replace(/[^A-Za-z0-9_]/g, '').slice(0, 32);
  const firstName = String((telegram && telegram.firstName) || '').slice(0, 64);

  /* Server-side group-membership re-verification (defense in depth). */
  const member = await verifyGroupMember(tgId);
  if (member === false) {
    throw Object.assign(new Error('Join the community group first, then verify'), { status: 403 });
  }

  /* Single-use: claim the token first so two concurrent redeems can't both win. */
  const now = Date.now();
  await firestore.patchDocument('telegram_links', clean, {
    used: { booleanValue: true },
    usedAt: { integerValue: String(now) },
    telegramId: { stringValue: tgId },
  }, ['used', 'usedAt', 'telegramId']);

  /* ---- Bidirectional uniqueness: a Telegram id maps to exactly ONE uid ---- */
  const reverseRef = `telegram_users/${tgId}`;
  const existingReverse = await firestore.getDocument('telegram_users', tgId).catch(() => null);
  const existingUid = existingReverse ? fieldString(existingReverse.fields || {}, 'uid') : '';
  if (existingUid && existingUid !== uid) {
    // Roll back token claim so it isn't burned, then reject.
    await firestore.patchDocument('telegram_links', clean, { used: { booleanValue: false } }, ['used']).catch(() => {});
    throw Object.assign(
      new Error('This Telegram account is already linked to another StudiKitEZ account. Use /signout there first.'),
      { status: 403 });
  }

  /* If this uid was linked to a DIFFERENT Telegram id, release the old reverse. */
  const userDoc = await firestore.getDocument('users', uid).catch(() => null);
  const prevTg = userDoc ? fieldString(userDoc.fields || {}, 'telegramId') : '';
  if (prevTg && prevTg !== tgId) {
    await firestore.deleteDocument('telegram_users', prevTg).catch(() => {});
  }

  /* Reverse map (service-account only). */
  try {
    await firestore.patchDocument('telegram_users', tgId, {
      uid: encStr(uid),
      telegramId: encStr(tgId),
      username: encStr(username),
      firstName: encStr(firstName),
      linkedAt: { integerValue: String(now) },
      telegramVerified: { booleanValue: true },
    }, ['uid', 'telegramId', 'username', 'firstName', 'linkedAt', 'telegramVerified']);
  } catch (e) {
    /* If a racing redeem created it first, verify ownership. */
    const again = await firestore.getDocument('telegram_users', tgId).catch(() => null);
    const ownerNow = again ? fieldString(again.fields || {}, 'uid') : '';
    if (ownerNow && ownerNow !== uid) {
      throw Object.assign(new Error('This Telegram account is already linked to another StudiKitEZ account.'), { status: 403 });
    }
  }

  await firestore.patchDocument('users', uid, {
    telegramVerified: { booleanValue: true },
    telegramId: { stringValue: tgId },
    telegramUsername: { stringValue: username },
    telegramFirstName: { stringValue: firstName },
    telegramLinkedAt: { integerValue: String(now) },
    telegram: {
      mapValue: {
        fields: {
          id: { stringValue: tgId },
          username: { stringValue: username },
          firstName: { stringValue: firstName },
          linkedAt: { integerValue: String(now) },
        },
      },
    },
  }, ['telegramVerified', 'telegramId', 'telegramUsername', 'telegramFirstName', 'telegramLinkedAt', 'telegram']);

  return { uid, telegramId: tgId };
}

/* ---------------- /signout : opt out of telegram verification ---------------- */
async function unlink(tgId) {
  if (!enabled()) throw Object.assign(new Error('Telegram linking is not configured'), { status: 503 });
  const id = String(tgId || '');
  if (!/^\d{4,20}$/.test(id)) throw Object.assign(new Error('Invalid Telegram account'), { status: 400 });

  const reverse = await firestore.getDocument('telegram_users', id).catch(() => null);
  const uid = reverse ? fieldString(reverse.fields || {}, 'uid') : '';
  const alsoUid = uid;

  // Find a uid that points at this telegram id even if reverse map is missing.
  let targetUid = alsoUid;
  if (!targetUid) {
    // best-effort scan (small community); reverse map is authoritative normally.
    try {
      const docs = await firestore.listDocuments('users', 50, null);
      const hit = docs.find((d) => fieldString(d.fields || {}, 'telegramId') === id);
      if (hit) targetUid = String(hit.name || '').split('/').pop();
    } catch {}
  }

  await firestore.deleteDocument('telegram_users', id).catch(() => {});
  if (targetUid) {
    await firestore.patchDocument('users', targetUid, {
      telegramVerified: { booleanValue: false },
      telegramId: { stringValue: '' },
      telegramUsername: { stringValue: '' },
      telegramFirstName: { stringValue: '' },
      telegramLinkedAt: { integerValue: '0' },
      telegram: { nullValue: null },
    }, ['telegramVerified', 'telegramId', 'telegramUsername', 'telegramFirstName', 'telegramLinkedAt', 'telegram']).catch(() => {});
  }
  return { unlinked: true, uid: targetUid || null, telegramId: id };
}

/* /me : who is this Telegram user + which StudiKitEZ account is linked. */
async function whoami(tgId) {
  if (!enabled()) return { linked: false, telegramId: String(tgId || '') };
  const id = String(tgId || '');
  const reverse = await firestore.getDocument('telegram_users', id).catch(() => null);
  const uid = reverse ? fieldString(reverse.fields || {}, 'uid') : '';
  let account = null;
  if (uid) {
    const user = await firestore.getDocument('users', uid).catch(() => null);
    const f = (user && user.fields) || {};
    account = {
      uid,
      displayName: fieldString(f, 'displayName') || fieldString(f, 'name') || '',
      email: fieldString(f, 'email') || '',
      mobile: fieldString(f, 'mobile') || fieldString(f, 'contactMobile') || '',
      provider: fieldString(f, 'provider') || '',
      telegramVerified: fieldString(f, 'telegramVerified') === 'true',
    };
  }
  const member = await verifyGroupMember(id);
  return {
    linked: !!uid,
    telegramId: id,
    telegramUsername: reverse ? fieldString(reverse.fields || {}, 'username') : '',
    groupMember: member === null ? null : member,
    account,
  };
}

module.exports = { enabled, createLink, redeemLink, unlink, whoami, verifyGroupMember, TTL_MS };
