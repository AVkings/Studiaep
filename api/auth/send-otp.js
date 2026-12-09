const { sendJson, sendOptions, requireMethod, readJsonBody, otpBase, otpHeaders, fetchUpstream, validIndianMobile, asId, rateLimit, sanitizeText } = require("../../lib/http");

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") return sendOptions(req, res);
  if (!requireMethod(req, res, ["POST"])) return;
  try {
    const body = await readJsonBody(req);
    const mobile = validIndianMobile(body.mobile);
    if (!mobile) return sendJson(req, res, 400, { success: false, error: "Enter a valid 10-digit Indian mobile number" });
    if (!rateLimit(req, res, "otp-send-ip", 12, 60_000)) return;
    if (!rateLimit(req, res, "otp-send-mobile:" + mobile, 5, 10 * 60_000)) return;
    const deviceId = sanitizeText(asId(body.deviceId || body.device_id, 128), 128) || `dev-${Date.now()}-${Math.random().toString(36).slice(2)}`;
    const base = otpBase();
    const payload = JSON.stringify({ mobile, device_id: deviceId, is_sms: "1", mobile_otp_login: 1, otp: "" });
    const headers = Object.assign({ "Content-Type": "application/json" }, otpHeaders());
    let upstream = await fetchUpstream(`${base}/check-user`, {
      method: "POST",
      headers,
      body: payload,
    });
    // The OTP provider intermittently rate-limits (429 / worker resource
    // errors); one short retry recovers most transient failures.
    if (!upstream.json || upstream.json.success !== true) {
      await new Promise((r) => setTimeout(r, 700));
      upstream = await fetchUpstream(`${base}/check-user`, {
        method: "POST",
        headers,
        body: payload,
      });
    }
    if (!upstream.json || upstream.json.success !== true) {
      if (upstream.json) return sendJson(req, res, 400, upstream.json);
      return sendJson(req, res, 502, {
        success: false,
        error: "OTP service is busy right now. Please try again in a few minutes.",
      });
    }
    return sendJson(req, res, 200, { success: true, deviceId, provider: upstream.json });
  } catch (err) {
    return sendJson(req, res, err.status || 500, { success: false, error: err.message || "Failed to send OTP" });
  }
};
