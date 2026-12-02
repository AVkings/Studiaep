'use strict';

function decodeFirestoreValue(field) {
  if (!field || typeof field !== 'object') return undefined;
  if (Object.prototype.hasOwnProperty.call(field, 'stringValue')) return field.stringValue;
  if (Object.prototype.hasOwnProperty.call(field, 'integerValue')) return Number(field.integerValue);
  if (Object.prototype.hasOwnProperty.call(field, 'doubleValue')) return Number(field.doubleValue);
  if (Object.prototype.hasOwnProperty.call(field, 'booleanValue')) return field.booleanValue;
  if (Object.prototype.hasOwnProperty.call(field, 'timestampValue')) return field.timestampValue;
  if (Object.prototype.hasOwnProperty.call(field, 'nullValue')) return null;
  if (field.mapValue) {
    const result = {};
    for (const [key, value] of Object.entries(field.mapValue.fields || {})) {
      result[key] = decodeFirestoreValue(value);
    }
    return result;
  }
  if (field.arrayValue) return (field.arrayValue.values || []).map(decodeFirestoreValue);
  return undefined;
}

function expiryMillis(value) {
  if (value === undefined || value === null || value === '') return 0;
  let expiry = Number(value);
  if (!Number.isFinite(expiry) && typeof value === 'string') expiry = Date.parse(value);
  if (!Number.isFinite(expiry)) return null;
  if (expiry <= 0) return 0;
  return expiry < 10_000_000_000 ? expiry * 1000 : expiry;
}

function isPremiumActive(profile, now = Date.now()) {
  const user = profile || {};
  if (String(user.role || '').toLowerCase() === 'admin') return true;
  const subscription = user.subscription;
  if (!subscription || subscription.active !== true) return false;
  const expiry = expiryMillis(subscription.expiry);
  return expiry !== null && (!expiry || expiry > now);
}

module.exports = { decodeFirestoreValue, expiryMillis, isPremiumActive };
