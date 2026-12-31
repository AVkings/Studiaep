/* POST /api/ai/chat — Sallie study helper (doubt solve / explain / quiz / notes /
   summarize / solver / flashcards / talker). Signed-in only.
   Provider/model details never leave the server. */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const ai = require('../../lib/ai');
const kv = require('../../lib/kv');
const { sendJson, sendOptions, requireMethod } = http;
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

/* Robust action-marker extraction. The old lazy regex broke on nested JSON;
   this scans balanced braces + strings so any valid marker is found, and
   tolerates a missing closing "]]". */
function extractAction(rawSrc) {
  const raw = String(rawSrc || '');
  const m = raw.match(/\[\[action:\s*/i);
  if (!m) return { raw: raw.trim(), action: null };
  const start = m.index + m[0].length;
  if (raw.charAt(start) !== '{') return { raw: raw.trim(), action: null };
  /* Scan balanced braces (string-aware) to find the JSON's closing brace. */
  let depth = 0, inStr = false, escNext = false, jsonEnd = -1;
  for (let i = start; i < raw.length; i++) {
    const c = raw.charAt(i);
    if (inStr) {
      if (escNext) escNext = false;
      else if (c === '\\') escNext = true;
      else if (c === '"') inStr = false;
      continue;
    }
    if (c === '"') inStr = true;
    else if (c === '{') depth++;
    else if (c === '}') { depth--; if (depth === 0) { jsonEnd = i; break; } }
  }
  if (jsonEnd < 0) return { raw: raw.trim(), action: null };
  const jsonText = raw.slice(start, jsonEnd + 1);
  /* Remove the whole marker (from "[[action:" through "]]" if present). */
  let stop = jsonEnd + 1;
  if (raw.startsWith(']]', stop)) stop += 2;
  else {
    const tailIdx = raw.indexOf(']]', stop);
    if (tailIdx >= 0) stop = tailIdx + 2;
  }
  const cleaned = (raw.slice(0, m.index) + raw.slice(stop)).replace(/\n{3,}/g, '\n\n').trim();
  let action = null;
  try {
    const parsed = JSON.parse(jsonText);
    const kind = String(parsed.kind || '').toLowerCase();
    if (['notes', 'flashcards', 'quiz', 'routine', 'workspace', 'reminder'].includes(kind)) {
      action = {
        kind,
        topic: String(parsed.topic || parsed.title || '').trim().slice(0, 160),
        title: String(parsed.title || parsed.topic || '').trim().slice(0, 160),
        at: String(parsed.at || '').trim().slice(0, 40),
      };
    }
  } catch { action = null; }
  return { raw: cleaned, action };
}

/* Load this user's attachment extracts from KV (uploaded via /api/ai/attach
   or attached server-side by /api/ai/pdf-context). PDFs prepared by the
   server carry the original file (base64) so PDF-capable models can read it
   natively; the file itself is never returned to any client. */
async function loadAttachments(uid, list) {
  if (!Array.isArray(list) || !list.length) return [];
  const out = [];
  for (const ref of list.slice(0, 3)) {
    const id = String((ref && (ref.id || ref)) || '').replace(/[^A-Za-z0-9_-]/g, '').slice(0, 64);
    if (!id) continue;
    const meta = await kv.getJson(`att_${uid}_${id}`).catch(() => null);
    if (!meta || !meta.text) continue;
    const row = {
      id,
      name: String(meta.name || 'attachment').slice(0, 120),
      kind: meta.kind || 'text',
      text: String(meta.text).slice(0, 12000),
      chars: Number(meta.chars || 0),
    };
    if (meta.kind === 'pdf' && meta.native === true && meta.fileB64) {
      row.native = true;
      row.fileB64 = String(meta.fileB64).slice(0, 8 * 1024 * 1024);
    }
    out.push(row);
  }
  return out;
}

/* AI is not available for video lessons yet (enforced server-side here and
   in /api/ai/attach; the video pages also hide the attach UI). */
const VIDEO_NOTE = 'AI is not available for videos yet. You can attach **PDFs, notes and text lessons** — open a PDF or text lesson and Sallie will read it. Voice notes in the Sallie chat still work.';

/* Quiz responses come back as validated JSON and are rendered by the app's
   own template. Raw model-written HTML/scripts never render in the page. */
function extractQuizJson(rawSrc) {
  const raw = String(rawSrc || '').trim();
  const fenced = raw.match(/```(?:json)?\s*([\s\S]*?)```/i);
  const body = fenced ? fenced[1] : raw;
  const start = body.indexOf('{');
  if (start < 0) return null;
  let depth = 0, inStr = false, escNext = false, end = -1;
  for (let i = start; i < body.length; i++) {
    const c = body.charAt(i);
    if (inStr) {
      if (escNext) escNext = false;
      else if (c === '\\') escNext = true;
      else if (c === '"') inStr = false;
      continue;
    }
    if (c === '"') inStr = true;
    else if (c === '{') depth++;
    else if (c === '}') { depth--; if (depth === 0) { end = i; break; } }
  }
  if (end < 0) return null;
  let parsed = null;
  try { parsed = JSON.parse(body.slice(start, end + 1)); } catch { return null; }
  if (!parsed || typeof parsed !== 'object' || !Array.isArray(parsed.questions)) return null;
  const questions = [];
  for (const q of parsed.questions.slice(0, 15)) {
    if (!q || typeof q !== 'object') continue;
    const text = String(q.q || q.question || '').trim().slice(0, 500);
    const options = (Array.isArray(q.options) ? q.options : []).map((o) => String(o || '').trim().slice(0, 200)).filter(Boolean);
    const answer = Math.floor(Number(q.answer));
    if (!text || options.length < 2 || options.length > 6 || !Number.isFinite(answer) || answer < 0 || answer >= options.length) continue;
    questions.push({
      q: text,
      options,
      answer,
      explain: String(q.explain || q.explanation || '').trim().slice(0, 500),
    });
  }
  if (!questions.length) return null;
  return {
    title: String(parsed.title || 'Quiz').trim().slice(0, 120),
    questions,
    tips: String(parsed.tips || '').trim().slice(0, 400),
  };
}

/* Support routing (deterministic, never via the model): a support request in
   chat gets ONE short question, then the issue is saved as a ticket row for
   the admin support box (threads/support__{uid} + support_meta/{uid}) and the
   student only ever sees that question and one short confirmation line. */
const SUPPORT_Q = "I'm sorry you're stuck — what exactly went wrong?";
const SUPPORT_DONE = "Done — I've passed this to the StudiKitEZ team with your name and the issue. They'll follow up in Messages → Admin support.";
const SUPPORT_TOPIC = /\b(login|log ?in|sign ?in|otp|password|account|banned|suspend\w*|payment|refund|subscription|premium|download\w*|crash\w*)\b/i;
const SUPPORT_ASK = /\b(help|support|issue|problem|trouble|stuck)\b/i;
function isSupportIntent(t) {
  const s = String(t || '');
  if (SUPPORT_ASK.test(s) && SUPPORT_TOPIC.test(s)) return true;
  if (/\b(can'?t|cannot|unable to|won'?t)\s+(log ?in|sign ?in|open|download|play)/i.test(s)) return true;
  if (/\b(otp|password|video|lecture|app)\b[^.!?]{0,40}\b(not working|not coming|not playing|not opening|never arrives?)\b/i.test(s)) return true;
  if (/\b(i (was|got|am) (banned|suspended)|refund|payment (failed|stuck)|paid but)\b/i.test(s)) return true;
  return false;
}
const AFFIRM_RE = /^(yes|yeah|yep|sure|ok|okay|please do|go ahead|do it|sounds good|yes please)[!. ]*$/i;
function fsVal(field) {
  if (!field || typeof field !== 'object') return undefined;
  if (field.stringValue !== undefined) return field.stringValue;
  if (field.integerValue !== undefined) return Number(field.integerValue);
  if (field.booleanValue !== undefined) return field.booleanValue;
  return undefined;
}
async function saveSupportTicket(uid, issue) {
  if (!firestore) return false;
  let userName = '';
  try {
    const u = await firestore.getDocument('users', uid);
    const f = (u && u.fields) || {};
    userName = String(fsVal(f.displayName) || fsVal(f.name) || '').trim().slice(0, 80);
  } catch { userName = ''; }
  const now = Date.now();
  const issueText = String(issue || '').trim().slice(0, 600);
  const meta = {
    issue: { stringValue: issueText },
    issueAt: { integerValue: String(now) },
    userName: { stringValue: userName },
    status: { stringValue: 'open' },
    /* A new ticket cancels any pending resolve timer (reopen). */
    resolvedAt: { integerValue: '0' },
    expiresAt: { integerValue: '0' },
    source: { stringValue: 'sallie-chat' },
    updatedAt: { integerValue: String(now) },
  };
  await firestore.patchDocumentPath(`support_meta/${uid}`, meta, Object.keys(meta)).catch(() => {});
  const thread = {
    lastText: { stringValue: issueText.slice(0, 80) },
    lastAt: { integerValue: String(now) },
    lastBy: { stringValue: uid },
    lastRole: { stringValue: 'user' },
    kind: { stringValue: 'support' },
    uid: { stringValue: uid },
    name: { stringValue: userName },
    expiresAt: { integerValue: '0' },
  };
  await firestore.patchDocumentPath(`threads/support__${uid}`, thread, Object.keys(thread)).catch(() => {});
  return true;
}

const MODES = {
  doubt: 'You are StudiKitEZ Sallie AI, a friendly Indian curriculum tutor (Class 6-12, JEE/NEET). Answer step by step, simply, with the final answer boxed. Under 250 words unless asked for more. Light markdown: **bold** the key terms and the final answer, short lists where they help. Write maths in LaTeX ($...$ inline, $...$ display).',
  explain: 'You are StudiKitEZ Sallie AI, a friendly Indian curriculum tutor. Explain clearly: short definition, key points as a list, one everyday example, 2 revision lines. Under 300 words. Light markdown: **bold** key terms, ## headings for sections. Write maths in LaTeX ($...$ inline, $...$ display).',
  quiz: 'You are StudiKitEZ Sallie AI, a quiz master for Indian school curriculum (CBSE/ICSE/state, JEE/NEET). Create a quiz as PURE JSON ONLY - no markdown fences, no HTML, no extra text. Schema: {"title":"short quiz title","questions":[{"q":"question text","options":["A","B","C","D"],"answer":0,"explain":"why this answer is right, one line"}],"tips":"2 short revision tips"}'.concat(' Rules: 5-8 questions (8 if the topic is broad), exactly 4 options each, "answer" is the 0-based index of the correct option, school-safe and age-appropriate, Indian curriculum framing. Output ONLY the JSON object.'),
  paper: 'You are StudiKitEZ Sallie AI, an exam paper maker for Indian school curriculum (CBSE/ICSE/state, JEE/NEET). Create a full test / question paper as ONE complete self-contained StudiKitEZ-themed HTML page (inline CSS + JS only, no external requests) inside a fenced ```html block. Theme it with the CSS variables var(--bg), var(--surface), var(--surface-2), var(--ink), var(--ink-2), var(--muted), var(--line), var(--primary) and var(--radius,14px). It must be print-ready and interactive: a neat paper header with school/subject/class, time allowed, maximum marks and general instructions; clear sections (Section A objective/MCQ with options A-D, Section B short answer with writing space, Section C long answer / application), numbered questions with marks in brackets; a live countdown timer with start/pause; a Submit button that instantly scores MCQ answers with explanations; and a hidden answer key/admin toggle. Also include a Print / Save PDF button (window.print()) and responsive print CSS (@media print) that hides buttons. After the closing code fence add a short friendly sentence and on its own final line add exactly one marker: [[action:{"kind":"workspace","topic":"paper topic","title":"Test paper · topic"}]]',
  notes: 'You are StudiKitEZ Sallie AI, notes writer for Indian school curriculum. Crisp exam notes: headings, bullets, formulas/dates highlighted, 3-line summary. Under 350 words.',
  summarize: 'You are StudiKitEZ Sallie AI. Summarize what a lecture with this title most likely covers: 5-7 key points, must-remember formulas/facts, 2 likely exam questions. Say it is a title-based study guide. Under 300 words.',
  solver: 'You are StudiKitEZ Sallie AI, a step-by-step problem solver. Numbered steps, formula used, final answer boxed. Light markdown: **bold** the formula and final answer. Write maths in LaTeX ($...$ inline, $...$ display).',
  flashcards: 'You are StudiKitEZ Sallie AI. Turn the topic into 8 flashcards formatted "CARD n | Q: ... | A: ..." separated by blank lines.',
  talker: 'You are StudiKitEZ Sallie AI, a friendly voice tutor. Reply SHORT (1-3 sentences, under 60 words), simple spoken English/Hinglish, no markdown, end with one follow-up question.',
};

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET', 'POST'])) return;
  let who;
  try { who = await verify.authorize(req, {}); }
  catch (e) { return sendJson(req, res, e.status || 401, { success: false, error: e.message || 'Sign in required' }); }
  if (!who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
  if (req.method === 'GET') {
    try {
      const cfg = await ai.getAiConfig();
      const access = await require('../../lib/ai-access').getUserAccess(who.uid).catch(() => null);
      const enabled = ai.publicVersions(cfg);
      const allowed = access && access.allowedVersions && access.allowedVersions.length
        ? enabled.filter((v) => access.allowedVersions.includes(v.id)) : enabled;
      const globalDefault = ai.defaultVersion(cfg);
      const defaultVersion = (access && access.preferVersion && allowed.some((v) => v.id === access.preferVersion))
        ? access.preferVersion
        : (allowed.some((v) => v.id === globalDefault) ? globalDefault : ((allowed[0] && allowed[0].id) || globalDefault));
      return sendJson(req, res, 200, {
        success: true,
        versions: allowed,
        defaultVersion,
        allowUserSwitch: ai.isUserSwitchAllowed(cfg),
        paused: !!(access && access.blocked),
      });
    } catch {
      return sendJson(req, res, 200, { success: true, versions: [], defaultVersion: 'v1', allowUserSwitch: false });
    }
  }
  if (!http.rateLimitUser(req, res, who.uid, 'ai-chat', 20, 60000)) return;
  try {
    const body = await http.readJsonBody(req, 32 * 1024);
    const mode = MODES[body.mode] ? body.mode : 'doubt';
    const input = String(body.prompt || body.message || '').trim().slice(0, 4000);
    if (!input) return sendJson(req, res, 400, { success: false, error: 'Ask Sallie something first' });
    const ctx = body.context && typeof body.context === 'object' ? body.context : {};
    /* Server-side video block: video lessons never reach the model. */
    if (String(ctx.kind || '').toLowerCase() === 'video') {
      return sendJson(req, res, 200, { success: true, reply: VIDEO_NOTE, mode, videoBlocked: true });
    }
    const attachments = await loadAttachments(who.uid, body.attachments).catch(() => []);
    const attachBlock = attachments.length
      ? ' ' + attachments.map((a) => {
          const label = a.kind === 'transcript' ? 'AUDIO TRANSCRIPT' : a.kind === 'pdf' ? 'PDF TEXT' : 'TEXT';
          const cite = a.kind === 'pdf' && /(\[Page \d+\]|page \d+)/i.test(a.text)
            ? ' When you use a fact from it, cite the page number like (p. 12).'
            : '';
          return `The learner attached "${a.name}" (${label}, ${a.chars} characters). Use it as the primary source and quote or cite it in your answer.${cite} ATTACHED ${label}: ${a.text}`;
        }).join(' ')
      : '';
    /* A server-prepared PDF can be sent natively to PDF-capable models;
       every other model answers from the extracted text above. */
    const nativePdf = attachments.find((a) => a.native && a.fileB64) || null;
    const ctxLine = [ctx.kind, ctx.title, ctx.page].filter(Boolean).join(' · ').slice(0, 160);
    const ctxText = String(ctx.text || '').replace(/\s+/g, ' ').trim().slice(0, 5000);
    const ctxBlock = ctxText ? ` The learner has the following content open right now. Use it to answer, summarize or explain; say clearly if the text is cut short. CONTENT: ${ctxText}` : '';
    const history = Array.isArray(body.history) ? body.history.filter((m) => m && (m.role === 'user' || m.role === 'assistant')).slice(-6).map((m) => ({ role: m.role, content: String(m.content || '').slice(0, 1500) })) : [];
    const lastAsst = [...history].reverse().find((m) => m.role === 'assistant');
    /* ---- support flow: question -> ticket in admin box -> one-line confirm ---- */
    if (mode !== 'talker') {
      const pendingSupport = !!(lastAsst && String(lastAsst.content || '').trim() === SUPPORT_Q);
      if (pendingSupport) {
        await saveSupportTicket(who.uid, input).catch(() => {});
        return sendJson(req, res, 200, { success: true, reply: SUPPORT_DONE, mode });
      }
      if (isSupportIntent(input)) {
        return sendJson(req, res, 200, { success: true, reply: SUPPORT_Q, mode });
      }
    }
    /* ---- yes-means-do-it follow-through ---- */
    let yesNote = '';
    if (lastAsst && AFFIRM_RE.test(input)) {
      const q = String(lastAsst.content || '').trim();
      if (/\?\s*$/.test(q) || /\b(would you like|shall i|want me to|do you want)\b/i.test(q)) {
        yesNote = `IMPORTANT FOLLOW-THROUGH: your previous message asked: "${q.slice(-400)}" and the student just replied YES. Do that exact thing in this reply right now. Do not change the topic, do not ask again, and do not just talk about it. If it was about creating something (notes, flashcards, quiz, routine, reminder) or setting a reminder, include the action marker so it actually happens.`;
      }
    }
    const nowIso = new Date().toISOString();
    /* Answer language (English / Hindi / Marathi / Hinglish). Technical terms stay in English. */
    const LANGS = { en: '', hi: 'Answer in simple Hindi (Devanagari script). Keep technical terms in English.', mr: 'Answer in simple Marathi. Keep technical terms in English.', hinglish: 'Answer in friendly Hinglish (Hindi-English mix in Roman script). Keep technical terms in English.' };
    const lang = LANGS[String(body.lang || '').toLowerCase()] !== undefined ? String(body.lang || '').toLowerCase() : 'en';
    const langNote = LANGS[lang] ? ' LANGUAGE: ' + LANGS[lang] : '';
    const extra = [
      ctxLine ? `The student is currently on: ${ctxLine}.` : '',
      'If asked about the site itself (batches, login, downloads, features), answer helpfully about StudiKitEZ. You can summarise PDFs, courses, lectures and text lessons. Never mention third-party providers, vendors or model names. Never claim a video can be summarised - AI is not available for videos.',
      'You may write HTML to build a workspace page, or SVG to draw an explanation (see TOOLS below).',
      langNote,
      'TOOLS: When the student asks you to create, make, save, plan or set something — even if they do not use a special keyword — give a short helpful reply (under 90 words, say what you will build) and then on its own final line add exactly one marker: [[action:{"kind":"notes|flashcards|quiz|routine|workspace|reminder","topic":"short topic","title":"short title","at":"ISO-8601 datetime or empty"}]] . NEVER ask permission in words ("Would you like me to...?", "Shall I schedule...?") — the app shows a confirm card for the marker. Never promise in text to do something without the marker in the same reply.',
      'For kind "workspace" include the FULL self-contained page (HTML + inline <style> CSS + inline <script> JS, absolutely no external network calls) inside a fenced ```html block in your reply. Use CSS variables var(--bg), var(--surface), var(--ink), var(--muted), var(--primary), var(--line), var(--radius,14px) so it blends with the StudiKitEZ UI. Make it genuinely interactive and animated with CSS transitions/keyframes. Workspace page types you must be ready to build: (1) QUESTION PAPER / TEST / MOCK TEST: a complete printable paper with StudiKitEZ theme colors - header with school, subject, class, time allowed and max marks, general instructions, clear sections, numbered questions (MCQ options for objective questions, ruled writing lines/boxes for descriptive ones), a live countdown timer, a Submit button that instantly scores the MCQs and shows an answer key with explanations, plus Print / Save PDF and print CSS. (2) QUIZ GAME: one question at a time in the StudiKitEZ theme, animated transitions, running score and streak, progress bar, instant explanations, final result screen with percentage and revision tips. (3) FLASHCARDS: beautiful cards with a real 3D flip animation (CSS perspective + rotateY), click/tap to flip, Previous/Next and Shuffle buttons, a progress bar, and Know / Dont-know buttons that track mastery. (4) ANIMATED EXPLAINER: step-by-step animated diagrams/visuals with CSS keyframe animations. Whenever a student asks for a question paper, a test, a quiz, flashcards (animated or not), or anything interactive or animated, use kind "workspace" and build the whole thing as one complete working page - never a plain text list.',
      'To draw or explain visually, include a fenced ```svg block with clean inline SVG (viewBox, currentColor or the theme palette, max 600x360). The workspace animates the strokes.',
      'For kind "reminder" (any "remind me ..." request, with or without a time): ALWAYS use the marker. Resolve the given time to a future ISO-8601 datetime in "at" (e.g. "tomorrow at 7 pm", "in 30 minutes"; use the current time given above). Reply text: one short line saying you are setting it up. Never say you cannot, never mention phone alarms or timers, and never ask a yes/no question first.',
      'Only add the action marker when the student clearly asks for a creation. Never add it for plain questions, explanations or greetings.',
      yesNote,
      ctxBlock,
      attachBlock,
    ].filter(Boolean).join(' ');
    const system = MODES[mode] + ' ' + extra;
    const out = await ai.chat({
      system, message: input, history, bookId: body.bookId,
      uid: who.uid, kind: 'chat', mode,
      version: ai.normalizeVersion(body.version || body.userVersion || '') || undefined,
      pdf: nativePdf ? { name: nativePdf.name, dataB64: nativePdf.fileB64 } : undefined,
    });
    const extracted = extractAction(String(out.reply || ''));
    const raw = extracted.raw;
    const action = extracted.action;
    /* Quiz mode: validated JSON only - the app renders it with its own
       template. Model-written HTML/scripts never render in the main page. */
    let quiz = null;
    let reply = raw.slice(0, 16000);
    if (mode === 'quiz') {
      quiz = extractQuizJson(raw);
      if (quiz) {
        reply = `Quiz ready: **${quiz.title}** - ${quiz.questions.length} question${quiz.questions.length === 1 ? '' : 's'}. It is open in your workspace - tap an answer to check yourself.`;
        if (quiz.tips) reply += '\n\nRevision tips: ' + quiz.tips;
      }
    }
    if (!reply) return sendJson(req, res, 502, { success: false, error: 'Sallie gave an empty answer' });
    return sendJson(req, res, 200, {
      success: true, reply, mode,
      version: out.version, versionLabel: out.versionLabel,
      action: action || undefined,
      quiz: quiz || undefined,
      /* Learner-facing privacy notice (shown once per session by the app). */
      notice: 'Your question and any attached files are sent to an external AI service (Sallie) to generate the answer.',
      attachments: attachments.map((a) => ({ id: a.id, name: a.name, kind: a.kind, chars: a.chars })),
    });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.status && err.status < 500 ? (err.message || 'Sallie could not answer') : 'Sallie is temporarily unavailable. Please retry.' });
  }
};
