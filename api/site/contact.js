/* POST /api/site/contact
   Public contact-form + waitlist intake. Written server-side so Firestore
   rules can deny all client writes to contact_messages / waitlist.
   Signed-in callers get their uid attached automatically. */
'use strict';

const crypto = require('crypto');
const { sendJson, sendOptions, requireMethod, readJsonBody, rateLimit, sanitizeText, validEmail } = require('../../lib/http');
const verify = require('../../lib/verify');

let firestore = null;
try { firestore = require('../../lib/firestore-admin'); } catch { firestore = null; }

function digits10(value) {
  const d = String(value || '').replace(/\D/g, '').slice(-10);
  return /^[6-9]\d{9}$/.test(d) ? d : '';
}

module.exports = async function handler(req, res) {
  if (req.method === 'OPTIONS') return sendOptions(req, res);
  if (!requireMethod(req, res, ['POST'])) return;
  if (!firestore) return sendJson(req, res, 503, { success: false, error: 'Contact service unavailable' });
  if (!rateLimit(req, res, 'site-contact', 10, 60_000)) return;

  try {
    const body = await readJsonBody(req, 8 * 1024);
    const action = sanitizeText(body.action || 'contact', 20);
    let uid = '';
    try {
      const who = await verify.authorize(req, {});
      if (who && who.uid && /^[A-Za-z0-9_.:-]{1,128}$/.test(who.uid)) uid = who.uid;
    } catch { /* anonymous visitor */ }

    if (action === 'waitlist') {
      const contact = validEmail(body.contact) || digits10(body.contact);
      if (!contact) return sendJson(req, res, 400, { success: false, error: 'Enter a valid email or 10-digit mobile' });
      const platform = sanitizeText(body.platform || '', 40);
      const ref = sanitizeText(body.ref || '', 128);
      const id = `wl_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
      await firestore.createDocument('waitlist', id, {
        contact: { stringValue: contact },
        platform: { stringValue: platform },
        ref: { stringValue: ref },
        uid: { stringValue: uid },
        at: { integerValue: String(Date.now()) },
      });
      return sendJson(req, res, 200, { success: true, id });
    }

    if (action !== 'contact') return sendJson(req, res, 400, { success: false, error: 'Unknown action' });

    const name = sanitizeText(body.name || '', 80);
    const email = validEmail(body.email) || digits10(body.email);
    const subject = sanitizeText(body.subject || '', 140) || '(no subject)';
    const message = sanitizeText(body.message || '', 2000);
    if (!name || !email || message.length < 3) {
      return sendJson(req, res, 400, { success: false, error: 'Name, a valid contact and a message are required' });
    }
    const id = `cm_${Date.now()}_${crypto.randomBytes(4).toString('hex')}`;
    await firestore.createDocument('contact_messages', id, {
      name: { stringValue: name },
      email: { stringValue: email },
      uid: { stringValue: uid },
      subject: { stringValue: subject },
      message: { stringValue: message },
      status: { stringValue: 'open' },
      at: { integerValue: String(Date.now()) },
    });
    return sendJson(req, res, 200, { success: true, id });
  } catch (error) {
    const status = error.status || 500;
    if (status >= 500) console.error('[CONTACT]', error && error.message);
    return sendJson(req, res, status, {
      success: false,
      error: status < 500 ? error.message || 'Could not send' : 'Contact service temporarily unavailable',
    });
  }
};
