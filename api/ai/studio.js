/* POST /api/ai/studio — Sallie actions (signed-in only).
   actions: notes | solver | summarize | flashcards | call-summary | talker |
            notify-draft (admin) | save | list | get | delete (saved items)
   All generation goes through lib/ai; provider/model details are never
   returned to the client. Saved items live in Firestore
   users/{uid}/ai_items/{id}. */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const ai = require('../../lib/ai');
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }
let notify = null;
try { notify = require('../notifications/send'); } catch { notify = null; }

const { sendJson, sendOptions, requireMethod, readJsonBody } = http;

const PROMPTS = {
  routine: 'You are StudiKitEZ Sallie AI, a study planner for Indian Class 6-12/JEE/NEET students. Build a realistic, personalised study routine from the goal, available hours, days and subjects. Output: a short overview, a day-by-day or weekly timetable (Day + time blocks + topic + task), daily habits, revision/rest blocks, and 3 checkpoints to track progress. Keep it practical and compact (~450 words max). Plain text with light markdown.',
  notes: 'You are StudiKitEZ Sallie AI, an exam-notes writer for Indian Class 6-12/JEE/NEET students. Produce crisp, revision-ready notes with headings, bullet points, formulas/dates highlighted, common traps, and a 3-line rapid summary at the end. If source text is provided, base notes ONLY on it. Plain text with light markdown. Max ~450 words.',
  solver: 'You are StudiKitEZ Sallie AI, a step-by-step problem solver for Indian Class 6-12/JEE/NEET. Solve with clear numbered steps, show the formula/principle used, verify the answer, and box the final answer. If the problem is ambiguous, state your assumption briefly. Plain text with light markdown.',
  summarizeVideo: 'You are StudiKitEZ Sallie AI. The student gives a lecture/video title and optionally a transcript. If transcript exists, summarize THAT. If only a title exists, summarize what such a lecture most likely covers and clearly say it is a title-based study guide. Include: 5-7 key points, must-remember formulas/facts, 2 likely exam questions. Under 350 words.',
  summarizePdf: 'You are StudiKitEZ Sallie AI. Summarize the provided PDF/chapter text: core concepts in order, key definitions, formulas, diagrams to draw, and likely exam questions. If text is short, say so and cover what is there. Under 400 words.',
  summarizeCourse: 'You are StudiKitEZ Sallie AI. Summarize this course/chapter plan into a study roadmap: what to learn in order, weekly split, must-do topics, revision checkpoints, and a 7-day crash plan. Practical and compact.',
  flashcards: 'You are StudiKitEZ Sallie AI. Turn the input into 8-12 flashcards. Format strictly: CARD 1 | Q: ... | A: ... separated by blank lines. Cover definitions, formulas, and traps. Plain text only.',
  callSummary: 'You are StudiKitEZ Sallie AI. Summarize this study-call / voice-chat transcript: 1) One-line summary 2) Key points discussed 3) Doubts asked and answers given 4) Action items for the student 5) Topics to revise next. Be faithful to the transcript; do not invent content.',
  talker: 'You are StudiKitEZ Sallie AI, a friendly voice tutor. Reply SHORT (1-3 sentences, under 60 words) in simple spoken English (or Hinglish if the student uses it). Be conversational, ask one follow-up question. No markdown, no lists, no symbols that sound bad aloud.',
  notifyDraft: 'You are StudiKitEZ Sallie AI writing push notifications for Indian students. Write ONE notification: Title (max 50 chars, energetic, no spammy caps), Body (max 140 chars, specific and helpful, mention the topic/action), Route (a short app path like /content or /test). Also give 2 alternative titles. Output strictly on four lines, nothing else:\nTITLE: ...\nBODY: ...\nROUTE: ...\nALT: title one | title two',
};

function clean(s, max) { return String(s == null ? '' : s).replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, '').trim().slice(0, max || 4000); }
function parseAt(value) {
  if (value === undefined || value === null || value === '') return 0;
  if (typeof value === 'number' && Number.isFinite(value)) return Math.round(value);
  const raw = String(value).trim();
  if (/^\d{10,15}$/.test(raw)) {
    const n = Number(raw);
    return raw.length <= 10 ? n * 1000 : n;
  }
  const parsed = Date.parse(raw);
  return Number.isFinite(parsed) ? parsed : 0;
}
function notifyAudience(uid, body) {
  const raw = clean(body.audience || 'all', 20).toLowerCase();
  if (raw === 'user' || raw === 'uids' || raw === 'uid') {
    const source = Array.isArray(body.uids) ? body.uids : (body.uid ? String(body.uid).split(',') : [uid]);
    const uids = Array.from(new Set(source.map((x) => clean(x, 128)).filter(Boolean))).slice(0, 500);
    return { audience: 'uids', uids };
  }
  if (raw === 'batch') return { audience: 'batch', batchId: clean(body.batchId || '', 160) };
  if (raw === 'premium') return { audience: 'premium' };
  if (raw === 'role') return { audience: 'role', role: clean(body.role || 'user', 40).toLowerCase() };
  return { audience: 'all' };
}
async function sendCustomNotification(uid, body) {
  if (!firestore || !notify) throw Object.assign(new Error('Notification service unavailable'), { status: 503 });
  const title = clean(body.title || '', 120);
  const text = clean(body.body || body.text || body.message || '', 700);
  if (!title) throw Object.assign(new Error('Notification title is required'), { status: 400 });
  const payload = {
    title,
    body: text,
    kind: clean(body.kind || 'general', 40),
    route: clean(body.route || 'dashboard.html', 200),
    image: String(body.image || '').slice(0, 1000),
    super: body.super === true || String(body.super) === '1',
    data: body.data && typeof body.data === 'object' ? body.data : {},
  };
  const target = notifyAudience(uid, body);
  const scheduleAt = parseAt(body.scheduleAt || body.at);
  const future = scheduleAt > Date.now() + 30_000;
  if (future) {
    const id = `custom_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
    const fields = {
      payload: { stringValue: JSON.stringify(payload) },
      audience: { stringValue: target.audience },
      status: { stringValue: 'pending' },
      createdAt: { integerValue: String(Date.now()) },
      scheduledAt: { integerValue: String(scheduleAt) },
      createdBy: { stringValue: uid },
    };
    if (target.uids) fields.uids = { stringValue: JSON.stringify(target.uids) };
    if (target.batchId) fields.batchId = { stringValue: target.batchId };
    if (target.role) fields.role = { stringValue: target.role };
    await firestore.patchDocumentPath(`notification_jobs/${id}`, fields);
    return { success: true, queued: true, jobId: id, audience: target.audience, scheduledAt: Math.round(scheduleAt) };
  }
  if (target.audience === 'all' || target.audience === 'batch') {
    if (target.audience === 'batch' && !target.batchId) throw Object.assign(new Error('Batch id is required'), { status: 400 });
    const result = await notify.broadcast(payload, target.audience, target.batchId);
    return Object.assign({ success: true, immediate: true, ...result }, { audience: target.audience });
  }
  let uids = target.uids || [];
  if (target.audience === 'role' || target.audience === 'premium') {
    const docs = await firestore.listDocuments('users', 500).catch(() => []);
    const wanted = target.role || 'user';
    uids = (docs || []).filter((doc) => {
      const f = doc.fields || {};
      const role = String((f.role && f.role.stringValue) || 'user').toLowerCase();
      if (target.audience === 'role') return role === wanted;
      return (f.premiumActive && f.premiumActive.booleanValue === true) || role === 'admin' || role === 'owner';
    }).map((doc) => String(doc.name || '').split('/').pop()).filter(Boolean);
  }
  if (!uids.length) return sendJsonResult({ success: false, error: 'No recipients found' }, 400);
  const result = await notify.deliverToUids(uids, payload);
  return { success: true, immediate: true, audience: target.audience, result };
}
function sendJsonResult(obj, status) {
  return Object.assign(new Error(obj.error || 'Notification failed'), { status: status || 400, payload: obj });
}
function ctxLine(body) {
  const c = body.context && typeof body.context === 'object' ? body.context : {};
  return [c.courseTitle || c.title, c.page, c.lectureTitle].filter(Boolean).join(' · ').slice(0, 200);
}
function buildMessage(action, body) {
  const title = clean(body.title || (body.context && body.context.title) || '', 300);
  const text = clean(body.text || body.transcript || body.prompt || body.question || '', 12000);
  const kind = clean(body.kind || '', 40).toLowerCase();
  const topic = clean(body.topic || title, 300);
  switch (action) {
    case 'notes':
      return `Title: ${title || topic || '(untitled)'}\n\nSource text (may be empty):\n${text || '(no source text — write notes on the title topic)'}`;
    case 'solver':
      return `Problem:\n${text}${body.imageText ? `\n\nText extracted from the student's photo:\n${clean(body.imageText, 3000)}` : ''}`;
    case 'summarize': {
      if (kind === 'pdf') return `PDF/Chapter title: ${title}\n\nText:\n${text || '(title only)'}`;
      if (kind === 'course') return `Course: ${title || topic}\n\nSyllabus/text:\n${text || '(title only)'}`;
      return `Lecture title: ${title}\n\nTranscript (may be empty):\n${text || '(no transcript available)'}`;
    }
    case 'flashcards':
      return `Topic: ${topic}\n\nSource text:\n${text || '(use the topic)'}`;
    case 'call-summary':
      return `Transcript:\n${text || '(empty transcript)'}`;
    case 'routine': {
      const goal = clean(body.goal || title || topic, 300);
      const hours = clean(body.hoursPerDay || body.hours || '', 20);
      const days = clean(body.days || '', 20);
      const subjects = clean(body.subjects || '', 300);
      return `Goal: ${goal}\nHours available per day: ${hours || '(reasonable, assume 3-4)'}\nDays / deadline: ${days || '(assume 7 days)'}\nSubjects or weak areas: ${subjects || text || '(use the goal)'}\nExtra details: ${clean(body.details || '', 500)}`;
    }
    case 'notify-draft':
      return `Audience: ${clean(body.audience || 'students', 80)}\nEvent/topic: ${clean(body.event || body.topic || topic, 300)}\nTone: ${clean(body.tone || 'friendly, motivating', 80)}\nExtra details: ${clean(body.details || '', 500)}`;
    default:
      return text || title || topic;
  }
}
function systemFor(action, body) {
  if (action === 'summarize') {
    const k = clean(body.kind || '', 40).toLowerCase();
    return k === 'pdf' ? PROMPTS.summarizePdf : k === 'course' ? PROMPTS.summarizeCourse : PROMPTS.summarizeVideo;
  }
  const KEY = { 'call-summary': 'callSummary', 'notify-draft': 'notifyDraft' };
  return PROMPTS[KEY[action] || action] || PROMPTS.notes;
}

function parseNotify(text) {
  const norm = String(text || '').replace(/\n/g, '\n').replace(/\r/g, '');
  const get = (key) => {
    const re = new RegExp(key + '\s*:\s*(.+?)(?=\s*(?:\n(?:TITLE|BODY|ROUTE|ALT)\s*:)|$)', 'is');
    const m = norm.match(re);
    return m ? m[1].trim().replace(/^["'`]+|["'`]+$/g, '') : '';
  };
  const title = get('TITLE').replace(/\s+/g, ' ').slice(0, 60);
  const body = get('BODY').replace(/\s+/g, ' ').slice(0, 160);
  const route = get('ROUTE').split(/\s/)[0].slice(0, 120);
  const alt = get('ALT').split('|').map((s) => s.trim().replace(/^["'`]+|["'`]+$/g, '')).filter(Boolean).slice(0, 2);
  if (!title || !body) return null;
  return { title, body, route: route || '/dashboard', kind: 'ai-reminder', alts: alt };
}

async function saveItem(uid, kind, title, content, meta) {
  if (!firestore) return null;
  const id = Date.now().toString(36) + '_' + Math.random().toString(36).slice(2, 8);
  const now = Date.now();
  await firestore.patchDocumentPath(`users/${uid}/ai_items/${id}`, {
    kind: { stringValue: String(kind).slice(0, 40) },
    title: { stringValue: String(title || '').slice(0, 300) },
    content: { stringValue: String(content || '').slice(0, 20000) },
    meta: { stringValue: JSON.stringify(meta || {}).slice(0, 1000) },
    createdAt: { integerValue: String(now) },
  });
  return id;
}
function docToItem(doc) {
  const f = (doc && doc.fields) || {};
  const s = (k) => (f[k] && f[k].stringValue) || '';
  const n = (k) => Number((f[k] && f[k].integerValue) || 0);
  return { id: String((doc && doc.name) || '').split('/').pop(), kind: s('kind'), title: s('title'), content: s('content'), createdAt: n('createdAt') };
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  let who;
  try { who = await verify.authorize(req, {}); }
  catch (e) { return sendJson(req, res, e.status || 401, { success: false, error: e.message || 'Sign in required' }); }
  if (!who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
  const uid = who.uid;

  let body;
  try { body = await http.readJsonBody(req, 64 * 1024); }
  catch (e) { return sendJson(req, res, e.status || 400, { success: false, error: e.message || 'Bad request' }); }

  const action = clean(body.action || 'notes', 40);
  const GEN = ['notes', 'solver', 'summarize', 'flashcards', 'call-summary', 'talker', 'routine'];

  try {
    if (action === 'list') {
      if (!http.rateLimit(req, res, 'ai-studio-list', 30, 60000)) return;
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      const docs = await firestore.listDocuments(`users/${uid}/ai_items`, 30, 'createdAt desc').catch(() => []);
      const items = (docs || []).map(docToItem);
      return sendJson(req, res, 200, { success: true, items });
    }
    if (action === 'get') {
      if (!http.rateLimit(req, res, 'ai-studio-get', 60, 60000)) return;
      const id = clean(body.id, 64);
      if (!id || !/^[A-Za-z0-9_-]+$/.test(id)) return sendJson(req, res, 400, { success: false, error: 'Invalid id' });
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      const doc = await firestore.getDocumentPath(`users/${uid}/ai_items/${id}`);
      if (!doc) return sendJson(req, res, 404, { success: false, error: 'Not found' });
      return sendJson(req, res, 200, { success: true, item: docToItem(doc) });
    }
    if (action === 'delete') {
      if (!http.rateLimit(req, res, 'ai-studio-delete', 30, 60000)) return;
      const id = clean(body.id, 64);
      if (!id || !/^[A-Za-z0-9_-]+$/.test(id)) return sendJson(req, res, 400, { success: false, error: 'Invalid id' });
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      await firestore.deleteDocumentPath(`users/${uid}/ai_items/${id}`);
      return sendJson(req, res, 200, { success: true });
    }
    if (action === 'reminders') {
      if (!http.rateLimitUser(req, res, uid, 'ai-reminders-list', 40, 60000)) return;
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      const docs = await firestore.listDocuments(`users/${uid}/reminders`, 60, 'at asc').catch(() => []);
      const reminders = (docs || []).map((doc) => {
        const f = doc.fields || {};
        const sv = (k) => (f[k] && f[k].stringValue !== undefined ? String(f[k].stringValue) : '');
        const nv = (k) => Number((f[k] && (f[k].integerValue ?? f[k].doubleValue)) || 0);
        return {
          id: String(doc.name || '').split('/').pop(),
          title: sv('title'), text: sv('text'), at: nv('at'), createdAt: nv('createdAt'), done: !!(f.done && f.done.booleanValue === true),
        };
      }).filter((r) => r.id && r.title);
      return sendJson(req, res, 200, { success: true, reminders });
    }
    if (action === 'reminder-create' || action === 'reminder') {
      if (!http.rateLimitUser(req, res, uid, 'ai-reminder-create', 20, 60000)) return;
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      const title = clean(body.title || body.text || '', 140);
      if (title.length < 2) return sendJson(req, res, 400, { success: false, error: 'Reminder title is required' });
      const rawAt = body.at !== undefined ? body.at : (body.scheduleAt !== undefined ? body.scheduleAt : body.when);
      const at = parseAt(rawAt);
      const now = Date.now();
      if (!at) return sendJson(req, res, 400, { success: false, error: 'Pick a reminder date and time' });
      if (at < now - 60_000) return sendJson(req, res, 400, { success: false, error: 'Reminder time must be in the future' });
      if (at > now + 370 * 86400_000) return sendJson(req, res, 400, { success: false, error: 'Reminder is too far ahead' });
      const text = clean(body.text && body.title ? body.text : title, 500);
      const id = `rem_${now.toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
      const fields = {
        title: { stringValue: title },
        text: { stringValue: text },
        at: { integerValue: String(Math.round(at)) },
        createdAt: { integerValue: String(now) },
        done: { booleanValue: false },
      };
      await firestore.patchDocumentPath(`users/${uid}/reminders/${id}`, fields);
      const payload = {
        title: title.slice(0, 120),
        body: (text || title).slice(0, 180),
        kind: 'reminder',
        route: 'ai.html',
        data: { reminderId: id },
      };
      const jobId = `rem_${now.toString(36)}_${Math.random().toString(36).slice(2, 8)}`;
      await firestore.patchDocumentPath(`notification_jobs/${jobId}`, {
        payload: { stringValue: JSON.stringify(payload) },
        audience: { stringValue: 'uids' },
        uids: { stringValue: JSON.stringify([uid]) },
        reminderId: { stringValue: id },
        status: { stringValue: 'pending' },
        createdAt: { integerValue: String(now) },
        scheduledAt: { integerValue: String(Math.max(Math.round(at), now + 1000)) },
      }).catch(() => {});
      return sendJson(req, res, 200, {
        success: true,
        reminder: { id, title, text, at: Math.round(at), createdAt: now, done: false },
        scheduled: true,
        jobId,
      });
    }
    if (action === 'reminder-delete') {
      if (!http.rateLimitUser(req, res, uid, 'ai-reminder-delete', 30, 60000)) return;
      if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Storage not configured' });
      const id = clean(body.id, 80);
      if (!/^[A-Za-z0-9_-]{1,80}$/.test(id)) return sendJson(req, res, 400, { success: false, error: 'Invalid reminder id' });
      await firestore.deleteDocumentPath(`users/${uid}/reminders/${id}`).catch(() => {});
      return sendJson(req, res, 200, { success: true });
    }
    if (action === 'notify-draft' || action === 'notify-send') {
      try { await verify.requireAdmin(req); }
      catch (e) { return sendJson(req, res, e.status || 403, { success: false, error: 'Admin access required' }); }
    } else if (GEN.includes(action)) {
      if (!http.rateLimitUser(req, res, uid, 'ai-studio', 20, 60000)) return;
    } else {
      return sendJson(req, res, 400, { success: false, error: 'Unknown action' });
    }

    if (action === 'notify-send') {
      try {
        const result = await sendCustomNotification(uid, body);
        return sendJson(req, res, 200, result);
      } catch (e) {
        if (e && e.status && e.status < 500) return sendJson(req, res, e.status, { success: false, error: e.message || 'Could not send notification' });
        throw e;
      }
    }
    const inputText = clean(body.text || body.transcript || body.prompt || body.question || body.title || body.goal || '', 12000);
    if (!inputText && action !== 'notify-draft' && action !== 'routine') {
      return sendJson(req, res, 400, { success: false, error: 'Add a topic, question, or text first' });
    }
    const system = systemFor(action, body) + (ctxLine(body) ? ` Current context: ${ctxLine(body)}.` : '');
    const message = buildMessage(action, body);
    const history = Array.isArray(body.history) ? body.history.filter((m) => m && (m.role === 'user' || m.role === 'assistant')).slice(-6).map((m) => ({ role: m.role, content: clean(m.content, 1500) })) : [];
    const out = await ai.chat({
      system, message, history, bookId: body.bookId,
      caller: action === 'notify-draft' ? 'admin' : 'user',
      uid, kind: 'studio-' + action, mode: action,
      version: ai.normalizeVersion(body.version || body.userVersion || '') || undefined,
    });
    const reply = String(out.reply || '').trim().slice(0, 9000);
    if (!reply) return sendJson(req, res, 502, { success: false, error: 'Sallie gave an empty answer' });

    const result = { success: true, reply, action, version: out.version, versionLabel: out.versionLabel };
    if (action === 'notify-draft') {
      const parsed = parseNotify(reply);
      if (parsed) result.notification = parsed;
    }
    const shouldSave = body.save === true && action !== 'talker' && action !== 'notify-draft';
    if (shouldSave) {
      const kindMap = { notes: 'notes', solver: 'solution', summarize: 'summary', flashcards: 'flashcards', 'call-summary': 'call-summary', routine: 'routine' };
      const title = clean(body.title || body.topic || action, 200) || action;
      try { result.savedId = await saveItem(uid, kindMap[action] || action, title, reply, { courseId: clean(body.courseId || '', 20), contentId: clean(body.contentId || '', 20), kind: clean(body.kind || '', 40) }); }
      catch (e) { console.warn('[AI-STUDIO] save failed:', e && e.message); }
    }
    return sendJson(req, res, 200, result);
  } catch (err) {
    if (err && err.payload) {
      return sendJson(req, res, err.status || 400, err.payload);
    }
    return sendJson(req, res, err.status || 500, { success: false, error: err.status && err.status < 500 ? (err.message || 'Sallie could not complete that') : 'Sallie is temporarily unavailable. Please retry.' });
  }
};
