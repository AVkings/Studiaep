/* GET|POST /api/partner/messages
 * Tenant-isolated lobby. Data lives in partner_tenants/{clientId}/messages and
 * is invisible to every other tenant and to the public site.
 * Auth: Bearer skp1… (or x-sk-partner).
 */
'use strict';

const http = require('../../lib/http');
const partner = require('../../lib/partner');

function shape(m) {
  return {
    id: m.id || '',
    uid: m.uid || '',
    name: m.name || 'Learner',
    text: m.text || '',
    kind: m.kind === 'support' ? 'support' : 'chat',
    at: Number(m.at) || 0,
    mine: false,
  };
}

module.exports = async function handler(req, res) {
  const origin = partner.originOf(req);
  if (req.method === 'OPTIONS') return partner.options(res, origin);
  if (req.method !== 'GET' && req.method !== 'POST') {
    return partner.json(res, 405, { success: false, error: 'Use GET or POST' }, origin);
  }

  try {
    const who = await partner.requirePartner(req);
    const client = who.client;
    if (!partner.rateLimit(client.clientId, 1200, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Too many requests. Please slow down.' }, origin);
    }

    if (req.method === 'GET') {
      const rows = await partner.listMessages(client.clientId, 100);
      return partner.json(res, 200, {
        success: true,
        messages: rows.slice(-50).map((m) => {
          const s = shape(m);
          s.mine = m.uid === who.uid;
          if (!s.mine) s.uid = ''; // don't leak other members' uids
          return s;
        }),
      }, origin);
    }

    // POST — send a message.
    const used = partner.usedToday(client.clientId);
    if (used >= partner.quotaOf(client)) {
      return partner.json(res, 429, {
        success: false, code: 'quota', error: 'Daily request limit reached. Try again tomorrow.',
      }, origin);
    }
    const body = await http.readJsonBody(req);
    const text = partner.sanitizeText(body.text, 1000);
    if (!text) return partner.json(res, 400, { success: false, error: 'Message is empty' }, origin);
    if (!partner.rateLimit(`${client.clientId}:${who.uid}`, 30, 60_000)) {
      return partner.json(res, 429, { success: false, error: 'Slow down a little.' }, origin);
    }

    const saved = await partner.addMessage(req, client, who.uid, text, body.support ? 'support' : 'chat');
    partner.meter(req, client);
    if (body.support) {
      partner.audit(req, client.clientId, 'support_message', {
        uid: who.uid, host: who.host, ip: partner.clientIp(req),
      });
    }

    const user = await partner.profile(who.uid);
    return partner.json(res, 200, {
      success: true,
      message: { id: saved.id, uid: '', name: user.name, text, kind: body.support ? 'support' : 'chat', at: saved.at, mine: true },
    }, origin);
  } catch (err) {
    const status = (err && err.status) || 503;
    return partner.json(res, status, {
      success: false,
      error: status < 500 ? (err.message || 'Not signed in') : 'Service unavailable',
    }, origin);
  }
};
