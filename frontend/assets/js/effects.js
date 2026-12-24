/* StudiKitEZ name-effect renderer (shared by Sallie page, admin preview, profiles).
   Effects come from /api/auth/profile-effects: { colors:[start,highlight,end], animation, layers:[], speed, intensity }.
   Renders animated gradient text + lightweight DOM particle layers. No canvas, no libs. */
(function () {
  "use strict";
  var SK = (window.SK = window.SK || {});
  var STYLE_ID = "sk-fx-style";

  function css() {
    if (document.getElementById(STYLE_ID)) return;
    var st = document.createElement("style");
    st.id = STYLE_ID;
    st.textContent =
      ".sk-fx-wrap{position:relative;display:inline-block;line-height:inherit}" +
      ".sk-fx-wrap>.sk-fx-text{position:relative;z-index:2;display:inline-block;background-size:220% 100%;-webkit-background-clip:text;background-clip:text;color:transparent;-webkit-text-fill-color:transparent}" +
      ".sk-fx-layer{position:absolute;inset:-0.35em -0.5em;pointer-events:none;overflow:visible;z-index:1}" +
      ".sk-fx-layer i{position:absolute;font-style:normal;line-height:1;will-change:transform,opacity;opacity:0;animation-iteration-count:infinite;animation-timing-function:ease-in-out}" +
      ".sk-an-shimmer .sk-fx-text{animation:skfx-pan 3.2s linear infinite}" +
      ".sk-an-sweep .sk-fx-text{animation:skfx-pan 1.8s linear infinite}" +
      ".sk-an-glow .sk-fx-text{animation:skfx-glow 2.2s ease-in-out infinite}" +
      ".sk-an-pulse .sk-fx-text{animation:skfx-pulse 1.6s ease-in-out infinite}" +
      ".sk-an-flicker .sk-fx-text{animation:skfx-pan 1.5s linear infinite,skfx-flick .9s steps(2) infinite}" +
      ".sk-an-wave .sk-fx-text{animation:skfx-pan 2.6s linear infinite,skfx-wave 2.2s ease-in-out infinite}" +
      ".sk-an-ripple .sk-fx-text{animation:skfx-pan 2.8s linear infinite,skfx-ripple 2s ease-in-out infinite}" +
      ".sk-an-drift .sk-fx-text{animation:skfx-pan 4s linear infinite,skfx-drift 3s ease-in-out infinite}" +
      ".sk-an-rise .sk-fx-text{animation:skfx-pan 3s linear infinite,skfx-rise 2.4s ease-in-out infinite}" +
      ".sk-an-static .sk-fx-text{animation:none}" +
      "@keyframes skfx-pan{0%{background-position:0% 50%}100%{background-position:220% 50%}}" +
      "@keyframes skfx-glow{0%,100%{filter:drop-shadow(0 0 .15em currentColor)}50%{filter:drop-shadow(0 0 .55em currentColor) brightness(1.12)}}" +
      "@keyframes skfx-pulse{0%,100%{transform:scale(1)}50%{transform:scale(1.045)}}" +
      "@keyframes skfx-flick{0%,100%{filter:brightness(1)}50%{filter:brightness(1.3) saturate(1.2)}}" +
      "@keyframes skfx-wave{0%,100%{transform:translateY(0) skewX(0)}50%{transform:translateY(-.06em) skewX(-3deg)}}" +
      "@keyframes skfx-ripple{0%,100%{letter-spacing:-.02em}50%{letter-spacing:.015em}}" +
      "@keyframes skfx-drift{0%,100%{transform:translateX(-.02em)}50%{transform:translateX(.04em)}}" +
      "@keyframes skfx-rise{0%,100%{transform:translateY(0)}50%{transform:translateY(-.05em)}}" +
      /* particle animations */
      ".sk-p-rise{animation:skp-rise var(--d,3s) linear infinite}" +
      ".sk-p-fall{animation:skp-fall var(--d,4s) linear infinite}" +
      ".sk-p-twinkle{animation:skp-twinkle var(--d,2s) ease-in-out infinite}" +
      ".sk-p-flick{animation:skp-flick var(--d,1.4s) ease-in-out infinite}" +
      ".sk-p-slash{animation:skp-slash var(--d,1.8s) linear infinite}" +
      ".sk-p-ripple{animation:skp-ripple var(--d,2.6s) ease-out infinite}" +
      ".sk-p-glow{animation:skp-glow var(--d,2.4s) ease-in-out infinite}" +
      "@keyframes skp-rise{0%{opacity:0;transform:translateY(.5em) scale(.6)}15%{opacity:.95}100%{opacity:0;transform:translateY(-1.25em) scale(1)}}" +
      "@keyframes skp-fall{0%{opacity:0;transform:translate(0,-.35em) rotate(0)}12%{opacity:.95}100%{opacity:0;transform:translate(var(--dx,.6em),1.35em) rotate(var(--rot,160deg))}}" +
      "@keyframes skp-twinkle{0%,100%{opacity:.1;transform:scale(.6)}50%{opacity:1;transform:scale(1.15)}}" +
      "@keyframes skp-flick{0%,100%{opacity:.35;transform:translateY(0) scale(.85)}50%{opacity:1;transform:translateY(-.18em) scale(1.1)}}" +
      "@keyframes skp-slash{0%{opacity:0;transform:translate(-1.2em,-.3em) rotate(-18deg) scaleX(.2)}25%{opacity:1}100%{opacity:0;transform:translate(1.4em,.5em) rotate(-18deg) scaleX(1.2)}}" +
      "@keyframes skp-ripple{0%{opacity:.7;transform:translate(-50%,-50%) scale(.3)}100%{opacity:0;transform:translate(-50%,-50%) scale(1.8)}}" +
      "@keyframes skp-glow{0%,100%{opacity:.25;transform:scale(.9)}50%{opacity:.75;transform:scale(1.12)}}" +
      "@media (prefers-reduced-motion: reduce){.sk-fx-wrap *{animation:none!important}.sk-fx-layer{display:none}}";
    document.head.appendChild(st);
  }

  function normColor(c, fallback) {
    c = String(c || "").trim();
    if (/^#[0-9a-f]{6}$/i.test(c)) return c;
    if (/^#[0-9a-f]{3}$/i.test(c)) return "#" + c[1] + c[1] + c[2] + c[2] + c[3] + c[3];
    return fallback;
  }

  function colorsOf(effect) {
    var raw = effect && effect.colors;
    if (typeof raw === "string") {
      try { raw = JSON.parse(raw); } catch (e) { raw = raw.split(/[,\s]+/); }
    }
    if (!Array.isArray(raw)) raw = [effect && effect.startColor, effect && effect.highlightColor, effect && effect.endColor];
    raw = raw.filter(function (x) { return typeof x === "string" && x; });
    if (!raw.length) raw = ["#6d5ef8", "#a5b4fc", "#22d3ee"];
    return [normColor(raw[0], "#6d5ef8"), normColor(raw[1] || raw[0], "#a5b4fc"), normColor(raw[2] || raw[0], "#22d3ee")];
  }

  function layersOf(effect) {
    var raw = effect && effect.layers;
    if (typeof raw === "string") {
      try { raw = JSON.parse(raw); } catch (e) { raw = raw.split(/[,\s]+/); }
    }
    if (!Array.isArray(raw)) return [];
    return raw.map(function (x) { return String(x || "").trim().toLowerCase(); }).filter(Boolean);
  }

  var LAYER_SPEC = {
    bubbles: { cls: "sk-p-rise", glyph: "○", count: 7, size: [0.55, 1.05], alpha: 0.85, place: "bottom" },
    waves: { cls: "sk-p-rise", glyph: "～", count: 5, size: [0.6, 0.95], alpha: 0.8, place: "bottom" },
    flames: { cls: "sk-p-flick", glyph: "▲", count: 8, size: [0.5, 0.95], alpha: 0.9, place: "bottom" },
    sparks: { cls: "sk-p-twinkle", glyph: "✦", count: 8, size: [0.45, 0.95], alpha: 0.95, place: "any" },
    petals: { cls: "sk-p-fall", glyph: "❀", count: 7, size: [0.55, 0.95], alpha: 0.9, place: "top" },
    leaves: { cls: "sk-p-fall", glyph: "🍃", count: 6, size: [0.5, 0.85], alpha: 0.85, place: "top" },
    rain: { cls: "sk-p-fall", glyph: "│", count: 10, size: [0.5, 0.85], alpha: 0.55, place: "top" },
    stars: { cls: "sk-p-twinkle", glyph: "✧", count: 8, size: [0.45, 0.9], alpha: 0.9, place: "any" },
    sun: { cls: "sk-p-glow", glyph: "☀", count: 1, size: [1.0, 1.3], alpha: 0.75, place: "corner" },
    ripple: { cls: "sk-p-ripple", glyph: "", count: 3, size: [0.7, 1.4], alpha: 0.5, place: "center" },
    slash: { cls: "sk-p-slash", glyph: "／", count: 3, size: [1.0, 1.5], alpha: 0.9, place: "any" },
    glow: { cls: "sk-p-glow", glyph: "", count: 2, size: [1.4, 1.9], alpha: 0.5, place: "center" },
    shimmer: { cls: "sk-p-twinkle", glyph: "·", count: 5, size: [0.7, 1.1], alpha: 0.7, place: "any" }
  };

  function clear(el, state) {
    if (!el) return;
    if (state && state.wrap && state.wrap.parentNode) {
      var w = state.wrap;
      if (state.originalParent) {
        state.originalParent.insertBefore(el, w);
      }
      w.parentNode.removeChild(w);
    }
    el.classList.remove("sk-fx-text");
    el.style.backgroundImage = "";
    el.style.filter = "";
    if (el.__skFx) delete el.__skFx;
  }

  function apply(el, effect) {
    if (!el) return;
    if (el.__skFx) clear(el, el.__skFx);
    if (!effect) return;
    css();
    var colors = colorsOf(effect);
    var anim = String(effect.animation || "shimmer").toLowerCase();
    var speed = Math.max(0.2, Math.min(4, Number(effect.speed) || 1));
    var intensity = Math.max(0.2, Math.min(2, Number(effect.intensity) || 1));
    var layers = layersOf(effect);
    if (!layers.length) {
      layers = anim === "flicker" ? ["sparks", "glow"]
        : anim === "wave" ? ["waves", "bubbles"]
        : anim === "drift" || anim === "rise" ? ["petals", "shimmer"]
        : ["shimmer", "stars"];
    }

    var wrap = document.createElement("span");
    wrap.className = "sk-fx-wrap sk-an-" + anim;
    var parent = el.parentNode;
    if (!parent) return;
    var layer = document.createElement("span");
    layer.className = "sk-fx-layer";
    parent.insertBefore(wrap, el);
    wrap.appendChild(el);
    wrap.appendChild(layer);

    el.classList.add("sk-fx-text");
    el.style.backgroundImage = "linear-gradient(100deg," + colors[0] + "," + colors[1] + "," + colors[2] + "," + colors[1] + "," + colors[0] + ")";
    if (anim === "glow") el.style.filter = "drop-shadow(0 0 .3em " + colors[1] + ")";

    layers.forEach(function (name) {
      var spec = LAYER_SPEC[name];
      if (!spec) return;
      var count = Math.max(1, Math.round(spec.count * intensity));
      for (var i = 0; i < count; i++) {
        var p = document.createElement("i");
        p.className = spec.cls;
        var left = spec.place === "corner" ? (i === 0 ? "82%" : "12%") : Math.round(Math.random() * 92 + 4) + "%";
        if (spec.place === "center" || spec.place === "corner") {
          p.style.left = left;
          p.style.top = spec.place === "corner" ? (i === 0 ? "-10%" : "auto") : "50%";
          if (spec.place === "center") p.style.top = "50%";
        } else if (spec.place === "bottom") {
          p.style.left = left; p.style.bottom = "-.05em";
        } else if (spec.place === "top") {
          p.style.left = left; p.style.top = "-.15em";
        } else {
          p.style.left = left; p.style.top = Math.round(Math.random() * 80) + "%";
        }
        var size = (spec.size[0] + Math.random() * (spec.size[1] - spec.size[0])).toFixed(2);
        var dur = ((1.1 + Math.random() * 1.6) / speed * (spec.place === "any" ? 1.2 : 1)).toFixed(2);
        p.style.setProperty("--d", dur + "s");
        p.style.setProperty("--dx", ((Math.random() - 0.5) * 1.4).toFixed(2) + "em");
        p.style.setProperty("--rot", Math.round((Math.random() - 0.5) * 300) + "deg");
        p.style.animationDelay = (-Math.random() * 2.4).toFixed(2) + "s";
        p.style.fontSize = (parseFloat(size) * 0.72).toFixed(2) + "em";
        p.style.color = colors[i % 2 === 0 ? 1 : 2];
        if (spec.glyph) {
          p.textContent = spec.glyph;
        } else {
          p.style.width = size + "em";
          p.style.height = size + "em";
          p.style.borderRadius = "50%";
          p.style.background = name === "glow"
            ? "radial-gradient(circle," + colors[1] + "aa,transparent 70%)"
            : "radial-gradient(circle,transparent 52%," + colors[2] + "cc 54%,transparent 60%)";
          p.style.transform = spec.place === "center" || spec.place === "corner" ? "translate(-50%,-50%)" : "";
          if (spec.place === "center" || spec.place === "corner") p.style.marginLeft = "0";
        }
        layer.appendChild(p);
      }
    });
    el.__skFx = { wrap: wrap, originalParent: parent };
  }

  SK.effects = { apply: apply, colorsOf: colorsOf, layersOf: layersOf, clear: clear };
})();
