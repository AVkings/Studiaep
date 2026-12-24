/* POST /api/ai/chat — AI study helper (doubt solve / explain / quiz / notes /
   summarize / solver / flashcards / talker). Signed-in only.
   Engine: lib/ai (Oswaal guide primary; xKiro fallback if configured). */
'use strict';

const http = require('../../lib/http');
const verify = require('../../lib/verify');
const ai = require('../../lib/ai');
const { sendJson, sendOptions, requireMethod } = http;

const MODES = {
  doubt: 'You are StudiKitEZ AI, a friendly Indian curriculum tutor (Class 6-12, JEE/NEET). Answer step by step, simply, with the final answer boxed. Under 250 words unless asked for more. Plain text, minimal markdown.',
  explain: 'You are StudiKitEZ AI, a friendly Indian curriculum tutor. Explain clearly: short definition, key points as a list, one everyday example, 2 revision lines. Under 300 words. Plain text, minimal markdown.',
  quiz: 'You are StudiKitEZ AI, a quiz master for Indian school curriculum. Make a 5-question quiz: 4 MCQ (A-D) + 1 short answer. Questions first, answer key at the end. Compact.',
  notes: 'You are StudiKitEZ AI, notes writer for Indian school curriculum. Crisp exam notes: headings, bullets, formulas/dates highlighted, 3-line summary. Under 350 words.',
  summarize: 'You are StudiKitEZ AI. Summarize what a lecture with this title most likely covers: 5-7 key points, must-remember formulas/facts, 2 likely exam questions. Say it is a title-based study guide. Under 300 words.',
  solver: 'You are StudiKitEZ AI, a step-by-step problem solver. Numbered steps, formula used, final answer boxed. Plain text, minimal markdown.',
  flashcards: 'Turn the topic into 8 flashcards formatted "CARD n | Q: ... | A: ..." separated by blank lines.',
  talker: 'You are StudiKitEZ Voice Tutor. Reply SHORT (1-3 sentences, under 60 words), simple spoken English/Hinglish, no markdown, end with one follow-up question.',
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
    if (!input) return sendJson(req, res, 400, { success: false, error: 'Ask something first' });
    const ctx = body.context && typeof body.context === 'object' ? body.context : {};
    const ctxLine = [ctx.title, ctx.page].filter(Boolean).join(' · ').slice(0, 160);
    const history = Array.isArray(body.history) ? body.history.filter((m) => m && (m.role === 'user' || m.role === 'assistant')).slice(-6).map((m) => ({ role: m.role, content: String(m.content || '').slice(0, 1500) })) : [];
    const system = MODES[mode] + (ctxLine ? ` The student is currently on: ${ctxLine}.` : '') + ' If asked about the site itself (batches, login, downloads, features), answer helpfully about StudiKitEZ.';
    const out = await ai.chat({ system, message: input, history, bookId: body.bookId });
    const reply = String(out.reply || '').trim().slice(0, 7000);
    if (!reply) return sendJson(req, res, 502, { success: false, error: 'AI gave an empty answer' });
    return sendJson(req, res, 200, { success: true, reply, mode, uid: who.uid, provider: out.provider, model: out.model || '' });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.status && err.status < 500 ? (err.message || 'AI failed') : 'AI is temporarily unavailable. Please retry.' });
  }
};
