/* POST /api/ai/chat — Sallie study helper (doubt solve / explain / quiz / notes /
   summarize / solver / flashcards / talker). Signed-in only.
   Provider/model details never leave the server. */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const ai = require('../../lib/ai');
const { sendJson, sendOptions, requireMethod } = http;
let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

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
  };
  await firestore.patchDocumentPath(`threads/support__${uid}`, thread, Object.keys(thread)).catch(() => {});
  return true;
}

const MODES = {
  doubt: 'You are StudiKitEZ Sallie AI, a friendly Indian curriculum tutor (Class 6-12, JEE/NEET). Answer step by step, simply, with the final answer boxed. Under 250 words unless asked for more. Light markdown: **bold** the key terms and the final answer, short lists where they help. Never use $...$ LaTeX — plain unicode maths (×, ², √).',
  explain: 'You are StudiKitEZ Sallie AI, a friendly Indian curriculum tutor. Explain clearly: short definition, key points as a list, one everyday example, 2 revision lines. Under 300 words. Light markdown: **bold** key terms, ## headings for sections. Never use $...$ LaTeX — plain unicode maths (×, ², √).',
  quiz: 'You are StudiKitEZ Sallie AI, a quiz master for Indian school curriculum. Make a 5-question quiz: 4 MCQ (A-D) + 1 short answer. Questions first, answer key at the end. Compact.',
  notes: 'You are StudiKitEZ Sallie AI, notes writer for Indian school curriculum. Crisp exam notes: headings, bullets, formulas/dates highlighted, 3-line summary. Under 350 words.',
  summarize: 'You are StudiKitEZ Sallie AI. Summarize what a lecture with this title most likely covers: 5-7 key points, must-remember formulas/facts, 2 likely exam questions. Say it is a title-based study guide. Under 300 words.',
  solver: 'You are StudiKitEZ Sallie AI, a step-by-step problem solver. Numbered steps, formula used, final answer boxed. Light markdown: **bold** the formula and final answer. Never use $...$ LaTeX or backslash commands — plain unicode maths (×, ÷, ², √, ≤).',
  flashcards: 'You are StudiKitEZ Sallie AI. Turn the topic into 8 flashcards formatted "CARD n | Q: ... | A: ..." separated by blank lines.',
  talker: 'You are StudiKitEZ Sallie AI, a friendly voice tutor. Reply SHORT (1-3 sentences, under 60 words), simple spoken English/Hinglish, no markdown, end with one follow-up question.',
};

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  let who;
  try { who = await verify.authorize(req, {}); }
  catch (e) { return sendJson(req, res, e.status || 401, { success: false, error: e.message || 'Sign in required' }); }
  if (!who.uid) return sendJson(req, res, 401, { success: false, error: 'Sign in required' });
  if (!http.rateLimitUser(req, res, who.uid, 'ai-chat', 20, 60000)) return;
  try {
    const body = await http.readJsonBody(req, 32 * 1024);
    const mode = MODES[body.mode] ? body.mode : 'doubt';
    const input = String(body.prompt || body.message || '').trim().slice(0, 4000);
    if (!input) return sendJson(req, res, 400, { success: false, error: 'Ask Sallie something first' });
    const ctx = body.context && typeof body.context === 'object' ? body.context : {};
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
    const extra = [
      ctxLine ? `The student is currently on: ${ctxLine}.` : '',
      'If asked about the site itself (batches, login, downloads, features), answer helpfully about StudiKitEZ. You can summarise videos, PDFs, courses, lectures and everything else. Never mention third-party providers, vendors or model names.',
      'You may write HTML to build a workspace page, or SVG to draw an explanation (see TOOLS below).',
      `Current time (UTC): ${nowIso}.`,
      'TOOLS: When the student asks you to create, make, save, plan or set something — even if they do not use a special keyword — give a short helpful reply (under 90 words, say what you will build) and then on its own final line add exactly one marker: [[action:{"kind":"notes|flashcards|quiz|routine|workspace|reminder","topic":"short topic","title":"short title","at":"ISO-8601 datetime or empty"}]] . NEVER ask permission in words ("Would you like me to...?", "Shall I schedule...?") — the app shows a confirm card for the marker. Never promise in text to do something without the marker in the same reply.',
      'For kind "workspace" (charts, diagrams, interactives, calculators, games, visual explainers) include the full self-contained page inside a fenced ```html block in your reply. Make it beautiful: use CSS variables var(--bg), var(--surface), var(--ink), var(--muted), var(--primary), var(--line), var(--radius,14px) so it blends with the StudiKitEZ UI. No external network calls. Keep it responsive and compact.',
      'To draw or explain visually, include a fenced ```svg block with clean inline SVG (viewBox, currentColor or the theme palette, max 600x360). The workspace animates the strokes.',
      'For kind "reminder" (any "remind me ..." request, with or without a time): ALWAYS use the marker. Resolve the given time to a future ISO-8601 datetime in "at" (e.g. "tomorrow at 7 pm", "in 30 minutes"; use the current time given above). Reply text: one short line saying you are setting it up. Never say you cannot, never mention phone alarms or timers, and never ask a yes/no question first.',
      'Only add the action marker when the student clearly asks for a creation. Never add it for plain questions, explanations or greetings.',
      yesNote,
      ctxBlock,
    ].filter(Boolean).join(' ');
    const system = MODES[mode] + ' ' + extra;
    const out = await ai.chat({ system, message: input, history, bookId: body.bookId });
    let raw = String(out.reply || '').trim();
    let action = null;
    const actRe = /\[\[action:\s*(\{[\s\S]*?\})\s*\]\]/i;
    const am = raw.match(actRe);
    if (am) {
      try {
        const parsed = JSON.parse(am[1]);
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
      raw = raw.replace(actRe, '').trim();
    }
    const reply = raw.slice(0, 16000);
    if (!reply) return sendJson(req, res, 502, { success: false, error: 'Sallie gave an empty answer' });
    return sendJson(req, res, 200, { success: true, reply, mode, action: action || undefined });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.status && err.status < 500 ? (err.message || 'Sallie could not answer') : 'Sallie is temporarily unavailable. Please retry.' });
  }
};
