/* StudiKitEZ — shared UI v3
   One shell for every page: sticky nav, mobile dock, notification bell,
   force-message overlay, devtools guard, motion, toasts.
   No trackers. No redirect loops. */
window.SK = window.SK || {};
window.SK.ui = (function () {
  "use strict";
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var shellReady = false, shellUser = null, shellAdmin = false;
  var profileEffectMap = null, profileEffectLoad = null;
  var PAGE = (function () {
    try {
      if (/^\/course\/[^/]+\/?$/.test(location.pathname)) return "content.html";
      return (location.pathname.split("/").pop() || "index.html").toLowerCase();
    } catch (e) { return "index.html"; }
  })();

  function esc(s) {
    return String(s === null || s === undefined ? "" : s)
      .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");
  }
  function isPremiumActive(profile) {
    profile = profile || {};
    if (String(profile.role || '').toLowerCase() === 'admin') return true;
    var sub = profile.subscription;
    if (!sub || sub.active !== true) return false;
    var hasExpiry = sub.expiry !== undefined && sub.expiry !== null && sub.expiry !== "";
    var expiry = Number(sub.expiry);
    if (hasExpiry && !isFinite(expiry) && typeof sub.expiry === "string") expiry = Date.parse(sub.expiry);
    if (hasExpiry && !isFinite(expiry)) return false;
    if (!isFinite(expiry)) expiry = 0;
    if (expiry > 0 && expiry < 1e10) expiry *= 1000;
    return !expiry || expiry > Date.now();
  }
  function applyEffectRenderer(el, effect) {
    if (!el || !effect) return;
    if (window.SK && window.SK.effects) { window.SK.effects.apply(el, effect); return; }
    // Load the shared renderer once, then apply.
    if (!window.__skFxLoading) {
      window.__skFxLoading = new Promise(function (resolve) {
        var s = document.createElement("script");
        s.src = "assets/js/effects.js";
        s.onload = function () { resolve(true); };
        s.onerror = function () { resolve(false); };
        document.head.appendChild(s);
      });
    }
    window.__skFxLoading.then(function () {
      if (window.SK && window.SK.effects && document.contains(el)) window.SK.effects.apply(el, effect);
    });
  }
  function applyProfileStyle(el, profile) {
    if (!el) return;
    profile = profile || {};
    var active = isPremiumActive(profile);
    var style = active ? profile : {};
    var fonts = {
      default: "inherit", jakarta: "'Plus Jakarta Sans', system-ui, sans-serif",
      inter: "Inter, system-ui, sans-serif", mono: "ui-monospace, monospace",
      serif: "Georgia, 'Times New Roman', serif", rounded: "'Nunito', system-ui, sans-serif",
      display: "var(--font-display)"
    };
    var effectId = String(style.profileEffect || "none");
    var effect = ["gold", "ice", "rose"].indexOf(effectId) >= 0 ? effectId : "";
    var customEffect = profileEffectMap && profileEffectMap[effectId];
    ["gold", "ice", "rose", "custom", "shimmer", "glow", "static"].forEach(function (name) {
      el.classList.remove("profile-effect-" + name);
    });
    el.style.removeProperty("--profile-effect-start");
    el.style.removeProperty("--profile-effect-highlight");
    el.style.removeProperty("--profile-effect-end");
    el.style.fontFamily = fonts[style.profileFont] || fonts.default;
    el.style.color = /^#[0-9a-f]{6}$/i.test(String(style.nameColor || "")) ? style.nameColor : "";
    if (effect) {
      el.classList.add("profile-effect-" + effect);
    } else if (customEffect) {
      applyEffectRenderer(el, customEffect);
    } else if (effectId !== "none" && !profileEffectMap && window.SK.api && window.SK.api.profileEffects) {
      if (!profileEffectLoad) {
        profileEffectLoad = window.SK.api.profileEffects().then(function (effects) {
          profileEffectMap = {};
          (effects || []).forEach(function (item) {
            if (item && item.id) profileEffectMap[item.id] = item;
          });
        }).catch(function (error) {
          console.error("Could not load premium name effects", error);
          profileEffectMap = {};
        }).then(function () { profileEffectLoad = null; });
      }
      profileEffectLoad.then(function () {
        if (document.contains(el)) applyProfileStyle(el, profile);
      });
    }
  }
  function courseSlug(title) {
    return String(title || "course").normalize("NFKD").replace(/[\u0300-\u036f]/g, "")
      .toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "") || "course";
  }
  function courseUrl(title, id, path) {
    if (!title && id) {
      try {
        var catalog = JSON.parse(localStorage.getItem("sk_catalog") || "null");
        var batch = [].concat(catalog && catalog.new || [], catalog && catalog.old || [])
          .find(function (entry) { return String(entry.id) === String(id); });
        if (batch) title = batch.title;
      } catch (e) { }
      if (!title) {
        try { title = sessionStorage.getItem("sk_title_" + id); } catch (e) { }
      }
      if (!title) title = "Course " + id;
    }
    return "/course/" + courseSlug(title) + (path ? "?path=" + encodeURIComponent(path) : "");
  }
  function nextTarget() {
    return /^\/course\/[^/]+\/?$/.test(location.pathname) ? location.pathname + location.search : PAGE + location.search;
  }
  function isAuthPage() {
    return /^(login|onboarding|banned|404|maintenance|forcemsg)\.html$/.test(PAGE);
  }
  function isAdminPage() { return PAGE === "admin.html"; }
  function store(k, v) { try { if (v === undefined) return localStorage.getItem(k); localStorage.setItem(k, v); } catch (e) { } return null; }
  function sstore(k, v) { try { if (v === undefined) return sessionStorage.getItem(k); sessionStorage.setItem(k, v); } catch (e) { } return null; }
  function reduced() { try { return matchMedia("(prefers-reduced-motion: reduce)").matches; } catch (e) { return false; } }

  /* ---------------- toasts ---------------- */
  function toast(title, msg, icon) {
    var root = document.getElementById("toast-root");
    if (!root) {
      root = document.createElement("div");
      root.id = "toast-root"; root.setAttribute("aria-live", "polite");
      document.body.appendChild(root);
    }
    var el = document.createElement("div");
    el.className = "toast"; el.setAttribute("role", "status");
    el.innerHTML = '<span class="t-ico" aria-hidden="true"></span><div style="min-width:0"><b></b><p></p></div>';
    el.querySelector(".t-ico").textContent = icon || (/fail|error|couldn|denied|unavailable/i.test(String(title)) ? "!" : "✓");
    el.querySelector("b").textContent = title;
    el.querySelector("p").textContent = msg || "";
    if (!msg) el.querySelector("p").remove();
    root.appendChild(el);
    var kill = function () { el.style.opacity = "0"; el.style.transform = "translateY(8px)"; setTimeout(function () { el.remove(); }, 220); };
    el.addEventListener("click", kill);
    setTimeout(kill, 4200);
  }

  /* ---------------- top progress ---------------- */
  var loadCount = 0;
  function load(on) {
    var bar = document.getElementById("top-loader");
    if (!bar) {
      bar = document.createElement("div"); bar.id = "top-loader"; bar.setAttribute("aria-hidden", "true");
      document.body.prepend(bar);
    }
    loadCount = Math.max(0, loadCount + (on ? 1 : -1));
    bar.classList.toggle("on", loadCount > 0);
  }
  function scrollProgress() {
    if (window.__skScrollBar) return;
    var bar = document.getElementById("scroll-progress");
    if (!bar) { bar = document.createElement("div"); bar.id = "scroll-progress"; bar.setAttribute("aria-hidden", "true"); document.body.appendChild(bar); }
    var tick = function () {
      var h = document.documentElement.scrollHeight - window.innerHeight;
      var p = h > 0 ? Math.min(1, Math.max(0, window.scrollY / h)) : 0;
      bar.style.transform = "scaleX(" + p + ")";
      var head = document.querySelector(".site-header");
      if (head) head.classList.toggle("scrolled", window.scrollY > 8);
    };
    window.addEventListener("scroll", tick, { passive: true });
    window.addEventListener("resize", tick);
    tick();
    window.__skScrollBar = true;
  }

  /* ---------------- ripple + reveal ---------------- */
  function ripple(e) {
    var b = e.target && e.target.closest ? e.target.closest(".btn, .iconbtn, .dock a, .pick-card, .qpill") : null;
    if (!b || b.disabled) return;
    var r = b.getBoundingClientRect();
    b.style.setProperty("--rx", ((e.clientX - r.left) / r.width) * 100 + "%");
    b.style.setProperty("--ry", ((e.clientY - r.top) / r.height) * 100 + "%");
    b.classList.add("ripple");
    clearTimeout(b.__ripple);
    b.__ripple = setTimeout(function () { b.classList.remove("ripple"); }, 360);
  }
  function revealObserver() {
    if (window.__skReveal) return;
    window.__skReveal = true;
    var io = null;
    if ("IntersectionObserver" in window) {
      io = new IntersectionObserver(function (rows) {
        rows.forEach(function (r) { if (r.isIntersecting) { r.target.classList.add("in"); io.unobserve(r.target); } });
      }, { rootMargin: "0px 0px -8% 0px", threshold: 0.02 });
    }
    var scan = function () {
      $$(".reveal:not(.in)").forEach(function (el) { if (io) io.observe(el); else el.classList.add("in"); });
    };
    scan();
    setTimeout(scan, 600);
    window.__skRevealScan = scan;
  }

  /* ---------------- confetti ---------------- */
  function confetti(opts) {
    if (reduced()) return;
    opts = opts || {};
    var cv = document.getElementById("confetti-canvas");
    if (!cv) { cv = document.createElement("canvas"); cv.id = "confetti-canvas"; cv.setAttribute("aria-hidden", "true"); document.body.appendChild(cv); }
    var ctx = cv.getContext("2d"), W = cv.width = innerWidth, H = cv.height = innerHeight;
    var colors = opts.colors || ["#6d5ef8", "#ff5c8a", "#ff9f1c", "#16b364", "#22d3ee"];
    var n = Math.min(180, opts.count || 90), ps = [];
    for (var i = 0; i < n; i++) {
      ps.push({
        x: W * (0.2 + Math.random() * 0.6), y: H * (0.18 + Math.random() * 0.12),
        vx: (Math.random() - 0.5) * 9, vy: -4 - Math.random() * 9,
        w: 5 + Math.random() * 7, h: 3 + Math.random() * 5,
        c: colors[i % colors.length], rot: Math.random() * 6.28, vr: (Math.random() - 0.5) * 0.3, life: 1
      });
    }
    var start = performance.now();
    (function frame(t) {
      var dt = Math.min(32, t - start); start = t;
      ctx.clearRect(0, 0, W, H);
      var alive = false;
      ps.forEach(function (p) {
        p.vy += 0.22 * (dt / 16); p.x += p.vx * (dt / 16); p.y += p.vy * (dt / 16);
        p.rot += p.vr; p.life -= 0.006 * (dt / 16);
        if (p.y < H + 30 && p.life > 0) alive = true;
        ctx.save(); ctx.globalAlpha = Math.max(0, p.life); ctx.translate(p.x, p.y); ctx.rotate(p.rot);
        ctx.fillStyle = p.c; ctx.fillRect(-p.w / 2, -p.h / 2, p.w, p.h); ctx.restore();
      });
      if (alive) requestAnimationFrame(frame);
      else { ctx.clearRect(0, 0, W, H); }
    })(performance.now());
  }

  /* ---------------- modal ---------------- */
  var modalHost = null;
  function modal(html, opts) {
    closeModal();
    opts = opts || {};
    modalHost = document.createElement("div");
    modalHost.className = "modal";
    modalHost.setAttribute("role", "dialog");
    modalHost.setAttribute("aria-modal", "true");
    modalHost.innerHTML = '<div class="modal-card panel anim-rise">' + html + "</div>";
    if (!opts.locked) modalHost.addEventListener("click", function (e) { if (e.target === modalHost) closeModal(); });
    document.body.appendChild(modalHost);
    var focus = modalHost.querySelector("[autofocus],input,textarea,button");
    if (focus) setTimeout(function () { try { focus.focus(); } catch (e) { } }, 80);
    return modalHost;
  }
  function closeModal() {
    if (modalHost && modalHost.parentNode) modalHost.remove();
    modalHost = null;
  }

  /* ---------------- skeleton loading state ---------------- */
  var splashTimer = null;
  function splash(show, status) {
    if (show) {
      document.body.classList.add("booting");
      var el = document.getElementById("boot-splash");
      if (!el) {
        el = document.createElement("div");
        el.id = "boot-splash"; el.setAttribute("role", "status"); el.setAttribute("aria-label", "Loading page");
        el.innerHTML = '<div class="splash-card"><div class="splash-status"></div>' +
          '<div class="splash-skeleton title"></div><div class="splash-skeleton line"></div>' +
          '<div class="splash-skeleton line short"></div><div class="splash-grid">' +
          '<div class="splash-skeleton tile"></div><div class="splash-skeleton tile"></div>' +
          '<div class="splash-skeleton tile"></div></div></div>';
        var main = document.querySelector("main");
        if (main) main.prepend(el); else document.body.appendChild(el);
      }
      var st = el.querySelector(".splash-status");
      if (st && status) st.textContent = status;
      if (splashTimer) clearTimeout(splashTimer);
      splashTimer = setTimeout(function () { splash(false); }, 18000);
      return;
    }
    if (splashTimer) { clearTimeout(splashTimer); splashTimer = null; }
    document.body.classList.remove("booting");
    var gone = document.getElementById("boot-splash");
    if (gone) gone.remove();
  }
  function reveal() { splash(false); }

  /* ---------------- auth area / avatar menu ---------------- */
  function avatarLetter(name) {
    var s = String(name || "?").replace(/^\+91\s*/, "").trim();
    return (s.charAt(0) || "?").toUpperCase();
  }
  async function authArea() {
    var host = document.getElementById("auth-area");
    if (!host) return;
    var u = shellUser;
    if (!u) { try { u = await window.SK.fb.currentUser(); } catch (e) { u = null; } }
    var authKey = u ? String(u.uid) : "guest";
    if (host.getAttribute("data-auth-user") === authKey) return;
    host.setAttribute("data-auth-user", authKey);
    if (!u) {
      host.innerHTML = '<a class="btn btn-primary btn-sm" href="login.html?next=' + encodeURIComponent(nextTarget()) + '">Sign in</a>';
      mountThemeToggle();
      return;
    }
    shellUser = u;
    var name = String(u.displayName || u.email || (u.mobile ? "+91 " + u.mobile : "Learner"));
    host.innerHTML = '<div class="av-menu">' +
      '<button class="av-btn" id="av-btn" aria-haspopup="menu" aria-expanded="false" title="Open your profile">' +
      '<span class="ava">' + esc(avatarLetter(name)) + '</span><span class="av-name">' + esc(name.split(" ")[0].slice(0, 14)) + '</span><span aria-hidden="true" style="opacity:.6">▾</span></button>' +
      '<div class="av-pop" id="av-pop" role="menu">' +
      '<a href="profile.html" role="menuitem"><b>My profile</b></a>' +
      '<a href="qr.html" role="menuitem">QR share</a>' +
      '<a href="dashboard.html" role="menuitem">Dashboard</a>' +
      '<a href="index.html?browse=1" role="menuitem">Catalog</a>' +
      '<a href="posts.html" role="menuitem">Community</a>' +
      '<a href="msgs.html" role="menuitem">Messages</a>' +
      '<a href="focus.html" role="menuitem">Focus room</a>' +
      '<a href="refer.html" role="menuitem">Refer &amp; Earn</a>' +
      '<a href="onboarding.html?edit=1" role="menuitem">My batches</a>' +
      '<div class="sep"></div>' +
      '<button id="av-out" role="menuitem">↪ Sign out</button></div></div>';
    mountThemeToggle();
    var btn = host.querySelector("#av-btn"), pop = host.querySelector("#av-pop");
    btn.addEventListener("click", function (e) {
      e.stopPropagation();
      var on = pop.classList.toggle("open");
      btn.setAttribute("aria-expanded", on ? "true" : "false");
    });
    document.addEventListener("click", function () { pop.classList.remove("open"); btn.setAttribute("aria-expanded", "false"); });
    host.querySelector("#av-out").addEventListener("click", function () {
      window.SK.fb.signOut().then(function () { location.href = "index.html"; });
    });
    try {
      var isAdmin = await window.SK.fb.isAdmin(u.uid);
      if (isAdmin && !pop.querySelector('a[href="admin.html"]')) {
        var a = document.createElement("a"); a.href = "admin.html"; a.setAttribute("role", "menuitem"); a.textContent = "Admin console";
        pop.insertBefore(a, pop.querySelector(".sep"));
      }
    } catch (e) { }
  }

  /* ---------------- nav links (single source of truth) ----------------
     Every page gets the same ordered menu: Learn, then your study space,
     then Sallie · Messages · Focus, then Community · Profile. Member
     items are hidden by gateNav() when signed out. */
  var NAV_ITEMS = [
    { href: "index.html", label: "Catalog" },
    { href: "pw.html", label: "PW" },
    { href: "dashboard.html", label: "Dashboard", member: true },
    { href: "ai.html", label: "Sallie AI", member: true },
    { href: "msgs.html", label: "Messages", member: true },
    { href: "focus.html", label: "Focus Rooms", member: true },
    { href: "songs.html", label: "Songs", member: true },
    { href: "posts.html", label: "Community" },
    { href: "profile.html", label: "Profile", member: true }
  ];
  function injectLinks() {
    var page = String(PAGE || "").replace(/\.html$/i, "") || "index";
    [".nav-links", "#mobile-menu"].forEach(function (sel) {
      var host = $(sel);
      if (!host) return;
      host.innerHTML = "";
      NAV_ITEMS.forEach(function (it) {
        var a = document.createElement("a");
        a.href = it.href;
        a.textContent = it.label;
        if (it.href.replace(/\.html$/i, "") === page) a.className = "on";
        host.appendChild(a);
      });
    });
  }
  function gateNav() {
    var memberLinks = $$('.nav-links a[href="dashboard.html"], .nav-links a[href="ai.html"], .nav-links a[href="focus.html"], .nav-links a[href="songs.html"], .nav-links a[href="msgs.html"], #mobile-menu a[href="dashboard.html"], #mobile-menu a[href="ai.html"], #mobile-menu a[href="focus.html"], #mobile-menu a[href="songs.html"], #mobile-menu a[href="msgs.html"], #mobile-menu a[href="onboarding.html"]');
    memberLinks.forEach(function (a) { a.hidden = true; });
    window.SK.fb.currentUser().then(function (u) {
      rewriteTelegramLinks();
      memberLinks.forEach(function (a) {
        a.hidden = false;
        if (!u) a.style.display = "none";
      });
      var dock = document.getElementById("sk-dock");
      if (dock) {
        if (!u) $$('.dock-link[href="dashboard.html"], .dock-link[href="msgs.html"], .dock-link[href="focus.html"], .dock-link[href="profile.html"]', dock).forEach(function (a) { a.remove(); });
        dock.hidden = false;
      }
      var bell = document.getElementById("notice-bell");
      if (bell) {
        if (!u) bell.closest(".bell-wrap").remove();
        else bell.closest(".bell-wrap").hidden = false;
      }
      if (u) { announcePopup(); mountTicker(); startAnnouncePoll(); }
    }).catch(function () {
      memberLinks.forEach(function (a) { a.hidden = false; a.style.display = "none"; });
      var dock = document.getElementById("sk-dock");
      if (dock) {
        $$('.dock-link[href="dashboard.html"], .dock-link[href="msgs.html"], .dock-link[href="focus.html"], .dock-link[href="profile.html"]', dock).forEach(function (a) { a.remove(); });
        dock.hidden = false;
      }
      var bell = document.getElementById("notice-bell");
      if (bell) bell.closest(".bell-wrap").remove();
    });
  }

  /* ---------------- telegram ---------------- */
  function botUrl(payload) {
    var base = (window.__SK__ && window.__SK__.telegramUrl) || "https://t.me/Studikitesbot";
    return payload ? base.replace(/\/+$/, "") + "?start=" + encodeURIComponent(payload) : base;
  }
  function rewriteTelegramLinks() {
    var url = botUrl();
    if (window.__SK__) window.__SK__.telegramUrl = url;
    $$('a[href*="t.me/"]').forEach(function (a) { try { a.href = url; } catch (e) { } });
  }
  function telegram() {
    var widget = document.getElementById("tg-widget");
    if (widget) widget.remove();
  }
  var telegramPromptBusy = false;
  var telegramNagTimer = null;
  var TG_NAG_INTERVAL_MS = 10 * 60 * 1000; /* re-prompt every 10 minutes */
  var TG_GROUP_URL = "https://t.me/studikitesz";
  function telegramNag() {
    var widget = document.getElementById("tg-widget");
    if (widget) widget.remove();
    /* Re-prompt every 30 min for signed-in users who still haven't joined/verified Telegram. */
    if (!telegramNagTimer) { telegramNagTimer = setInterval(function () { telegramNag(); }, TG_NAG_INTERVAL_MS); }
    if (telegramPromptBusy || isAuthPage()) return;
    telegramPromptBusy = true;
    (async function () {
      try {
        var user = await window.SK.fb.currentUser();
        if (!user) return;
        var dismissedKey = "sk_tg_dismissed_" + user.uid;
        var lastDismissed = Number(store(dismissedKey) || 0);
        /* "Not now" hides it for 30 minutes, not forever. */
        if (lastDismissed && (Date.now() - lastDismissed) < TG_NAG_INTERVAL_MS) return;
        var profile = await window.SK.fb.userDoc(user.uid);
        /* Only users who haven't joined/verified Telegram see this. */
        if (profile && profile.telegramVerified === true) return;
        if (modalHost) {
          setTimeout(function () { telegramPromptBusy = false; telegramNag(); }, 2500);
          return;
        }
        var dialog = modal(
          '<span class="kicker">Account verification</span>' +
          '<h3 style="margin:.5rem 0 .4rem">Join the group &amp; verify Telegram</h3>' +
          '<p class="muted" style="margin:0;font-size:.92rem;line-height:1.55">Join our community group <a href="' + TG_GROUP_URL + '" target="_blank" rel="noopener">t.me/studikitesz</a>, then verify your Telegram. This links your Telegram profile to your signed-in account. Members and admins of the group can verify. This reminder repeats every 10 minutes until you\'ve joined.</p>' +
          '<div style="display:flex;gap:.6rem;margin-top:1rem;flex-wrap:wrap">' +
          '<a class="btn btn-ghost btn-sm" id="tg-join" href="' + TG_GROUP_URL + '" target="_blank" rel="noopener">Join group</a>' +
          '<button class="btn btn-primary btn-sm" id="tg-verify">Verify with Telegram</button>' +
          '<button class="btn btn-ghost btn-sm" id="tg-later">Not now</button></div>');
        dialog.querySelector("#tg-later").addEventListener("click", function () {
          store(dismissedKey, String(Date.now()));
          closeModal();
        });
        dialog.querySelector("#tg-verify").addEventListener("click", async function (event) {
          var button = event.currentTarget;
          button.disabled = true;
          var tab = window.open("about:blank", "_blank");
          try {
            var link = await window.SK.api.createTelegramLink();
            if (!link || !link.token) throw new Error("Telegram verification link could not be created");
            sstore("sk_tg_linking_" + user.uid, "1");
            var target = botUrl("skv1_" + link.token);
            closeModal();
            if (tab) tab.location.replace(target);
            else location.href = target;
          } catch (error) {
            if (tab) tab.close();
            button.disabled = false;
            toast("Telegram verification unavailable", error.message || "Please try again later.");
          }
        });
      } catch (error) {
        toast("Telegram status unavailable", "Please reload and try again later.");
      } finally {
        telegramPromptBusy = false;
      }
    })();
  }

  /* ---------------- notification bell ---------------- */
  var bellBadge = 0;
  function mountBell() {
    /* Notification bell removed per product decision. */
    return;
    if (document.getElementById("notice-bell") || isAuthPage()) return;
    var host = document.querySelector(".nav-actions") || document.getElementById("auth-area") || document.querySelector(".site-header .nav-inner");
    if (!host) return;
    var wrap = document.createElement("div");
    wrap.className = "bell-wrap";
    wrap.hidden = true;
    wrap.innerHTML = '<button class="iconbtn bell-btn" id="notice-bell" aria-label="Notifications" aria-haspopup="dialog">Notifications<span class="notice-dot" hidden></span></button>';
    if (host.id === "auth-area") host.parentNode.insertBefore(wrap, host);
    else host.insertBefore(wrap, host.firstChild);
    wrap.querySelector("#notice-bell").addEventListener("click", openNoticePanel);
    refreshBell();
  }
  async function refreshBell() {
    try {
      var u = shellUser || await window.SK.fb.currentUser();
      if (!u) {
        var guestBell = document.querySelector(".bell-wrap");
        if (guestBell) guestBell.remove();
        return;
      }
      var counts = await window.SK.fb.unreadCount(u.uid);
      bellBadge = counts || 0;
      var dot = document.querySelector("#notice-bell .notice-dot");
      if (dot) dot.hidden = bellBadge <= 0;
      var dockBadge = document.getElementById("dock-badge");
      if (dockBadge) { dockBadge.hidden = bellBadge <= 0; dockBadge.textContent = bellBadge > 9 ? "9+" : String(bellBadge); }
    } catch (e) { }
  }
  async function openNoticePanel() {
    var u = null;
    try { u = await window.SK.fb.currentUser(); } catch (e) { }
    if (!u) { location.href = "login.html?next=" + encodeURIComponent(PAGE); return; }
    var scrim = document.createElement("div");
    scrim.className = "notice-scrim";
    var panel = document.createElement("aside");
    panel.className = "notice-panel panel";
    panel.setAttribute("role", "dialog"); panel.setAttribute("aria-label", "Notifications");
    panel.innerHTML = '<div class="row-head" style="justify-content:space-between;margin-bottom:.6rem">' +
      '<span class="kicker" style="margin:0">Notifications</span>' +
      '<button class="iconbtn" id="nt-x" aria-label="Close">×</button></div>' +
      '<div id="nt-body"><div class="spinner" style="margin:1.5rem auto"></div></div>';
    scrim.appendChild(panel);
    document.body.appendChild(scrim);
    var close = function () { scrim.remove(); document.removeEventListener("keydown", onKey); };
    var onKey = function (e) { if (e.key === "Escape") close(); };
    document.addEventListener("keydown", onKey);
    scrim.addEventListener("click", function (e) { if (e.target === scrim) close(); });
    panel.querySelector("#nt-x").addEventListener("click", close);
    renderNoticeBody(panel.querySelector("#nt-body"), u, close);
  }
  async function renderNoticeBody(host, u, close) {
    var parts = [];
    try {
      var notices = await window.SK.fb.notices(u.uid).catch(function () { return []; });
      var inbox = await window.SK.fb.inbox(u.uid, 12).catch(function () { return []; });
      var anns = await window.SK.fb.announcements(4).catch(function () { return []; });
      if (notices.length) {
        parts.push('<div class="mono muted" style="font-size:.62rem;letter-spacing:.12em;margin:0 0 .4rem">FROM THE TEAM</div>');
        notices.slice(0, 8).forEach(function (n) {
          parts.push('<div class="row-card notice-card" data-nid="' + esc(n.id) + '" style="margin-bottom:.5rem">' +
            '<div style="font-weight:800;font-size:.86rem">' + esc(n.title || "Notice") + '</div>' +
            '<div class="muted" style="font-size:.82rem;white-space:pre-wrap;margin:.15rem 0">' + esc(n.body || "") + '</div>' +
            '<div class="row-head" style="justify-content:space-between"><span class="mono muted" style="font-size:.62rem">' + timeAgo(n.createdAt) + '</span>' +
            '<span style="display:flex;gap:.3rem">' + (n.link ? '<a class="btn btn-secondary btn-sm" href="' + esc(n.link) + '">Open</a>' : "") +
            '<button class="btn btn-ghost btn-sm" data-dismiss="' + esc(n.id) + '">Dismiss</button></span></div></div>');
        });
      }
      if (inbox.length) {
        parts.push('<div class="mono muted" style="font-size:.62rem;letter-spacing:.12em;margin:.8rem 0 .4rem">INBOX</div>');
        inbox.slice(0, 8).forEach(function (m) {
          parts.push('<div class="row-card" style="margin-bottom:.45rem;' + (m.read ? "opacity:.7" : "border-left:3px solid var(--pink)") + '">' +
            '<div class="row-head" style="justify-content:space-between"><strong style="font-size:.8rem">' + esc(m.fromName || "Admin") + '</strong>' +
            '<span class="mono muted" style="font-size:.6rem">' + timeAgo(m.at) + '</span></div>' +
            '<div class="muted" style="font-size:.8rem;white-space:pre-wrap">' + esc(m.text || "") + '</div>' +
            '<div style="display:flex;gap:.35rem;margin-top:.35rem"><a class="btn btn-ghost btn-sm" href="msgs.html">Reply</a>' +
            (m.read ? "" : '<button class="btn btn-ghost btn-sm" data-read="' + esc(m.id) + '">Mark read</button>') + '</div></div>');
        });
      }
      if (anns.length) {
        parts.push('<div class="mono muted" style="font-size:.62rem;letter-spacing:.12em;margin:.8rem 0 .4rem">ANNOUNCEMENTS</div>');
        anns.forEach(function (a) {
          parts.push('<div class="ann-item" style="margin-bottom:.45rem"><div style="min-width:0"><div style="font-weight:700;font-size:.83rem">' + esc(a.title) + '</div><div class="muted" style="font-size:.8rem">' + esc(a.body || "") + '</div></div></div>');
        });
      }
      if (!parts.length) parts.push('<div class="empty" style="padding:2rem 1rem"><h3>All clear</h3><p>No new notices. Keep learning.</p></div>');
      host.innerHTML = parts.join("");
      host.querySelectorAll("[data-dismiss]").forEach(function (b) {
        b.addEventListener("click", function () {
          window.SK.fb.dismissNotice(u.uid, b.getAttribute("data-dismiss")).catch(function () { });
          var card = b.closest(".row-card"); if (card) card.remove();
          refreshBell();
        });
      });
      host.querySelectorAll("[data-read]").forEach(function (b) {
        b.addEventListener("click", function () {
          window.SK.fb.markInboxRead(u.uid, b.getAttribute("data-read")).catch(function () { });
          b.textContent = "Read ✓"; b.disabled = true; refreshBell();
        });
      });
      host.querySelectorAll("[data-nid]").forEach(function (card) {
        window.SK.fb.markNoticeView(u.uid, card.getAttribute("data-nid")).catch(function () { });
      });
      refreshBell();
    } catch (e) {
      host.innerHTML = '<div class="empty" style="padding:2rem 1rem"><h3>Couldn\'t load</h3><p>Check your connection and try again.</p></div>';
    }
  }
  function timeAgo(ms) {
    if (!ms) return "just now";
    var s = Math.floor((Date.now() - Number(ms)) / 1000);
    if (s < 60) return "just now";
    if (s < 3600) return Math.floor(s / 60) + "m ago";
    if (s < 86400) return Math.floor(s / 3600) + "h ago";
    if (s < 604800) return Math.floor(s / 86400) + "d ago";
    return new Date(Number(ms)).toLocaleDateString("en-IN", { day: "numeric", month: "short" });
  }

  /* ---------------- mobile dock ---------------- */
  function mountDock() {
    if (document.getElementById("sk-dock") || isAuthPage()) return;
    var items = [
      { href: "index.html", label: "Home" },
      { href: "dashboard.html", label: "Dashboard" },
      { href: "ai.html", label: "Sallie", avatar: true },
      { href: "msgs.html", label: "Messages", badge: true },
      { href: "profile.html", label: "Profile" }
    ];
    var nav = document.createElement("nav");
    nav.className = "dock"; nav.id = "sk-dock"; nav.setAttribute("aria-label", "App navigation");
    nav.hidden = true;
    var curPage = String(PAGE || "").replace(/\.html$/i, "") || "index";
    nav.innerHTML = items.map(function (it) {
      var target = it.href.split("#")[0].split("?")[0].replace(/\.html$/i, "") || "index";
      var on = target === curPage ? " on" : "";
      return '<a href="' + it.href + '" class="dock-link' + on + '"' + (it.avatar ? ' aria-label="Sallie — StudiKitEZ study companion"' : '') + '>' +
        (it.avatar ? '<img class="d-av" src="assets/img/sallie.svg" alt="" width="24" height="24" />' : '') +
        it.label + (it.badge ? '<span class="d-badge" id="dock-badge" hidden></span>' : "") + '</a>';
    }).join("");
    document.body.appendChild(nav);
  }

  /* ---------------- force-message overlay ---------------- */
  var forceUnsub = null, forceId = null, forceLatest = null, forceTick = null;
  function watchForce() {
    if (PAGE === "forcemsg.html") return;
    if (!forceTick) {
      /* Timers and view limits can end a notice without a Firestore change. */
      forceTick = setInterval(function () {
        if (!forceLatest) return;
        if (!window.SK.fb.forceActive(forceLatest)) removeForce();
        else paintForce(forceLatest, forceLatest._u);
      }, 2500);
    }
    window.SK.fb.currentUser().then(function (u) {
      if (!u) return;
      if (forceUnsub) { try { forceUnsub(); } catch (e) { } }
      forceUnsub = window.SK.fb.watchForce(u.uid, function (f) {
        if (!f || !window.SK.fb.forceActive(f)) { forceLatest = null; removeForce(); return; }
        f._u = u;
        forceLatest = f;
        paintForce(f, u);
      });
    }).catch(function () { });
  }
  function removeForce() {
    var el = document.getElementById("force-block");
    if (!el) return;
    el.style.opacity = "0";
    setTimeout(function () { el.remove(); }, 220);
    document.body.classList.remove("force-locked");
    forceId = null;
  }
  function paintForce(f, u) {
    var active = window.SK.fb.forceActive(f);
    if (!active) { removeForce(); return; }
    var text = String(f.text || "(empty message)");
    var id = String(f.adminAt || 0) + ":" + text;
    var el = document.getElementById("force-block");
    if (!el) {
      el = document.createElement("div");
      el.id = "force-block"; el.className = "notice-block force-block";
      el.setAttribute("role", "alertdialog"); el.setAttribute("aria-modal", "true");
      el.innerHTML = '<div class="panel force-card">' +
        '<span class="kicker warm">Priority message</span>' +
        '<div class="force-head"><span class="ava admin lg">A</span><div><strong>Studio team</strong><div class="mono muted" style="font-size:.64rem">AVKINGS · STUDYKITEZ</div></div></div>' +
        '<h3 id="force-title" style="margin:.8rem 0 .2rem"></h3>' +
        '<p id="force-text" style="font-size:1.05rem;line-height:1.6;white-space:pre-wrap;margin:.9rem 0"></p>' +
        '<div id="force-poll" class="poll-wrap" style="display:none;text-align:left;margin:.6rem 0"></div>' +
        '<div class="mono muted" id="force-state" style="font-size:.7rem">Please read this message.</div>' +
        '<div style="display:flex;gap:.5rem;margin-top:1rem;flex-wrap:wrap">' +
        '<button class="btn btn-primary btn-sm" id="force-ack">I understand</button>' +
        '<a class="btn btn-ghost btn-sm" href="forcemsg.html">Open full page</a></div>' +
        '<p class="mono muted" style="font-size:.6rem;margin:.9rem 0 0">This notice stays until the admin closes it, its timer ends, or its view limit is reached.</p></div>';
      document.body.appendChild(el);
      document.body.classList.add("force-locked");
      el.querySelector("#force-ack").addEventListener("click", function () {
        window.SK.fb.ackForce(u.uid, f).then(function (r) {
          if (r && r.released) removeForce();
          else {
            el.querySelector("#force-state").textContent = "Message acknowledged — waiting for the admin to release you.";
            el.querySelector("#force-ack").disabled = true;
          }
        }).catch(function () {
          el.querySelector("#force-state").textContent = "Acknowledged. This message stays until the admin releases it.";
          el.querySelector("#force-ack").disabled = true;
        });
      });
      if (f.id && sstore("sk_force_view_" + f.id) !== "1") {
        sstore("sk_force_view_" + f.id, "1");
        window.SK.fb.bumpForceView(u.uid, f).catch(function () { });
      }
    }
    if (forceId !== id) {
      forceId = id;
      el.querySelector("#force-title").textContent = String(f.title || "A message for you");
      el.querySelector("#force-text").textContent = text;
      var exp = Number(f.expiresAt) || 0, max = Number(f.maxViews) || 0;
      var state = "Please read this message.";
      if (exp > 0) state += " · ends " + new Date(exp).toLocaleString("en-IN", { hour: "numeric", minute: "2-digit", day: "numeric", month: "short" });
      if (max > 0) state += " · " + Math.max(0, max - (window.SK.fb.forceViewCount(f) || 0)) + " view(s) left";
      el.querySelector("#force-state").textContent = state;
      var ack = el.querySelector("#force-ack");
      ack.disabled = false;
      el.querySelector(".force-card").classList.remove("anim-rise");
      void el.offsetWidth;
      el.querySelector(".force-card").classList.add("anim-rise");
    }
    renderForcePoll(el, f, u);
  }
  var forcePollHash = "";
  function renderForcePoll(el, f, u) {
    var host = el.querySelector("#force-poll");
    if (!host) return;
    var poll = window.SK.fb.forcePollOf ? window.SK.fb.forcePollOf(f) : null;
    if (!poll || !poll.options.length) { host.style.display = "none"; host.innerHTML = ""; forcePollHash = ""; return; }
    host.style.display = "grid";
    var hash = String(f.id || "") + "|" + poll.question + "|" + poll.options.map(function (o) { return o.id + o.text; }).join(",");
    if (hash === forcePollHash && host.children.length) return;
    forcePollHash = hash;
    host.innerHTML = '<div class="poll-meta">QUICK POLL</div><div id="force-poll-q" style="font-weight:800;font-size:.92rem"></div><div id="force-poll-opts" style="display:grid;gap:.4rem"></div><div class="poll-meta" id="force-poll-total">Loading…</div>';
    host.querySelector("#force-poll-q").textContent = poll.question || "Your answer";
    var totalEl = host.querySelector("#force-poll-total");
    window.SK.fb.forcePollResults(u.uid).then(function (res) {
      if (!document.body.contains(host)) return;
      var total = res.total || 0;
      totalEl.textContent = total + " answer" + (total === 1 ? "" : "s") + (res.mine ? " · you answered" : "");
      var optsHost = host.querySelector("#force-poll-opts");
      optsHost.innerHTML = "";
      poll.options.forEach(function (o) {
        var n = (res.counts && res.counts[o.id]) || 0;
        var pct = total ? Math.round(n / total * 100) : 0;
        var b = document.createElement("button");
        b.type = "button";
        b.className = "poll-opt" + (res.mine === o.id ? " sel" : "");
        b.innerHTML = '<span class="fill" style="width:' + pct + '%"></span><span class="lbl"><span></span><span>' + pct + '%</span></span>';
        b.querySelector(".lbl span").textContent = o.text;
        b.addEventListener("click", function () {
          window.SK.fb.voteForcePoll(u.uid, o.id).then(function () {
            forcePollHash = "";
            paintForce(f, u);
          }).catch(function () { toast("Couldn't save", "Try again"); });
        });
        optsHost.appendChild(b);
      });
    }).catch(function () { totalEl.textContent = "Results unavailable"; });
  }
  function ackForce() {
    var el = document.getElementById("force-block");
    if (!el) return;
    el.querySelector("#force-state").textContent = "Waiting for the admin…";
  }

  /* ---------------- devtools guard: confirmed detection -> auto-ban ---------------- */
  var guardStarted = false, guardHits = 0, guardWarned = false;
  var guardAdminValue = null, guardAdminCheckedAt = 0, guardAdminPromise = null, guardTickBusy = false;
  async function guardAdminStatus(user, force) {
    if (guardAdminPromise) return guardAdminPromise;
    if (!force && guardAdminCheckedAt && Date.now() - guardAdminCheckedAt < 12000) {
      return guardAdminValue;
    }
    guardAdminPromise = window.SK.fb.verifyAdmin(user.uid).then(function (admin) {
      guardAdminValue = admin === true;
      guardAdminCheckedAt = Date.now();
      shellAdmin = guardAdminValue;
      return guardAdminValue;
    }).catch(function () {
      guardAdminValue = null;
      guardAdminCheckedAt = Date.now();
      return null;
    }).finally(function () { guardAdminPromise = null; });
    return guardAdminPromise;
  }
  function startGuard() {
    if (guardStarted) return;
    guardStarted = true;
    var baseW = window.outerWidth, baseH = window.outerHeight;
    var lastW = baseW, lastH = baseH;
    var timer = setInterval(async function () {
      if (guardTickBusy) return;
      guardTickBusy = true;
      try {
        var user = shellUser || await window.SK.fb.currentUser();
        if (!user) return;
        shellUser = user;
        var admin = await guardAdminStatus(user, false);
        if (admin !== false || document.hidden) {
          guardHits = 0;
          return;
        }
        var w = window.outerWidth, h = window.outerHeight;
        var docked = Math.abs(w - lastW) > 150 || Math.abs(h - lastH) > 150;
        lastW = w; lastH = h;
        var t0 = 0, dt = 0;
        try { t0 = performance.now(); /* eslint-disable no-debugger */ debugger; dt = performance.now() - t0; } catch (e) { dt = 0; }
        var open = docked || dt > 260;
        if (open) guardHits++; else guardHits = Math.max(0, guardHits - 1);
        if (guardHits >= 2 && !guardWarned) {
          guardHits = 0;
          guardWarned = true;
          onDevtools(user).finally(function () {
            setTimeout(function () { guardWarned = false; }, 2500);
          });
        }
      } finally {
        guardTickBusy = false;
      }
    }, 1800);
    window.addEventListener("pagehide", function () { clearInterval(timer); });
  }
  async function onDevtools(u) {
    u = u || shellUser;
    if (!u) return;
    var admin = await guardAdminStatus(u, true);
    if (admin !== false) return;
    /* Immediate, unmistakable suspension notification when dev console opens. */
    try { alert("⚠️ Suspended: developer tools were detected. Your account may be suspended after repeated warnings."); } catch (e) {}
    try { toast("Security warning", "Developer tools detected. Repeated use can suspend your account."); } catch (e) {}
    var result;
    try { result = await window.SK.fb.recordStrike(u.uid, "devtools"); }
    catch (error) {
      toast("Security check unavailable", "Your account could not be checked. Please try again.");
      return;
    }
    if (result && result.ignored) return;
    if (result && result.offline) {
      toast("Security check unavailable", "Your account could not be checked. Please try again.");
      return;
    }
    if (result && result.banned) {
      showGuardBan();
    }
  }
  function showGuardBan() {
    var m = modal(
      '<div style="text-align:center">' +
      '<span class="kicker" style="border-color:var(--danger);color:var(--danger)">Account suspended</span>' +
      '<h3 style="margin:.6rem 0 .4rem">Too many security warnings</h3>' +
      '<p class="muted" style="margin:0;font-size:.9rem;line-height:1.55">Your account was automatically suspended after developer tools were detected. Contact support if you believe this is a mistake.</p>' +
      '<a class="btn btn-primary btn-sm" href="banned.html" style="margin-top:1rem">See details</a></div>', { locked: true });
    setTimeout(function () { location.href = "banned.html"; }, 1800);
    void m;
  }

  /* ---------------- reminders ---------------- */
  async function maybeRemind() {
    var u = shellUser || (await window.SK.fb.currentUser().catch(function () { return null; }));
    if (!u) return;
    if (sstore("sk_reminded") === "1") return;
    try {
      var d = await window.SK.fb.userDoc(u.uid);
      var prefs = (d && d.onboarding) || {};
      if (prefs.reminders === false) return;
      var st = (d && d.gamification && d.gamification.streak) || {};
      var today = window.SK.fb.dayKey();
      if (st.lastActiveDay === today) return;
      var hour = new Date().getHours();
      if (hour < 16) return;
      sstore("sk_reminded", "1");
      setTimeout(function () {
        toast("Keep your streak going", "One lesson today keeps " + (st.current || 0) + " day" + ((st.current || 0) === 1 ? "" : "s") + " going.");
      }, 4500);
    } catch (e) { }
  }

  /* ---------------- shell ---------------- */
  function initShell(opts) {
    opts = opts || {};
    if (opts.user) shellUser = opts.user;
    if (opts.admin !== undefined) shellAdmin = !!opts.admin;
    scrollProgress();
    revealObserver();
    mountBell();
    mountThemeToggle();
    mountDock();
    watchForce();
    if (!shellReady) {
      shellReady = true;
      document.addEventListener("pointerdown", ripple, { passive: true });
      window.addEventListener("scroll", function () { if ($$(".reveal:not(.in)").length && window.__skRevealScan) window.__skRevealScan(); }, { passive: true });
      setTimeout(startGuard, 5000);
      setTimeout(maybeRemind, 6500);
    }
  }

  function nav() {
    var btn = document.getElementById("menu-btn"), menu = document.getElementById("mobile-menu");
    if (btn && menu) {
      btn.addEventListener("click", function () {
        var open = menu.classList.toggle("open");
        btn.setAttribute("aria-expanded", open ? "true" : "false");
      });
      $$("a", menu).forEach(function (a) { a.addEventListener("click", function () { menu.classList.remove("open"); }); });
    }
    injectLinks();
    gateNav();
    aiWidget();
    initShell({});
    authArea();
    if (window.SK.fb && typeof window.SK.fb.presenceBeat === "function") Promise.resolve(window.SK.fb.presenceBeat()).catch(function () { });
    appDownloadNag();
    /* Ask for notification permission once per session (for admin notices). */
    try {
      if ("Notification" in window && Notification.permission === "default" && !sessionStorage.getItem("sk_notif_asked")) {
        sessionStorage.setItem("sk_notif_asked", "1");
        setTimeout(function () { Notification.requestPermission().catch(function () {}); }, 2000);
      }
    } catch (e) {}
  }
  /* Non-dismissible "Download the app" nag for mobile web users, every page. */
  function appDownloadNag() {
    try {
      if (window.matchMedia && !window.matchMedia("(max-width: 768px)").matches) return;
      /* Show the app-download popup every 5 minutes (not every page load). */
      var last = Number(sessionStorage.getItem("sk_app_nag_at") || 0);
      var now = Date.now();
      if (now - last >= 5 * 60 * 1000) {
        sessionStorage.setItem("sk_app_nag_at", String(now));
        setTimeout(function () {
          try {
            var m = modal(
              '<div style="text-align:center">' +
              '<span class="kicker">StudiKitEZ App</span>' +
              '<h3 style="margin:.6rem 0 .4rem">Get the Android app</h3>' +
              '<p class="muted" style="margin:0;font-size:.9rem;line-height:1.55">Faster playback, offline notes, streak widget and push notifications. Download the latest APK.</p>' +
              '<a class="btn btn-primary btn-sm" href="https://github.com/AVkings/Studiaep/releases/latest" target="_blank" rel="noopener" style="margin-top:1rem">Download app</a></div>');
            void m;
          } catch (e) {}
        }, 1200);
      }
    } catch (e) {}
  }

  /* ---------------- boot / gate ---------------- */
  function nextUrl() { return encodeURIComponent(nextTarget()); }
  async function boot(opts) {
    opts = opts || {};
    splash(true, opts.status || "Verifying your session…");
    var user = null, admin = false;
    try { user = await window.SK.fb.currentUser(); } catch (e) { user = null; }
    if (!user && opts.login) {
      location.replace("login.html?next=" + nextUrl());
      throw new Error("redirect-login");
    }
    if (user) {
      shellUser = user;
      splash(true, "Checking account…");
      try { await window.SK.fb.banCheck(user.uid); }
      catch (e) {
        if (String(e.message).indexOf("BANNED:") === 0) { location.replace("banned.html"); throw e; }
      }
      if (opts.admin) {
        splash(true, "Checking access…");
        try { admin = await window.SK.fb.isAdmin(user.uid); } catch (e) { admin = false; }
        if (!admin) { location.replace("404.html?admin=1"); throw new Error("not-admin"); }
      }
      if (!opts.onboarding && !admin && !isAuthPage() && !isAdminPage()) {
        splash(true, "Checking your batches…");
        var prefs = null;
        try { prefs = await window.SK.fb.prefs(user.uid); } catch (e) { prefs = null; }
        if (prefs === false) {
          location.replace("onboarding.html?next=" + nextUrl());
          throw new Error("redirect-onboarding");
        }
      }
    }
    splash(false);
    initShell({ user: user, admin: admin });
    return { user: user, admin: admin };
  }
  async function gatePage(opts) {
    opts = opts || {};
    load(true);
    var user = null;
    try { user = await window.SK.fb.currentUser(); } catch (e) { user = null; }
    if (!user && !opts.allowGuest) {
      location.replace("login.html?next=" + nextUrl());
      throw new Error("redirect-login");
    }
    if (user) {
      try { await window.SK.fb.banCheck(user.uid); }
      catch (e) { if (String(e.message).indexOf("BANNED:") === 0) location.replace("banned.html"); }
    }
    load(false);
    initShell({ user: user });
    return { user: user };
  }

  /* ---------------- announcements ---------------- */
  var annQueue = [], annBusy = false, annUserId = "";
  var announcementsLoading = false;
  function ytIdOf(url) {
    var m = String(url || "").match(/(?:youtube\.com\/(?:watch\?v=|embed\/|live\/|shorts\/)|youtu\.be\/)([A-Za-z0-9_-]{6,})/);
    return m ? m[1] : "";
  }
  function mediaBlock(a) {
    var html = "";
    if (a.image) html += '<img src="' + esc(a.image) + '" alt="" loading="lazy" style="width:100%;border-radius:14px;margin:.6rem 0;max-height:15rem;object-fit:cover" onerror="this.style.display=\'none\'" />';
    var yt = ytIdOf(a.videoUrl);
    if (yt) {
      html += '<div style="position:relative;aspect-ratio:16/9;border-radius:14px;overflow:hidden;margin:.6rem 0;background:#000"><iframe src="https://www.youtube-nocookie.com/embed/' + esc(yt) + '?autoplay=1&mute=1&playsinline=1&rel=0" title="Announcement video" allow="autoplay; encrypted-media; picture-in-picture" allowfullscreen style="position:absolute;inset:0;width:100%;height:100%;border:0"></iframe></div>';
    } else if (a.videoUrl) {
      html += '<video src="' + esc(a.videoUrl) + '" autoplay muted playsinline controls style="width:100%;border-radius:14px;margin:.6rem 0;max-height:16rem;background:#000" onerror="this.style.display=\'none\'"></video>';
    }
    return html;
  }
  async function announcePopup() {
    if (announcementsLoading || isAuthPage()) return;
    announcementsLoading = true;
    try {
      var user = await window.SK.fb.currentUser();
      if (!user) return;
      var list = await window.SK.fb.announcements(8);
      if (!list.length) return;
      annUserId = String(user.uid);
      /* Show every active announcement once per browser session — the team
         expects learners to see new notices as soon as they open the site. */
      annQueue = list.filter(function (a) {
        try { return sessionStorage.getItem("sk_ann_s_" + annUserId + "_" + a.id) !== "1"; }
        catch (e) { return true; }
      });
      if (!annQueue.length) return;
      if (annBusy) return;
      nextAnn();
    } catch (e) {
      /* silent — ticker still shows the latest */
    } finally { announcementsLoading = false; }
  }
  function nextAnn() {
    if (!annQueue.length) { annBusy = false; return; }
    annBusy = true;
    var a = annQueue.shift();
    try { sessionStorage.setItem("sk_ann_s_" + annUserId + "_" + a.id, "1"); } catch (e) { }
    var m = modal(
      '<span class="kicker">Team announcement' + (annQueue.length ? " · " + (annQueue.length + 1) + " more" : "") + "</span>" +
      '<h3 style="margin:.5rem 0 .35rem">' + esc(a.title) + "</h3>" +
      mediaBlock(a) +
      '<p class="muted" style="margin:0;font-size:.95rem;line-height:1.6;white-space:pre-wrap"></p>' +
      '<div style="display:flex;gap:.6rem;margin-top:1.1rem;flex-wrap:wrap">' +
      (a.link ? '<a class="btn btn-primary btn-sm" id="ann-go">Open →</a>' : "") +
      '<button class="btn btn-ghost btn-sm" id="ann-x">' + (annQueue.length ? "Next →" : "Got it") + "</button></div>", { locked: true });
    m.querySelector("p").textContent = a.body || "";
    if (a.link) m.querySelector("#ann-go").addEventListener("click", function () { closeModal(); nextAnn(); location.href = a.link; });
    m.querySelector("#ann-x").addEventListener("click", function () { closeModal(); nextAnn(); });
  }

  function startAnnouncePoll() {
    if (window.__skAnnPoll) return;
    window.__skAnnPoll = setInterval(function () {
      if (document.visibilityState !== "visible") return;
      announcePopup();
    }, 45000);
  }

  /* ---------------- merged notice ticker (announcements + team notices) ---------------- */
  var tickerBusy = false;
  async function mountTicker() {
    if (tickerBusy || isAuthPage() || isAdminPage()) return;
    if (document.getElementById("news-ticker")) return;
    var header = document.querySelector(".site-header");
    if (!header) return;
    tickerBusy = true;
    try {
      var user = null;
      try { user = await window.SK.fb.currentUser(); } catch (e) { }
      var anns = await window.SK.fb.announcements(8).catch(function () { return []; });
      var notices = user ? await window.SK.fb.notices(user.uid).catch(function () { return []; }) : [];
      var items = [];
      anns.forEach(function (a) { items.push({ kind: "ann", id: a.id, title: a.title, body: a.body, at: a.createdAt || 0, link: a.link, image: a.image, videoUrl: a.videoUrl, data: a }); });
      notices.forEach(function (n) { items.push({ kind: "notice", id: n.id, title: n.title, body: n.body, at: n.createdAt || 0, link: n.link, image: n.image, videoUrl: n.videoUrl, data: n }); });
      items.sort(function (a, b) { return (b.at || 0) - (a.at || 0); });
      items = items.slice(0, 10);
      if (!items.length) { tickerBusy = false; return; }
      var bar = document.createElement("div");
      bar.id = "news-ticker"; bar.className = "news-ticker"; bar.setAttribute("role", "region"); bar.setAttribute("aria-label", "Latest announcements");
      bar.innerHTML = '<span class="nt-tag">● Latest</span><div class="nt-track"><div class="nt-items"></div></div>';
      var track = bar.querySelector(".nt-items");
      function paint() {
        track.innerHTML = "";
        items.concat(items).forEach(function (it) {
          var a = document.createElement("a");
          a.href = "#";
          a.textContent = "📣 " + (it.title || "Notice");
          a.addEventListener("click", function (e) {
            e.preventDefault();
            if (it.link) { location.href = it.link; return; }
            modal('<span class="kicker">' + (it.kind === "notice" ? "Team notice" : "Announcement") + '</span>' +
              '<h3 style="margin:.5rem 0 .35rem">' + esc(it.title) + "</h3>" +
              mediaBlock(it.data) +
              '<p class="muted" style="margin:0;font-size:.95rem;line-height:1.6;white-space:pre-wrap">' + esc(it.body || "") + "</p>" +
              '<button class="btn btn-primary btn-sm" style="margin-top:1rem" id="tick-x">Close</button>').querySelector("#tick-x").addEventListener("click", closeModal);
          });
          track.appendChild(a);
        });
      }
      paint();
      header.insertAdjacentElement("afterend", bar);
      /* Keep the ticker fresh while the tab is open. */
      setTimeout(function () { var el = document.getElementById("news-ticker"); if (el) el.remove(); tickerBusy = false; }, 5 * 60 * 1000);
    } catch (e) {
      tickerBusy = false;
    }
  }

  /* ---------------- AI widget ---------------- */
  var aiS = { mode: "doubt", busy: false, lastAsk: 0, hist: [], user: null, versions: [], version: "", canSwitch: false, loaded: false };
  function aiLoadVersions() {
    if (aiS.loaded) return;
    aiS.loaded = true;
    var run = function () {
      if (!window.SK.api.aiChatMeta) return;
      window.SK.api.aiChatMeta().then(function (r) {
        aiS.versions = Array.isArray(r && r.versions) ? r.versions.filter(function (v) { return v && v.id; }) : [];
        aiS.canSwitch = !!(r && r.allowUserSwitch);
        var savedVer = aiS.canSwitch && window.SK.api.sallieVersion ? window.SK.api.sallieVersion() : "";
        if (!aiS.version && (r && r.defaultVersion)) aiS.version = r.defaultVersion;
        if (savedVer && aiS.versions.some(function (v) { return v.id === savedVer; })) aiS.version = savedVer;
        if (aiS.version && !aiS.versions.some(function (v) { return v.id === aiS.version; })) aiS.version = (aiS.versions[0] && aiS.versions[0].id) || "";
        var bar = document.getElementById("ai-verbar"), sel = document.getElementById("ai-version");
        if (bar && sel) {
          if (aiS.versions.length > 1 && aiS.canSwitch) {
            sel.innerHTML = "";
            aiS.versions.forEach(function (v) {
              var o = document.createElement("option"); o.value = v.id; o.textContent = v.label || ("Sallie " + v.id);
              sel.appendChild(o);
            });
            sel.value = aiS.version || aiS.versions[0].id;
            aiS.version = sel.value;
            bar.style.display = "flex";
            sel.onchange = function () { aiS.version = sel.value; try { localStorage.setItem("sk_sallie_version", aiS.version); } catch (e) {} };
          } else {
            bar.style.display = "none";
          }
          var vl = document.getElementById("ai-vlabel");
          if (vl) {
            var vrow = aiS.versions.filter(function (v) { return v.id === aiS.version; })[0];
            if (vrow && vrow.label) vl.textContent = "Using " + vrow.label;
          }
        }
      }).catch(function () { aiS.loaded = false; });
    };
    if (window.SK.api) run(); else setTimeout(run, 400);
  }
  function aiWidget() {
    if (document.getElementById("ai-bubble") || isAuthPage()) return;
    var b = document.createElement("button");
    b.id = "ai-bubble"; b.setAttribute("aria-label", "Ask Sallie"); b.title = "Ask Sallie";
    b.innerHTML = '<img class="ai-face" src="assets/img/sallie.svg" alt="" /><span class="ai-name">Sallie</span>';
    b.addEventListener("click", function () { toggleAiPanel(); });
    document.body.appendChild(b);
    b.hidden = true;
    window.SK.fb.currentUser().then(function (u) { aiS.user = u || null; b.hidden = !u; }).catch(function () { });
  }
  function aiContext() {
    var page = "";
    try { page = location.pathname.split("/").pop() + location.search; } catch (e) { }
    var ctx = { page: page.slice(0, 80), title: String(document.title || "").slice(0, 120) };
    try {
      var saved = JSON.parse(sessionStorage.getItem("sk_sallie_ctx") || "null");
      if (saved && saved.text) {
        ctx.kind = String(saved.kind || "").slice(0, 32);
        if (saved.title) ctx.title = String(saved.title).slice(0, 120);
        if (saved.page) ctx.page = String(saved.page).slice(0, 80);
        ctx.text = String(saved.text).replace(/\s+/g, " ").trim().slice(0, 5000);
        return ctx;
      }
    } catch (e) { }
    try {
      var host = document.querySelector("main") || document.body;
      var text = host ? String(host.innerText || "").replace(/\s+/g, " ").trim().slice(0, 3500) : "";
      if (text.length > 120) ctx.text = text;
    } catch (e) { }
    return ctx;
  }
  function aiFmt(text) {
    return esc(String(text || "")).replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>").replace(/`([^`\n]+)`/g, "<code>$1</code>").replace(/\n/g, "<br>");
  }
  function toggleAiPanel(force) {
    var p = document.getElementById("ai-panel");
    if (!p) {
      p = document.createElement("div");
      p.id = "ai-panel"; p.className = "panel";
      p.setAttribute("role", "dialog"); p.setAttribute("aria-label", "Ask Sallie");
      p.innerHTML =
        '<div class="row-head" style="justify-content:space-between;margin-bottom:.5rem">' +
        '<span class="kicker" style="margin:0;display:inline-flex;align-items:center;gap:.4rem"><img src="assets/img/sallie.svg" alt="" style="width:1.4rem;height:1.4rem;border-radius:50%" />Sallie</span><button class="btn btn-ghost btn-sm" id="ai-x" aria-label="Close">×</button></div>' +
        '<div class="seg" id="ai-modes" style="flex-wrap:wrap">' +
        '<button data-m="doubt" class="on">Doubt</button><button data-m="explain">Explain</button>' +
        '<button data-m="notes">Notes</button><button data-m="summarize">Summarize</button></div>' +
        '<div id="ai-ctx" class="mono muted" style="display:none;margin-top:.5rem;font-size:.68rem;white-space:nowrap;overflow:hidden;text-overflow:ellipsis"></div>' +
        '<div id="ai-verbar" style="display:none;margin-top:.5rem;align-items:center;gap:.4rem;font-size:.68rem;color:var(--muted)"><label for="ai-version">Version</label><select id="ai-version" class="input" style="font-size:.74rem;min-height:30px;max-width:11rem;padding:.15rem .45rem"></select><span id="ai-vlabel" style="margin-left:auto"></span></div>' +
        '<div id="ai-thread" style="margin-top:.6rem"></div>' +
        '<div id="ai-guest" style="display:none;margin-top:.6rem"><p class="muted" style="font-size:.82rem;margin:0 0 .6rem">Sign in to talk to Sallie.</p><a class="btn btn-primary btn-sm" id="ai-login">Sign in →</a></div>' +
        '<div id="ai-box" style="margin-top:.6rem"><button class="btn btn-secondary btn-sm btn-block" id="ai-sum" style="margin-bottom:.45rem"> Summarize this page</button>' +
        '<div style="display:flex;gap:.4rem"><input class="input" id="ai-in" maxlength="2000" placeholder="Ask Sallie anything…" aria-label="Ask Sallie" style="flex:1;font-size:.85rem" />' +
        '<button class="btn btn-primary btn-sm" id="ai-send" aria-label="Send">➤</button></div></div>';
      document.body.appendChild(p);
      p.querySelector("#ai-x").addEventListener("click", function () { p.classList.remove("open"); });
      p.querySelectorAll("#ai-modes button").forEach(function (x) {
        x.addEventListener("click", function () {
          p.querySelectorAll("#ai-modes button").forEach(function (y) { y.classList.toggle("on", y === x); });
          aiS.mode = x.dataset.m;
        });
      });
      p.querySelector("#ai-send").addEventListener("click", function () { aiAsk(); });
      p.querySelector("#ai-in").addEventListener("keydown", function (e) { if (e.key === "Enter") aiAsk(); });
      p.querySelector("#ai-sum").addEventListener("click", function () { aiAsk(true); });
      var gl = p.querySelector("#ai-login");
      if (gl) gl.href = "login.html?next=" + nextUrl();
    }
    var show = force !== undefined ? force : !p.classList.contains("open");
    p.classList.toggle("open", show);
    if (show) {
      aiLoadVersions();
      var has = !!aiS.user;
      p.querySelector("#ai-guest").style.display = has ? "none" : "block";
      p.querySelector("#ai-box").style.display = has ? "block" : "none";
      if (!has) {
        window.SK.fb.currentUser().then(function (u) {
          aiS.user = u || null;
          if (aiS.user) { p.querySelector("#ai-guest").style.display = "none"; p.querySelector("#ai-box").style.display = "block"; }
        }).catch(function () { });
      }
      var ctxEl = p.querySelector("#ai-ctx");
      if (ctxEl) {
        var cnow = aiContext();
        if (cnow.text) { ctxEl.textContent = "📄 " + (cnow.title || "This page") + " — Sallie can see this page"; ctxEl.style.display = "block"; }
        else ctxEl.style.display = "none";
      }
      var inp = p.querySelector("#ai-in");
      if (inp && has) inp.focus();
    }
  }
  function aiBubble(who, text, label) {
    var host = document.getElementById("ai-thread");
    if (!host) return;
    var el = document.createElement("div");
    el.className = "chat-row" + (who === "you" ? " mine" : "");
    el.innerHTML = '<div class="bubble"><span></span></div>';
    if (who === "ai") { el.querySelector(".bubble").innerHTML = aiFmt(text); }
    else el.querySelector("span").textContent = text;
    if (who === "ai" && label) {
      var tag = document.createElement("span");
      tag.textContent = label;
      tag.style.cssText = "display:inline-block;margin-left:.4rem;padding:.02rem .4rem;border:1px solid var(--line);border-radius:999px;font-size:.6rem;font-weight:700;color:var(--muted);vertical-align:middle";
      el.querySelector(".bubble").appendChild(tag);
    }
    host.appendChild(el);
    host.scrollTop = host.scrollHeight;
  }
  async function aiAsk(summarize) {
    if (aiS.busy) return;
    if (!aiS.user) {
      try { aiS.user = await window.SK.fb.currentUser(); } catch (e) { aiS.user = null; }
      if (!aiS.user) { toggleAiPanel(true); toast("Sign in required", "Sign in to use the AI"); return; }
    }
    var inp = document.getElementById("ai-in");
    var cctx = aiContext();
    var text = summarize ? ("Summarize what I'm viewing: " + (cctx.title || document.title || location.pathname) + (cctx.text ? " — use the page content I have open." : "")) : (inp ? inp.value.trim() : "");
    if (!text) return;
    if (Date.now() - aiS.lastAsk < 6000) { toast("Slow down", "One question every 6 seconds"); return; }
    aiS.lastAsk = Date.now();
    aiS.busy = true;
    var mode = summarize ? "summarize" : aiS.mode;
    aiBubble("you", text);
    aiS.hist.push({ role: "user", content: text });
    if (inp) inp.value = "";
    var host = document.getElementById("ai-thread");
    var wait = document.createElement("div");
    wait.className = "chat-row";
    wait.innerHTML = '<div class="bubble"><span class="ai-typing"><span></span><span></span><span></span></span></div>';
    host.appendChild(wait); host.scrollTop = host.scrollHeight;
    try {
      var headers = await window.SK.fb.authHeaders().catch(function () { return {}; });
      var res = await window.SK.api.aiChat(text, mode, aiS.hist.slice(0, -1).slice(-6), headers, aiContext(), aiS.version || undefined, true);
      var reply = String((res && res.reply) || "");
      aiS.hist.push({ role: "assistant", content: reply });
      aiS.hist = aiS.hist.slice(-12);
      wait.remove(); aiBubble("ai", reply, (res && res.versionLabel) || "");
      var vl = document.getElementById("ai-vlabel");
      if (vl && res && res.versionLabel) vl.textContent = "Replied with " + res.versionLabel;
    } catch (e) {
      wait.remove(); toast("AI failed", (e && e.message) || "Try again in a bit");
    }
    aiS.busy = false;
  }

  function skeleton(host, rows) {
    if (!host) return;
    host.innerHTML = "";
    for (var i = 0; i < (rows || 6); i++) {
      var d = document.createElement("div");
      d.className = "bcard";
      d.innerHTML = '<div class="thumb skel" style="min-height:120px"></div><div class="body"><div class="skel"></div><div class="skel" style="width:60%"></div></div>';
      host.appendChild(d);
    }
  }
  function countUp(el, target, dur) {
    if (!el) return;
    target = Math.max(0, Math.round(Number(target) || 0));
    if (reduced()) { el.textContent = target; return; }
    var start = null, D = dur || 800;
    function step(ts) {
      if (!document.body.contains(el)) return;
      if (!start) start = ts;
      var p = Math.min(1, (ts - start) / D), e = 1 - Math.pow(1 - p, 3);
      el.textContent = Math.round(target * e);
      if (p < 1) requestAnimationFrame(step);
    }
    requestAnimationFrame(step);
  }

  /* ---------------- theme toggle ---------------- */
  function mountThemeToggle() {
    if (document.getElementById("theme-toggle")) return;
    var host = document.querySelector(".nav-actions") || document.getElementById("auth-area");
    if (!host) return;
    var b = document.createElement("button");
    b.id = "theme-toggle"; b.className = "theme-toggle"; b.type = "button";
    function sync() {
      var theme = currentTheme();
      b.textContent = theme === "dark" ? "Light" : "Dark";
      b.setAttribute("aria-label", "Switch to " + (theme === "dark" ? "light" : "dark") + " theme");
      b.setAttribute("aria-pressed", theme === "dark" ? "true" : "false");
      b.title = "Switch to " + (theme === "dark" ? "light" : "dark") + " theme";
    }
    b.addEventListener("click", function () { toggleTheme(); sync(); });
    document.addEventListener("theme-change", sync);
    sync();
    host.insertBefore(b, host.firstChild);
  }

  /* ---------------- theme ---------------- */
  function currentTheme() {
    var t = document.documentElement.getAttribute("data-theme");
    if (t === "dark" || t === "light") return t;
    try { if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) return "dark"; } catch (e) {}
    return "light";
  }
  function setTheme(t) {
    if (t === "dark" || t === "light") {
      document.documentElement.setAttribute("data-theme", t);
      try { localStorage.setItem("sk_theme", t); } catch (e) {}
      var meta = document.querySelector('meta[name="theme-color"]');
      if (meta) meta.setAttribute("content", t === "dark" ? "#090909" : "#ffffff");
    } else {
      document.documentElement.removeAttribute("data-theme");
      try { localStorage.removeItem("sk_theme"); } catch (e) {}
    }
    document.dispatchEvent(new Event("theme-change"));
  }
  function toggleTheme() { setTheme(currentTheme() === "dark" ? "light" : "dark"); return currentTheme(); }

  function nextToppersLogin(message) {
    return new Promise(function (resolve) {
      var state = { step: 1, mobile: '', deviceId: '' };
      try { state.deviceId = (window.SK && SK.api && SK.api.deviceId && SK.api.deviceId()) || ''; } catch (e) {}
      var wrap = modal(
        '<span class="kicker">Next Toppers login</span>' +
        '<h3 style="margin-top:.35rem">Login needed</h3>' +
        '<p class="muted" id="nt-login-msg" style="margin-top:.35rem">' + esc(message || 'This content needs a Next Toppers session. Login once to continue.') + '</p>' +
        '<div id="nt-login-step1" style="margin-top:1rem">' +
          '<label class="field-label" for="nt-mobile">Mobile number</label>' +
          '<input id="nt-mobile" class="field-input" inputmode="numeric" autocomplete="tel" placeholder="10-digit mobile number" maxlength="10" />' +
          '<div style="display:flex;gap:.5rem;justify-content:flex-end;margin-top:1rem">' +
            '<button class="btn btn-ghost btn-sm" id="nt-cancel">Cancel</button>' +
            '<button class="btn btn-primary btn-sm" id="nt-send">Send OTP</button>' +
          '</div>' +
        '</div>' +
        '<div id="nt-login-step2" style="display:none;margin-top:1rem">' +
          '<label class="field-label" for="nt-otp">OTP</label>' +
          '<input id="nt-otp" class="field-input" inputmode="numeric" autocomplete="one-time-code" placeholder="Enter OTP" maxlength="8" />' +
          '<div style="display:flex;gap:.5rem;justify-content:flex-end;margin-top:1rem">' +
            '<button class="btn btn-ghost btn-sm" id="nt-back">Back</button>' +
            '<button class="btn btn-primary btn-sm" id="nt-verify">Verify</button>' +
          '</div>' +
        '</div>' +
        '<p class="muted" id="nt-login-status" style="margin-top:.75rem;font-size:.85rem"></p>',
        { locked: false }
      );
      var statusEl = wrap.querySelector('#nt-login-status');
      function setStatus(msg, bad) { statusEl.textContent = msg || ''; statusEl.style.color = bad ? '#dc2626' : ''; }
      function showStep(n) {
        state.step = n;
        wrap.querySelector('#nt-login-step1').style.display = n === 1 ? '' : 'none';
        wrap.querySelector('#nt-login-step2').style.display = n === 2 ? '' : 'none';
      }
      wrap.querySelector('#nt-cancel').onclick = function () { closeModal(); resolve(false); };
      wrap.querySelector('#nt-back').onclick = function () { showStep(1); setStatus(''); };
      wrap.querySelector('#nt-send').onclick = async function () {
        var raw = wrap.querySelector('#nt-mobile').value || '';
        var mobile = (window.SK && SK.api && SK.api.validMobile) ? SK.api.validMobile(raw) : (raw.replace(/\D/g,'').slice(-10));
        if (!mobile || String(mobile).length !== 10) { setStatus('Enter a valid 10-digit mobile number.', true); return; }
        state.mobile = mobile;
        setStatus('Sending OTP...');
        try {
          var r = await SK.api.sendOtp(mobile, state.deviceId);
          if (r && r.deviceId) state.deviceId = r.deviceId;
          showStep(2);
          setStatus('OTP sent to +91 ' + mobile + '.');
          var otpEl = wrap.querySelector('#nt-otp'); if (otpEl) otpEl.focus();
        } catch (e) { setStatus((e && e.message) || 'Failed to send OTP.', true); }
      };
      wrap.querySelector('#nt-verify').onclick = async function () {
        var otp = String(wrap.querySelector('#nt-otp').value || '').trim();
        if (!/^\d{4,8}$/.test(otp)) { setStatus('Enter the OTP you received.', true); return; }
        setStatus('Verifying...');
        try {
          var r = await SK.api.verifyOtp(state.mobile, otp, state.deviceId);
          try {
            if (r && r.data && r.data.accessToken) localStorage.setItem('studybee_token', r.data.accessToken);
            if (r && r.ntToken) localStorage.setItem('sk_nt_token', r.ntToken);
            localStorage.setItem('studybee_mobile', state.mobile);
            if (r && r.session) localStorage.setItem('sk_session', r.session);
          } catch (e) {}
          toast('Logged in', 'Next Toppers session saved. Retrying...');
          closeModal();
          resolve(true);
        } catch (e) { setStatus((e && e.message) || 'Invalid OTP.', true); }
      };
      wrap.addEventListener('click', function (e) { if (e.target === wrap) resolve(false); }, { once: true });
    });
  }

  return {
    esc: esc, applyProfileStyle: applyProfileStyle, isPremiumActive: isPremiumActive, toast: toast, nav: nav, gateNav: gateNav, gatePage: gatePage, boot: boot,
    reveal: reveal, botUrl: botUrl, telegram: telegram, telegramNag: telegramNag,
    announcePopup: announcePopup, modal: modal, closeModal: closeModal, authArea: authArea,
    skeleton: skeleton, load: load, countUp: countUp, confetti: confetti, initShell: initShell,
    courseSlug: courseSlug, courseUrl: courseUrl,
    refreshBell: refreshBell, openNoticePanel: openNoticePanel, timeAgo: timeAgo,
    page: PAGE, isAuthPage: isAuthPage, aiPanel: toggleAiPanel, aiContext: aiContext,
    currentTheme: currentTheme, setTheme: setTheme, toggleTheme: toggleTheme,
    nextToppersLogin: nextToppersLogin
  };
})();
