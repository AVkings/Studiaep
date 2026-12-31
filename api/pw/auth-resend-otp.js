/* POST /api/pw/auth-resend-otp { phoneNumber, smsType } */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
async function readBody(req){ if(req.body&&typeof req.body==='object') return req.body; try{const chunks=[]; for await (const c of req) chunks.push(c); const t=Buffer.concat(chunks).toString('utf8'); return t?JSON.parse(t):{};}catch{return {};}}
module.exports = async function handler(req,res){
  if(req.method==='OPTIONS') return route.sendOptions(req,res);
  if(!route.requireGet(req,res,['POST'])) return;
  if(!route.rateLimit(req,res,'pw-otp-resend',8,60_000)) return;
  const body = await readBody(req);
  const r = await pw.resendOtp(req, globalThis.__SK_ENV__ || process.env, body);
  return route.sendJson(req,res,r.status,r.body,r.headers);
};
