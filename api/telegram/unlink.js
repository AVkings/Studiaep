/* POST /api/telegram/unlink
   Called by the StudiKitEZ Telegram bot for the /signout command. Opts the
   user out of telegram verification: removes `telegram_users/{tgId}` reverse
   map and clears telegram fields on `users/{uid}`. Protected by the shared
   TELEGRAM_BOT_SECRET; identity comes only from Telegram `from.id`. */
'use strict';

const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText } = require('../../lib/http');
const telegram = require('../../lib/telegram');

function safeEqual(a, b) {
  const crypto = require('crypto');
  const left = Buffer.from(String(a || ''));
  const right = Buffer.from(String(b || ''));
  if (left.length !== right.length) return false;
  try { return crypto.timingSafeEqual(left, right); } catch { return false; }
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  try {
    if (!rateLimit(req, res, 'tg-unlink', 30, 10 * 60_000)) return;
    const secret = String(process.env.TELEGRAM_BOT_SECRET || '');
    if (!secret) return sendJson(req, res, 503, { success: false, error: 'Telegram verification is not configured' });
    const provided = String((req.headers && (req.headers['x-sk-bot-secret'] || req.headers['x-telegram-bot-api-secret-token'])) || '');
    if (!safeEqual(secret, provided)) return sendJson(req, res, 401, { success: false, error: 'Bot authorisation failed' });
    const body = await readJsonBody(req);
    const telegramUserId = sanitizeText(body.telegramUserId || body.telegram_id, 24);
    if (!/^\d{4,20}$/.test(telegramUserId)) return sendJson(req, res, 400, { success: false, error: 'Invalid Telegram account' });
    const result = await telegram.unlink(telegramUserId);
    return sendJson(req, res, 200, { success: true, unlinked: true, wasLinked: !!result.uid, uid: result.uid || null });
  } catch (err) {
    const status = err.status || 500;
    return sendJson(req, res, status, { success: false, error: status < 500 ? err.message || 'Could not unlink' : 'Unlinking is temporarily unavailable' });
  }
};
