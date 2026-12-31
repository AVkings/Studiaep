/* GET /api/pw/session - returns PW login status. POST logs out. */
'use strict';
const pw = require('../../lib/pw');
const route = require('../../lib/pw-route');
module.exports = async function handler(req,res){
  if(req.method==='OPTIONS') return route.sendOptions(req,res);
  if(!route.requireGet(req,res,['GET','POST'])) return;
  if(!route.rateLimit(req,res,'pw-session',60,60_000)) return;
  if(req.method==='POST') {
    const r = await pw.logout(req, globalThis.__SK_ENV__ || process.env);
    return route.sendJson(req,res,r.status,r.body,r.headers);
  }
  const r = await pw.sessionStatus(req, globalThis.__SK_ENV__ || process.env);
  return route.sendJson(req,res,r.status,r.body,r.headers);
};
