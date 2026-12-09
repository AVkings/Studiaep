/* Free Screens feed.
   Lets the team ship small content-only features (announcements, guides, new
   mini-pages, seasonal campaigns) without publishing a new Android build: the
   app renders whatever JSON this endpoint returns.

   Override the payload at runtime with the FREE_SCREENS_JSON env var (valid JSON
   with the same shape), or edit DEFAULT_SCREENS and redeploy the worker. */
'use strict';
const { sendJson, sendOptions, requireMethod, rateLimit } = require('../../lib/http');

const DEFAULT_SCREENS = {
  version: 1,
  screens: [
    {
      id: 'welcome-free-screens',
      emoji: '✨',
      title: 'New here? Start with the 3-step plan',
      subtitle: 'A tiny tour that ships with the app — no update needed.',
      badge: 'GUIDE',
      body:
        'Pick one batch, set a 30-minute daily goal and keep a 7-day streak. ' +
        'That is the whole system. Everything else is bonus.',
      bullets: [
        'Open Batches → choose your exam track',
        'Finish one lecture + one PDF note today',
        'Chat with Admin Support if anything breaks',
      ],
      ctaLabel: 'Open my batches',
      ctaUrl: 'studikitez://tab/batches',
      premium: false,
    },
  ],
};

function readScreens() {
  const raw = process.env.FREE_SCREENS_JSON;
  if (!raw) return DEFAULT_SCREENS;
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || !Array.isArray(parsed.screens)) return DEFAULT_SCREENS;
    return parsed;
  } catch (_) {
    return DEFAULT_SCREENS;
  }
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['GET'])) return;
  if (!rateLimit(req, res, 'free-screens', 120, 60_000)) return;
  const payload = readScreens();
  // Small TTL so freshly published screens appear quickly without hammering the
  // server, while still allowing offline clients to fall back to their cache.
  if (res && typeof res.setHeader === 'function') {
    res.setHeader('Cache-Control', 'public, max-age=60, stale-while-revalidate=300');
  }
  return sendJson(req, res, 200, payload);
};
