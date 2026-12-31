/* StudiKitEZ Messages — Discord-style workspace
   Community room, DMs, study groups, 1:1 + group voice/video calls,
   Sallie AI mentions, support auto-replies and admin handover summaries. */
(function () {
  "use strict";
  var ui = window.SK.ui, fb = window.SK.fb, api = window.SK.api;
  var $ = function (id) { return document.getElementById(id); };
  var $$ = function (sel) { return Array.prototype.slice.call(document.querySelectorAll(sel)); };

  var user = null, isAdmin = false, thread = "community";
  var off = null, typingOff = null, typingClear = null, typingLast = 0, presenceOff = null, presenceMap = {};
  var threads = [], groups = [], groupCache = {}, supportRows = [], supportRowsByUid = {};
  var ephemeralDMs = {}, nameCache = {};
  var current = { kind: "community", label: "", isGroup: false, supportUid: "", adminSupportUid: "", peer: "" };
  var aiTyping = "", aiPending = 0, actualTyping = [];
  var supportBusy = false, sendingAdmin = false;

  /* ---------------- emoji set ---------------- */
  var EMOTES = ['👍', '❤️', '😂', '🎉', '🔥', '💡', '📚', '✨', '🎯', '🆘'];
  function randomEmote() { return EMOTES[Math.floor(Math.random() * EMOTES.length)]; }

  /* ---------------- helpers ---------------- */
  function esc(s) {
    return String(s === null || s === undefined ? "" : s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }
  function renderText(text) {
    if (!text) return "";
    var out = esc(text);
    // Bold: **text**
    out = out.replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>');
    // Italic: *text* (bold was already replaced, so no lookbehind needed)
    out = out.replace(/\*([^*\n]+?)\*/g, '<i>$1</i>');
    // Underline: __text__ (if ever used)
    // Highlight:==text== (simulated with span)
    out = out.replace(/==([^=]+)==/g, '<span class="highlight">$1</span>');
    // @sallie mention
    out = out.replace(/(^|[^A-Za-z0-9_])@sallie\b/gi, function (_, pre) {
      return pre + '<span class="d-mention">@sallie</span>';
    });
    // Code: `text`
    out = out.replace(/`([^`]+)`/g, '<code>$1</code>');
    return out;
  }
  function initials(name) {
    var s = String(name || "?").replace(/^\+91\s*/, "").replace(/^@/, "").trim();
    return s ? s.charAt(0).toUpperCase() : "?";
  }
  function timeAgo(ms) {
    if (!ms) return "";
    var s = Math.floor((Date.now() - Number(ms)) / 1000);
    if (s < 60) return "now";
    if (s < 3600) return Math.floor(s / 60) + "m";
    if (s < 86400) return Math.floor(s / 3600) + "h";
    return Math.floor(s / 86400) + "d";
  }
  function fmtTime(ms) {
    try { return new Date(Number(ms) || Date.now()).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }); }
    catch (e) { return ""; }
  }
  function displayName() {
    if (!user) return "Learner";
    return isAdmin ? "Admin" : String(user.displayName || user.email || "Learner").slice(0, 40);
  }
  function isOnline(uid) {
    var p = presenceMap[uid];
    return !!(p && Date.now() - (Number(p.at) || 0) < 90000);
  }
  function peerUidOf(threadId) {
    var s = String(threadId || "");
    if (!s || s === "community" || s.indexOf("support__") === 0 || s.indexOf("grp_") === 0) return "";
    var parts = s.split("__");
    if (parts.length !== 2 || !user) return "";
    if (parts[0] === user.uid) return parts[1];
    if (parts[1] === user.uid) return parts[0];
    return "";
  }
  function sallieMentioned(text) { return /(^|[^A-Za-z0-9_])@sallie(?:\s+ai)?(?=$|[^A-Za-z0-9_])/i.test(String(text || "")); }
  function resolveNames(uids) {
    var missing = (uids || []).map(String).filter(function (uid) { return uid && !nameCache[uid]; }).filter(function (v, i, a) { return a.indexOf(v) === i; });
    if (!missing.length) return Promise.resolve();
    return fb.userNames(missing).then(function (map) {
      Object.keys(map || {}).forEach(function (k) { if (map[k]) nameCache[k] = map[k]; });
    }).catch(function () {});
  }
  function toast(title, msg) { try { ui.toast(title, msg); } catch (e) {} }

  /* ---------------- boot ---------------- */
  ui.boot({ login: true, status: "Opening messages…" }).catch(function () {});
  ui.load(true);
  fb.requireLogin("msgs.html").then(function (u) {
    user = u;
    nameCache[u.uid] = String(u.displayName || u.email || "You");
    ui.nav(); ui.telegramNag(); ui.authArea();
    $("me-ava").textContent = initials(u.displayName || u.email || "Y");
    $("me-name").textContent = String(u.displayName || "Learner").slice(0, 26);
    $("call-local-ava").textContent = initials(u.displayName || "Y");
    return fb.isAdmin(u.uid).catch(function () { return false; });
  }).then(function (admin) {
    isAdmin = !!admin;
    $("support-admin").style.display = isAdmin ? "block" : "none";
    renderRooms();
    openThread("community");
    loadThreads();
    loadGroups();
    fb.watchInbox(user.uid, renderInbox);
    watchCalls();
    presenceOff = fb.watchPresence(function (map) { presenceMap = map || {}; applyPresence(); });
    if (isAdmin) loadSupportInbox();
  }).catch(function () { ui.load(false); });

  /* ---------------- sidebar ---------------- */
  function makeItem(opts) {
    var b = document.createElement("button");
    b.type = "button";
    b.className = "d-item";
    if (opts.threadId) b.setAttribute("data-thread", opts.threadId);
    b.innerHTML = '<span class="ava' + (opts.avaClass ? " " + opts.avaClass : "") + '"></span><span class="txt"><b></b><span></span></span>' + (opts.time ? '<span class="meta"></span>' : "");
    b.querySelector(".ava").textContent = opts.ava || initials(opts.label);
    var bEl = b.querySelector(".txt b");
    bEl.textContent = opts.label || "Conversation";
    if (opts.badgeHtml) bEl.insertAdjacentHTML("beforeend", opts.badgeHtml);
    b.querySelector(".txt span").textContent = opts.sub || "";
    if (opts.time) b.querySelector(".meta").textContent = opts.time;
    if (opts.online) {
      var dot = document.createElement("i"); dot.className = "online-dot"; b.querySelector(".ava").appendChild(dot);
    }
    b.addEventListener("click", function () { if (opts.onClick) opts.onClick(); });
    return b;
  }

  function applyActiveThread() {
    $$(".d-item[data-thread]").forEach(function (b) {
      b.classList.toggle("on", b.getAttribute("data-thread") === thread);
    });
  }
  function setRail(which) { /* kept for older callers; the rail is gone */ }
  function applyPresence() {
    $$(".d-item[data-peer]").forEach(function (b) {
      var peer = b.getAttribute("data-peer"); if (!peer) return;
      var ava = b.querySelector(".ava"); if (!ava) return;
      var dot = ava.querySelector(".online-dot");
      if (isOnline(peer)) { if (!dot) { dot = document.createElement("i"); dot.className = "online-dot"; ava.appendChild(dot); } }
      else if (dot) dot.remove();
    });
    updateHeaderSub();
  }

  function renderRooms() {
    var host = $("room-list");
    host.innerHTML = "";
    host.appendChild(makeItem({
      threadId: "community", label: "Community room", sub: "Everyone can talk here",
      ava: "#", time: "live", onClick: function () { openThread("community"); }
    }));
    host.appendChild(makeItem({
      threadId: fb.supportThreadId(user.uid), label: "Admin support", sub: "Sallie + the StudiKitEZ team",
      ava: "S", avaClass: "bot", onClick: function () { openThread(fb.supportThreadId(user.uid), "Admin support"); }
    }));
    applyActiveThread();
  }

  function prependEphemeralDMs(host, actualIds) {
    var ids = Object.keys(ephemeralDMs);
    ids.forEach(function (id) {
      if (actualIds[id]) { delete ephemeralDMs[id]; return; }
      var info = ephemeralDMs[id] || {};
      var other = peerUidOf(id);
      var nm = nameCache[other] || info.name || "Learner";
      host.appendChild(makeItem({
        threadId: id, label: nm, sub: "Start the conversation", ava: initials(nm), time: timeAgo(info.at || Date.now()),
        online: isOnline(other), onClick: function () { openThread(id, nm); }
      }));
    });
  }

  function loadThreads() {
    if (!user) return Promise.resolve();
    return fb.myThreads().then(function (list) {
      threads = (list || []).filter(function (t) {
        return t.id && t.id !== "community" && String(t.id).indexOf("support__") !== 0 && String(t.id).indexOf("grp_") !== 0 && t.kind !== "group";
      });
      var peers = threads.map(function (t) { return peerUidOf(t.id); }).filter(Boolean);
      return resolveNames(peers).then(function () {
        var host = $("thread-list");
        if (!host) return;
        host.innerHTML = "";
        var actualIds = {};
        if (!threads.length && !Object.keys(ephemeralDMs).length) {
          host.innerHTML = '<div class="d-empty">No direct messages yet. Search a learner above or tap ＋.</div>';
          return;
        }
        threads.forEach(function (t) {
          actualIds[t.id] = true;
          var other = peerUidOf(t.id);
          var nm = (other && nameCache[other]) || "Learner";
          var preview = t.lastText || "Start the conversation";
          if (t.lastBy === user.uid) preview = "You: " + preview;
          var item = makeItem({
            threadId: t.id, label: nm, sub: preview, ava: initials(nm), time: timeAgo(t.lastAt),
            online: other && isOnline(other), onClick: function () { openThread(t.id, nm); }
          });
          if (other) item.setAttribute("data-peer", other);
          host.appendChild(item);
        });
        prependEphemeralDMs(host, actualIds);
        applyActiveThread(); applyPresence();
      });
    }).catch(function () {
      var host = $("thread-list");
      if (host) host.innerHTML = '<div class="d-empty">Could not load chats.</div>';
    });
  }

  function loadGroups() {
    if (!user) return Promise.resolve();
    return fb.myGroups().then(function (list) {
      groups = list || [];
      groups.forEach(function (g) { groupCache[g.id] = Object.assign({}, groupCache[g.id] || {}, g); });
      var host = $("group-list"); if (!host) return;
      host.innerHTML = "";
      if (!groups.length) {
        host.innerHTML = '<div class="d-empty">No study groups yet. Tap ＋ to create one and invite learners.</div>';
        return;
      }
      groups.forEach(function (g) {
        var preview = "No messages yet";
        if (g.lastText) {
          var who = g.lastBy === user.uid ? "You" : (g.lastByName || "");
          preview = (who ? who + ": " : "") + g.lastText;
        }
        var count = Array.isArray(g.members) ? g.members.length : 1;
        host.appendChild(makeItem({
          threadId: g.id, label: g.name || "Study group", sub: count + " member" + (count === 1 ? "" : "s") + " · " + preview,
          ava: initials(g.name || "G"), avaClass: "group", time: timeAgo(g.lastAt),
          onClick: function () { openThread(g.id, g.name || "Study group"); }
        }));
      });
      applyActiveThread();
    }).catch(function () {});
  }

  function aiHeadline(summary) {
    var s = String(summary || "").trim();
    var m = s.match(/(?:^|\n)\s*ISSUE\s*:\s*(.+)/i);
    var line = m ? m[1] : s.split(/\n/)[0] || s;
    return String(line).replace(/\s+/g, " ").slice(0, 72);
  }
  function aiBadge(row) {
    if (!row || !row.aiSummary) return "";
    var pr = String(row.aiPriority || "").toLowerCase();
    var cls = (pr === "urgent" || pr === "high") ? " " + pr : "";
    return '<span class="d-badge-ai' + cls + '">✦ ' + esc(pr || "summary") + "</span>";
  }
  function adminSupportName(uid) {
    var row = supportRowsByUid[uid];
    if (row && row.name) return row.name;
    if (nameCache[uid]) return nameCache[uid];
    if (uid && uid.indexOf("phone_") === 0) return "+91 " + uid.slice(6);
    return current.label || "Learner";
  }

  function loadSupportInbox() {
    if (!isAdmin || !user) return Promise.resolve();
    return fb.authHeaders().catch(function () { return {}; }).then(function (headers) {
      return api.request("GET", "/api/admin/support", { headers: headers, timeout: 15000 });
    }).then(function (res) {
      supportRows = (res && res.rows) || [];
      supportRowsByUid = {};
      var host = $("support-list"); if (!host) return;
      host.innerHTML = "";
      if (!supportRows.length) {
        host.innerHTML = '<div class="d-empty">No support conversations yet.</div>';
      } else {
        supportRows.forEach(function (r) {
          supportRowsByUid[r.uid] = r;
          var name = adminSupportName(r.uid);
          var sub = r.aiSummary ? aiHeadline(r.aiSummary) : (r.lastText || "Support request");
          if (r.banned) sub = "Banned · " + sub;
          host.appendChild(makeItem({
            threadId: "support__" + r.uid, label: name, sub: sub, ava: initials(name), avaClass: "admin",
            badgeHtml: aiBadge(r), time: timeAgo(r.lastAt),
            onClick: function () { openThread("support__" + r.uid, name, { adminSupportUid: r.uid }); }
          }));
        });
      }
      applyActiveThread();
      if (current.kind === "admin_support") { renderHeader(); renderSupportBanner(); }
    }).catch(function () {
      var host = $("support-list");
      if (host && !host.querySelector(".d-item")) host.innerHTML = '<div class="d-empty">Support inbox unavailable.</div>';
    });
  }

  function renderInbox(rows) {
    var host = $("inbox-list"); if (!host) return;
    if (!rows) { host.innerHTML = '<div class="d-empty">Unavailable.</div>'; return; }
    var mine = rows.filter(function (m) { return m.from !== user.uid; });
    host.innerHTML = "";
    if (!mine.length) { host.innerHTML = '<div class="d-empty">You are all caught up.</div>'; return; }
    mine.slice(0, 14).forEach(function (m) {
      var el = document.createElement("div");
      el.className = "d-notice";
      var adminNote = m.authorRole === "admin" || m.from === "admin" || m.kind === "report_reply";
      var who = adminNote ? (m.fromName || "Studio team") : (m.fromName || "Learner");
      el.innerHTML = "<b></b><p></p><small></small>";
      el.querySelector("b").textContent = who + (m.read ? "" : " · new");
      el.querySelector("p").textContent = m.text || "";
      var where = "";
      if (m.thread) where = String(m.thread).indexOf("grp_") === 0 ? " · group" : (String(m.thread).indexOf("support__") === 0 ? " · support" : " · chat");
      el.querySelector("small").textContent = timeAgo(m.at) + where;
      el.addEventListener("click", function () {
        var tid = m.thread || (String(m.from).indexOf("support__") === 0 ? m.from : fb.threadId(user.uid, m.from));
        if (String(m.from).indexOf("support__") === 0 && !m.thread) tid = m.from;
        openThread(tid, m.fromName || "Admin");
        if (!m.read) fb.markInboxRead(user.uid, m.id).catch(function () {});
      });
      host.appendChild(el);
      if (!m.read) fb.markInboxRead(user.uid, m.id).catch(function () {});
    });
  }

  /* ---------- emoji quick replies in composer ---------- */
  function renderEmojiQuick(input) {
    var host = $("chat-emoji"); if (!host) return;
    host.innerHTML = "";
    EMOTES.slice(0, 6).forEach(function (e) {
      var b = document.createElement("button");
      b.type = "button";
      b.className = "chat-emoji";
      b.textContent = e;
      b.title = "Send " + e;
      b.addEventListener("click", function () {
        var start = input.selectionStart, end = input.selectionEnd;
        var before = input.value.slice(0, start), after = input.value.slice(end);
        input.value = before + e + " " + after;
        input.focus();
        input.setSelectionRange(Math.min(before.length + 2, input.value.length), Math.min(before.length + 2, input.value.length));
        autoGrowInput();
      });
      host.appendChild(b);
    });
    // "More emotes" button
    var more = document.createElement("button");
    more.type = "button"; more.className = "chat-emoji"; more.textContent = "😄"; more.title = "More emotes";
    more.addEventListener("click", function () {
      EMOTES.forEach(function (e) {
        if (!host.querySelector('[title="Send ' + e + '"]')) {
          var b = document.createElement("button");
          b.type = "button"; b.className = "chat-emoji"; b.textContent = e; b.title = "Send " + e;
          b.addEventListener("click", function () {
            var input = $("msg-input");
            var start = input.selectionStart, end = input.selectionEnd;
            var before = input.value.slice(0, start), after = input.value.slice(end);
            input.value = before + e + " " + after;
            input.focus();
            input.setSelectionRange(Math.min(before.length + 2, input.value.length), Math.min(before.length + 2, input.value.length));
            autoGrowInput();
          });
          host.appendChild(b);
        }
      });
    });
    host.appendChild(more);
  }

  /* ---------------- header / composer / banner ---------------- */
  function renderHeader() {
    var ava = $("chat-ava"), title = $("chat-title");
    ava.className = "d-head-ava";
    var voice = $("chat-voice"), video = $("chat-video"), membersBtn = $("chat-members"), sumBtn = $("chat-summarize");
    voice.style.display = "none"; video.style.display = "none"; membersBtn.style.display = "none"; sumBtn.style.display = "none";
    if (current.kind === "community") {
      ava.textContent = "#"; title.textContent = "Community room";
    } else if (current.kind === "support") {
      ava.textContent = "S"; ava.classList.add("bot"); title.textContent = "Admin support";
      voice.style.display = "grid"; video.style.display = "grid";
      voice.title = "Call Sallie"; video.title = "Call Sallie";
    } else if (current.kind === "admin_support") {
      var nm = adminSupportName(current.adminSupportUid);
      ava.textContent = initials(nm); ava.classList.add("admin");
      title.textContent = nm + " · Support";
      sumBtn.style.display = "grid";
    } else if (current.kind === "group") {
      var g = groupCache[thread] || {};
      var gname = g.name || current.label || "Study group";
      ava.textContent = initials(gname); ava.classList.add("group");
      title.textContent = gname;
      voice.style.display = "grid"; video.style.display = "grid"; membersBtn.style.display = "grid";
    } else {
      var peerName = nameCache[current.peer] || current.label || (current.peer && current.peer.indexOf("phone_") === 0 ? "+91 " + current.peer.slice(6) : "Learner");
      ava.textContent = initials(peerName);
      title.textContent = peerName;
      voice.style.display = "grid"; video.style.display = "grid";
    }
    updateHeaderSub();
  }

  function updateHeaderSub() {
    var sub = $("chat-sub"); if (!sub || !user) return;
    if (current.kind === "community") {
      var online = Object.keys(presenceMap).filter(isOnline).length;
      sub.textContent = online + " online · Everyone can talk here";
    } else if (current.kind === "support") {
      sub.textContent = "Private · Sallie replies instantly, team is copied";
    } else if (current.kind === "admin_support") {
      var r = supportRowsByUid[current.adminSupportUid];
      var bits = [];
      if (r) {
        if (r.aiStatus) bits.push("AI: " + r.aiStatus);
        if (r.aiPriority) bits.push("priority " + r.aiPriority);
        if (r.role === "admin") bits.push("admin account");
        if (r.banned) bits.push("banned");
        if (r.suspended) bits.push("suspended");
      }
      sub.textContent = bits.length ? bits.join(" · ") : "Replying as Studio team";
    } else if (current.kind === "group") {
      var g = groupCache[thread] || {};
      var ms = Array.isArray(g.members) ? g.members : [];
      var on = ms.filter(isOnline).length;
      sub.textContent = ms.length ? (ms.length + " member" + (ms.length === 1 ? "" : "s") + " · " + on + " online") : "Study group";
    } else {
      sub.textContent = (isOnline(current.peer) ? "Online" : "Offline") + " · Mention @sallie to ask Sallie";
    }
  }

  function renderComposerMode() {
    var chip = $("compose-sallie"), input = $("msg-input"), hint = $("chat-hint");
    var showChip = current.kind === "community" || current.kind === "dm" || current.kind === "group";
    chip.style.display = showChip ? "inline-block" : "none";
    if (current.kind === "community") {
      input.placeholder = "Message #community…";
      hint.textContent = "Be kind. Mention @sallie to bring Sallie into the conversation.";
    } else if (current.kind === "dm") {
      var nm = nameCache[current.peer] || current.label || "learner";
      input.placeholder = "Message @" + nm + "…";
      hint.textContent = "Direct message — only the two of you can read it. Mention @sallie to ask Sallie.";
    } else if (current.kind === "group") {
      var g = groupCache[thread] || {};
      input.placeholder = "Message #" + (g.name || current.label || "group") + "…";
      hint.textContent = "Group chat · everyone in the group can read this. Mention @sallie to ask Sallie.";
    } else if (current.kind === "support") {
      input.placeholder = "Describe your issue…";
      hint.textContent = "Sallie replies right away and the StudiKitEZ team can see this chat. Never share OTPs or passwords.";
    } else {
      input.placeholder = "Reply as Studio team…";
      hint.textContent = "Replying as Studio team. Sallie keeps a private handover summary for admins.";
    }
  }

  function renderSupportBanner() {
    var banner = $("support-banner"), sumEl = $("support-summary"), btn = $("support-summary-refresh");
    if (current.kind !== "admin_support") { banner.classList.remove("on"); sumEl.textContent = ""; return; }
    banner.classList.add("on");
    var r = supportRowsByUid[current.adminSupportUid] || null;
    var sum = (r && r.aiSummary) ? r.aiSummary : "";
    var txt = sum || "No summary yet. Sallie will summarise this conversation after the next learner message, or tap Summarize.";
    if (sum && r.aiSummaryAt) txt = sum + "\nUpdated " + new Date(r.aiSummaryAt).toLocaleString();
    sumEl.textContent = txt;
    btn.textContent = supportBusy ? "Summarizing…" : (sum ? "Refresh summary" : "Summarize");
    btn.disabled = supportBusy;
  }

  /* ---------- emoji quick replies in composer (Discord style) ---------- */
  var emojiTimer = null;
  renderEmojiQuick($("msg-input"));
  $("msg-input").addEventListener("focus", function () {
    if (emojiTimer) { clearTimeout(emojiTimer); emojiTimer = null; }
  });

  /* ---------------- watching a conversation ---------------- */
  function openThread(id, label, opts) {
    if (!user) return;
    opts = opts || {};
    id = String(id || "community");
    thread = id;
    var isSupport = id.indexOf("support__") === 0;
    var isGroup = !isSupport && (id.indexOf("grp_") === 0 || (groupCache[id] && groupCache[id].kind === "group") || !!opts.group);
    var supportUid = isSupport ? id.slice("support__".length) : "";
    var adminSupportUid = "";
    if (isSupport) {
      if (opts.adminSupportUid) adminSupportUid = String(opts.adminSupportUid);
      else if (isAdmin && supportUid && supportUid !== user.uid) adminSupportUid = supportUid;
    }
    var peer = (!isSupport && !isGroup) ? peerUidOf(id) : "";
    current = {
      kind: id === "community" ? "community" : isSupport ? (adminSupportUid ? "admin_support" : "support") : isGroup ? "group" : "dm",
      label: label || "", isGroup: isGroup, supportUid: supportUid, adminSupportUid: adminSupportUid, peer: peer
    };
    if (current.kind === "dm") {
      if (!current.label && peer) current.label = nameCache[peer] || "";
      if (peer) resolveNames([peer]).then(function () { if (thread === id) { renderHeader(); renderComposerMode(); } });
      if (ephemeralDMs[id] && !ephemeralDMs[id].name) ephemeralDMs[id].name = current.label;
    }
    if (current.kind === "admin_support") {
      if (!current.label || current.label === "Admin") current.label = adminSupportName(adminSupportUid);
      resolveNames([adminSupportUid]).then(function () { if (thread === id) { renderHeader(); renderComposerMode(); } });
    }
    if (isGroup) {
      var cached = groupCache[id];
      if (cached) current.label = cached.name || current.label;
      fb.groupInfo(id).then(function (g) {
        if (!g) return;
        groupCache[id] = Object.assign({}, groupCache[id] || {}, g);
        if (thread === id) { renderHeader(); renderComposerMode(); renderSupportBanner(); if (isMembersOpen) openMembersModal(id, true); }
      }).catch(function () {});
    }

    var lay = $("dsc");
    lay.classList.remove("side-open", "full");
    if (window.innerWidth <= 899) lay.classList.add("chat-open");
    $("chat-full").textContent = "⤢";
    var host = $("msgs");
    host.innerHTML = '<div class="d-loading" aria-label="Loading messages"></div>';
    $("typing-line").textContent = "";
    aiTyping = ""; aiPending = 0; actualTyping = [];
    renderHeader();
    renderComposerMode();
    renderSupportBanner();

    if (off) { try { off(); } catch (e) {} off = null; }
    if (typingOff) { try { typingOff(); } catch (e) {} typingOff = null; }
    off = fb.watchThread(id, function (m, isUpdate) {
      if (thread !== id) return;
      if (!m) {
        if (host.querySelector(".d-loading")) host.innerHTML = '<div class="d-empty" style="margin:auto">Chat is unavailable right now.</div>';
        return;
      }
      addMessage(m, isUpdate);
    });
    typingOff = fb.watchTyping(id, function (names) {
      if (thread !== id) return;
      actualTyping = names || [];
      renderTypingLine();
    });
    applyActiveThread();
    setRail(current.kind === "community" ? "community" : current.kind === "admin_support" ? "admin" : current.kind === "group" ? "groups" : current.kind === "support" ? "support" : "dms");
    applyPresence();
    try { $("msg-input").focus({ preventScroll: true }); } catch (e) {}
  }

  /* ---------------- messages ---------------- */
  function reactionBar(m) {
    var counts = {}, mine = "";
    var map = (m && m.reactions) || {};
    Object.keys(map).forEach(function (uid) {
      var e = map[uid]; if (!e) return;
      counts[e] = (counts[e] || 0) + 1;
      if (uid === user.uid) mine = e;
    });
    var html = Object.keys(counts).map(function (e) {
      return '<button type="button" class="d-reaction' + (mine === e ? " on" : "") + '" data-react="' + esc(e) + '" title="React">' + esc(e) + " " + counts[e] + "</button>";
    }).join("");
    html += '<span class="d-react-quick">' + ["👍", "❤️", "😂", "🎉", "🔥"].map(function (e) {
      return '<button type="button" data-react="' + e + '" aria-label="React ' + e + '">' + e + "</button>";
    }).join("") + "</span>";
    return html;
  }

  $("msgs").addEventListener("click", function (e) {
    var btn = e.target.closest ? e.target.closest("[data-react]") : null;
    if (!btn) return;
    var row = btn.closest("[data-mid]");
    if (!row || !row.getAttribute("data-mid")) return;
    fb.toggleReaction(thread, row.getAttribute("data-mid"), btn.getAttribute("data-react")).catch(function () {
      toast("Couldn't react", "Try again");
    });
  });

  function callStateLabel(state) {
    state = String(state || "");
    if (state === "ringing") return "Calling…";
    if (state === "answered" || state === "active") return "In progress";
    if (state === "ended") return "Ended";
    if (state === "missed") return "Missed";
    if (state === "declined") return "Declined";
    if (state === "no_answer") return "No answer";
    if (state === "cancelled") return "Cancelled";
    if (state === "failed") return "Call failed";
    return "";
  }
  function isTerminalCallState(state) {
    return ["ended", "declined", "no_answer", "missed", "cancelled", "failed"].indexOf(String(state || "")) >= 0;
  }

  function findChildByMid(host, mid) {
    if (!mid) return null;
    for (var i = host.children.length - 1; i >= 0; i--) {
      var el = host.children[i];
      if (el.getAttribute && el.getAttribute("data-mid") === mid) return el;
    }
    return null;
  }

  function fillCallRow(row, m) {
    var video = m.video !== false;
    row.innerHTML = '<span class="ci"></span><div><b></b><span></span></div>';
    row.querySelector(".ci").textContent = video ? "🎥" : "📞";
    row.querySelector("b").textContent = m.text || (video ? "Video call" : "Voice call");
    var bits = [];
    if (m.fromName) bits.push(m.fromName);
    var label = callStateLabel(m.state);
    if (m.endedBy && m.state !== "no_answer" && m.state !== "missed") {
      var who = m.endedBy === (user && user.uid) ? "You" : (m.endedByName || "They");
      bits.push(who + " ended");
    } else if (label) {
      bits.push(label);
    }
    if (Number(m.durationSec) > 0) bits.push(fmtDuration(m.durationSec));
    row.querySelector("span").textContent = bits.length ? bits.join(" · ") : "Call";
  }

  function addMessage(m, isUpdate) {
    var host = $("msgs");
    var loading = host.querySelector(".d-loading"); if (loading) loading.remove();
    var mid = String(m._id || "");
    var kind = String(m.kind || "");
    var existing = findChildByMid(host, mid);
    if (existing && isUpdate) {
      if (existing.classList.contains("d-msgrow")) {
        var t = existing.querySelector(".text"); if (t) t.innerHTML = renderText(m.text || "");
        var r = existing.querySelector(".reactions"); if (r) r.innerHTML = reactionBar(m);
      } else if (existing.classList.contains("d-sys")) {
        existing.textContent = m.text || "";
      } else if (existing.classList.contains("d-callrow")) {
        fillCallRow(existing, m);
      }
      return;
    }
    if (existing) return;

    var stick = host.children.length === 0 || (host.scrollHeight - host.scrollTop - host.clientHeight < 160);

    if (kind === "system" || m.authorRole === "system") {
      var sys = document.createElement("div");
      sys.className = "d-sys"; if (mid) sys.setAttribute("data-mid", mid);
      sys.textContent = m.text || "";
      host.appendChild(sys);
      trimHost(host);
      if (stick) host.scrollTop = host.scrollHeight;
      return;
    }
    if (kind === "call" || m.type === "call") {
      var cr = document.createElement("div");
      cr.className = "d-callrow"; if (mid) cr.setAttribute("data-mid", mid);
      fillCallRow(cr, m);
      host.appendChild(cr);
      trimHost(host);
      if (stick) host.scrollTop = host.scrollHeight;
      return;
    }

    var mine = m.from === user.uid;
    var assistant = m.authorRole === "assistant" || m.from === "sallie";
    var adminMsg = !assistant && (m.authorRole === "admin" || m.from === "admin");
    var name = assistant ? "Sallie" : (mine ? "You" : (m.name || (adminMsg ? "Studio team" : "Learner")));
    var row = document.createElement("div");
    row.className = "d-msgrow" + (mine ? " mine" : "");
    if (mid) row.setAttribute("data-mid", mid);
    row.innerHTML = '<span class="ava"></span><div class="body"><div class="meta"><span class="name"></span><span class="time"></span></div><div class="text"></div><div class="reactions"></div></div>';
    var ava = row.querySelector(".ava");
    ava.textContent = assistant ? "S" : (adminMsg ? "A" : initials(name));
    if (assistant) ava.classList.add("bot");
    else if (adminMsg) ava.classList.add("admin");
    var meta = row.querySelector(".meta");
    meta.querySelector(".name").textContent = name;
    if (assistant) {
      var botTag = document.createElement("span"); botTag.className = "tag"; botTag.textContent = "BOT";
      meta.insertBefore(botTag, meta.querySelector(".time"));
    } else if (adminMsg) {
      var adTag = document.createElement("span"); adTag.className = "tag admin"; adTag.textContent = "TEAM";
      meta.insertBefore(adTag, meta.querySelector(".time"));
    }
    meta.querySelector(".time").textContent = fmtTime(m.at);
    row.querySelector(".text").innerHTML = renderText(m.text || "");
    row.querySelector(".reactions").innerHTML = reactionBar(m);
    if (!mine && !assistant && !adminMsg && m.from && fb.profileStyle) {
      fb.profileStyle(m.from).then(function (style) {
        var nmEl = row.querySelector(".name");
        if (nmEl && row.isConnected) ui.applyProfileStyle(nmEl, style);
      }).catch(function () {});
    }
    host.appendChild(row);
    trimHost(host);
    if (stick) host.scrollTop = host.scrollHeight;
  }
  function trimHost(host) { while (host.children.length > 260) host.removeChild(host.firstChild); }

  /* ---------------- typing + AI calls ---------------- */
  function renderTypingLine() {
    var line = $("typing-line"); if (!line) return;
    if (aiTyping) { line.textContent = aiTyping; return; }
    var names = (actualTyping || []).filter(function (n) { return n && String(n).trim(); });
    if (!names.length) { line.textContent = ""; return; }
    line.textContent = names.length === 1 ? names[0] + " is typing…" : names.slice(0, 2).join(", ") + (names.length > 2 ? " and others are typing…" : " are typing…");
  }
  function beginAi(label) {
    aiPending++;
    aiTyping = label || "Sallie is typing…";
    renderTypingLine();
  }
  function endAi() {
    aiPending = Math.max(0, aiPending - 1);
    if (!aiPending) aiTyping = "";
    renderTypingLine();
  }
  function callSallie(payload) {
    return fb.authHeaders().catch(function () { return {}; }).then(function (headers) {
      return api.request("POST", "/api/ai/sallie", { headers: headers, body: payload, timeout: 60000 });
    });
  }
  function triggerMentionSallie(tid, text, userName, triggerId) {
    beginAi("Sallie is typing…");
    return callSallie({ threadId: tid, text: text, userName: userName, triggerId: triggerId || "" }).catch(function (e) {
      if (e && e.status === 429) toast("Slow down", "Sallie is replying to a lot of messages — try again in a minute.");
    }).then(function () { endAi(); });
  }
  function triggerSupportSallie(tid, text, userName) {
    beginAi("Passing this to the team…");
    return callSallie({ threadId: tid, text: text, userName: userName }).catch(function () {
      /* message is already saved for the team even if Sallie is busy */
    }).then(function () { endAi(); });
  }

  /* ---------------- sending ---------------- */
  function autoGrowInput() {
    var input = $("msg-input");
    input.style.height = "auto";
    input.style.height = Math.min(input.scrollHeight, 144) + "px";
  }
  function setAdminSending(on) {
    sendingAdmin = !!on;
    $("msg-send").disabled = !!on;
  }
  function send() {
    var input = $("msg-input"), t = input.value.trim();
    if (!t || !user) return;
    var tid = thread, kind = current.kind, supUid = current.adminSupportUid;
    if (kind === "admin_support") {
      if (!supUid || sendingAdmin) return;
      input.value = ""; autoGrowInput();
      fb.setTyping(tid, false);
      setAdminSending(true);
      fb.authHeaders().catch(function () { return {}; }).then(function (headers) {
        return api.request("POST", "/api/admin/support", { headers: headers, body: { action: "reply", uid: supUid, text: t }, timeout: 20000 });
      }).then(function () {
        setTimeout(function () { loadSupportInbox(); }, 500);
        summarizeSupportFor(supUid, { silent: true });
      }).catch(function (e) {
        input.value = t; autoGrowInput();
        toast("Couldn't reply", (e && e.message) || "Try again");
      }).then(function () { setAdminSending(false); });
      return;
    }
    if (kind === "support") {
      input.value = ""; autoGrowInput();
      fb.setTyping(tid, false);
      fb.sendSupport(t).then(function () {
        triggerSupportSallie(tid, t, displayName());
      }).catch(function (e) {
        input.value = t; autoGrowInput();
        toast("Couldn't send", e && e.message === "signin" ? "Sign in required" : "Try again");
      });
      return;
    }
    input.value = ""; autoGrowInput();
    fb.setTyping(tid, false);
    fb.sendMsg(tid, t).then(function (sent) {
      var triggerId = (sent && sent.id) || "";
      if (kind === "group") setTimeout(loadGroups, 300);
      else if (kind === "dm") setTimeout(loadThreads, 300);
      if (sallieMentioned(t)) triggerMentionSallie(tid, t, displayName(), triggerId);
      else if (kind === "community") {
        // Sallie reads every community post and replies only when she decides it helps.
        beginAi("Sallie is reading…");
        fb.authHeaders().catch(function () { return {}; }).then(function (h) {
          return api.request("POST", "/api/ai/sallie", { headers: h, body: { threadId: "community", text: t, userName: displayName(), auto: true, triggerId: triggerId }, timeout: 60000 });
        }).catch(function () {}).then(function () { endAi(); });
      }
    }).catch(function (e) {
      input.value = t; autoGrowInput();
      toast("Couldn't send", e && e.message === "signin" ? "Sign in required" : "Try again");
    });
  }

  /* ---------------- admin support summary ---------------- */
  function parseSummaryBits(summary) {
    var out = {};
    var pr = String(summary || "").match(/PRIORITY\s*:\s*(low|normal|high|urgent)/i);
    var st = String(summary || "").match(/STATUS\s*:\s*(open|needs human|resolved)/i);
    if (pr) out.aiPriority = pr[1].toLowerCase();
    if (st) out.aiStatus = st[1].toLowerCase();
    return out;
  }
  function summarizeSupportFor(uid, opts) {
    opts = opts || {};
    if (!isAdmin || !uid) return Promise.resolve();
    if (!opts.silent && supportBusy) return Promise.resolve();
    if (!opts.silent) { supportBusy = true; if (current.kind === "admin_support" && current.adminSupportUid === uid) renderSupportBanner(); }
    return fb.authHeaders().catch(function () { return {}; }).then(function (headers) {
      return api.request("POST", "/api/admin/support", { headers: headers, body: { action: "summarize", uid: uid }, timeout: 60000 });
    }).then(function (res) {
      var summary = res && res.summary ? String(res.summary) : "";
      if (!summary) return;
      var row = supportRowsByUid[uid] || { uid: uid, name: adminSupportName(uid) };
      row.aiSummary = summary;
      row.aiSummaryAt = Date.now();
      var bits = parseSummaryBits(summary);
      if (bits.aiPriority) row.aiPriority = bits.aiPriority;
      if (bits.aiStatus) row.aiStatus = bits.aiStatus;
      supportRowsByUid[uid] = row;
      if (!opts.silent) toast("Summary ready", "Sallie summarised this support conversation");
    }).catch(function (e) {
      if (!opts.silent) toast("Couldn't summarize", (e && e.message) || "Try again");
    }).then(function () {
      if (!opts.silent) { supportBusy = false; }
      if (current.kind === "admin_support" && current.adminSupportUid === uid) { renderHeader(); renderSupportBanner(); }
      loadSupportInbox();
    });
  }
  function summarizeCurrentSupport() {
    if (current.kind !== "admin_support") return;
    summarizeSupportFor(current.adminSupportUid);
  }

  /* ---------------- modals + calls + events ---------------- */
  var isMembersOpen = false, membersThread = "", groupPicked = {}, groupPickNames = {};
  var incoming = null, incomingSeen = {}, lastTypingSent = 0, incomingPoll = null, groupSearchTimer = null;
  var STD_ICE = [{ urls: ["stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302"] }];

  function fmtDuration(sec) {
    sec = Math.max(0, Math.floor(Number(sec) || 0));
    var h = Math.floor(sec / 3600), m = Math.floor((sec % 3600) / 60), s = sec % 60;
    return (h ? h + ":" + (m < 10 ? "0" : "") : "") + m + ":" + (s < 10 ? "0" : "") + s;
  }
  async function rawDb() {
    try { await fb.ensure(); } catch (e) {}
    try { await fb.authHeaders(); } catch (e) {}
    var S = fb.raw().S;
    if (!S || !S._fs || !S.sDb) throw new Error("Messages are still loading");
    return S;
  }
  function modal(id, on) {
    var m = document.getElementById(id); if (!m) return;
    if (on) m.classList.add("on"); else m.classList.remove("on");
  }

  /* ---------- learners search (DM start / group add) ---------- */
  function renderUserResults(rows, host, onPick) {
    host.innerHTML = "";
    if (!rows.length) { host.innerHTML = '<div class="d-empty">No learner found.</div>'; return; }
    rows.slice(0, 8).forEach(function (r) {
      var uid = r.uid || r.id; if (!uid || uid === user.uid) return;
      var name = r.name || r.displayName || r.username || "Learner";
      var b = document.createElement("button"); b.type = "button"; b.className = "d-result";
      b.innerHTML = '<span class="d-result-ava"></span><span class="d-result-name"></span>';
      b.querySelector(".d-result-ava").textContent = initials(name);
      b.querySelector(".d-result-name").textContent = name;
      b.addEventListener("click", function () { onPick(uid, name); });
      host.appendChild(b);
    });
  }
  function doUserSearch(q, host, onPick) {
    q = String(q || "").trim();
    if (q.length < 2) { host.innerHTML = q ? '<div class="d-empty">Type at least 2 letters.</div>' : ""; return; }
    host.innerHTML = '<div class="d-empty">Searching…</div>';
    fb.searchUsers(q).then(function (rows) {
      if (Array.isArray(rows)) rows = rows.map(function (r) { return typeof r === "string" ? { uid: r } : r; });
      var missing = (rows || []).map(function (r) { return r.uid || r.id; }).filter(Boolean);
      return fb.userNames(missing).then(function (map) {
        (rows || []).forEach(function (r) { var uid = r.uid || r.id; if (map && map[uid]) r.name = r.name || map[uid]; });
        renderUserResults(rows || [], host, onPick);
      }).catch(function () { renderUserResults(rows || [], host, onPick); });
    }).catch(function () { host.innerHTML = '<div class="d-empty">Search failed. Try again.</div>'; });
  }
  function startDm(uid, name) {
    if (!uid) return;
    var id = fb.threadId(user.uid, uid);
    if (name) nameCache[uid] = name;
    ephemeralDMs[id] = { id: id, name: name || nameCache[uid] || "Learner", at: Date.now() };
    $("user-q").value = ""; $("user-results").innerHTML = "";
    loadThreads();
    openThread(id, name || nameCache[uid] || "Learner");
  }

  /* ---------- group create / members ---------- */
  function openGroupModal() {
    groupPicked = {}; groupPickNames = {};
    $("group-name").value = ""; $("group-q").value = "";
    $("group-selected").innerHTML = "";
    $("group-results").innerHTML = '<div class="d-empty">Type at least 2 letters to search learners.</div>';
    modal("group-modal", true);
    try { $("group-name").focus(); } catch (e) {}
  }
  function renderGroupPicked() {
    var host = $("group-selected"); host.innerHTML = "";
    Object.keys(groupPicked).forEach(function (uid) {
      var b = document.createElement("button"); b.type = "button"; b.className = "d-chip";
      b.textContent = (groupPickNames[uid] || nameCache[uid] || "Learner") + " ✕";
      b.addEventListener("click", function () { delete groupPicked[uid]; delete groupPickNames[uid]; renderGroupPicked(); });
      host.appendChild(b);
    });
  }
  function openMembersModal(groupId, keep) {
    membersThread = String(groupId || ""); isMembersOpen = true;
    modal("members-modal", true);
    var host = $("members-list"); host.innerHTML = '<div class="d-empty">Loading…</div>';
    $("members-q").value = ""; $("members-results").innerHTML = "";
    fb.groupInfo(membersThread).then(function (g) {
      if (!g) { host.innerHTML = '<div class="d-empty">Group not found.</div>'; return; }
      groupCache[membersThread] = Object.assign({}, groupCache[membersThread] || {}, g);
      var members = Array.isArray(g.members) ? g.members.map(String) : [];
      var names = g.names || g.nameMap || {};
      $("members-modal-sub").textContent = members.length + " member" + (members.length === 1 ? "" : "s") + (g.name ? " · " + g.name : "");
      var me = user.uid;
      $("members-add-wrap").style.display = "block";
      host.innerHTML = "";
      members.forEach(function (uid) {
        var row = document.createElement("div"); row.className = "d-member-row";
        var nm = uid === me ? displayName() : (names[uid] || nameCache[uid] || "Learner");
        row.innerHTML = '<span class="d-member-ava"></span><span class="d-member-name"></span>';
        row.querySelector(".d-member-ava").textContent = initials(nm);
        row.querySelector(".d-member-name").textContent = nm + (uid === me ? " (you)" : "");
        if (uid !== me) {
          var rm = document.createElement("button"); rm.type = "button"; rm.className = "d-btn"; rm.textContent = "Remove";
          rm.addEventListener("click", function () {
            rm.disabled = true;
            fb.removeGroupMember(membersThread, uid).then(function () { row.remove(); }).catch(function () { rm.disabled = false; toast("Could not remove", "Try again"); });
          });
          row.appendChild(rm);
        }
        host.appendChild(row);
      });
    }).catch(function () { host.innerHTML = '<div class="d-empty">Could not load members.</div>'; });
  }

  /* ---------- messaging events ---------- */
  function wireEvents() {
    var input = $("msg-input");
    $("msg-send").addEventListener("click", send);
    input.addEventListener("keydown", function (e) {
      if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); send(); }
    });
    input.addEventListener("input", function () {
      autoGrowInput();
      var now = Date.now();
      if (now - lastTypingSent > 1200 && user && thread) { lastTypingSent = now; fb.setTyping(thread, true); }
      clearTimeout(typingClear);
      typingClear = setTimeout(function () { if (user && thread) fb.setTyping(thread, false); }, 2200);
    });
    var chip = $("compose-sallie");
    if (chip) chip.addEventListener("click", function () {
      var v = input.value;
      if (!/@sallie/i.test(v)) input.value = (v ? v + " " : "") + "@sallie ";
      input.focus(); autoGrowInput();
    });
    $("side-toggle").addEventListener("click", function () {
      var lay = $("dsc");
      if (window.innerWidth <= 899) lay.classList.remove("chat-open");
      else lay.classList.toggle("side-open");
    });
    $("d-logout").addEventListener("click", function () {
      fb.signOut().then(function () { location.href = "login.html"; }).catch(function () { location.href = "login.html"; });
    });
    $("new-dm").addEventListener("click", function () {
      $("dsc").classList.remove("chat-open");
      try { $("user-q").focus(); } catch (e) {}
    });
    $("new-group").addEventListener("click", openGroupModal);
    var uq = $("user-q");
    var uqTimer = null;
    uq.addEventListener("input", function () {
      clearTimeout(uqTimer);
      var v = uq.value;
      uqTimer = setTimeout(function () { doUserSearch(v, $("user-results"), startDm); }, 280);
    });
    $("group-q").addEventListener("input", function () {
      var v = this.value; clearTimeout(groupSearchTimer);
      groupSearchTimer = setTimeout(function () {
        doUserSearch(v, $("group-results"), function (uid, name) {
          if (uid === user.uid) return;
          groupPicked[uid] = true; groupPickNames[uid] = name || "Learner";
          renderGroupPicked();
          $("group-q").value = ""; $("group-results").innerHTML = "";
        });
      }, 280);
    });
    $("members-q").addEventListener("input", function () {
      var v = this.value; clearTimeout(groupSearchTimer);
      groupSearchTimer = setTimeout(function () {
        doUserSearch(v, $("members-results"), function (uid, name) {
          if (!membersThread || uid === user.uid) return;
          fb.addGroupMembers(membersThread, [uid]).then(function () {
            $("members-q").value = ""; $("members-results").innerHTML = "";
            openMembersModal(membersThread, true);
            toast("Added", (name || "Learner") + " joined the group");
          }).catch(function () { toast("Could not add", "Try again"); });
        });
      }, 280);
    });
    $("group-create").addEventListener("click", function () {
      var name = $("group-name").value.trim();
      if (!name) { toast("Group name needed", "Type a name for the group"); return; }
      var btn = this; btn.disabled = true;
      fb.createGroup(name, Object.keys(groupPicked), groupPickNames).then(function (g) {
        modal("group-modal", false); btn.disabled = false;
        if (g) { var id = g.id || g; groupCache[id] = g; loadGroups(); openThread(id, name, { group: true }); }
      }).catch(function (e) { btn.disabled = false; toast("Could not create group", (e && e.message) || "Try again"); });
    });
    $$("[data-close]").forEach(function (b) {
      b.addEventListener("click", function () {
        var id = b.getAttribute("data-close");
        modal(id, false);
        if (id === "members-modal") isMembersOpen = false;
      });
    });
    $$(".d-modal").forEach(function (m) {
      m.addEventListener("click", function (e) {
        if (e.target === m) { m.classList.remove("on"); if (m.id === "members-modal") isMembersOpen = false; }
      });
    });
    $("group-leave").addEventListener("click", function () {
      if (!membersThread) return;
      var id = membersThread;
      fb.leaveGroup(id).then(function () {
        modal("members-modal", false); isMembersOpen = false;
        toast("Left group", "You left the study group");
        delete groupCache[id];
        if (thread === id) openThread("community");
        loadGroups(); loadThreads();
      }).catch(function () { toast("Could not leave", "Try again"); });
    });
    $("chat-full").addEventListener("click", function () {
      var on = $("dsc").classList.toggle("full");
      this.textContent = on ? "⤡" : "⤢";
    });
    $("chat-members").addEventListener("click", function () { if (thread) openMembersModal(thread); });
    $("chat-summarize").addEventListener("click", summarizeCurrentSupport);
    $("support-refresh").addEventListener("click", function () { loadSupportInbox(); toast("Refreshing", "Support inbox updated"); });
    if ($("support-summary-refresh")) $("support-summary-refresh").addEventListener("click", summarizeCurrentSupport);
    $("chat-voice").addEventListener("click", function () { startCall(false); });
    $("chat-video").addEventListener("click", function () { startCall(true); });
    $("call-hang").addEventListener("click", function () { endCall("ended"); });
    $("call-accept").addEventListener("click", acceptIncoming);
    $("call-perm").addEventListener("click", function () { enableCallPermission(); });
    $("call-mute").addEventListener("click", toggleMute);
    $("call-cam").addEventListener("click", toggleCam);
    try { renderEmojiQuick(input); } catch (e) {}
  }

  /* ---------------- calls (WebRTC over Firestore signals) ---------------- */
  var call = null, callTimer = null, callPoll = null, callRingTimer = null, sallieRecog = null;

  function callEl(id) { return document.getElementById(id); }
  function callStatus(t) { var el = callEl("call-status"); if (el) el.textContent = t || ""; }
  function showOverlay(on) { var o = callEl("call-overlay"); if (o) o.classList.toggle("on", !!on); }
  async function getIce() {
    if (call && call.ice) return call.ice;
    try {
      var h = await fb.authHeaders();
      var r = await api.request("GET", "/api/calls/turn", { headers: h, timeout: 8000 });
      if (r && Array.isArray(r.iceServers) && r.iceServers.length) return r.iceServers;
    } catch (e) {}
    return STD_ICE;
  }
  function renderCallStage() {
    if (!call) return;
    var title = callEl("call-peer"), self = callEl("call-self");
    var peerName = call.sallie ? "Sallie" : call.peerNames[call.primary] || current.label || "Call";
    if (title) title.textContent = call.sallie ? "Sallie · StudiKitEZ" : peerName;
    if (self) self.classList.toggle("has-video", !!(call.local && call.video && !call.camOff));
    var note = callEl("call-note");
    if (note) note.textContent = call.sallie ? "Sallie uses voice. She speaks and listens in your browser." : (call.video ? "Video call · peer-to-peer, end-to-end encrypted by WebRTC." : "Voice call · peer-to-peer, end-to-end encrypted by WebRTC.");
    var hang = callEl("call-hang"); if (hang) hang.textContent = call.sallie ? "End call" : (call.state === "ringing" && call.role === "caller" ? "Cancel" : "End call");
    var mute = callEl("call-mute"); if (mute) mute.textContent = call.muted ? "Unmute" : "Mute";
    var cam = callEl("call-cam"); if (cam) { cam.style.display = (call.sallie || !call.video) ? "none" : "inline-block"; cam.textContent = call.camOff ? "Camera on" : "Camera off"; }
    var grid = callEl("call-grid"); if (!grid) return;
    if (call.sallie) {
      grid.className = "call-grid single";
      if (!grid.querySelector(".call-tile")) {
        grid.innerHTML = '<div class="call-tile voice"><span class="call-tint">S</span><span class="call-tile-name">Sallie</span></div>';
      }
      if (self) self.style.display = "none";
    } else {
      if (self) self.style.display = "";
      var tiles = Object.keys(call.peers).length;
      grid.className = "call-grid" + (tiles <= 1 ? " single" : "");
      Object.keys(call.peers).forEach(function (uid) {
        if (grid.querySelector('[data-uid="' + uid + '"]')) return;
        var tile = document.createElement("div");
        tile.className = "call-tile" + (call.video ? "" : " voice");
        tile.setAttribute("data-uid", uid);
        var nm = call.peerNames[uid] || "Learner";
        tile.innerHTML = '<span class="call-tint"></span><span class="call-tile-name"></span>';
        tile.querySelector(".call-tint").textContent = initials(nm);
        tile.querySelector(".call-tile-name").textContent = nm;
        var v = document.createElement("video"); v.autoplay = true; v.playsInline = true; v.setAttribute("playsinline", "");
        v.style.display = "none";
        tile.insertBefore(v, tile.firstChild);
        grid.appendChild(tile);
      });
    }
  }
  function attachStream(uid, stream) {
    if (!call || !stream) return;
    var grid = callEl("call-grid"); if (!grid) return;
    var tile = grid.querySelector('[data-uid="' + uid + '"]');
    if (!tile) { renderCallStage(); tile = grid.querySelector('[data-uid="' + uid + '"]'); }
    if (!tile) return;
    var v = tile.querySelector("video");
    if (v) { v.srcObject = stream; if (call.video) v.style.display = "block"; v.play && v.play().catch(function () {}); }
  }
  async function getLocalMedia(video) {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) throw new Error("This browser cannot use calls. Open the site in Chrome or Edge.");
    try {
      return await navigator.mediaDevices.getUserMedia({ audio: true, video: video ? { facingMode: "user" } : false });
    } catch (e) {
      if (video && (e.name === "NotFoundError" || e.name === "OverconstrainedError" || e.name === "NotReadableError")) {
        toast("No camera", "Starting with voice only");
        return await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
      }
      throw e;
    }
  }
  function attachSelf() {
    if (!call || !call.local) return;
    var lv = callEl("call-local");
    if (lv) { lv.srcObject = call.local; lv.muted = true; lv.play && lv.play().catch(function () {}); }
    var hasVideo = call.video && call.local.getVideoTracks().length > 0;
    if (!hasVideo) call.video = false;
  }
  function stopLocal() {
    if (call && call.local) { try { call.local.getTracks().forEach(function (t) { t.stop(); }); } catch (e) {} }
    var lv = callEl("call-local"); if (lv) lv.srcObject = null;
  }
  function cleanupCall() {
    if (callTimer) { clearInterval(callTimer); callTimer = null; }
    if (callPoll) { clearInterval(callPoll); callPoll = null; }
    if (callRingTimer) { clearTimeout(callRingTimer); callRingTimer = null; }
    if (sallieRecog) { try { sallieRecog.stop(); } catch (e) {} sallieRecog = null; }
    try { window.speechSynthesis && window.speechSynthesis.cancel(); } catch (e) {}
    if (call) {
      if (call.linkTimer) { clearTimeout(call.linkTimer); call.linkTimer = null; }
      Object.keys(call.pcs || {}).forEach(function (k) { try { call.pcs[k].onconnectionstatechange = null; call.pcs[k].oniceconnectionstatechange = null; call.pcs[k].close(); } catch (e) {} });
      stopLocal();
    }
    call = null; incoming = null;
    // Reset every part of the call screen so nothing is left behind.
    var grid = callEl("call-grid"); if (grid) { grid.innerHTML = ""; grid.className = "call-grid"; }
    var acc = callEl("call-accept"); if (acc) { acc.style.display = "none"; acc.disabled = false; acc.textContent = "Accept"; }
    var perm = callEl("call-perm"); if (perm) perm.style.display = "none";
    var hang = callEl("call-hang"); if (hang) hang.textContent = "End call";
    var mute = callEl("call-mute"); if (mute) { mute.style.display = "inline-block"; mute.textContent = "Mute"; }
    var cam = callEl("call-cam"); if (cam) cam.style.display = "inline-block";
    var note = callEl("call-note"); if (note) note.textContent = "Calls are peer-to-peer and use the same StudiKitEZ account. Accept calls only from people you know.";
    var title = callEl("call-peer"); if (title) title.textContent = "Call";
    var self = callEl("call-self"); if (self) { self.classList.remove("has-video"); self.style.display = ""; }
    callStatus("");
    var timer = callEl("call-timer"); if (timer) timer.textContent = "";
    showOverlay(false);
  }
  function startTicker() {
    if (callTimer) clearInterval(callTimer);
    callTimer = setInterval(function () {
      if (!call || !call.connectedAt) return;
      var t = callEl("call-timer");
      if (t) t.textContent = fmtDuration((Date.now() - call.connectedAt) / 1000);
    }, 500);
  }
  async function writeSignal(sig, callId) {
    try {
      var S = await rawDb();
      var id = callId || (call && call.id);
      if (!id) return;
      var sid = Date.now() + "_" + Math.random().toString(36).slice(2, 8);
      if (sig.kind && !sig.type) sig.type = sig.kind === "ice" ? "candidate" : sig.kind;
      if (!sig.payload && sig.data) sig.payload = sig.kind === "ice" ? (sig.data.candidate || "") : (sig.data.sdp || sig.data.text || "");
      await S._fs.setDoc(S._fs.doc(S.sDb, "calls", id, "signals", sid), Object.assign({ at: Date.now() }, sig));
    } catch (e) {}
  }
  function newPeer(uid) {
    if (!call || !call.ice) return null;
    var pc = new RTCPeerConnection({ iceServers: call.ice });
    call.pcs[uid] = pc;
    call.pendingIce = call.pendingIce || {};
    if (call.local) call.local.getTracks().forEach(function (t) { try { pc.addTrack(t, call.local); } catch (e) {} });
    pc.onicecandidate = function (e) {
      if (e.candidate && call) writeSignal({ from: user.uid, to: uid, kind: "ice", data: e.candidate.toJSON() });
    };
    pc.ontrack = function (e) {
      var stream = (e.streams && e.streams[0]) || new MediaStream([e.track]);
      call.streams[uid] = stream;
      attachStream(uid, stream);
    };
    function onLinkLost() {
      if (!call || call.pcs[uid] !== pc) return;
      if (call.linkTimer) { clearTimeout(call.linkTimer); call.linkTimer = null; }
      // Remote tab closed, navigated away or lost network: wait a short grace
      // window for a reconnect, then close the call like a normal hang-up.
      call.linkTimer = setTimeout(function () {
        if (!call || call.pcs[uid] !== pc) return;
        var cs = pc.connectionState, ics = pc.iceConnectionState;
        if (cs === "connected" || ics === "connected" || ics === "completed") return;
        toast("Call ended", "The other person lost connection");
        endCall("ended", true, { endedBy: uid, endedByName: call.peerNames[uid] || "" });
      }, 4500);
    }
    pc.onconnectionstatechange = function () {
      if (!call || call.pcs[uid] !== pc) return;
      var st = pc.connectionState;
      if (st === "connected") {
        if (call.linkTimer) { clearTimeout(call.linkTimer); call.linkTimer = null; }
        if (!call.connectedAt) call.connectedAt = Date.now();
        call.state = "active";
        callStatus("Connected");
        updateCallDoc({ state: "active", answeredAt: Date.now() });
        startTicker();
      } else if (st === "failed" || st === "closed" || st === "disconnected") {
        onLinkLost();
      }
    };
    pc.oniceconnectionstatechange = function () {
      if (!call || call.pcs[uid] !== pc) return;
      var s = pc.iceConnectionState;
      if (s === "disconnected" || s === "failed" || s === "closed") onLinkLost();
    };
    return pc;
  }
  async function flushIce(uid) {
    if (!call || !call.pcs[uid] || !call.pendingIce) return;
    var list = call.pendingIce[uid] || [];
    delete call.pendingIce[uid];
    for (var i = 0; i < list.length; i++) {
      try { await call.pcs[uid].addIceCandidate(new RTCIceCandidate(list[i])); } catch (e) {}
    }
  }
  async function makeOffer(uid) {
    if (!call || call.pcs[uid]) return;
    try {
      var pc = newPeer(uid); if (!pc) return;
      var offer = await pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: call.video });
      await pc.setLocalDescription(offer);
      await writeSignal({ from: user.uid, to: uid, kind: "offer", data: { type: offer.type, sdp: offer.sdp } });
    } catch (e) { callStatus("Could not connect"); }
  }
  async function answerOffer(uid, data) {
    if (!call) return;
    var pc = call.pcs[uid];
    if (!pc) {
      pc = newPeer(uid); if (!pc) return;
      try { await writeSignal({ from: user.uid, to: uid, kind: "join" }); } catch (e) {}
    }
    try {
      await pc.setRemoteDescription(new RTCSessionDescription(data));
      await flushIce(uid);
      var ans = await pc.createAnswer();
      await pc.setLocalDescription(ans);
      await writeSignal({ from: user.uid, to: uid, kind: "answer", data: { type: ans.type, sdp: ans.sdp } });
      callStatus("Connecting…");
    } catch (e) { callStatus("Could not connect"); }
  }
  function removePeer(uid) {
    if (!call) return;
    try { if (call.pcs[uid]) call.pcs[uid].close(); } catch (e) {}
    delete call.pcs[uid]; delete call.streams[uid];
    var tile = callEl("call-grid") && callEl("call-grid").querySelector('[data-uid="' + uid + '"]');
    if (tile) tile.remove();
    if (!Object.keys(call.pcs).length && call.connectedAt) onRemoteLeft();
  }
  function onRemoteLeft() {
    if (!call || call.ending) return;
    var peer = call.lastEndedBy || (call.role === "caller" ? call.primary : call.caller);
    var nm = call.lastEndedName || call.peerNames[peer] || "The other person";
    toast("Call ended", nm + " ended the call");
    endCall(call.lastEndedState || "ended", true, { endedBy: peer, endedByName: nm });
  }
  function updateCallDoc(patch, callId) {
    var id = callId || (call && call.id);
    if (!id || (call && call.sallie)) return Promise.resolve();
    return rawDb().then(function (S) {
      return S._fs.setDoc(S._fs.doc(S.sDb, "calls", id), Object.assign({}, patch, { updatedAt: Date.now() }), { merge: true });
    }).catch(function () {});
  }
  function logCall(c, state, seconds, endedBy, endedByName) {
    if (!c || !c.threadId) return Promise.resolve();
    return rawDb().then(function (S) {
      var now = Date.now();
      // Same document id from both sides => exactly one call entry in the chat.
      var mid = "call_" + c.id;
      var callerName = c.role === "caller" ? displayName() : (c.peerNames[c.caller] || "Learner");
      return S._fs.setDoc(S._fs.doc(S.sDb, "threads", c.threadId, "messages", mid), {
        from: c.role === "caller" ? user.uid : c.caller,
        fromName: callerName, name: callerName, authorRole: "user", kind: "call", type: "call",
        callId: c.id, callVideo: !!c.video, video: !!c.video, state: state || "ended",
        endedBy: endedBy || "", endedByName: endedByName || "",
        durationSec: Math.round(seconds || 0), text: c.video ? "Video call" : "Voice call", at: now
      }, { merge: true });
    }).catch(function () {});
  }
  async function startCall(video) {
    if (!user) return;
    if (call) { toast("Already in a call", "End the current call first"); return; }
    if (current.kind === "support" || current.kind === "community") { startSallieCall(); return; }
    var peers = [];
    if (current.kind === "dm") { if (current.peer) peers = [current.peer]; }
    else if (current.kind === "group") {
      try { var g = await fb.groupInfo(thread); if (g) groupCache[thread] = Object.assign({}, groupCache[thread] || {}, g); } catch (e) {}
      var members = (groupCache[thread] && groupCache[thread].members) || [];
      peers = members.map(String).filter(function (u) { return u && u !== user.uid; }).slice(0, 8);
    }
    if (!peers.length) { toast("No one to call", "Open a direct message or group to start a call"); return; }
    var ice = await getIce();
    var id = "call_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 8);
    call = {
      id: id, role: "caller", video: !!video, threadId: thread, sallie: false, state: "ringing",
      peers: {}, peerNames: {}, pcs: {}, streams: {}, pendingIce: {}, seen: {}, ice: ice,
      primary: peers[0], muted: false, camOff: !video, local: null, connectedAt: 0
    };
    peers.forEach(function (u) { call.peers[u] = true; call.peerNames[u] = nameCache[u] || (current.peer === u ? current.label : "") || "Learner"; });
    showOverlay(true);
    callStatus("Starting camera…");
    try { call.local = await getLocalMedia(!!video); }
    catch (e) {
      callStatus("Camera or mic blocked");
      callEl("call-perm").style.display = "inline-block";
      return;
    }
    attachSelf();
    renderCallStage();
    callStatus("Calling…");
    try {
      var S = await rawDb();
      await S._fs.setDoc(S._fs.doc(S.sDb, "calls", id), {
        id: id, from: user.uid, fromName: displayName(), to: peers[0], toUids: peers, threadId: thread,
        video: !!call.video, group: peers.length > 1, state: "ringing", createdAt: Date.now(), callerSeen: Date.now()
      });
    } catch (e) {
      cleanupCall();
      toast("Could not start call", (e && e.message) || "Check your connection and try again");
      return;
    }
    // Ring their Android phones in the background (best effort).
    fb.authHeaders().catch(function () { return {}; }).then(function (h) {
      return api.request("POST", "/api/calls/notify", { headers: h, body: { callId: id, toUids: peers, threadId: thread, video: call && call.video }, timeout: 10000 });
    }).catch(function () {});
    watchCallSignals();
    callRingTimer = setTimeout(function () {
      if (call && call.id === id && call.state === "ringing") {
        callStatus("No answer");
        endCall("no_answer");
      }
    }, 45000);
  }
  function watchCallSignals() {
    if (!call || call.sallie) return;
    if (callPoll) clearInterval(callPoll);
    var cid = call.id;
    var beat = 0;
    // One watcher for both sides: reads signals and the call document every
    // 700ms, so an ended/declined/cancelled state closes the screen fast.
    callPoll = setInterval(async function () {
      if (!call || call.id !== cid) return;
      try {
        var S = await rawDb();
        var SIG = S._fs.collection(S.sDb, "calls", cid, "signals");
        var snap = await S._fs.getDocs(S._fs.query(SIG, S._fs.orderBy("at", "asc"), S._fs.limit(200)));
        var list = [];
        snap.forEach(function (d) { var v = d.data() || {}; v._id = d.id; list.push(v); });
        for (var i = 0; i < list.length; i++) {
          var sig = list[i];
          if (!call || call.id !== cid) return;
          if (call.seen[sig._id]) continue;
          call.seen[sig._id] = true;
          if (sig.from === user.uid) continue;
          if (sig.to && sig.to !== user.uid) continue;
          await handleSignal(sig);
          if (!call || call.id !== cid) return;
        }
        var doc = await S._fs.getDoc(S._fs.doc(S.sDb, "calls", cid));
        if (doc.exists() && call && call.id === cid) {
          var meta = doc.data() || {};
          if (isTerminalCallState(meta.state)) {
            var peerName = call.peerNames[call.primary] || "They";
            var ender = meta.endedBy ? (meta.endedByName || call.peerNames[meta.endedBy] || peerName) : "";
            if (meta.state === "declined") toast("Call declined", peerName + " declined the call");
            else if (meta.state === "cancelled") toast("Call ended", "The caller cancelled the call");
            else if (meta.state === "no_answer") toast("No answer", "The call was not answered");
            else if (call.connectedAt) toast("Call ended", ender && meta.endedBy !== user.uid ? ender + " ended the call" : "The call ended");
            endCall(meta.state, true, meta);
            return;
          }
          // Heartbeat (every ~2.8s) + stale check: covers a tab that closes or
          // loses network without sending any signal.
          if (call.state === "active" || call.connectedAt) {
            beat++;
            if (beat % 4 === 1) {
              var patch = {};
              patch[call.role === "caller" ? "callerSeen" : "calleeSeen"] = Date.now();
              updateCallDoc(patch, cid);
            }
            var peerSeen = Number(call.role === "caller" ? meta.calleeSeen : meta.callerSeen) || 0;
            if (peerSeen && Date.now() - peerSeen > 14000) {
              var lostPeer = call.role === "caller" ? call.primary : call.caller;
              toast("Call ended", "The other person lost connection");
              endCall("ended", true, { endedBy: lostPeer, endedByName: call.peerNames[lostPeer] || "" });
            }
          }
        }
      } catch (e) {}
    }, 700);
  }
  async function handleSignal(sig) {
    if (!call) return;
    sig.kind = sig.kind || (sig.type === "candidate" ? "ice" : sig.type);
    if (sig.kind === "candidate") sig.kind = "ice";
    if (!sig.data && sig.payload) sig.data = sig.kind === "ice" ? { candidate: sig.payload, sdpMid: "0", sdpMLineIndex: 0 } : { type: sig.kind, sdp: sig.payload };
    var from = String(sig.from || "");
    if (sig.kind === "join") {
      if (call.role === "caller") { if (!call.peers[from]) { call.peers[from] = true; renderCallStage(); } await makeOffer(from); }
    } else if (sig.kind === "offer") {
      call.peers[from] = true; renderCallStage();
      await answerOffer(from, sig.data);
    } else if (sig.kind === "answer") {
      var pc = call.pcs[from];
      if (pc) {
        try { await pc.setRemoteDescription(new RTCSessionDescription(sig.data)); await flushIce(from); } catch (e) {}
      }
    } else if (sig.kind === "ice") {
      call.pendingIce = call.pendingIce || {};
      (call.pendingIce[from] = call.pendingIce[from] || []).push(sig.data);
      if (call.pcs[from] && call.pcs[from].remoteDescription) await flushIce(from);
    } else if (sig.kind === "hangup") {
      var data = sig.data || {};
      var st = data.state || "ended";
      var by = data.endedBy || from;
      var byName = data.endedByName || call.peerNames[by] || "";
      if (call.role === "callee" && !call.connectedAt) { toast("Call ended", st === "declined" ? "The call ended" : "The caller cancelled the call"); endCall(st, true, { endedBy: by, endedByName: byName }); return; }
      if (!call.connectedAt) { endCall(st, true, { endedBy: by, endedByName: byName }); return; }
      call.lastEndedBy = by;
      call.lastEndedName = byName;
      call.lastEndedState = st;
      removePeer(from);
    }
  }
  async function enableCallPermission() {
    if (!call) return;
    callEl("call-perm").style.display = "none";
    try {
      call.local = await getLocalMedia(!!(call && call.video));
      attachSelf(); renderCallStage();
      if (call.role === "callee") { await writeSignal({ from: user.uid, to: call.caller, kind: "join" }); callStatus("Connecting…"); }
      else { await rawDb().then(function (S) { return S._fs.setDoc(S._fs.doc(S.sDb, "calls", call.id), { state: "ringing" }, { merge: true }); }); callStatus("Calling…"); }
    } catch (e) { callEl("call-perm").style.display = "inline-block"; callStatus("Permission denied"); }
  }
  function toggleMute() {
    if (!call) return;
    if (call.sallie) return;
    call.muted = !call.muted;
    if (call.local) call.local.getAudioTracks().forEach(function (t) { t.enabled = !call.muted; });
    renderCallStage();
  }
  function toggleCam() {
    if (!call || !call.local) return;
    call.camOff = !call.camOff;
    call.local.getVideoTracks().forEach(function (t) { t.enabled = !call.camOff; });
    renderCallStage();
  }
  async function endCall(state, remote, meta) {
    if (!call) { cleanupCall(); return; }
    if (call.sallie) { cleanupCall(); return; }
    if (call.ending) return;
    call.ending = true;
    var c = call;
    var finalState = state || "ended";
    // A callee who ends before answering has declined, not "ended".
    if (c.role === "callee" && !c.connectedAt && finalState === "ended") finalState = "declined";
    var endedById = remote ? ((meta && meta.endedBy) || "") : user.uid;
    var endedByName = remote ? ((meta && meta.endedByName) || c.peerNames[endedById] || "") : displayName();
    var secs = c.connectedAt ? (Date.now() - c.connectedAt) / 1000 : 0;
    if (remote && meta && Number(meta.durationSec) > secs) secs = Number(meta.durationSec);
    var rounded = Math.max(0, Math.round(secs));
    if (finalState === "ended") { endedById = endedById || (remote ? (c.role === "caller" ? c.primary : c.caller) : user.uid); }
    // 1) Write the ended state right away so the other side closes at once.
    updateCallDoc({ state: finalState, endedAt: Date.now(), durationSec: rounded, endedBy: endedById || "", endedByName: endedByName || "" }, c.id);
    if (!remote) {
      writeSignal({ from: user.uid, to: "", kind: "hangup", data: { state: finalState, endedBy: user.uid, endedByName: endedByName } }, c.id);
    }
    // 2) Shared chat entry (same doc id from both sides) with real state + duration.
    if (c.threadId) logCall(c, finalState, rounded, endedById, endedByName);
    // 3) Close the screen and release mic/camera immediately.
    cleanupCall();
  }
  /* ---------- incoming call watcher ---------- */
  function watchCalls() {
    if (incomingPoll) clearInterval(incomingPoll);
    incomingPoll = setInterval(async function () {
      if (!user) return;
      try {
        var S = await rawDb();
        var CALLS = S._fs.collection(S.sDb, "calls");
        var q = S._fs.query(CALLS, S._fs.where("toUids", "array-contains", user.uid), S._fs.limit(12));
        var snap = await S._fs.getDocs(q);
        snap.forEach(function (d) {
          if (call || incoming) return;
          var m = d.data() || {};
          if (m.from === user.uid) return;
          if (m.state !== "ringing") return;
          if (Date.now() - (Number(m.createdAt) || 0) > 60000) return;
          if (incomingSeen[d.id]) return;
          incomingSeen[d.id] = true;
          showIncoming(m);
        });
      } catch (e) {}
    }, 1800);
  }
  function showIncoming(meta) {
    incoming = meta;
    call = {
      id: meta.id, role: "callee", caller: meta.from, video: meta.video !== false, threadId: meta.threadId || "",
      state: "ringing", peers: {}, peerNames: {}, pcs: {}, streams: {}, pendingIce: {}, seen: {}, local: null,
      primary: meta.from, muted: false, camOff: meta.video === false, connectedAt: 0, ice: null, sallie: false
    };
    call.peers[meta.from] = true;
    call.peerNames[meta.from] = meta.fromName || "Learner";
    var title = callEl("call-peer"); if (title) title.textContent = meta.fromName || "Incoming call";
    callStatus(meta.video !== false ? "Incoming video call…" : "Incoming voice call…");
    var grid = callEl("call-grid"); if (grid) grid.innerHTML = "";
    var self = callEl("call-self"); if (self) { self.classList.remove("has-video"); self.style.display = ""; }
    var acc = callEl("call-accept"); if (acc) { acc.style.display = "inline-block"; acc.disabled = false; }
    var perm = callEl("call-perm"); if (perm) perm.style.display = "none";
    var note = callEl("call-note"); if (note) note.textContent = (meta.fromName || "Someone") + " is calling you…";
    var hang = callEl("call-hang"); if (hang) hang.textContent = "Decline";
    var cam = callEl("call-cam"); if (cam) cam.style.display = "none";
    var mute = callEl("call-mute"); if (mute) mute.style.display = "inline-block";
    var timer = callEl("call-timer"); if (timer) timer.textContent = "";
    renderCallStage();
    showOverlay(true);
    // Watch the call document while ringing too: caller cancel, decline or
    // ring timeout closes the incoming screen straight away.
    watchCallSignals();
    callRingTimer = setTimeout(function () {
      if (call && call.role === "callee" && call.state === "ringing") {
        callStatus("Missed call");
        endCall("missed", true, { endedBy: call.caller, endedByName: call.peerNames[call.caller] || "" });
      }
    }, 48000);
  }
  async function acceptIncoming() {
    if (!call || call.role !== "callee") return;
    var acc = callEl("call-accept"); if (acc) { acc.disabled = true; acc.style.display = "none"; }
    callEl("call-hang").textContent = "End call";
    callStatus("Connecting…");
    try { call.local = await getLocalMedia(!!call.video); }
    catch (e) {
      callStatus("Camera or mic blocked");
      callEl("call-perm").style.display = "inline-block";
      return;
    }
    call.ice = await getIce();
    attachSelf(); renderCallStage();
    updateIncomingDoc({ state: "active", answeredAt: Date.now(), toUids: [call.caller], calleeSeen: Date.now() }).catch(function () {});
    await writeSignal({ from: user.uid, to: call.caller, kind: "join" });
    renderCallStage();
    watchCallSignals();
  }
  function updateIncomingDoc(patch) {
    if (!incoming || !incoming.id) return Promise.resolve();
    return rawDb().then(function (S) {
      return S._fs.setDoc(S._fs.doc(S.sDb, "calls", incoming.id), Object.assign({}, patch, { updatedAt: Date.now() }), { merge: true });
    });
  }
  /* ================= Calls v2: mesh group calls, reconnect, StudiKitEZ UI ================= */
  var callAudioCtx = null, callSpeakTimer = null, callBannerPoll = null, callNetBound = false, callIceCache = null;

  function callEl(id) { return document.getElementById(id); }
  function callStatus(t) { var el = callEl("call-status"); if (el) el.textContent = t || ""; }
  function showOverlay(on) { var o = callEl("call-overlay"); if (o) o.classList.toggle("on", !!on); }

  function newCallObject(init) {
    var c = {
      id: init.id || "", role: init.role || "caller", caller: init.caller || user.uid, callerName: init.callerName || "",
      video: init.video !== false, threadId: init.threadId || "", group: !!init.group, sallie: false,
      state: init.state || "ringing", primary: init.primary || "", title: init.title || "",
      peers: {}, peerNames: {}, pcs: {}, streams: {}, pendingIce: {}, seen: {}, participants: {}, lastPresence: {},
      reconnectTimers: {}, analysers: {}, ice: init.ice || null, local: null, muted: false, camOff: init.video === false,
      sallieVoice: false, sallieRecog: null, sallieSpeaking: false, sallieText: '',
      connectedAt: 0, docAnsweredAt: 0, startedAt: 0, entryAt: 0, joinedAt: 0, joined: false, hasRemote: false,
      linkedAt: 0, ending: false, loggedActive: false, speakerOn: false, loggedLeft: false, docCreated: false
    };
    return c;
  }

  function callStateText() {
    if (!call) return "";
    if (call.state === "ringing") return call.role === "caller" ? (call.group ? "Ringing group…" : "Ringing…") : "Incoming call";
    if (call.state === "connecting") return "Connecting…";
    if (call.state === "active") return "Live";
    if (call.state === "reconnecting") return "Reconnecting…";
    if (call.state === "ended") return "Call ended";
    return "";
  }
  function callSetState(st) {
    if (!call) return;
    if (call.state === st) return;
    call.state = st;
    callUpdateUI();
  }

  function setCallBtn(id, icon, label, active, visible) {
    var b = callEl(id); if (!b) return;
    b.style.display = visible === false ? "none" : "";
    b.classList.toggle("is-on", !!active);
    var i = b.querySelector(".cico"), l = b.querySelector(".clbl");
    if (i) i.textContent = icon || "";
    if (l) l.textContent = label || "";
  }

  function callUpdateUI() {
    if (!call) return;
    var o = callEl("call-overlay"); if (o) o.setAttribute("data-state", call.state || "");
    var t = callEl("call-peer");
    if (t) {
      if (call.sallie) t.textContent = "Sallie · StudiKitEZ";
      else if (call.group) t.textContent = call.title || current.label || "Group call";
      else if (call.role === "caller") t.textContent = call.peerNames[call.primary] || current.label || "Call";
      else t.textContent = call.callerName || call.peerNames[call.caller] || "Call";
    }
    var st = callEl("call-status");
    if (st && !call.statusNote) st.textContent = callStateText();
    var timer = callEl("call-timer");
    if (timer) {
      if (call.connectedAt) timer.textContent = fmtDuration((Date.now() - call.connectedAt) / 1000);
      else if (!timer.textContent) timer.textContent = "00:00";
    }
    renderCallControls();
    renderCallPeople();
  }

  function renderCallControls() {
    if (!call) return;
    var isSallie = !!call.sallie;
    var ringingCallee = !isSallie && call.role === "callee" && call.state === "ringing" && !call.joined;
    var acc = callEl("call-accept"); if (acc) { acc.style.display = ringingCallee ? "" : "none"; acc.disabled = false; }
    var perm = callEl("call-perm");
    if (perm) perm.style.display = (call.needPerm && call.state !== "ended") ? "" : "none";
    setCallBtn("call-mute", call.muted ? "🔇" : "🎙", isSallie ? "Mute" : (call.muted ? "Unmute" : "Mute"), call.muted, !isSallie && !ringingCallee);
    setCallBtn("call-cam", call.camOff ? "📷" : "🎥", call.camOff ? "Camera on" : "Camera off", !!call.camOff, !isSallie && call.video && !ringingCallee);
    setCallBtn("call-speaker", "🔊", call.speakerOn ? "Speaker on" : "Speaker", call.speakerOn, !ringingCallee);
    setCallBtn("call-add", "＋", "Add people", false, !isSallie && !ringingCallee);
    setCallBtn("call-sallie", "✨", call.sallieVoice ? "Sallie on" : "Sallie", !!call.sallieVoice, !isSallie && !ringingCallee);
    var hangTxt = isSallie ? "End call" : ringingCallee ? "Decline" : (call.role === "caller" && call.state === "ringing" && !call.hasRemote ? "Cancel" : (call.group && call.hasRemote ? "Leave call" : "End call"));
    setCallBtn("call-hang", "📞", hangTxt, false, true);
    var dot = callEl("call-state-dot"); if (dot) dot.setAttribute("data-state", call.state || "");
  }

  function renderCallPeople() {
    var host = callEl("call-people"); if (!host) return;
    if (!call || call.sallie) { host.innerHTML = ""; host.style.display = "none"; return; }
    var ids = Object.keys(call.participants || {}).filter(function (u) { return !call.participants[u].left; });
    if (!ids.length) { host.style.display = "none"; host.innerHTML = ""; return; }
    host.style.display = "flex";
    host.innerHTML = "";
    ids.forEach(function (uid) {
      var p = call.participants[uid] || {};
      var isSelf = uid === user.uid;
      var name = isSelf ? "You" : (p.name || call.peerNames[uid] || "Learner");
      var chip = document.createElement("span");
      chip.className = "call-chip" + (p.speaking ? " speaking" : "") + (p.reconnecting ? " reconnecting" : "");
      chip.innerHTML = '<i class="call-chip-ava"></i><span class="call-chip-name"></span>' +
        (p.muted ? '<span class="call-chip-mute" title="Muted">🔇</span>' : "") +
        (p.reconnecting ? '<span class="call-chip-sub">Reconnecting…</span>' : "");
      chip.querySelector(".call-chip-ava").textContent = initials(isSelf ? displayName() : name);
      chip.querySelector(".call-chip-name").textContent = name;
      host.appendChild(chip);
    });
  }

  function buildCallTile(uid, isSelf) {
    var tile = document.createElement("div");
    tile.className = "call-tile";
    tile.setAttribute("data-uid", uid);
    tile.innerHTML = '<video autoplay playsinline' + (isSelf ? ' muted' : '') + '></video>' +
      '<div class="call-tile-ava"><span class="call-tint"></span></div>' +
      '<div class="call-tile-top"><span class="call-state-badge"></span></div>' +
      '<div class="call-tile-name"><b></b><span class="call-tile-sub"></span></div>' +
      '<div class="call-speaking" aria-hidden="true"><i></i><i></i><i></i></div>';
    return tile;
  }

  function updateCallTile(tile, uid, p) {
    var isSelf = uid === user.uid;
    var name = isSelf ? "You" : (p.name || call.peerNames[uid] || "Learner");
    var stream = isSelf ? call.local : (call.streams && call.streams[uid]);
    var pVideo = call.video !== false && p.video !== false && !p.camOff;
    var hasVideo = !!(stream && stream.getVideoTracks && stream.getVideoTracks().length && pVideo);
    tile.classList.toggle("voice", call.video === false || !pVideo);
    tile.classList.toggle("has-video", hasVideo);
    tile.classList.toggle("speaking", !!p.speaking && !p.reconnecting);
    tile.classList.toggle("reconnecting", !!p.reconnecting);
    var v = tile.querySelector("video");
    if (v) {
      if (v.srcObject !== (stream || null)) { try { v.srcObject = stream || null; } catch (e) {} }
      if (hasVideo && v.paused) { try { v.play().catch(function () {}); } catch (e) {} }
    }
    tile.querySelector(".call-tint").textContent = initials(isSelf ? displayName() : name);
    tile.querySelector("b").textContent = isSelf ? "You" : name;
    var badge = tile.querySelector(".call-state-badge");
    badge.textContent = p.reconnecting ? "Reconnecting…" : (p.muted ? "Muted" : "");
    badge.style.display = badge.textContent ? "inline-flex" : "none";
    tile.querySelector(".call-tile-sub").textContent = isSelf ? (call.muted ? "Muted" : "") : (p.reconnecting ? "" : (p.online || stream ? "" : "Connecting…"));
  }

  function renderCallStage() {
    if (!call) return;
    var grid = callEl("call-grid"); if (!grid) return;
    if (call.sallie) {
      var selfS = callEl("call-self");
      if (selfS) { selfS.classList.remove("has-video"); selfS.style.display = "none"; }
      grid.className = "call-grid single";
      if (!grid.querySelector(".call-tile")) {
        grid.innerHTML = '<div class="call-tile voice"><span class="call-tint">S</span><span class="call-tile-name"><b>Sallie</b><span class="call-tile-sub">StudiKitEZ study companion</span></span></div>';
      }
      callUpdateUI();
      return;
    }
    var self = callEl("call-self");
    if (self) self.style.display = "none";
    var ids = Object.keys(call.participants || {}).filter(function (uid) { return !call.participants[uid].left; });
    if (call.joined && ids.indexOf(user.uid) < 0) ids.unshift(user.uid);
    grid.querySelectorAll(".call-tile").forEach(function (tile) {
      if (ids.indexOf(tile.getAttribute("data-uid")) < 0) tile.remove();
    });
    ids.forEach(function (uid) {
      var p = call.participants[uid] || { name: call.peerNames[uid] || "Learner" };
      var tile = grid.querySelector('[data-uid="' + uid + '"]');
      if (!tile) { tile = buildCallTile(uid, uid === user.uid); grid.appendChild(tile); }
      updateCallTile(tile, uid, p);
    });
    grid.className = "call-grid" + (ids.length <= 1 ? " single" : ids.length <= 4 ? " quad" : " many");
    callUpdateUI();
  }

  function attachStream(uid, stream) {
    if (!call || !stream) return;
    call.streams[uid] = stream;
    renderCallStage();
    watchSpeaking(uid, stream);
  }

  async function getIce() {
    if (call && call.ice) return call.ice;
    if (callIceCache) return callIceCache;
    try {
      var h = await fb.authHeaders();
      var r = await api.request("GET", "/api/calls/turn", { headers: h, timeout: 8000 });
      if (r && Array.isArray(r.iceServers) && r.iceServers.length) {
        var list = r.iceServers.slice();
        var hasStun = false;
        list.forEach(function (s) { if (String(s && s.urls || "").indexOf("stun:") >= 0) hasStun = true; });
        if (!hasStun) list = list.concat(STD_ICE);
        callIceCache = list;
        return list;
      }
    } catch (e) {}
    callIceCache = STD_ICE.slice();
    return callIceCache;
  }

  async function getLocalMedia(video) {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) throw new Error("This browser cannot use calls. Open the site in Chrome or Edge.");
    var audio = { echoCancellation: true, noiseSuppression: true, autoGainControl: true, channelCount: 1, sampleRate: 48000 };
    var vc = video ? { facingMode: "user", width: { ideal: 640 }, height: { ideal: 360 }, frameRate: { ideal: 24, max: 30 } } : false;
    var stream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: audio, video: vc });
    } catch (e) {
      if (video && (e.name === "NotFoundError" || e.name === "OverconstrainedError" || e.name === "NotReadableError")) {
        toast("No camera", "Starting with voice only");
        stream = await navigator.mediaDevices.getUserMedia({ audio: audio, video: false });
      } else { throw e; }
    }
    try { stream.getAudioTracks().forEach(function (t) { try { t.contentHint = "speech"; } catch (e) {} }); } catch (e) {}
    return stream;
  }

  function selfParticipant() {
    if (!call || call.sallie || !user) return null;
    call.participants = call.participants || {};
    var p = call.participants[user.uid];
    if (!p) p = call.participants[user.uid] = { uid: user.uid, name: displayName(), muted: false, camOff: false, video: call.video, online: true, reconnecting: false, speaking: false, left: false, joinedAt: 0 };
    p.name = displayName(); p.muted = !!call.muted; p.camOff = !!call.camOff; p.video = !!call.video; p.online = true; p.left = false; p.reconnecting = false;
    if (!p.joinedAt) p.joinedAt = call.joinedAt || Date.now();
    return p;
  }

  function ensureParticipant(uid, name) {
    if (!call || call.sallie) return null;
    call.participants = call.participants || {};
    var p = call.participants[uid];
    if (!p) p = call.participants[uid] = { uid: uid, name: name || call.peerNames[uid] || "Learner", muted: false, camOff: false, video: call.video, online: false, reconnecting: false, speaking: false, left: false, joinedAt: 0 };
    if (name && (!p.name || p.name === "Learner")) p.name = name;
    call.peerNames[uid] = p.name || call.peerNames[uid] || "Learner";
    if (uid !== user.uid) { call.peers = call.peers || {}; call.peers[uid] = true; }
    return p;
  }

  function activeRemoteIds() {
    if (!call || !call.participants) return [];
    return Object.keys(call.participants).filter(function (u) { return u !== user.uid && !call.participants[u].left; });
  }

  function attachSelf() {
    if (!call || !call.local) return;
    var lv = callEl("call-local");
    if (lv) { lv.srcObject = call.local; lv.muted = true; lv.play && lv.play().catch(function () {}); }
    var hasVideo = call.video && call.local.getVideoTracks().length > 0;
    if (!hasVideo) { call.video = false; call.camOff = true; }
    selfParticipant();
    watchSpeaking(user.uid, call.local);
  }

  function stopLocal() {
    if (call && call.local) { try { call.local.getTracks().forEach(function (t) { t.stop(); }); } catch (e) {} }
    var lv = callEl("call-local"); if (lv) lv.srcObject = null;
  }

  function cleanupCall() {
    if (callTimer) { clearInterval(callTimer); callTimer = null; }
    if (callPoll) { clearInterval(callPoll); callPoll = null; }
    if (callRingTimer) { clearTimeout(callRingTimer); callRingTimer = null; }
    if (callSpeakTimer) { clearInterval(callSpeakTimer); callSpeakTimer = null; }
    if (sallieRecog) { try { sallieRecog.stop(); } catch (e) {} sallieRecog = null; }
    try { window.speechSynthesis && window.speechSynthesis.cancel(); } catch (e) {}
    if (call) {
      Object.keys(call.reconnectTimers || {}).forEach(function (k) { try { clearTimeout(call.reconnectTimers[k]); } catch (e) {} });
      Object.keys(call.analysers || {}).forEach(function (k) { try { call.analysers[k].src.disconnect(); } catch (e) {} });
      if (call && call.sallieRecog) { try { call.sallieRecog.stop(); } catch (e) {} call.sallieRecog = null; }
      Object.keys(call.pcs || {}).forEach(function (k) {
        try { call.pcs[k].onconnectionstatechange = null; call.pcs[k].oniceconnectionstatechange = null; call.pcs[k].ontrack = null; call.pcs[k].onicecandidate = null; call.pcs[k].close(); } catch (e) {}
      });
      stopLocal();
    }
    if (callAudioCtx) { try { callAudioCtx.close(); } catch (e) {} callAudioCtx = null; }
    call = null; incoming = null;
    var grid = callEl("call-grid"); if (grid) { grid.innerHTML = ""; grid.className = "call-grid"; }
    var people = callEl("call-people"); if (people) { people.innerHTML = ""; people.style.display = "none"; }
    var acc = callEl("call-accept"); if (acc) { acc.style.display = "none"; acc.disabled = false; }
    var perm = callEl("call-perm"); if (perm) perm.style.display = "none";
    var note = callEl("call-note"); if (note) note.textContent = "Calls are peer-to-peer and encrypted by WebRTC. Accept calls only from people you know.";
    var title = callEl("call-peer"); if (title) title.textContent = "Call";
    var self = callEl("call-self"); if (self) { self.classList.remove("has-video"); self.style.display = ""; }
    var overlay = callEl("call-overlay"); if (overlay) overlay.setAttribute("data-state", "");
    setCallBtn("call-mute", "🎙", "Mute", false, true);
    setCallBtn("call-cam", "🎥", "Camera off", false, true);
    setCallBtn("call-speaker", "🔊", "Speaker", false, true);
    setCallBtn("call-add", "＋", "Add people", false, true);
    setCallBtn("call-sallie", "✨", "Sallie", false, true);
    var stx = callEl("call-sallie-text"); if (stx) { stx.textContent = ""; stx.style.display = "none"; }
    setCallBtn("call-hang", "📞", "End call", false, true);
    callStatus("");
    var timer = callEl("call-timer"); if (timer) timer.textContent = "00:00";
    showOverlay(false);
  }

  function startTicker() {
    if (callTimer) clearInterval(callTimer);
    callTimer = setInterval(function () {
      if (!call) return;
      var t = callEl("call-timer");
      if (!t) return;
      if (call.sallieVoice && call.joined && !call.sallieRecog && !call.sallieSpeaking) startCallSallieVoice();
      if (call.connectedAt) t.textContent = fmtDuration((Date.now() - call.connectedAt) / 1000);
    }, 500);
  }

  async function writeSignal(sig, callId) {
    try {
      var S = await rawDb();
      var id = callId || (call && call.id);
      if (!id) return;
      var sid = Date.now() + "_" + Math.random().toString(36).slice(2, 8);
      if (sig.kind && !sig.type) sig.type = sig.kind === "ice" ? "candidate" : sig.kind;
      if (!sig.payload && sig.data) sig.payload = sig.kind === "ice" ? (sig.data.candidate || "") : (sig.data.sdp || sig.data.text || "");
      await S._fs.setDoc(S._fs.doc(S.sDb, "calls", id, "signals", sid), Object.assign({ at: Date.now() }, sig));
    } catch (e) {}
  }

  function updateCallDoc(patch, callId) {
    var id = callId || (call && call.id);
    if (!id || (call && call.sallie)) return Promise.resolve();
    return rawDb().then(function (S) {
      return S._fs.setDoc(S._fs.doc(S.sDb, "calls", id), Object.assign({}, patch, { updatedAt: Date.now() }), { merge: true });
    }).catch(function () {});
  }

  function logCall(c, state, seconds, endedBy, endedByName, atOverride) {
    if (!c || !c.threadId) return Promise.resolve();
    return rawDb().then(function (S) {
      var mid = "call_" + c.id;
      var callerName = c.role === "caller" ? (c.callerName || displayName()) : (c.callerName || c.peerNames[c.caller] || "Learner");
      var label = (c.group ? "Group " : "") + (c.video ? "Video call" : "Voice call");
      return S._fs.setDoc(S._fs.doc(S.sDb, "threads", c.threadId, "messages", mid), {
        from: c.caller || (c.role === "caller" ? user.uid : c.caller),
        fromName: callerName, name: callerName, authorRole: "user", kind: "call", type: "call",
        callId: c.id, callVideo: !!c.video, video: !!c.video, state: state || "ended", group: !!c.group,
        endedBy: endedBy || "", endedByName: endedByName || "",
        durationSec: Math.round(seconds || 0), text: label, at: atOverride || c.entryAt || Date.now()
      }, { merge: true });
    }).catch(function () {});
  }

  /* ---------- media / speaking detection ---------- */
  function ensureAudioCtx() {
    if (!callAudioCtx) { try { callAudioCtx = new (window.AudioContext || window.webkitAudioContext)(); } catch (e) { callAudioCtx = null; } }
    if (callAudioCtx && callAudioCtx.state === "suspended") { try { callAudioCtx.resume(); } catch (e) {} }
    return callAudioCtx;
  }
  function watchSpeaking(uid, stream) {
    var C = ensureAudioCtx(); if (!C || !stream || !call) return;
    try {
      if (!stream.getAudioTracks().length) return;
      call.analysers = call.analysers || {};
      if (call.analysers[uid]) { try { call.analysers[uid].src.disconnect(); } catch (e) {} }
      var src = C.createMediaStreamSource(stream);
      var an = C.createAnalyser(); an.fftSize = 512; an.smoothingTimeConstant = 0.4;
      src.connect(an);
      call.analysers[uid] = { src: src, an: an, data: new Uint8Array(an.fftSize) };
    } catch (e) {}
  }
  function startSpeakerLoop() {
    if (callSpeakTimer) clearInterval(callSpeakTimer);
    callSpeakTimer = setInterval(function () {
      if (!call || call.ending || call.sallie) return;
      var changed = false;
      Object.keys(call.analysers || {}).forEach(function (uid) {
        var a = call.analysers[uid]; if (!a) return;
        try {
          a.an.getByteTimeDomainData(a.data);
          var sum = 0;
          for (var i = 0; i < a.data.length; i++) { var d = (a.data[i] - 128) / 128; sum += d * d; }
          var rms = Math.sqrt(sum / a.data.length);
          var sp = rms > 0.035;
          var p = call.participants && call.participants[uid];
          if (p && !!p.speaking !== sp) { p.speaking = sp; changed = true; }
        } catch (e) {}
      });
      if (changed) renderCallStage();
    }, 350);
  }

  /* ---------- mesh peer connections ---------- */
  function isInitiator(uid) { return String(user.uid) < String(uid); }

  function tuneSenders(pc) {
    try {
      pc.getSenders().forEach(function (s) {
        if (!s || !s.track || !s.setParameters) return;
        try {
          var params = s.getParameters();
          if (!params.encodings || !params.encodings.length) params.encodings = [{}];
          if (s.track.kind === "audio") params.encodings[0].maxBitrate = 64000;
          else if (s.track.kind === "video") params.encodings[0].maxBitrate = 450000;
          s.setParameters(params).catch(function () {});
        } catch (e) {}
      });
    } catch (e) {}
  }

  function clearPeerReconnect(uid) {
    if (call && call.reconnectTimers && call.reconnectTimers[uid]) {
      try { clearTimeout(call.reconnectTimers[uid]); } catch (e) {}
      delete call.reconnectTimers[uid];
    }
  }

  function recomputeCallState() {
    if (!call || call.ending || call.sallie) return;
    if (call.role === "callee" && !call.joined) return;
    var remotes = activeRemoteIds();
    var anyConnected = false, anyReconnecting = false;
    remotes.forEach(function (uid) {
      var p = call.participants[uid] || {};
      var pc = call.pcs && call.pcs[uid];
      if (p.reconnecting) anyReconnecting = true;
      if (pc && (pc.connectionState === "connected" || pc.iceConnectionState === "connected" || pc.iceConnectionState === "completed")) anyConnected = true;
    });
    if (anyReconnecting && call.connectedAt) { callSetState("reconnecting"); return; }
    if (anyConnected) { if (call.state !== "active") callSetState("active"); return; }
    if (call.hasRemote || call.joined) {
      if (call.state !== "connecting" && !(call.state === "ringing" && call.role === "caller" && !call.hasRemote)) callSetState("connecting");
    }
  }

  function onPeerConnected(uid) {
    if (!call) return;
    clearPeerReconnect(uid);
    var p = ensureParticipant(uid);
    p.reconnecting = false; p.online = true; p.left = false;
    if (!call.connectedAt) {
      call.connectedAt = Date.now();
      call.docAnsweredAt = call.connectedAt;
      updateCallDoc({ state: "active", answeredAt: call.connectedAt }, call.id);
      if (!call.loggedActive && call.threadId) { call.loggedActive = true; logCall(call, "active", 0, "", "", call.entryAt); }
      startTicker();
    }
    if (callRingTimer && call.hasRemote) { clearTimeout(callRingTimer); callRingTimer = null; }
    recomputeCallState();
    if (call && call.state === "connecting") callSetState("active");
    renderCallStage();
  }

  function markPeerReconnecting(uid) {
    if (!call) return;
    var p = call.participants && call.participants[uid];
    if (p) { if (!p.reconnecting) { p.reconnecting = true; p.online = false; } }
    recomputeCallState();
    renderCallStage();
  }

  function scheduleReconnect(uid, delay) {
    if (!call || call.ending) return;
    clearPeerReconnect(uid);
    call.reconnectTimers[uid] = setTimeout(function () { attemptReconnect(uid); }, delay || 1500);
  }

  function attemptReconnect(uid) {
    if (!call || call.ending) return;
    var pc = call.pcs && call.pcs[uid];
    if (pc && (pc.connectionState === "connected" || pc.iceConnectionState === "connected" || pc.iceConnectionState === "completed")) { clearPeerReconnect(uid); return; }
    var p = call.participants && call.participants[uid];
    if (!p || p.left) return;
    var last = call.lastPresence[uid] || 0;
    // Long real failure: no presence from the peer for 26 seconds.
    if (last && Date.now() - last > 26000) { removePeer(uid, "lost"); return; }
    if (isInitiator(uid)) restartIceTo(uid);
    else writeSignal({ from: user.uid, to: uid, kind: "need-offer", data: { at: Date.now() } }, call.id);
    scheduleReconnect(uid, 3500);
  }

  async function restartIceTo(uid) {
    if (!call || call.ending) return;
    if (!call.participants || !call.participants[uid] || call.participants[uid].left) return;
    var pc = call.pcs && call.pcs[uid];
    try {
      if (!pc) pc = newPeer(uid);
      if (!pc) return;
      var offer = await pc.createOffer({ iceRestart: true, offerToReceiveAudio: true, offerToReceiveVideo: call.video !== false });
      await pc.setLocalDescription(offer);
      tuneSenders(pc);
      await writeSignal({ from: user.uid, to: uid, kind: "offer", data: { type: offer.type, sdp: offer.sdp, restart: true } }, call.id);
    } catch (e) {}
  }

  function newPeer(uid) {
    if (!call || !call.ice) return null;
    if (call.pcs && call.pcs[uid]) {
      var old = call.pcs[uid];
      if (old.connectionState === "failed" || old.connectionState === "closed" || old.signalingState === "closed") {
        try { old.onconnectionstatechange = null; old.oniceconnectionstatechange = null; old.ontrack = null; old.onicecandidate = null; old.close(); } catch (e) {}
        delete call.pcs[uid];
      } else return old;
    }
    var pc = new RTCPeerConnection({ iceServers: call.ice, iceCandidatePoolSize: 2, bundlePolicy: "max-bundle" });
    call.pcs[uid] = pc;
    call.pendingIce = call.pendingIce || {};
    if (call.local) call.local.getTracks().forEach(function (t) { try { pc.addTrack(t, call.local); } catch (e) {} });
    pc.onicecandidate = function (e) {
      if (e.candidate && call && call.pcs && call.pcs[uid] === pc) {
        writeSignal({ from: user.uid, to: uid, kind: "ice", data: e.candidate.toJSON() }, call.id);
      }
    };
    pc.ontrack = function (e) {
      if (!call) return;
      var stream = (e.streams && e.streams[0]) || (call.streams && call.streams[uid]) || new MediaStream();
      try { if (!(e.streams && e.streams[0]) && stream.getTracks().indexOf(e.track) < 0) stream.addTrack(e.track); } catch (err) {}
      attachStream(uid, stream);
    };
    pc.onconnectionstatechange = function () {
      if (!call || !call.pcs || call.pcs[uid] !== pc) return;
      var st = pc.connectionState;
      if (st === "connected") {
        tuneSenders(pc);
        onPeerConnected(uid);
      } else if (st === "disconnected") {
        markPeerReconnecting(uid);
        scheduleReconnect(uid, 1200);
      } else if (st === "failed") {
        markPeerReconnecting(uid);
        scheduleReconnect(uid, 200);
      }
    };
    pc.oniceconnectionstatechange = function () {
      if (!call || !call.pcs || call.pcs[uid] !== pc) return;
      var s = pc.iceConnectionState;
      if (s === "connected" || s === "completed") { onPeerConnected(uid); }
      else if (s === "disconnected") { markPeerReconnecting(uid); scheduleReconnect(uid, 1200); }
      else if (s === "failed") { markPeerReconnecting(uid); scheduleReconnect(uid, 200); }
    };
    return pc;
  }

  async function flushIce(uid) {
    if (!call || !call.pcs || !call.pcs[uid] || !call.pendingIce) return;
    var list = call.pendingIce[uid] || [];
    delete call.pendingIce[uid];
    for (var i = 0; i < list.length; i++) {
      try { await call.pcs[uid].addIceCandidate(new RTCIceCandidate(list[i])); } catch (e) {}
    }
  }

  async function makeOffer(uid) {
    if (!call || call.ending) return;
    if (call.pcs && call.pcs[uid]) return;
    try {
      var pc = newPeer(uid); if (!pc) return;
      var offer = await pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: call.video !== false });
      await pc.setLocalDescription(offer);
      tuneSenders(pc);
      await writeSignal({ from: user.uid, to: uid, kind: "offer", data: { type: offer.type, sdp: offer.sdp } }, call.id);
    } catch (e) { callStatus("Could not connect"); }
  }

  async function answerOffer(uid, data) {
    if (!call || call.ending) return;
    var pc = call.pcs && call.pcs[uid];
    if (pc && (pc.connectionState === "failed" || pc.connectionState === "closed" || pc.signalingState === "closed" || (pc.remoteDescription && pc.signalingState !== "stable"))) {
      try { pc.close(); } catch (e) {}
      delete call.pcs[uid]; pc = null;
    }
    if (!pc) { pc = newPeer(uid); if (!pc) return; }
    try {
      await pc.setRemoteDescription(new RTCSessionDescription(data));
      await flushIce(uid);
      var ans = await pc.createAnswer();
      await pc.setLocalDescription(ans);
      tuneSenders(pc);
      await writeSignal({ from: user.uid, to: uid, kind: "answer", data: { type: ans.type, sdp: ans.sdp } }, call.id);
      if (call.state === "ringing") callSetState("connecting");
    } catch (e) {
      try { pc.close(); } catch (err) {}
      delete call.pcs[uid];
      try {
        pc = newPeer(uid); if (!pc) return;
        await pc.setRemoteDescription(new RTCSessionDescription(data));
        await flushIce(uid);
        var ans2 = await pc.createAnswer();
        await pc.setLocalDescription(ans2);
        await writeSignal({ from: user.uid, to: uid, kind: "answer", data: { type: ans2.type, sdp: ans2.sdp } }, call.id);
      } catch (e2) { callStatus("Could not connect"); }
    }
  }

  function removePeer(uid, reason) {
    if (!call) return;
    clearPeerReconnect(uid);
    try {
      if (call.pcs && call.pcs[uid]) {
        call.pcs[uid].onconnectionstatechange = null; call.pcs[uid].oniceconnectionstatechange = null;
        call.pcs[uid].ontrack = null; call.pcs[uid].onicecandidate = null; call.pcs[uid].close();
      }
    } catch (e) {}
    delete call.pcs[uid]; delete call.streams[uid];
    if (call.analysers && call.analysers[uid]) { try { call.analysers[uid].src.disconnect(); } catch (e) {} delete call.analysers[uid]; }
    if (call.participants && call.participants[uid]) call.participants[uid].left = true;
    if (call.peers) delete call.peers[uid];
    var tile = callEl("call-grid") && callEl("call-grid").querySelector('[data-uid="' + uid + '"]');
    if (tile) tile.remove();
    var remotes = activeRemoteIds();
    if (!remotes.length) {
      if (call.group) {
        if (call.connectedAt || call.hasRemote) {
          toast("Call ended", "Everyone has left the call");
          endCall("ended", true, { endedBy: uid, endedByName: call.peerNames[uid] || "" });
          return;
        }
      } else {
        if (call.hasRemote || call.connectedAt) {
          toast("Call ended", (call.peerNames[uid] || "The other person") + (reason === "lost" ? " lost connection" : " ended the call"));
          endCall("ended", true, { endedBy: uid, endedByName: call.peerNames[uid] || "", state: "ended" });
          return;
        }
      }
    }
    recomputeCallState();
    renderCallStage();
  }

  function onRemoteLeft() { /* kept for older call sites */ }

  function handleBye(sig) {
    if (!call) return;
    var uid = String(sig.from || ""); if (!uid) return;
    var d = sig.data || {}; var nm = d.name || call.peerNames[uid] || "Someone";
    call.peerNames[uid] = nm;
    if (!call.joined) {
      if (call.role === "callee" && call.state === "ringing") {
        toast("Call ended", "The caller cancelled the call");
        endCall(d.state || "cancelled", true, { endedBy: uid, endedByName: nm, durationSec: d.durationSec });
      }
      return;
    }
    if (call.state === "ringing" && call.role === "caller" && !call.hasRemote) {
      if (call.group) { toast("Call declined", nm + " declined the call"); if (call.participants[uid]) call.participants[uid].left = true; renderCallStage(); return; }
      toast("Call declined", nm + " declined the call");
      endCall("declined", true, { endedBy: uid, endedByName: nm });
      return;
    }
    var p = call.participants && call.participants[uid];
    if (call.group && call.state === "ringing" && !(p && p.joinedAt)) { toast("Call declined", nm + " declined the call"); return; }
    if (!p && !call.peers[uid]) return;
    if (d.state === "declined") { toast("Call declined", nm + " declined the call"); removePeer(uid, "bye"); return; }
    toast("Call", nm + " left the call");
    removePeer(uid, "bye");
  }

  function onPresence(sig) {
    if (!call || call.sallie) return;
    var uid = String(sig.from || ""); if (!uid || uid === user.uid) return;
    var d = sig.data || {};
    call.lastPresence = call.lastPresence || {};
    call.lastPresence[uid] = Date.now();
    var p = ensureParticipant(uid, d.name || "Learner");
    var changed = false;
    if (d.name && p.name !== d.name) { p.name = d.name; changed = true; }
    if (!!p.muted !== !!d.muted) { p.muted = !!d.muted; changed = true; }
    if (!!p.camOff !== !!d.camOff) { p.camOff = !!d.camOff; changed = true; }
    if (!!p.video !== !!d.video) { p.video = !!d.video; changed = true; }
    if (p.left) { p.left = false; changed = true; }
    if (p.reconnecting) { p.reconnecting = false; changed = true; }
    if (!p.joinedAt && d.joinedAt) p.joinedAt = Number(d.joinedAt) || Date.now();
    if (!call.joined) { if (changed) renderCallStage(); return; }
    call.hasRemote = true;
    if (callRingTimer && call.hasRemote) { clearTimeout(callRingTimer); callRingTimer = null; }
    if (call.state === "ringing") { callSetState("connecting"); changed = true; }
    // The caller always makes the offer once it sees the callee (any device:
    // web, Android, or another browser). The callee only answers.
    if (call.role === "caller") {
      var pc = call.pcs && call.pcs[uid];
      if (!pc) makeOffer(uid);
      else if (p.reconnecting || (pc.connectionState !== "connected" && pc.connectionState !== "connecting")) scheduleReconnect(uid, 250);
    } else {
      var pc2 = call.pcs && call.pcs[uid];
      if (!pc2 || pc2.connectionState === "failed" || pc2.connectionState === "disconnected") {
        var t = call.lastNudge = call.lastNudge || {};
        if (!t[uid] || Date.now() - t[uid] > 4000) {
          t[uid] = Date.now();
          writeSignal({ from: user.uid, to: uid, kind: "need-offer", data: { at: Date.now() } }, call.id);
        }
      }
    }
    if (changed) renderCallStage();
  }

  function checkPresenceStale() {
    if (!call || call.sallie) return;
    var now = Date.now();
    Object.keys(call.participants || {}).forEach(function (uid) {
      if (uid === user.uid) return;
      var p = call.participants[uid]; if (!p || p.left) return;
      var last = call.lastPresence[uid] || 0; if (!last) return;
      var age = now - last;
      if (age > 10000 && !p.reconnecting) { p.reconnecting = true; p.online = false; renderCallStage(); recomputeCallState(); }
      if (age > 26000) { removePeer(uid, "lost"); }
    });
  }

  function sendPresence() {
    if (!call || call.sallie || !user || !call.joined) return;
    call.lastPresenceSent = Date.now();
    writeSignal({ from: user.uid, to: "", kind: "presence", data: {
      name: displayName(), muted: !!call.muted, camOff: !!call.camOff,       video: call.video !== false,
      joinedAt: call.joinedAt || Date.now()
    } }, call.id);
  }

  async function watchCallSignals() {
    if (!call || call.sallie) return;
    if (callPoll) clearInterval(callPoll);
    var cid = call.id;
    call.seen = call.seen || {}; call.pollBusy = false;
    callPoll = setInterval(async function () {
      if (!call || call.id !== cid || call.pollBusy) return;
      call.pollBusy = true;
      try {
        var S = await rawDb();
        if (!call || call.id !== cid) return;
        var SIG = S._fs.collection(S.sDb, "calls", cid, "signals");
        var snap = await S._fs.getDocs(S._fs.query(SIG, S._fs.orderBy("at", "desc"), S._fs.limit(300)));
        var list = [];
        snap.forEach(function (d) { var v = d.data() || {}; v._id = d.id; list.push(v); });
        list.reverse();
        for (var i = 0; i < list.length; i++) {
          var sig = list[i];
          if (!call || call.id !== cid) return;
          if (call.seen[sig._id]) continue;
          call.seen[sig._id] = true;
          if (sig.from === user.uid) continue;
          if (sig.to && sig.to !== user.uid) continue;
          try { await handleSignal(sig); } catch (e) {}
          if (!call || call.id !== cid) return;
        }
        var doc = await S._fs.getDoc(S._fs.doc(S.sDb, "calls", cid));
        if (doc.exists() && call && call.id === cid) {
          var meta = doc.data() || {};
          if (meta.answeredAt && !call.docAnsweredAt) call.docAnsweredAt = Number(meta.answeredAt) || 0;
          if (isTerminalCallState(meta.state)) {
            var peerName = call.peerNames[call.primary] || call.callerName || "They";
            var ender = meta.endedBy ? (meta.endedByName || call.peerNames[meta.endedBy] || peerName) : "";
            if (meta.state === "declined") toast("Call declined", peerName + " declined the call");
            else if (meta.state === "cancelled") toast("Call ended", "The caller cancelled the call");
            else if (meta.state === "no_answer") toast("No answer", "The call was not answered");
            else if (call.connectedAt) toast("Call ended", ender && meta.endedBy !== user.uid ? ender + " ended the call" : "The call ended");
            endCall(meta.state, true, meta);
            return;
          }
          if (call.joined) {
            if (Date.now() - (call.lastPresenceSent || 0) > 1800) sendPresence();
            checkPresenceStale();
            if (!call) return;
          }
        }
      } catch (e) {} finally {
        if (call && call.id === cid) call.pollBusy = false;
      }
    }, 700);
  }

  async function handleSignal(sig) {
    if (!call || call.sallie) return;
    sig.kind = sig.kind || (sig.type === "candidate" ? "ice" : sig.type);
    if (sig.kind === "candidate") sig.kind = "ice";
    if (!sig.data && sig.payload) sig.data = sig.kind === "ice" ? { candidate: sig.payload, sdpMid: "0", sdpMLineIndex: 0 } : { type: sig.kind, sdp: sig.payload };
    var from = String(sig.from || ""); if (!from) return;
    if (sig.kind === "presence") { onPresence(sig); return; }
    if (sig.kind === "sallie-say" || sig.type === "sallie-say") { onCallSallieSay(sig); return; }
    if (sig.kind === "offer") {
      if (!call.joined) return;
      ensureParticipant(from, call.peerNames[from]);
      call.hasRemote = true;
      await answerOffer(from, sig.data);
      return;
    }
    if (sig.kind === "answer") {
      var pc = call.pcs && call.pcs[from];
      if (pc) {
        try { await pc.setRemoteDescription(new RTCSessionDescription(sig.data)); await flushIce(from); tuneSenders(pc); } catch (e) {}
      }
      return;
    }
    if (sig.kind === "ice") {
      call.pendingIce = call.pendingIce || {};
      (call.pendingIce[from] = call.pendingIce[from] || []).push(sig.data);
      if (call.pcs && call.pcs[from] && call.pcs[from].remoteDescription) await flushIce(from);
      return;
    }
    if (sig.kind === "need-offer") {
      if (!call.joined) return;
      if (call.role === "caller") {
        if (call.participants && call.participants[from] && !call.participants[from].left) restartIceTo(from);
        else if (!call.pcs || !call.pcs[from]) makeOffer(from);
      }
      return;
    }
    if (sig.kind === "join") {
      if (!call.joined) return;
      ensureParticipant(from, call.peerNames[from]);
      if (call.role === "caller" && (!call.pcs || !call.pcs[from])) makeOffer(from);
      return;
    }
    if (sig.kind === "bye" || sig.kind === "hangup") { handleBye(sig); return; }
  }

  function toggleMute() {
    if (!call || call.sallie) return;
    call.muted = !call.muted;
    if (call.local) call.local.getAudioTracks().forEach(function (t) { t.enabled = !call.muted; });
    selfParticipant();
    sendPresence();
    renderCallStage();
  }
  function toggleCam() {
    if (!call || !call.local || call.sallie) return;
    call.camOff = !call.camOff;
    call.local.getVideoTracks().forEach(function (t) { t.enabled = !call.camOff; });
    selfParticipant();
    sendPresence();
    renderCallStage();
  }
  function toggleSpeaker() {
    if (!call) return;
    call.speakerOn = !call.speakerOn;
    try {
      var vids = document.querySelectorAll("#call-grid video");
      for (var i = 0; i < vids.length; i++) { vids[i].volume = call.speakerOn ? 1 : 0.9; }
    } catch (e) {}
    renderCallStage();
  }
  async function addPeople() {
    if (!call || call.sallie) return;
    if (!call.group || !call.threadId) { toast("Group calls only", "Start the call from a study group to add people"); return; }
    try { var g = await fb.groupInfo(call.threadId); if (g) groupCache[call.threadId] = Object.assign({}, groupCache[call.threadId] || {}, g); } catch (e) {}
    var members = ((groupCache[call.threadId] && groupCache[call.threadId].members) || []).map(String).filter(function (u) { return u && u !== user.uid; });
    if (!members.length) { toast("No members", "This group has no other members to add"); return; }
    var to = Array.from(new Set(members)).slice(0, 7);
    updateCallDoc({ toUids: to }, call.id);
    try {
      var h = await fb.authHeaders();
      api.request("POST", "/api/calls/notify", { headers: h, body: { callId: call.id, toUids: to, threadId: call.threadId, video: !!call.video }, timeout: 10000 }).catch(function () {});
    } catch (e) {}
    toast("Invited", "Group members can now join this call");
  }

  /* ---------- start / join / incoming / leave ---------- */
  async function beginStartedCall() {
    if (!call || !call.startInfo || call.docCreated) return;
    var info = call.startInfo;
    var S = await rawDb();
    var now = Date.now();
    call.startedAt = now; call.entryAt = now; call.joinedAt = now; call.joined = true;
    selfParticipant();
    await S._fs.setDoc(S._fs.doc(S.sDb, "calls", call.id), {
      id: call.id, from: user.uid, fromName: displayName(), to: info.peers[0] || "", toUids: info.peers,
      threadId: call.threadId, title: call.title || "", video: !!call.video, group: !!call.group,
      state: "ringing", createdAt: now, callerSeen: now
    });
    call.docCreated = true;
    logCall(call, "ringing", 0, "", "", call.entryAt);
    fb.authHeaders().catch(function () { return {}; }).then(function (h) {
      return api.request("POST", "/api/calls/notify", { headers: h, body: { callId: call.id, toUids: info.peers, threadId: call.threadId, video: !!call.video }, timeout: 10000 });
    }).catch(function () {});
    watchCallSignals();
    sendPresence();
    startSpeakerLoop();
    startTicker();
    callSetState("ringing");
    renderCallStage();
    var cid = call.id;
    callRingTimer = setTimeout(function () {
      if (call && call.id === cid && call.state === "ringing" && activeRemoteIds().length === 0) {
        callStatus("No answer");
        endCall("no_answer");
      }
    }, 45000);
  }

  async function startCall(video) {
    if (!user) return;
    if (call) { toast("Already in a call", "End the current call first"); return; }
    if (current.kind === "support" || current.kind === "community") { startSallieCall(); return; }
    var peers = [], grp = current.kind === "group";
    if (current.kind === "dm") { if (current.peer) peers = [current.peer]; }
    else if (grp) {
      try { var g = await fb.groupInfo(thread); if (g) groupCache[thread] = Object.assign({}, groupCache[thread] || {}, g); } catch (e) {}
      var members = (groupCache[thread] && groupCache[thread].members) || [];
      peers = members.map(String).filter(function (u) { return u && u !== user.uid; }).slice(0, 7);
    }
    if (!peers.length) { toast("No one to call", "Open a direct message or group to start a call"); return; }
    var ice = await getIce();
    var id = "call_" + Date.now().toString(36) + "_" + Math.random().toString(36).slice(2, 8);
    call = newCallObject({ id: id, role: "caller", caller: user.uid, callerName: displayName(), video: !!video, threadId: thread, group: grp, state: "ringing", primary: peers[0], title: current.label || "", ice: ice });
    call.startInfo = { peers: peers, threadId: thread, video: !!video };
    peers.forEach(function (u) { call.peerNames[u] = nameCache[u] || (current.peer === u ? current.label : "") || "Learner"; });
    showOverlay(true);
    callStatus("Starting camera…");
    renderCallStage();
    try { call.local = await getLocalMedia(!!video); }
    catch (e) {
      call.needPerm = true;
      callStatus("Camera or mic blocked");
      renderCallControls();
      return;
    }
    attachSelf();
    callStatus("Calling…");
    try { await beginStartedCall(); }
    catch (e) {
      cleanupCall();
      toast("Could not start call", (e && e.message) || "Check your connection and try again");
    }
  }

  async function enableCallPermission() {
    if (!call || call.sallie) return;
    call.needPerm = false;
    try {
      call.local = await getLocalMedia(call.video !== false);
      attachSelf();
      if (call.role === "caller" && call.startInfo && !call.startInfo.join && !call.docCreated) {
        renderCallStage();
        await beginStartedCall();
      } else if (call.startInfo && call.startInfo.join && !call.joined) {
        call.joined = true; call.joinedAt = Date.now();
        if (!call.entryAt) call.entryAt = Date.now();
        call.docCreated = true;
        attachSelf();
        callSetState("connecting");
        watchCallSignals();
        sendPresence();
        startSpeakerLoop();
        startTicker();
        renderCallStage();
      } else if (!call.joined) {
        await acceptIncoming().catch(function () {});
      } else {
        sendPresence();
        renderCallStage();
      }
    } catch (e) { call.needPerm = true; callStatus("Permission denied"); renderCallControls(); }
  }

  async function watchCalls() {
    if (incomingPoll) clearInterval(incomingPoll);
    incomingPoll = setInterval(async function () {
      if (!user) return;
      try {
        var S = await rawDb();
        var CALLS = S._fs.collection(S.sDb, "calls");
        var q = S._fs.query(CALLS, S._fs.where("toUids", "array-contains", user.uid), S._fs.limit(12));
        var snap = await S._fs.getDocs(q);
        snap.forEach(function (d) {
          if (call || incoming) return;
          var m = d.data() || {}; if (!m.id) m.id = d.id;
          if (m.from === user.uid) return;
          if (m.state !== "ringing") return;
          if (Date.now() - (Number(m.createdAt) || 0) > 60000) return;
          if (incomingSeen[d.id]) return;
          incomingSeen[d.id] = true;
          showIncoming(m);
        });
      } catch (e) {}
    }, 1500);
  }

  function showIncoming(meta) {
    incoming = meta;
    call = newCallObject({
      id: meta.id, role: "callee", caller: meta.from, callerName: meta.fromName || "Learner", video: meta.video !== false,
      threadId: meta.threadId || "", group: !!meta.group, state: "ringing", primary: meta.from,
      title: meta.title || (meta.group ? "Group call" : ""), joined: false
    });
    call.ice = null; call.participants = {};
    ensureParticipant(meta.from, meta.fromName || "Learner");
    call.participants[meta.from].joinedAt = Date.now();
    var title = callEl("call-peer"); if (title) title.textContent = meta.fromName || "Incoming call";
    callStatus(meta.video !== false ? (meta.group ? "Incoming group video call…" : "Incoming video call…") : (meta.group ? "Incoming group voice call…" : "Incoming voice call…"));
    var grid = callEl("call-grid"); if (grid) grid.innerHTML = "";
    var self = callEl("call-self"); if (self) { self.classList.remove("has-video"); self.style.display = "none"; }
    var hang = callEl("call-hang"); if (hang) hang.textContent = "Decline";
    var timer = callEl("call-timer"); if (timer) timer.textContent = "00:00";
    renderCallStage();
    showOverlay(true);
    watchCallSignals();
    var cid = call.id;
    callRingTimer = setTimeout(function () {
      if (call && call.id === cid && call.role === "callee" && call.state === "ringing" && !call.joined) {
        callStatus("Missed call");
        endCall("missed", true, { endedBy: call.caller, endedByName: call.callerName || call.peerNames[call.caller] || "" });
      }
    }, 48000);
  }

  async function acceptIncoming() {
    if (!call || call.role !== "callee" || call.joined) return;
    var acc = callEl("call-accept"); if (acc) { acc.disabled = true; acc.style.display = "none"; }
    callStatus("Connecting…");
    if (!call.local) {
      try { call.local = await getLocalMedia(call.video !== false); }
      catch (e) {
        call.needPerm = true;
        callStatus("Camera or mic blocked");
        renderCallControls();
        return;
      }
    }
    if (callRingTimer) { clearTimeout(callRingTimer); callRingTimer = null; }
    if (!call.ice) call.ice = await getIce();
    call.joined = true; call.joinedAt = Date.now();
    attachSelf();
    callSetState("connecting");
    updateIncomingDoc({ answeredAt: Date.now(), calleeSeen: Date.now() }).catch(function () {});
    sendPresence();
    startSpeakerLoop();
    startTicker();
    renderCallStage();
    watchCallSignals();
    // If we are the lower id we start the offer to the caller.
    Object.keys(call.participants || {}).forEach(function (uid) {
      if (uid === user.uid) return;
      if (isInitiator(uid) && !call.pcs[uid]) makeOffer(uid);
    });
  }

  function updateIncomingDoc(patch) {
    if (!incoming || !incoming.id) return Promise.resolve();
    return rawDb().then(function (S) {
      return S._fs.setDoc(S._fs.doc(S.sDb, "calls", incoming.id), Object.assign({}, patch, { updatedAt: Date.now() }), { merge: true });
    }).catch(function () {});
  }

  function callDurationSec(c, meta) {
    var base = (c && c.docAnsweredAt) || (meta && Number(meta.answeredAt)) || (c && c.connectedAt) || 0;
    var secs = base ? (Date.now() - base) / 1000 : 0;
    if (meta && Number(meta.durationSec) > secs) secs = Number(meta.durationSec);
    return Math.max(0, Math.round(secs));
  }

  async function endCall(state, remote, meta) {
    if (!call) { cleanupCall(); return; }
    if (call.sallie) { cleanupCall(); return; }
    if (call.ending) return;
    call.ending = true;
    var c = call;
    var finalState = state || "ended";
    meta = meta || {};
    if (!remote) {
      // Ringing cancel / decline rules.
      if (c.role === "caller" && c.state === "ringing" && !c.hasRemote && finalState === "ended") finalState = "cancelled";
      if (c.role === "callee" && c.state === "ringing" && !c.connectedAt && finalState === "ended") finalState = "declined";
      // Group: callee declines, or an active member leaves while others stay.
      if (c.group && c.role !== "caller" && c.state === "ringing" && !c.joined) {
        writeSignal({ from: user.uid, to: "", kind: "bye", data: { name: displayName(), state: "declined" } }, c.id);
        cleanupCall(); return;
      }
      var othersStill = (c.connectedAt || c.hasRemote) && c.group && activeRemoteIds().length > 0;
      if (othersStill && finalState === "ended") {
        // Leave the call, but keep it running for the rest.
        writeSignal({ from: user.uid, to: "", kind: "bye", data: { name: displayName(), state: "left" } }, c.id);
        cleanupCall(); return;
      }
      var endedById = user.uid;
      var endedByName = displayName();
      var rounded = callDurationSec(c, null);
      if (c.docCreated) {
        updateCallDoc({ state: finalState, endedAt: Date.now(), durationSec: rounded, endedBy: endedById, endedByName: endedByName }, c.id);
        writeSignal({ from: user.uid, to: "", kind: "bye", data: { name: endedByName, state: finalState, endedBy: endedById, endedByName: endedByName, durationSec: rounded } }, c.id);
        if (c.threadId) logCall(c, finalState, rounded, endedById, endedByName, c.entryAt);
      }
      cleanupCall();
      return;
    }
    // Remote end / peer left / terminal document state.
    var endedById2 = meta.endedBy || c.lastEndedBy || (c.role === "caller" ? c.primary : c.caller) || "";
    var endedByName2 = meta.endedByName || c.peerNames[endedById2] || "";
    var rounded2 = callDurationSec(c, meta);
    if (c.docCreated) {
      updateCallDoc({ state: finalState, endedAt: meta.endedAt || Date.now(), durationSec: rounded2, endedBy: endedById2, endedByName: endedByName2 }, c.id);
      if (c.threadId && finalState !== "declined" && finalState !== "cancelled" && finalState !== "no_answer") {
        logCall(c, finalState, rounded2, endedById2, endedByName2, c.entryAt);
      } else if (c.threadId) {
        logCall(c, finalState, rounded2, endedById2, endedByName2, c.entryAt);
      }
    }
    cleanupCall();
  }

  /* ---------- join banner for running calls in a group ---------- */
  function hideCallBanner() { var bar = callEl("call-join-banner"); if (bar) bar.style.display = "none"; }

  async function checkJoinableCall() {
    if (!user || call || incoming) { hideCallBanner(); return; }
    if (!thread || (current.kind !== "group" && current.kind !== "dm")) { hideCallBanner(); return; }
    try {
      var S = await rawDb();
      var CALLS = S._fs.collection(S.sDb, "calls");
      var q = S._fs.query(CALLS, S._fs.where("threadId", "==", thread), S._fs.limit(12));
      var snap = await S._fs.getDocs(q);
      var found = null;
      snap.forEach(function (d) {
        if (found) return;
        var m = d.data() || {}; if (!m.id) m.id = d.id;
        if (m.threadId !== thread) return;
        if (isTerminalCallState(m.state)) return;
        if (Date.now() - (Number(m.createdAt) || 0) > 4 * 3600 * 1000) return;
        if (current.kind === "dm") {
          if (m.group) return;
          if (m.from === user.uid) return;
          if (m.state !== "active") return;
          if (!(Array.isArray(m.toUids) && m.toUids.map(String).indexOf(user.uid) >= 0)) return;
        } else {
          if (m.group !== true) return;
        }
        found = m;
      });
      if (!found) { hideCallBanner(); return; }
      window.__joinableCall = found;
      var bar = callEl("call-join-banner"); if (!bar) return;
      var txt = callEl("call-join-text");
      if (txt) txt.textContent = (found.group ? "Group call in progress" : "Call in progress") + (found.video !== false ? " · Video" : " · Voice") + " · " + (found.fromName || "Someone") + " started it";
      bar.style.display = "flex";
    } catch (e) { hideCallBanner(); }
  }

  async function joinCall(meta) {
    if (!meta || !meta.id || call) return;
    var S = await rawDb();
    var doc = await S._fs.getDoc(S._fs.doc(S.sDb, "calls", meta.id)).catch(function () { return null; });
    if (!doc || !doc.exists()) { toast("Call ended", "This call is no longer running"); hideCallBanner(); return; }
    var md = doc.data() || {};
    if (isTerminalCallState(md.state)) { toast("Call ended", "This call has ended"); hideCallBanner(); return; }
    // Max 8 people: count fresh presence signals.
    try {
      var snap = await S._fs.getDocs(S._fs.query(S._fs.collection(S.sDb, "calls", meta.id, "signals"), S._fs.orderBy("at", "desc"), S._fs.limit(120)));
      var latest = {};
      snap.forEach(function (d) { var v = d.data() || {}; if (v.kind === "presence" && v.from && !latest[v.from]) latest[v.from] = Number(v.at) || 0; });
      var now = Date.now();
      var fresh = Object.keys(latest).filter(function (u) { return now - latest[u] < 10000; });
      if (fresh.length >= 8) { toast("Call is full", "This call already has 8 people"); return; }
    } catch (e) {}
    var ice = await getIce();
    var video = md.video !== false;
    call = newCallObject({
      id: meta.id, role: "member", caller: md.from || meta.from || "", callerName: md.fromName || meta.fromName || "Learner",
      video: video, threadId: md.threadId || meta.threadId || thread, group: md.group !== false, state: "connecting",
      primary: md.from || meta.from || "", title: md.title || current.label || "Group call", ice: ice
    });
    call.participants = {};
    ensureParticipant(call.caller, call.callerName);
    call.startInfo = { join: true, meta: md };
    hideCallBanner();
    showOverlay(true);
    callStatus("Joining call…");
    renderCallStage();
    try { call.local = await getLocalMedia(video); }
    catch (e) { call.needPerm = true; callStatus("Camera or mic blocked"); renderCallControls(); return; }
    call.joined = true; call.joinedAt = Date.now(); call.entryAt = Number(md.createdAt) || Date.now(); call.docCreated = true;
    attachSelf();
    callSetState("connecting");
    watchCallSignals();
    sendPresence();
    startSpeakerLoop();
    startTicker();
    renderCallStage();
  }

  function reconnectAllPeers() {
    if (!call || call.sallie || !call.joined) return;
    activeRemoteIds().forEach(function (uid) {
      if (isInitiator(uid)) restartIceTo(uid);
      else writeSignal({ from: user.uid, to: uid, kind: "need-offer", data: { at: Date.now() } }, call.id);
    });
  }

  /* ---------- Sallie voice inside a normal call ---------- */
  function callSallieSupported() { return !!(window.SpeechRecognition || window.webkitSpeechRecognition); }
  function toggleSallieVoice() {
    if (!call || call.sallie) return;
    call.sallieVoice = !call.sallieVoice;
    if (call.sallieVoice) startCallSallieVoice(); else stopCallSallieVoice();
    renderCallStage();
    callUpdateUI();
  }
  function sallieWakeRequest(text) {
    var t = String(text || '').trim();
    var m = t.match(/\bsallie\b/i);
    if (!m) return '';
    var before = t.slice(0, m.index).toLowerCase().replace(/[^a-z ]/g, ' ').trim();
    var beforeWords = before ? before.split(/\s+/).filter(Boolean) : [];
    var filler = { hey: 1, ok: 1, okay: 1, yo: 1, please: 1, and: 1, um: 1, uh: 1 };
    if (beforeWords.length > 2 || beforeWords.some(function (w) { return !filler[w]; })) return '';
    var rest = t.slice(m.index + m[0].length).replace(/^[\s,:;.\-\u2013\u2014]+/, '').replace(/^ai\b[\s,:;-]*/i, '').trim();
    return rest.length > 2 ? rest : '';
  }
  function startCallSallieVoice() {
    if (!call || call.sallie || !call.sallieVoice || !call.joined) return;
    var SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) { toast('Not supported', 'This browser cannot listen for Sallie'); call.sallieVoice = false; return; }
    if (call.sallieRecog) return;
    var rec = new SR(); rec.lang = 'en-IN'; rec.interimResults = false; rec.continuous = false;
    call.sallieRecog = rec;
    rec.onresult = function (e) {
      if (!call || !call.sallieVoice || call.sallieSpeaking) return;
      var text = '';
      for (var i = e.resultIndex; i < e.results.length; i++) text += e.results[i][0].transcript;
      text = text.trim();
      if (!text) return;
      var reqText = sallieWakeRequest(text);
      if (reqText) askCallSallie(reqText);
    };
    rec.onend = function () {
      if (call && call.sallieVoice && !call.sallieSpeaking) { try { rec.start(); } catch (e) {} }
    };
    try { rec.start(); } catch (e) {}
  }
  function stopCallSallieVoice() {
    if (call && call.sallieRecog) { try { call.sallieRecog.stop(); } catch (e) {} call.sallieRecog = null; }
    if (call) call.sallieSpeaking = false;
  }
  async function askCallSallie(request) {
    if (!call || call.sallieSpeaking) return;
    call.sallieSpeaking = true;
    stopCallSallieVoice();
    callStatus('Sallie is thinking...');
    try {
      var headers = await fb.authHeaders();
      var r = await api.request('POST', '/api/ai/studio', { headers: headers, body: { action: 'talker', text: request }, timeout: 30000 });
      var reply = String((r && r.reply) || '').trim();
      if (!reply) throw new Error('empty');
      reply = reply.replace(/\b(?:kira(?:ai)?|kiro|xkiro|nvidia|nemotron|oswaal|gemini|chatgpt|gpt[\w.-]*|openai|deepseek|claude|anthropic|qwen|grok|perplexity|mistral)(\s*(ai|books))?\b/gi, 'Sallie');
      call.sallieText = reply;
      var note = callEl('call-note'); if (note) note.textContent = 'Sallie: ' + reply;
      var st = callEl('call-sallie-text'); if (st) { st.textContent = reply; st.style.display = 'block'; }
      callStatus('Sallie: ' + reply.slice(0, 80));
      /* everyone in the call hears + reads it: broadcast, peers with Sallie on speak it too */
      writeSignal({ from: user.uid, to: '', kind: 'sallie-say', type: 'sallie-say', data: { text: reply }, payload: reply }, call.id);
      if (window.speechSynthesis) {
        window.speechSynthesis.cancel();
        var u = new SpeechSynthesisUtterance(reply.replace(/[*#`_>|]/g, ''));
        u.lang = 'en-IN'; u.rate = 1.02;
        u.onend = function () {
          if (!call) return;
          call.sallieSpeaking = false;
          callStatus(callStateText());
          if (call.sallieVoice) startCallSallieVoice();
        };
        window.speechSynthesis.speak(u);
      } else { call.sallieSpeaking = false; if (call.sallieVoice) startCallSallieVoice(); }
    } catch (e) {
      call.sallieSpeaking = false;
      callStatus('Sallie could not answer. Try again.');
      if (call.sallieVoice) startCallSallieVoice();
    }
  }
  /* A peer asked Sallie something: speak + show her answer here too (only when
     this device has the Sallie voice option on, so normal talk is untouched). */
  function speakCallSallieText(reply) {
    if (!call || call.sallieSpeaking) return;
    call.sallieSpeaking = true;
    stopCallSallieVoice();
    call.sallieText = reply;
    var note = callEl('call-note'); if (note) note.textContent = 'Sallie: ' + reply;
    var st = callEl('call-sallie-text'); if (st) { st.textContent = reply; st.style.display = 'block'; }
    if (window.speechSynthesis) {
      window.speechSynthesis.cancel();
      var u = new SpeechSynthesisUtterance(reply.replace(/[*#`_>|]/g, ''));
      u.lang = 'en-IN'; u.rate = 1.02;
      u.onend = function () { if (!call) return; call.sallieSpeaking = false; callStatus(callStateText()); if (call.sallieVoice) startCallSallieVoice(); };
      u.onerror = u.onend;
      window.speechSynthesis.speak(u);
    } else { call.sallieSpeaking = false; if (call.sallieVoice) startCallSallieVoice(); }
  }
  function onCallSallieSay(sig) {
    if (!call || call.sallie || !call.sallieVoice || call.sallieSpeaking) return;
    var text = String((sig.data && sig.data.text) || sig.payload || '').trim().slice(0, 600);
    if (!text) return;
    var id = String(sig._id || (sig.at + ':' + text.length + ':' + text.slice(0, 24)));
    call.sallieSeenSay = call.sallieSeenSay || {};
    if (call.sallieSeenSay[id]) return;
    call.sallieSeenSay[id] = true;
    text = text.replace(/\b(?:kira(?:ai)?|kiro|xkiro|nvidia|nemotron|oswaal|gemini|chatgpt|gpt[\w.-]*|openai|deepseek|claude|anthropic|qwen|grok|perplexity|mistral)(\s*(ai|books))?\b/gi, 'Sallie');
    speakCallSallieText(text);
  }
  /* ---------- wire new controls + network listeners once ---------- */
  if (!callNetBound) {
    callNetBound = true;
    var spBtn = callEl("call-speaker"); if (spBtn) spBtn.addEventListener("click", toggleSpeaker);
    var addBtn = callEl("call-add"); if (addBtn) addBtn.addEventListener("click", addPeople);
    var salBtn = callEl("call-sallie"); if (salBtn) salBtn.addEventListener("click", toggleSallieVoice);
    var joinBtn = callEl("call-join-btn"); if (joinBtn) joinBtn.addEventListener("click", function () { if (window.__joinableCall) joinCall(window.__joinableCall); });
    window.addEventListener("online", function () {
      if (call && !call.sallie && call.joined) { sendPresence(); callSetState(call.connectedAt ? "reconnecting" : "connecting"); reconnectAllPeers(); }
    });
    window.addEventListener("offline", function () {
      if (call && !call.sallie && call.joined && call.connectedAt) callSetState("reconnecting");
    });
    document.addEventListener("visibilitychange", function () {
      if (!document.hidden && call && !call.sallie && call.joined) { sendPresence(); reconnectAllPeers(); }
    });
    if (callBannerPoll) clearInterval(callBannerPoll);
    callBannerPoll = setInterval(function () { if (user) checkJoinableCall(); }, 2000);
  }
  /* ---------- call with Sallie (voice AI) ---------- */

  function startSallieCall() {
    if (call) return;
    var SR = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!SR) { toast("Call needs Chrome", "Open StudiKitEZ in Chrome or Edge to call Sallie"); return; }
    call = { sallie: true, video: false, state: "active", peers: {}, peerNames: {}, pcs: {}, muted: false };
    call.connectedAt = Date.now();
    var hang = callEl("call-hang"); if (hang) hang.textContent = "End call";
    var cam = callEl("call-cam"); if (cam) cam.style.display = "none";
    var mute = callEl("call-mute"); if (mute) mute.style.display = "none";
    var acc = callEl("call-accept"); if (acc) acc.style.display = "none";
    var perm = callEl("call-perm"); if (perm) perm.style.display = "none";
    renderCallStage();
    showOverlay(true);
    callStatus("Connected · say hi to Sallie");
    startTicker();
    sallieLoop(SR);
  }
  function sallieLoop(SR) {
    if (!sallieRecog) {
      sallieRecog = new SR(); sallieRecog.lang = "en-IN"; sallieRecog.interimResults = false; sallieRecog.continuous = false;
      sallieRecog.onstart = function () { if (call && call.sallie) callStatus("Listening…"); };
      sallieRecog.onerror = function (e) { if (call && call.sallie) callStatus(e && e.error === "not-allowed" ? "Allow mic to talk to Sallie" : "Tap End and call again"); };
      sallieRecog.onend = function () {
        if (call && call.sallie && !call.speaking) setTimeout(function () { try { sallieRecog.start(); } catch (e) {} }, 350);
      };
      sallieRecog.onresult = function (e) {
        var text = "";
        for (var i = e.resultIndex; i < e.results.length; i++) text += e.results[i][0].transcript;
        text = text.trim();
        if (text) sallieCallAsk(text);
      };
    }
    try { sallieRecog.start(); } catch (e) {}
  }
  async function sallieCallAsk(text) {
    if (!call || !call.sallie) return;
    callStatus("Sallie is thinking…");
    try {
      var r = await api.aiStudio({ action: "talker", text: text, title: "Sallie call" }, await fb.authHeaders());
      var reply = String(r && r.reply || "").trim();
      if (!reply || !call || !call.sallie) return;
      callStatus("Sallie: " + reply.slice(0, 80));
      call.speaking = true;
      try { sallieRecog && sallieRecog.stop(); } catch (e) {}
      if (window.speechSynthesis) {
        window.speechSynthesis.cancel();
        var u = new SpeechSynthesisUtterance(reply.replace(/[*#`_>|]/g, ""));
        u.lang = "en-IN"; u.rate = 1.02;
        u.onend = function () {
          if (!call || !call.sallie) return;
          call.speaking = false;
          callStatus("Listening…");
          try { sallieRecog && sallieRecog.start(); } catch (e) {}
        };
        window.speechSynthesis.speak(u);
      } else { call.speaking = false; }
    } catch (e) {
      callStatus("Sallie could not answer. Try again.");
      call.speaking = false;
      try { sallieRecog && sallieRecog.start(); } catch (err) {}
    }
  }

  wireEvents();

  window.addEventListener("pagehide", function () {
    if (off) { try { off(); } catch (e) {} }
    if (typingOff) { try { typingOff(); } catch (e) {} }
    if (presenceOff) { try { presenceOff(); } catch (e) {} }
    if (window.__callPoll) { clearInterval(window.__callPoll); window.__callPoll = null; }
    if (user && thread) fb.setTyping(thread, false);
    if (call) {
      if (call.sallie) cleanupCall();
      else endCall("ended");
    }
  });
})();
