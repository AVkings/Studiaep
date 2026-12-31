const { sendJson, sendOptions, requireMethod, readJsonBody, asId, rateLimit } = require("../../lib/http");
const { mintSession } = require("../../lib/verify");
let nt = null;
try { nt = require('../../lib/nexttoppers'); } catch { nt = null; }

function validIndianMobile(value) {
  const digits = String(value || "").replace(/\D/g, "").slice(-10);
  return /^[6-9]\d{9}$/.test(digits) ? digits : null;
}

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") return sendOptions(req, res);
  if (!requireMethod(req, res, ["POST"])) return;
  try {
    if (!nt) return sendJson(req, res, 503, { success: false, error: "OTP service unavailable" });
    const body = await readJsonBody(req);
    const mobile = validIndianMobile(body.mobile);
    const otp = String(body.otp || "").trim();
    const deviceId = asId(body.deviceId || body.device_id, 128);
    if (!mobile) return sendJson(req, res, 400, { success: false, error: "Enter a valid 10-digit Indian mobile number" });
    if (!/^\d{4,8}$/.test(otp)) return sendJson(req, res, 400, { success: false, error: "Enter the OTP you received" });
    if (!deviceId) return sendJson(req, res, 400, { success: false, error: "Missing device id" });
    if (!rateLimit(req, res, "otp-verify-ip", 15, 60_000)) return;
    if (!rateLimit(req, res, "otp-verify-mobile:" + mobile, 8, 10 * 60_000)) return;

    const r = await nt.verifyOtp(mobile, otp, deviceId);
    if (!r.ok) {
      return sendJson(req, res, 400, (r.json && typeof r.json === 'object') ? r.json : { success: false, error: r.error || "Invalid OTP" });
    }

    const out = (r.json && typeof r.json === 'object') ? Object.assign({}, r.json) : { success: true };
    out.success = true;
    // Backend-signed session: proves this device passed OTP, no Firebase needed.
    out.session = mintSession("phone_" + mobile, "phone");
    // Frontend compatibility: login.html stores r.data.accessToken as studybee_token.
    if (!out.data || typeof out.data !== 'object') out.data = {};
    if (!out.data.accessToken) out.data.accessToken = r.token || out.session;
    out.nexttoppers = { tokenSaved: !!r.saved, hasToken: !!r.token };
    if (r.token) out.ntToken = r.token;
    return sendJson(req, res, 200, out);
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || "Invalid OTP" });
  }
};
