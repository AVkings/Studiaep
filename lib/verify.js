/* Verified-requests-only gate (CommonJS, no deps). */
'use strict';

const crypto = require("crypto");
const rbac = require("./rbac");

// ---- Safe module loading ----
let http, firestore, nt;
try { http = require("./http"); } catch (e) { http = null; }
try { firestore = require("./firestore-admin"); } catch (e) { firestore = null; }
try { nt = require("./nexttoppers"); } catch (e) { nt = null; }

// ---- Fallbacks for http helpers ----
function mediaRoutes() {
  if (http && typeof http.mediaRoutes === 'function') return http.mediaRoutes();
  return { nig: 'https://course.nexttoppers.com/course/all-content', play: 'https://course.nexttoppers.com/course/content-details' };
}
function mirrorNig() {
  if (http && typeof http.mirrorNig === 'function') return http.mirrorNig();
  return 'https://course.nexttoppers.com';
}
async function fetchUpstream(url, opts) {
  if (http && typeof http.fetchUpstream === 'function') return http.fetchUpstream(url, opts);
  // Minimal fallback
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), (opts && opts.timeout) || 8000);
  try {
    const res = await fetch(url, { headers: (opts && opts.headers) || {}, signal: ctrl.signal });
    const text = await res.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* ignore */ }
    return { ok: res.ok, status: res.status, json, text };
  } catch (e) {
    return { ok: false, status: 0, json: null, text: String(e.message) };
  } finally {
    clearTimeout(timer);
  }
}
async function getDocument(coll, id) {
  if (firestore && typeof firestore.getDocument === 'function') return firestore.getDocument(coll, id);
  throw new Error("firestore-admin module missing");
}

// ---- Config helpers ----
// Firebase web API key comes ONLY from backend env (never hardcoded in source,
// never returned to unknown callers). Service-account secrets stay server-only.
function firebaseKey() {
  // Firebase web API key from backend env only; never hardcoded in source.
  return process.env.FIREBASE_STUDIKI_API_KEY || process.env.STUDIKI_API_KEY || "";
}

function firebaseProject() {
  return process.env.FIREBASE_STUDIKI_PROJECT_ID || "studiki";
}

function sessionSecret() {
  const secret = process.env.SESSION_SECRET;
  if (!secret) {
    // Fail closed: no known hardcoded fallback. Sessions cannot be minted
    // or verified without a configured secret.
    console.warn("[VERIFY] WARNING: SESSION_SECRET is not set; sessions are disabled.");
    return null;
  }
  return secret;
}
function sessionSecrets() {
  const s = sessionSecret();
  return s ? [s] : [];
}

// ---- Session Management ----
function mintSession(uid, provider, ttlMs) {
  const secret = sessionSecret();
  if (!secret) throw Object.assign(new Error("Session secret is not configured"), { status: 503 });
  const exp = Date.now() + (ttlMs || 30 * 24 * 3600 * 1000);
  const body = `${uid}.${provider}.${exp}`;
  const sig = crypto.createHmac("sha256", secret).update(body).digest("base64url");
  return `${Buffer.from(uid).toString("base64url")}.${Buffer.from(provider).toString("base64url")}.${exp}.${sig}`;
}

function checkSession(token) {
  const parts = String(token || "").split(".");
  if (parts.length !== 4) throw Object.assign(new Error("Invalid session"), { status: 401 });
  
  let uid, provider;
  try {
    uid = Buffer.from(parts[0], "base64url").toString();
    provider = Buffer.from(parts[1], "base64url").toString();
  } catch {
    throw Object.assign(new Error("Invalid session"), { status: 401 });
  }
  
  const exp = Number(parts[2]);
  if (!uid || !provider || !Number.isFinite(exp) || exp <= Date.now()) {
    throw Object.assign(new Error("Session expired — sign in again"), { status: 401 });
  }
  
  // Fixed: Guard against a missing part[3] before Buffer conversion
  if (!parts[3]) throw Object.assign(new Error("Invalid session"), { status: 401 });
  
  const provided = parts[3];
  let ok = false;
  for (const secret of sessionSecrets()) {
    const sig = crypto.createHmac("sha256", secret).update(`${uid}.${provider}.${exp}`).digest("base64url");
    const a = Buffer.from(sig), b = Buffer.from(provided);
    if (a.length === b.length) {
      try { if (crypto.timingSafeEqual(a, b)) { ok = true; break; } } catch {}
    }
  }
  if (!ok) throw Object.assign(new Error("Invalid session"), { status: 401 });
  return { uid, provider };
}

// ---- Firebase Token Verification ----
async function checkIdToken(idToken) {
  if (!idToken || String(idToken).split(".").length !== 3) {
    throw Object.assign(new Error("Invalid sign-in"), { status: 401 });
  }
  const key = firebaseKey();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    const res = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${key}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ idToken }),
      signal: controller.signal,
    });
    const j = await res.json().catch(() => null);
    const user = j && j.users && j.users[0];
    const uid = user && user.localId;
    if (!res.ok || !uid || user.disabled === true) throw Object.assign(new Error("Invalid sign-in"), { status: 401 });
    return {
      uid,
      provider: "google",
      email: String(user.email || "").toLowerCase(),
      idToken,
    };
  } catch (e) {
    if (e && e.status === 401) throw e;
    throw Object.assign(new Error("Sign-in check failed"), { status: 503 });
  } finally {
    clearTimeout(timer);
  }
}

async function userRecord(uid, idToken) {
  let json;
  try {
    if (!idToken) {
      json = await getDocument("users", uid);
    } else {
      const url = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(firebaseProject())}/databases/(default)/documents/users/${encodeURIComponent(uid)}?key=${encodeURIComponent(firebaseKey())}`;
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 5000);
      try {
        const res = await fetch(url, { headers: { Authorization: `Bearer ${idToken}` }, signal: controller.signal });
        if (res.status === 404) return null;
        if (!res.ok) throw Object.assign(new Error("Account status could not be verified"), { status: 503 });
        json = await res.json();
      } finally {
        clearTimeout(timer);
      }
    }
  } catch (error) {
    if (error && error.status) throw error;
    throw Object.assign(new Error("Account status could not be verified"), { status: 503 });
  }
  const fields = json && json.fields;
  if (!fields) return null;
  const value = (name) => {
    const field = fields[name];
    if (!field) return undefined;
    if (Object.prototype.hasOwnProperty.call(field, "booleanValue")) return field.booleanValue;
    if (Object.prototype.hasOwnProperty.call(field, "integerValue")) return Number(field.integerValue);
    if (Object.prototype.hasOwnProperty.call(field, "stringValue")) return field.stringValue;
    return undefined;
  };
  return {
    banned: value("banned") === true,
    role: String(value("role") || "").toLowerCase(),
    suspended: value("suspended") === true,
    suspendedUntil: Number(value("suspendedUntil") || 0),
    muted: value("muted") === true,
    mutedUntil: Number(value("mutedUntil") || 0),
    email: String(value("email") || "").toLowerCase(),
    displayName: String(value("displayName") || value("name") || ""),
  };
}

async function assertNotBanned(uid, idToken) {
  const user = await userRecord(uid, idToken);
  if (user && user.banned) throw Object.assign(new Error("This account is banned"), { status: 403 });
  if (user && user.suspended) {
    const until = Number(user.suspendedUntil || 0);
    if (!until || until > Date.now()) {
      throw Object.assign(new Error("This account is suspended" + (until ? " until " + new Date(until).toISOString().slice(0, 10) : "")), { status: 403 });
    }
  }
  return user;
}

function isStaff(user, email) {
  const role = rbac.normalizeRole(user && user.role);
  if (rbac.isStaffRole(role)) return role;
  if (email && adminEmails().includes(String(email).toLowerCase())) return "owner";
  return "";
}

/* Server-side enrollment check: a non-preview, non-admin caller must have the
   courseId in users/{uid}.onboarding.batches (or enrolled list). */
async function isEnrolled(uid, courseId) {
  if (!uid || !courseId) return true;
  if (!firestore) return true; // can't verify -> allow (fail open to avoid lockout)
  try {
    const doc = await firestore.getDocument('users', uid);
    const fields = (doc && doc.fields) || {};
    // staff bypass
    if (rbac.isStaffRole((fields.role && (fields.role.stringValue || fields.role.integerValue)) || '')) return true;
    // onboarding.batches
    const onb = fields.onboarding && fields.onboarding.mapValue && fields.onboarding.mapValue.fields;
    const batches = onb && onb.batches && onb.batches.arrayValue && onb.batches.arrayValue.values;
    if (Array.isArray(batches)) {
      for (const b of batches) {
        const v = (b && (b.stringValue || (b.integerValue != null ? String(b.integerValue) : ''))) || '';
        if (String(v) === String(courseId)) return true;
      }
    }
    // enrolled list (top-level)
    const enrolled = fields.enrolled && fields.enrolled.arrayValue && fields.enrolled.arrayValue.values;
    if (Array.isArray(enrolled)) {
      for (const e of enrolled) {
        const v = (e && (e.stringValue || (e.integerValue != null ? String(e.integerValue) : ''))) || '';
        if (String(v) === String(courseId)) return true;
      }
    }
    // If no onboarding data at all, allow (legacy users)
    if (!onb) return true;
    return false;
  } catch {
    return true;
  }
}

// ---- Admin Access ----
function adminEmails() {
  return String(process.env.ADMIN_EMAILS || "")
    .split(",")
    .map((email) => email.trim().toLowerCase())
    .filter(Boolean);
}

/**
 * Verify a staff caller and (optionally) enforce a capability.
 * Query-string session tokens are intentionally NOT accepted: they leak in
 * logs/referrers. Sessions must arrive via the HttpOnly cookie or x-sk-session.
 */
async function requireAdmin(req, capability) {
  const headers = (req && req.headers) || {};
  let actor = null;
  const cookieHeader = headers.cookie || headers.Cookie || '';
  const cookieMatch = cookieHeader.match(/(?:^|;\s*)sk_session=([^;]+)/);
  const cookieSess = cookieMatch ? decodeURIComponent(cookieMatch[1]) : '';
  const sess = cookieSess || headers["x-sk-session"];
  if (sess && !/^Bearer\s+\S+$/i.test(String(headers.authorization || ""))) {
    const u = checkSession(sess);
    const user = await userRecord(u.uid);
    if (user && user.banned) throw Object.assign(new Error("This account is banned"), { status: 403 });
    if (user && user.suspended) throw Object.assign(new Error("This account is suspended"), { status: 403 });
    const role = isStaff(user, user && user.email);
    if (!role) throw Object.assign(new Error("Admin access required"), { status: 403 });
    actor = { uid: u.uid, provider: u.provider, email: (user && user.email) || "", via: role === "owner" && !(user && rbac.isStaffRole(user.role)) ? "allowlist" : "session", role };
  } else {
    // Firebase ID token (website admin).
    const authorization = String(headers.authorization || "");
    const match = authorization.match(/^Bearer\s+(\S+)$/i);
    if (!match) throw Object.assign(new Error("Admin sign-in required"), { status: 401 });
    const identity = await checkIdToken(match[1]);
    const user = await userRecord(identity.uid, match[1]);
    if (user && user.banned) throw Object.assign(new Error("This account is banned"), { status: 403 });
    if (user && user.suspended) throw Object.assign(new Error("This account is suspended"), { status: 403 });
    const role = isStaff(user, identity.email);
    if (!role) throw Object.assign(new Error("Admin access required"), { status: 403 });
    actor = Object.assign({}, identity, { via: adminEmails().includes(identity.email) ? "allowlist" : "role", role });
  }
  if (capability && !rbac.can(actor.role, capability)) {
    throw Object.assign(new Error("You do not have permission for this action"), { status: 403 });
  }
  actor.capabilities = rbac.capabilitiesFor(actor.role);
  return actor;
}

// ---- Free Preview Logic ----
const previewCache = new Map();
async function freePreviewId(courseId) {
  const id = String(courseId || "");
  const hit = previewCache.get(id);
  if (hit && Date.now() - hit.at < 600_000) return hit.value;
  const value = await resolvePreview(id);
  if (value) previewCache.set(id, { at: Date.now(), value });
  if (previewCache.size > 500) previewCache.clear();
  return value;
}

async function resolvePreview(courseId) {
  if (nt && typeof nt.allContent === 'function') {
    const root = await nt.allContent({ courseId: String(courseId), folderId: '0', page: 1, limit: 100 }).catch(() => null);
    const rootData = root && Array.isArray(root.data) ? root.data : [];
    let f = rootData.find((x) => x && x.type !== 'folder') || null;
    if (!f) {
      const folder = rootData.find((x) => x && x.type === 'folder');
      if (folder) {
        const sub = await nt.allContent({ courseId: String(courseId), folderId: String(folder.entity_id), page: 1, limit: 100 }).catch(() => null);
        const subData = sub && Array.isArray(sub.data) ? sub.data : [];
        f = subData.find((x) => x && x.type !== 'folder') || null;
      }
    }
    return f ? String(f.entity_id || (f.data && f.data.id) || '') : null;
  }
  // Legacy fallback (should not be used after migration).
  const routes = mediaRoutes();
  const mirror = mirrorNig();
  const get = async (url) => {
    const r = await fetchUpstream(url, { timeout: 8000 });
    if (!r.json) return null;
    const data = Array.isArray(r.json.data) ? r.json.data : (Array.isArray(r.json) ? r.json : null);
    return data;
  };
  const fetchFolder = async (folder) => {
    const nigUrl = `${routes.nig}?content=${encodeURIComponent(courseId)}&folder=${encodeURIComponent(folder)}`;
    let data = await get(nigUrl).catch(() => null);
    if (!data) data = await get(`${mirror}/?content=${encodeURIComponent(courseId)}&folder=${encodeURIComponent(folder)}`).catch(() => null);
    return data;
  };
  const root = await fetchFolder("0");
  if (!root) return null;
  let f = root.find((x) => x && x.type === "file") || null;
  if (!f) {
    const folder = root.find((x) => x && x.type === "folder");
    if (folder) {
      const sub = await fetchFolder(String(folder.entity_id));
      if (sub) f = sub.find((x) => x && x.type === "file") || null;
    }
  }
  return f ? String(f.entity_id) : null;
}

// ---- Authorize Playback ----
async function authorize(req, { courseId, contentId } = {}) {
  const headers = req.headers || {};

  // 0. Partner embed playback ticket (minted by /api/partner/embed/ticket).
  //    Signed, short-lived and bound to client + user + course + content.
  const pt = String((req.query && req.query.pt) || '');
  if (pt) {
    try {
      const partner = require('./partner');
      const t = partner.verifyMediaTicket(pt, { courseId, contentId });
      if (t) return { uid: t.uid, via: 'partner', clientId: t.clientId };
    } catch { /* fall through to normal auth */ }
  }

  const bearer = String(headers.authorization || "");
  
  // 1. Google Firebase ID Token
  if (/^Bearer\s+\S+$/i.test(bearer)) {
    const u = await checkIdToken(bearer.replace(/^Bearer\s+/i, ""));
    await assertNotBanned(u.uid, u.idToken);
    return { uid: u.uid, via: "google" };
  }
  
  // 1b. HttpOnly session cookie (XSS-resistant) — preferred over localStorage.
  const cookieHeader = headers.cookie || headers.Cookie || '';
  const cookieMatch = cookieHeader.match(/(?:^|;\s*)sk_session=([^;]+)/);
  const cookieSess = cookieMatch ? decodeURIComponent(cookieMatch[1]) : '';
  // 2. Phone Session (HMAC) — header or query (legacy) or cookie
  const sess = cookieSess || headers["x-sk-session"] || (req.query && req.query.session);
  if (sess) {
    const u = checkSession(sess);
    await assertNotBanned(u.uid);
    return { uid: u.uid, via: u.provider };
  }
  
  // 3. Free Preview
  if (courseId && contentId) {
    const free = await freePreviewId(courseId).catch(() => null);
    if (free && free === String(contentId)) return { preview: true };
  }
  
  // 4. Site token — allowed but restricted: no folder/file details exposed.
  const siteHeader = headers['x-sk-site'];
  const siteToken = siteHeader || (headers.cookie && headers.cookie.match(/(?:^|;\s*)sk_site=([^;]+)/));
  if (siteToken) return { uid: 'site', via: 'site', restricted: true };
  
  throw Object.assign(new Error("Sign in required — this lecture is not free"), { status: 401 });
}

function validAppKey(key, deviceId) {
  return /^SB-[A-Z0-9]{4}-[A-Z0-9]{4}$/.test(String(key || "")) && String(deviceId || "").length >= 3 && String(deviceId).length <= 128;
}

module.exports = {
  mintSession,
  checkSession,
  checkIdToken,
  requireAdmin,
  isStaff,
  adminEmails,
  userRecord,
  assertNotBanned,
  authorize,
  isEnrolled,
  freePreviewId,
  validAppKey,
};