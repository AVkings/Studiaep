/* Firestore REST field helpers shared by admin/social APIs. */
'use strict';

function decodeValue(v) {
  if (!v || typeof v !== 'object') return null;
  if ('stringValue' in v) return v.stringValue;
  if ('integerValue' in v) return Number(v.integerValue);
  if ('doubleValue' in v) return Number(v.doubleValue);
  if ('booleanValue' in v) return v.booleanValue;
  if ('timestampValue' in v) return v.timestampValue;
  if ('nullValue' in v) return null;
  if (v.mapValue) return decodeFields(v.mapValue.fields || {});
  if (v.arrayValue) return (v.arrayValue.values || []).map(decodeValue);
  return null;
}

function decodeFields(fields) {
  const out = {};
  Object.keys(fields || {}).forEach((k) => { out[k] = decodeValue(fields[k]); });
  return out;
}

function encodeValue(value) {
  if (value === null || value === undefined) return { nullValue: null };
  if (typeof value === 'string') return { stringValue: value };
  if (typeof value === 'boolean') return { booleanValue: value };
  if (typeof value === 'number') {
    return Number.isInteger(value) ? { integerValue: String(value) } : { doubleValue: value };
  }
  if (Array.isArray(value)) return { arrayValue: { values: value.map(encodeValue) } };
  if (typeof value === 'object') return { mapValue: { fields: encodeFields(value) } };
  return { stringValue: String(value) };
}

function encodeFields(obj) {
  const out = {};
  Object.keys(obj || {}).forEach((k) => { out[k] = encodeValue(obj[k]); });
  return out;
}

function idOf(doc) {
  return String((doc && doc.name) || '').split('/').pop();
}

function rowOf(doc) {
  return Object.assign({ id: idOf(doc) }, decodeFields((doc && doc.fields) || {}));
}

module.exports = { decodeValue, decodeFields, encodeValue, encodeFields, idOf, rowOf };
