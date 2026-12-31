/* Server-side API-key encryption for Sallie providers.
   Keys are encrypted at rest (AES-256-GCM) with the AI_KEY_SECRET Cloudflare
   secret. The admin UI NEVER receives a key - only a label + last 4 chars.
   - If AI_KEY_SECRET is not configured, legacy plaintext keys keep working
     (reads pass through) but new saves are stored as-is and the admin console
     shows "encryption off". Set the secret to encrypt everything on next save.
   - Ciphertext format: enc:v1:<iv-b64>:<tag-b64>:<ct-b64> */
'use strict';

const crypto = require('crypto');

const PREFIX = 'enc:v1:';

function secretBytes() {
  const raw = String(process.env.AI_KEY_SECRET || '').trim();
  if (!raw) return null;
  try {
    // Accept a plain passphrase (derive a 32-byte key) or a base64 32-byte key.
    if (/^[A-Za-z0-9+/]+={0,2}$/.test(raw) && raw.length >= 43) {
      const buf = Buffer.from(raw, 'base64');
      if (buf.length === 32) return buf;
    }
    return crypto.createHash('sha256').update(raw).digest();
  } catch {
    return null;
  }
}

function haveSecret() {
  return !!secretBytes();
}

/* Encrypt one plaintext secret. Returns PREFIX + parts, or the input
   unchanged when no secret is configured / value is already encrypted. */
function encryptSecret(plain) {
  const value = String(plain == null ? '' : plain);
  if (!value || isEncrypted(value) || !haveSecret()) return value;
  try {
    const key = secretBytes();
    const iv = crypto.randomBytes(12);
    const cipher = crypto.createCipheriv('aes-256-gcm', key, iv);
    const ct = Buffer.concat([cipher.update(value, 'utf8'), cipher.final()]);
    const tag = cipher.getAuthTag();
    return PREFIX + iv.toString('base64') + ':' + tag.toString('base64') + ':' + ct.toString('base64');
  } catch {
    return value;
  }
}

function isEncrypted(value) {
  return String(value || '').startsWith(PREFIX);
}

/* Decrypt one stored secret. Legacy plaintext passes through untouched so
   existing configurations keep working before/without the secret. */
function decryptSecret(stored) {
  const value = String(stored == null ? '' : stored);
  if (!value) return '';
  if (!isEncrypted(value)) return value;
  try {
    const parts = value.slice(PREFIX.length).split(':');
    if (parts.length !== 3) return '';
    const key = secretBytes();
    if (!key) return '';
    const iv = Buffer.from(parts[0], 'base64');
    const tag = Buffer.from(parts[1], 'base64');
    const ct = Buffer.from(parts[2], 'base64');
    const decipher = crypto.createDecipheriv('aes-256-gcm', key, iv);
    decipher.setAuthTag(tag);
    return Buffer.concat([decipher.update(ct), decipher.final()]).toString('utf8');
  } catch {
    return '';
  }
}

/* Masked label safe for the admin UI: label + last 4 characters only. */
function keyLabel(secret, providedLabel) {
  const s = String(secret || '');
  const label = String(providedLabel || '').trim().slice(0, 40);
  const last4 = s.length > 8 ? s.slice(-4) : '';
  if (label && last4) return label + ' · …' + last4;
  if (label) return label;
  if (last4) return 'Key · …' + last4;
  return 'Key';
}

function last4(secret) {
  const s = String(secret || '');
  return s.length > 8 ? s.slice(-4) : '';
}

module.exports = { PREFIX, haveSecret, isEncrypted, encryptSecret, decryptSecret, keyLabel, last4 };
