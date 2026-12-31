/* Cloudflare Worker backend for StudiKitEZ. Reuses api/** Vercel-style handlers
   via Vercel req/res adapter. No Vercel 12-function limit.
   HARDENED: strict origin allowlist + first-party signed site cookie + reject
   unknown requests immediately (lib/site-gate.js). Firebase creds stay server
   side (env secrets only; never returned to unknown callers). */
import health from '../api/health.js';
import config from '../api/config.js';
import avkings from '../api/avkings.js';
import diag from '../api/diag.js';
import siteBoot from '../api/site-boot.js';
import siteContact from '../api/site/contact.js';
import appScreens from '../api/app/screens.js';
import appDesign from '../api/app/design.js';

import isAdmin from '../api/auth/is-admin.js';
import firebaseToken from '../api/auth/firebase-token.js';
import devicesRegister from '../api/devices/register.js';
import notificationsList from '../api/notifications/list.js';
import notificationsSend from '../api/notifications/send.js';
import securityEvent from '../api/security/event.js';
import securityAppeal from '../api/security/appeal.js';
import adminSupport from '../api/admin/support.js';
import adminAppeals from '../api/admin/appeals.js';
import adminConsole from '../api/admin/console.js';
import adminDeployRules from '../api/admin/deploy-rules.js';
import callsTurn from '../api/calls/turn.js';
import callsNotify from '../api/calls/notify.js';
import messagesNotify from '../api/messages/notify.js';
import profile from '../api/auth/profile.js';
import sendOtp from '../api/auth/send-otp.js';
import verifyOtp from '../api/auth/verify-otp.js';
import strike from '../api/auth/strike.js';
import leaderboard from '../api/auth/leaderboard.js';
import streak from '../api/auth/streak.js';
import appLogin from '../api/auth/app-login.js';
import appMe from '../api/auth/app-me.js';
import appPresence from '../api/auth/app-presence.js';
import appOnboarding from '../api/auth/app-onboarding.js';
import appLeaderboard from '../api/auth/app-leaderboard.js';
import session from '../api/auth/session.js';
import trial from '../api/auth/trial.js';
import customize from '../api/auth/customize.js';
import profileEffects from '../api/auth/profile-effects.js';
import subscriptionAdmin from '../api/auth/subscription-admin.js';
import referralClaim from '../api/auth/referral.js';
import feedback from '../api/auth/feedback.js';
import like from '../api/auth/like.js';

import telegramLink from '../api/telegram/link.js';
import telegramVerify from '../api/telegram/verify.js';
import telegramUnlink from '../api/telegram/unlink.js';
import telegramMe from '../api/telegram/me.js';

import coursesBatches from '../api/courses/batches.js';
import coursesContent from '../api/courses/content.js';
import coursesSearch from '../api/courses/search.js';
import coursesCustom from '../api/courses/custom.js';
import coursesCustomAdmin from '../api/courses/custom-admin.js';
import coursesOverview from '../api/courses/overview.js';
import pwBatches from '../api/pw/batches.js';
import pwBatch from '../api/pw/batch.js';
import pwSubject from '../api/pw/subject.js';
import pwTopic from '../api/pw/topic.js';
import pwPdf from '../api/pw/pdf.js';
import pwVideo from '../api/pw/video.js';
import pwAuthSendOtp from '../api/pw/auth-send-otp.js';
import pwAuthVerifyOtp from '../api/pw/auth-verify-otp.js';
import pwAuthResendOtp from '../api/pw/auth-resend-otp.js';
import pwSession from '../api/pw/session.js';
import testInstructions from '../api/tests/instructions.js';
import testData from '../api/tests/data.js';
import testSubmit from '../api/tests/submit.js';
import testResult from '../api/tests/result.js';
import testSolution from '../api/tests/solution.js';
import mediaLive from '../api/media/live.js';
import mediaPlay from '../api/media/play.js';
import mediaStream from '../api/media/stream.js';
import aiChat from '../api/ai/chat.js';
import aiPdfContext from '../api/ai/pdf-context.js';
import aiAttach from '../api/ai/attach.js';
import studio from '../api/ai/studio.js';
import sallie from '../api/ai/sallie.js';
import qr from '../api/qr.js';
import cronMaintenance from '../api/cron/maintenance.js';

import partnerTicket from '../api/partner/ticket.js';
import partnerRedeem from '../api/partner/redeem.js';
import partnerMe from '../api/partner/me.js';
import partnerContent from '../api/partner/content.js';
import partnerLessons from '../api/partner/lessons.js';
import partnerMessages from '../api/partner/messages.js';
import partnerEmbedTicket from '../api/partner/embed/ticket.js';
import partnerMyQuota from '../api/partner/my-quota.js';
import partnerAdminClients from '../api/partner/admin/clients.js';
import partnerAdminOverview from '../api/partner/admin/overview.js';

import siteGateModule from '../lib/site-gate.js';
const siteGate = (siteGateModule && (siteGateModule.default || siteGateModule)) || {};
import vendorModule from '../lib/vendor.js';
const vendor = (vendorModule && (vendorModule.default || vendorModule)) || {};
import ntModule from '../lib/nexttoppers.js';
const nt = (ntModule && (ntModule.default || ntModule)) || {};
import vendorStatus from '../api/vendor/status.js';

const routes = new Map([
  ['/api/health', health], ['/api/config', config], ['/api/avkings', avkings], ['/api/diag', diag],
  ['/api/site/boot', siteBoot], ['/api/site/contact', siteContact],
  ['/api/app/screens', appScreens], ['/api/app/design', appDesign],
  ['/api/auth/firebase-token', firebaseToken],
  ['/api/devices/register', devicesRegister],
  ['/api/notifications', notificationsList], ['/api/notifications/send', notificationsSend],
  ['/api/security/event', securityEvent], ['/api/security/appeal', securityAppeal],
  ['/api/admin/support', adminSupport], ['/api/admin/appeals', adminAppeals], ['/api/admin/console', adminConsole], ['/api/admin/deploy-rules', adminDeployRules],
  ['/api/calls/turn', callsTurn], ['/api/calls/notify', callsNotify],
  ['/api/messages/notify', messagesNotify],
  ['/api/auth/is-admin', isAdmin], ['/api/auth/profile', profile], ['/api/auth/send-otp', sendOtp],
  ['/api/auth/verify-otp', verifyOtp], ['/api/auth/strike', strike], ['/api/auth/leaderboard', leaderboard],
  ['/api/auth/streak', streak],
  ['/api/auth/app-login', appLogin], ['/api/auth/app-me', appMe], ['/api/auth/app-presence', appPresence], ['/api/auth/app-onboarding', appOnboarding],
  ['/api/auth/app-leaderboard', appLeaderboard],
  ['/api/auth/session', session],
  ['/api/auth/trial', trial],
  ['/api/auth/customize', customize],
  ['/api/auth/profile-effects', profileEffects],
  ['/api/auth/subscription-admin', subscriptionAdmin], ['/api/auth/referral', referralClaim],
  ['/api/auth/feedback', feedback],
  ['/api/auth/like', like],
  ['/api/telegram/link', telegramLink], ['/api/telegram/verify', telegramVerify],
  ['/api/telegram/unlink', telegramUnlink], ['/api/telegram/me', telegramMe],
  ['/api/courses/batches', coursesBatches], ['/api/courses/content', coursesContent], ['/api/courses/search', coursesSearch],
  ['/api/courses/diag', coursesContent && coursesContent.diag],
  ['/api/courses/custom', coursesCustom], ['/api/courses/custom-admin', coursesCustomAdmin],
  ['/api/courses/overview', coursesOverview],
  ['/api/pw/batches', pwBatches], ['/api/pw/batch', pwBatch], ['/api/pw/subject', pwSubject],
  ['/api/pw/topic', pwTopic], ['/api/pw/pdf', pwPdf], ['/api/pw/video', pwVideo],
  ['/api/pw/auth-send-otp', pwAuthSendOtp], ['/api/pw/auth-verify-otp', pwAuthVerifyOtp], ['/api/pw/auth-resend-otp', pwAuthResendOtp],
  ['/api/pw/session', pwSession],
  ['/api/tests/instructions', testInstructions], ['/api/tests/data', testData],
  ['/api/tests/submit', testSubmit], ['/api/tests/result', testResult],
  ['/api/tests/solution', testSolution],
  ['/api/media/live', mediaLive], ['/api/media/play', mediaPlay], ['/api/media/stream', mediaStream], ['/api/ai/chat', aiChat], ['/api/ai/pdf-context', aiPdfContext], ['/api/ai/attach', aiAttach], ['/api/ai/studio', studio], ['/api/ai/sallie', sallie],
  ['/api/qr', qr],
  ['/api/cron/maintenance', cronMaintenance],
  ['/api/vendor/status', vendorStatus],
  // Partner (third-party site) API. Handled before the first-party gate.
  ['/api/partner/ticket', partnerTicket],
  ['/api/partner/redeem', partnerRedeem],
  ['/api/partner/me', partnerMe],
  ['/api/partner/content', partnerContent],
  ['/api/partner/lessons', partnerLessons],
  ['/api/partner/messages', partnerMessages],
  ['/api/partner/embed/ticket', partnerEmbedTicket],
  ['/api/partner/my-quota', partnerMyQuota],
  ['/api/partner/admin/clients', partnerAdminClients],
  ['/api/partner/admin/overview', partnerAdminOverview],
]);

const CORS_ALLOW_HEADERS = 'Content-Type, Accept, Authorization, x-sk-session, x-sk-site, x-sk-sitekey, x-requested-with, x-sk-bot-secret, x-telegram-bot-api-secret-token, x-pw-session';
const JSON_HEADERS = { 'content-type': 'application/json; charset=utf-8' };

function pickHandler(mod) { return mod && (mod.default || mod); }
function headersToObject(h) { const out = {}; for (const [k, v] of h.entries()) out[k.toLowerCase()] = v; return out; }

function jsonResponse(status, obj, headers = {}, extraHeaders = {}) {
  return new Response(JSON.stringify(obj), { status, headers: { ...JSON_HEADERS, ...headers, ...extraHeaders } });
}

/* CORS for known first-party origins only. Never `*`. Credentials on. */
function corsHeadersFor(origin) {
  const headers = {
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': CORS_ALLOW_HEADERS,
    'Access-Control-Max-Age': '600',
    'Access-Control-Allow-Credentials': 'true',
    'Vary': 'Origin',
  };
  if (origin && siteGate.isAllowedOrigin(origin)) headers['Access-Control-Allow-Origin'] = origin.replace(/\/+$/, '');
  return headers;
}

class WorkerRes {
  constructor() { this.statusCode = 200; this.headers = new Headers(); this.body = ''; this._ended = false; }
  setHeader(k, v) { this.headers.set(String(k).toLowerCase(), String(v)); }
  getHeader(k) { return this.headers.get(String(k).toLowerCase()); }
  removeHeader(k) { this.headers.delete(String(k).toLowerCase()); }
  writeHead(s, h) { this.statusCode = s; if (h) for (const k of Object.keys(h)) this.setHeader(k, h[k]); return this; }
  status(s) { this.statusCode = s; return this; }
  end(d) { if (d !== undefined) this.body = d; this._ended = true; return this; }
  send(d) { return this.end(d); }
  json(o) { this.setHeader('content-type', 'application/json; charset=utf-8'); return this.end(JSON.stringify(o)); }
}

async function runHandler(handler, request, url, ctx) {
  let body; const method = request.method || 'GET';
  if (method !== 'GET' && method !== 'HEAD' && method !== 'OPTIONS') {
    const text = await request.text().catch(() => '');
    if (text) { try { body = JSON.parse(text); } catch { body = text; } }
  }
  const query = {}; for (const [k, v] of url.searchParams.entries()) query[k] = v;
  const req = { method, url: request.url, headers: headersToObject(request.headers), query, body, ctx, readableEnded: true, complete: true, on() {}, once() {}, removeListener() {}, destroy() {}, pipe() {} };
  const res = new WorkerRes();
  const maybe = await handler(req, res);
  if (maybe && typeof maybe === 'object' && typeof maybe.status === 'number' && typeof maybe.headers === 'object' && typeof maybe.body !== 'undefined' && typeof maybe.arrayBuffer === 'function') {
    return maybe; // Web Response
  }
  if (res._webResponse) return res._webResponse;
  if (!res._ended) res.end('');
  return new Response(res.body, { status: res.statusCode, headers: res.headers });
}

function applyEnv(env) {
  try {
    if (env && typeof env === 'object') globalThis.__SK_ENV__ = env;
    const target = (globalThis.process && globalThis.process.env) ? globalThis.process.env : {};
    for (const [k, v] of Object.entries(env || {})) if (typeof v === 'string' && target[k] === undefined) target[k] = v;
    if (globalThis.process) globalThis.process.env = target;
    if (vendor && typeof vendor.bindFromEnv === 'function') vendor.bindFromEnv(env);
    if (nt && typeof nt.bindFromEnv === 'function') nt.bindFromEnv(env);
  } catch {}
}

export default {
  async fetch(request, env, ctx) {
    applyEnv(env);
    const url = new URL(request.url);
    const pathname = url.pathname.replace(/\/+$/, '') || '/';
    const origin = request.headers.get('origin') || '';

    if (!pathname.startsWith('/api/')) return new Response('Not found', { status: 404 });

    const isPartner = pathname.startsWith('/api/partner/');

    // OPTIONS preflight: only answer known first-party origins.
    if (request.method === 'OPTIONS') {
      if (isPartner) {
        // Partner endpoints answer their own preflight; the actual call is
        // authorised by client + registered host + user token.
        const h = { 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', 'Access-Control-Allow-Headers': CORS_ALLOW_HEADERS, 'Access-Control-Allow-Credentials': 'true', 'Access-Control-Max-Age': '600', 'Vary': 'Origin' };
        if (origin && /^https?:\/\//i.test(origin)) h['Access-Control-Allow-Origin'] = origin;
        return new Response(null, { status: 204, headers: h });
      }
      if (origin && !siteGate.isAllowedOrigin(origin)) return new Response(null, { status: 403 });
      return new Response(null, { status: 204, headers: corsHeadersFor(origin) });
    }

    // ---- STRICT GATE: unknown origin / unknown machine rejected immediately ----
    // Partner routes carry their own cryptographic proof (client + host + user
    // token) and are intentionally exempt from the first-party gate.
    const headersObj = headersToObject(request.headers);
    const query = {}; for (const [k, v] of url.searchParams.entries()) query[k] = v;
    if (!isPartner) {
      const verdict = siteGate.evaluateRequest({ method: request.method, headers: headersObj, query }, pathname);
      if (!verdict.ok) {
        return jsonResponse(verdict.status || 403, { success: false, error: verdict.error || 'Rejected' }, corsHeadersFor(origin));
      }
    }

    const handler = pickHandler(routes.get(pathname));
    if (!handler) {
      return jsonResponse(404, { success: false, error: 'Not found' }, corsHeadersFor(origin));
    }
    const response = await runHandler(handler, request, url, ctx);
    // Merge CORS onto handler output (handlers already set some; re-assert).
    const out = new Headers(response.headers);
    if (!isPartner) {
      const cors = corsHeadersFor(origin);
      for (const [k, v] of Object.entries(cors)) if (!out.has(k)) out.set(k, v);
    }
    return new Response(response.body, { status: response.status, headers: out });
  },
  async scheduled(event, env, ctx) {
    applyEnv(env);
    // Vendor watcher: detects drift, discovers + validates fixes, keeps last-good.
    try {
      if (vendor && typeof vendor.watch === 'function') ctx.waitUntil(vendor.watch({ force: false }).catch(() => null));
    } catch {}
    const handler = pickHandler(cronMaintenance); if (!handler) return;
    // Fail closed: without a configured CRON_SECRET, do not invoke.
    if (!env || !env.CRON_SECRET) return;
    const req = { method: 'POST', url: 'https://internal/api/cron/maintenance', headers: { authorization: `Bearer ${env.CRON_SECRET}` }, query: {}, body: {}, readableEnded: true, complete: true, on() {}, once() {}, removeListener() {}, destroy() {}, pipe() {} };
    const res = new WorkerRes(); ctx.waitUntil(handler(req, res).catch(() => {}));
  },
};
