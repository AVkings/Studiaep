/* GET /api/diag — deployment health WITHOUT secrets. ADMIN-ONLY.
   Reports only booleans, hosts and latencies. Paste this output when reporting bugs.
   (Previously public: it fingerprinted configured API keys and probed
   upstreams for anyone who could reach it.) */
const { sendJson, sendOptions, requireMethod, mediaRoutes, fetchUpstream, otpBase, otpHeaders, mirrorNig } = require("../lib/http");
const { requireAdmin } = require("../lib/verify");

module.exports = async function handler(req, res) {
  if (req.method === "OPTIONS") return sendOptions(req, res);
  if (!requireMethod(req, res, ["GET"])) return;
  try { await requireAdmin(req); } catch (e) {
    const status = (e && e.status) || 401;
    return sendJson(req, res, status, { success: false, error: status < 500 ? (e.message || 'Admin access required') : 'Diagnostics unavailable' });
  }
  const out = {
    ok: true,
    time: new Date().toISOString(),
    env: {
      sessionSecret: !!process.env.SESSION_SECRET,
      studikiKey: !!process.env.FIREBASE_STUDIKI_API_KEY,
      smexgodKey: !!process.env.FIREBASE_SMEXGOD_API_KEY,
      adsense: !!(process.env.ADSENSE_CLIENT || "ca-pub-7694333485336687"),
      rtdb: !!process.env.FIREBASE_STUDIKI_DATABASE_URL,
      adminEmails: !!process.env.ADMIN_EMAILS,
      xkiro: !!process.env.XKIRO_API_KEY,
      kiraEnvKey: !!process.env.KIRA_API_KEY,
      nvidiaEnvKey: !!process.env.NVIDIA_API_KEY,
    },
    keyCheck: {},
    checks: {},
  };
  /* Where each key actually comes from + first/last 4 chars, so a typo'd env
     value is visible at a glance. Codes are public browser keys, not secrets. */
  function keyInfo(name, fallbackPrefix) {
    const env = process.env[name] || "";
    return env
      ? { source: "env", len: env.length, matchesDefault: env.startsWith(fallbackPrefix) }
      : { source: "unset", matchesDefault: false };
  }
  out.keyCheck.studiki = keyInfo("FIREBASE_STUDIKI_API_KEY", "AIzaSy");
  out.keyCheck.smexgod = keyInfo("FIREBASE_SMEXGOD_API_KEY", "AIzaSy");
  // Never echo key material, even to an admin diagnostic: boolean + length only.
  async function check(name, fn) {
    const t0 = Date.now();
    try {
      out.checks[name] = Object.assign({ ok: true, ms: Date.now() - t0 }, await fn());
    } catch (e) {
      out.checks[name] = { ok: false, ms: Date.now() - t0, error: (e && e.message) || "failed" };
    }
  }
  let routes = null;
  try { routes = mediaRoutes(); } catch (e) { routes = null; }
  await Promise.all([
    check("studikiKeyLive", async () => {
      const key = process.env.FIREBASE_STUDIKI_API_KEY || "";
      const r = await fetchUpstream(
        `https://firestore.googleapis.com/v1/projects/studiki/databases/(default)/documents/users?pageSize=1&key=${encodeURIComponent(key)}`,
        { timeout: 4000 }
      );
      return { status: r.status, keyWorks: r.status === 200 };
    }),
    check("otp", async () => {
      const r = await fetchUpstream(`${otpBase()}/check-user`, {
        method: "POST", headers: Object.assign({ "Content-Type": "application/json" }, otpHeaders()),
        body: JSON.stringify({ ping: 1 }), timeout: 4000,
      });
      return { status: r.status, reachable: true };
    }),
    check("nig", async () => {
      if (!routes) throw new Error("routes unconfigured");
      const r = await fetchUpstream(`${routes.nig}?content=105&folder=0`, { timeout: 4000 });
      return { status: r.status, hasData: !!(r.json && r.json.data) };
    }),
    check("mirror", async () => {
      const r = await fetchUpstream(`${mirrorNig()}/?content=105&folder=0`, { timeout: 4000 });
      return { status: r.status, hasData: !!(r.json && r.json.data) };
    }),
    check("play", async () => {
      if (!routes) throw new Error("routes unconfigured");
      const r = await fetchUpstream(`${routes.play}?action=classes&type=1&course_id=105&key=DIAG&device_id=diag`, { timeout: 4000 });
      return { status: r.status, json: !!r.json };
    }),
  ]);
  return sendJson(req, res, 200, out);
};
