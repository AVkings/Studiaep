/* message handler — membership gate + account linking + /me + /signout.
   Flow:
   1. /start (optionally with ?start=skv1_<token>)
   2. If the learner is not in the community group, show Join + "I've joined".
   3. Once membership is confirmed, redeem the token and link the account.
   /me        -> who you are + which StudiKitEZ account is linked.
   /signout   -> opt OUT of telegram verification (unlink from both sides). */
import { api } from "sdk";
import { isMember, joinKeyboard, verifyToken, verifyMessage, unlink, whoami, GROUP_INVITE } from "../lib/skbot.js";

const START = /^\/start(?:@[A-Za-z0-9_]+)?(?:\s+(\S+))?\s*$/;
const ME = /^\/me(?:@[A-Za-z0-9_]+)?\s*$/;
const SIGNOUT = /^\/(?:signout|unlink|optout|stop|verifyoff)(?:@[A-Za-z0-9_]+)?\s*$/i;
const HELP = /^\/(?:help|about)(?:@[A-Za-z0-9_]+)?\s*$/i;

function displayName(from) {
  const name = [from.first_name, from.last_name].filter(Boolean).join(" ").trim();
  return name || from.username || ("id " + from.id);
}

async function handleMe(message) {
  const from = message.from;
  const info = await whoami(from);
  const member = await isMember(from.id);
  const lines = [];
  lines.push("👤 *You are:* " + displayName(from));
  if (from.username) lines.push("🔹 Telegram: @" + from.username);
  lines.push("🆔 Telegram id: `" + from.id + "`");
  lines.push("👥 Community group: " + (member === true ? "member ✅" : member === null ? "couldn't check" : "not a member ❌"));
  lines.push("");
  if (info && info.linked && info.account) {
    const a = info.account;
    lines.push("✅ *Telegram verification:* linked");
    lines.push("🔗 StudiKitEZ account: " + (a.displayName || a.email || a.mobile || a.uid));
    if (a.email) lines.push("📧 " + a.email);
    if (a.mobile) lines.push("📱 " + a.mobile);
    lines.push("🆔 Account id: `" + a.uid + "`");
    lines.push("");
    lines.push("Opt out anytime with /signout.");
  } else {
    lines.push("❌ *Telegram verification:* not linked");
    lines.push("");
    lines.push("Sign in on the site and tap “Verify with Telegram”, or open the link the site gives you.");
    lines.push("Community group: " + GROUP_INVITE);
  }
  await api.sendMessage({ chat_id: message.chat.id, text: lines.join("\n"), parse_mode: "Markdown", disable_web_page_preview: true });
}

async function handleSignout(message) {
  const result = await unlink(message.from);
  if (result.ok) {
    await api.sendMessage({
      chat_id: message.chat.id,
      text:
        "🚪 Signed out.\n\n" +
        (result.wasLinked ? "Your Telegram is no longer linked to a StudiKitEZ account, and telegram verification is turned off.\n\n" : "You weren't linked, so nothing changed.\n\n") +
        "To verify again later, sign in on the site and tap “Verify with Telegram”. You can always check /me.",
    });
  } else {
    await api.sendMessage({ chat_id: message.chat.id, text: "Couldn't sign out just now. Please try again in a minute." });
  }
}

export default async function (message) {
  if (!message || !message.chat || message.chat.type !== "private" || !message.from || message.from.is_bot) return;
  const text = String(message.text || "").trim();

  // /me and /signout work regardless of group membership.
  if (ME.test(text)) return handleMe(message);
  if (SIGNOUT.test(text)) return handleSignout(message);
  if (HELP.test(text)) {
    await api.sendMessage({
      chat_id: message.chat.id,
      text:
        "StudiKitEZ bot\n\n" +
        "/start — begin & link your account\n" +
        "/me — see who you are + linked account\n" +
        "/signout — opt out of telegram verification (unlink)\n" +
        "/help — this message",
    });
    return;
  }

  if (!/^\/start\b/.test(text)) return;
  const match = text.match(START);
  const payload = (match && match[1]) || "";
  const token = /^skv1_[A-Za-z0-9_-]{43}$/.test(payload) ? payload.slice(5) : "";

  const member = await isMember(message.from.id);
  if (member !== true) {
    await api.sendMessage({
      chat_id: message.chat.id,
      text:
        "👋 Welcome to StudiKitEZ!\n\n" +
        (member === null
          ? "I couldn't check the community group just now. Join the group, then tap the button below to retry."
          : "Join our community group first, then tap “I've joined — verify”."),
      reply_markup: joinKeyboard(token),
    });
    return;
  }

  if (!token) {
    await api.sendMessage({
      chat_id: message.chat.id,
      text: "✅ You're in the community group.\n\nTo link Telegram to your StudiKitEZ account, sign in on the site and tap “Verify with Telegram”.\n\n/me shows your status · /signout opts out.",
    });
    return;
  }

  const result = await verifyToken(token, message.from);
  await api.sendMessage({ chat_id: message.chat.id, text: verifyMessage(result) });
}
