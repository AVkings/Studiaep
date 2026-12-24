'use strict';
/* lib/ai.js — Oswaal AI client (primary) + xKiro fallback.
   Oswaal: POST https://oswaal.ai/api/chat {chat_type:index/desk?, message, stream:true}
   SSE events: metadata/status/content/final_response/done. No auth header.
   Guide mode = general tutor; ask mode = book-based (requires book_id).
   We steer behaviour by prefixing an instruction block to the message
   (verified live), and prefer final_response.content, else concatenated
   content chunks. */

function extractFinal(text) {
  let final = '';
  let chunks = '';
  let usage = null;
  let model = '';
  let seconds = 0;
  for (const rawLine of String(text || '').split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line.startsWith('data:')) continue;
    const payload = line.slice(5).trim();
    if (!payload || payload === '[DONE]') continue;
    let ev;
    try { ev = JSON.parse(payload); } catch { continue; }
    if (!ev || typeof ev !== 'object') continue;
    if (ev.type === 'content' && typeof ev.content === 'string') chunks += ev.content;
    if (ev.type === 'final_response') {
      if (typeof ev.content === 'string') final = ev.content;
      if (ev.token_usage) { usage = ev.token_usage; model = String(ev.token_usage.model || ''); }
      if (ev.processing_time) seconds = Number(ev.processing_time) || seconds;
    }
    if (ev.type === 'done' && ev.processing_time) seconds = Number(ev.processing_time) || seconds;
  }
  return { reply: (final || chunks || '').trim(), usage, model, seconds };
}

async function oswaalChat({ system, message, history, bookId, timeoutMs }) {
  const base = String(process.env.OSWAAL_BASE_URL || 'https://oswaal.ai').replace(/\/+$/, '');
  const hist = Array.isArray(history) ? history.slice(-6) : [];
  const histText = hist.length
    ? '\nConversation so far:\n' + hist.map((m) => `${m.role === 'assistant' ? 'Teacher' : 'Student'}: ${String(m.content || '').slice(0, 1200)}`).join('\n') + '\n'
    : '';
  const full = (system ? `INSTRUCTION: ${system}\n` : '') + histText + `\nStudent: ${message}`;
  const useAsk = bookId != null && String(bookId).trim() !== '';
  const body = { chat_type: useAsk ? 'ask' : 'guide', message: full.slice(0, 6000), stream: true };
  if (useAsk) body.book_id = String(bookId).trim().slice(0, 32);
  if (hist.length) body.conversation_history = hist.slice(-6).map((m) => ({ role: m.role, content: String(m.content || '').slice(0, 1200) }));

  const ctrl = new AbortController();
  const budget = Math.min(Number(timeoutMs) || 30000, 45000);
  const timer = setTimeout(() => ctrl.abort('timeout'), budget);
  try {
    const res = await fetch(base + '/api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(body),
      signal: ctrl.signal,
    });
    const text = await res.text();
    if (!res.ok) {
      let msg = 'HTTP ' + res.status;
      try { const j = JSON.parse(text); msg = j.error || j.message || msg; } catch {}
      throw Object.assign(new Error(String(msg).slice(0, 200)), { status: res.status >= 500 ? 502 : 400 });
    }
    const parsed = extractFinal(text);
    if (!parsed.reply) throw Object.assign(new Error('AI gave an empty answer'), { status: 502 });
    return { reply: parsed.reply, provider: 'oswaal', model: parsed.model || 'gemini-3.8-flash', usage: parsed.usage, seconds: parsed.seconds };
  } finally { clearTimeout(timer); }
}

async function xkiroChat({ system, message, history }) {
  const key = String(process.env.XKIRO_API_KEY || '').trim();
  if (!key) throw Object.assign(new Error('AI not configured'), { status: 503 });
  const messages = [];
  if (system) messages.push({ role: 'system', content: system });
  for (const m of (history || []).slice(-6)) {
    if (m && (m.role === 'user' || m.role === 'assistant')) messages.push({ role: m.role, content: String(m.content || '').slice(0, 2000) });
  }
  messages.push({ role: 'user', content: message });
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort('timeout'), 30000);
  try {
    const res = await fetch('https://api.xkiro.com/v1/chat/completions', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
      body: JSON.stringify({ model: process.env.XKIRO_MODEL || 'qwen/qwen3.8-omni-flash:free', messages, max_tokens: 900, temperature: 0.7 }),
      signal: ctrl.signal,
    });
    const text = await res.text().catch(() => '');
    let j = null;
    try { j = JSON.parse(text); } catch {}
    const reply = j && j.choices && j.choices[0] && j.choices[0].message ? String(j.choices[0].message.content || '').trim() : '';
    if (!res.ok || !reply) throw Object.assign(new Error((j && (j.error || j.message)) || ('AI upstream HTTP ' + res.status)), { status: 502 });
    return { reply, provider: 'xkiro', model: process.env.XKIRO_MODEL || '' };
  } finally { clearTimeout(timer); }
}

async function chat(opts) {
  const prefer = String(process.env.AI_PROVIDER || 'oswaal').toLowerCase();
  const order = prefer === 'xkiro' ? ['xkiro', 'oswaal'] : ['oswaal', 'xkiro'];
  let lastErr = null;
  for (const p of order) {
    try {
      if (p === 'oswaal') return await oswaalChat(opts);
      return await xkiroChat(opts);
    } catch (e) {
      lastErr = e;
      // Only fall through on upstream-ish failures; config errors also fall through.
      console.warn('[AI] provider ' + p + ' failed:', e && e.message);
    }
  }
  throw lastErr || Object.assign(new Error('AI failed'), { status: 502 });
}

module.exports = { chat, oswaalChat, xkiroChat, extractFinal };
