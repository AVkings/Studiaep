const { sendJson, sendOptions, requireMethod, readJsonBody, asId, rateLimit, sanitizeText } = require("../../lib/http");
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
    if (!mobile) return sendJson(req, res, 400, { success: false, error: "Enter a valid 10-digit Indian mobile number" });
    if (!rateLimit(req, res, "otp-send-ip", 12, 60_000)) return;
    if (!rateLimit(req, res, "otp-send-mobile:" + mobile, 5, 10 * 60_000)) return;
    const deviceId = sanitizeText(asId(body.deviceId || body.device_id, 128), 128) || `dev-${Date.now()}-${Math.random().toString(36).slice(2)}`;
    const r = await nt.sendOtp(mobile, deviceId);
    if (!r.ok) {
      return sendJson(req, res, r.status >= 400 && r.status < 500 ? 400 : 502, r.json || { success: false, error: r.error || "OTP service is busy right now. Please try again." });
    }
    return sendJson(req, res, 200, { success: true, deviceId, provider: r.json || { success: true } });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || "Failed to send OTP" });
  }
};
