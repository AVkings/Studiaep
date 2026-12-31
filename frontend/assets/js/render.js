/* StudiKitEZ shared rich renderer — sanitized Markdown + KaTeX + code
   highlighting + tables + citations, used by Sallie chat, studio, PDF and
   lesson pages. All libraries are vendored locally (assets/vendor) so the
   CSP keeps working with no third-party script origins.
   window.SK.render.renderInto(el, markdownText, opts) is the main entry. */
(function () {
  var HAS_KATEX = typeof katex !== "undefined";
  var HAS_AUTO = typeof renderMathInElement !== "undefined";
  var HAS_HL = typeof hljs !== "undefined";
  var HAS_MARKED = typeof marked !== "undefined";
  var HAS_PURIFY = typeof DOMPurify !== "undefined";

  /* Marked setup: GFM tables + breaks, safe URLs only. */
  if (HAS_MARKED && marked.setOptions) {
    marked.setOptions({ gfm: true, breaks: true, headerIds: false, mangle: false });
  }

  function safeUrl(u) {
    var s = String(u || "");
    if (!s) return "#";
    if (/^(https?:|mailto:|tel:|\/|#)/i.test(s)) return s;
    return "#";
  }

  var PURIFY_CONFIG = {
    ALLOWED_TAGS: ["p","br","strong","em","b","i","u","s","del","code","pre","blockquote",
      "ul","ol","li","h1","h2","h3","h4","h5","h6","table","thead","tbody","tr","th","td",
      "a","img","span","div","hr","sup","sub","kbd","mark","details","summary","input"],
    ALLOWED_ATTR: ["href","title","alt","src","class","target","rel","align","colspan","rowspan","type","checked","disabled","aria-hidden","data-cite","start"],
    ALLOW_DATA_ATTR: false,
    FORBID_TAGS: ["style","script","iframe","object","embed","form","math","svg"],
  };

  function escapeHtml(s) {
    /* Entities are built by concatenation so no literal escape sequences
       appear in this source file. */
    var AMP = "&" + "amp;";
    var LT = "&" + "lt;";
    var GT = "&" + "gt;";
    var QUOT = "&" + "quot;";
    var APOS = "&" + "#39;";
    return String(s == null ? "" : s)
      .replace(/&/g, AMP)
      .replace(/</g, LT)
      .replace(/>/g, GT)
      .replace(/"/g, QUOT)
      .replace(/'/g, APOS);
  }

  /* Normalise math delimiters the models emit into KaTeX's $ / $$ form.
     Fenced code blocks are protected first. */
  function normalizeMath(src) {
    var parts = String(src == null ? "" : src).split(/(```[\s\S]*?```|`[^`\n]*`)/g);
    return parts.map(function (part, i) {
      if (i % 2 === 1) return part; // code stays untouched
      var s = part;
      s = s.replace(/\\\[([\s\S]+?)\\\]/g, function (m, g) { return "\n$$" + g.trim() + "$$\n"; });
      s = s.replace(/\\\(([\s\S]+?)\\\)/g, function (m, g) { return "$" + g.trim() + "$"; });
      return s;
    }).join("");
  }

  function toHtml(markdown) {
    var text = normalizeMath(markdown);
    if (!HAS_MARKED || !HAS_PURIFY) {
      /* Graceful fallback: escape + line breaks (never raw HTML). */
      return '<div class="md-plain">' + escapeHtml(text).replace(/\n/g, "<br />") + "</div>";
    }
    var raw = marked.parse(text);
    return DOMPurify.sanitize(raw, PURIFY_CONFIG);
  }

  /* Turn "Source: xyz" tail lines into a citation chip. */
  function decorateCitations(root) {
    var quotes = root.querySelectorAll("blockquote");
    quotes.forEach(function (q) {
      var t = (q.textContent || "").trim();
      if (/^source\s*:/i.test(t) && t.length < 240) {
        var chip = document.createElement("span");
        chip.className = "cite-chip";
        chip.textContent = t;
        q.replaceWith(chip);
      }
    });
  }

  function decorateLinks(root) {
    root.querySelectorAll("a[href]").forEach(function (a) {
      a.href = safeUrl(a.getAttribute("href"));
      if (/^https?:/i.test(a.protocol || "")) {
        a.target = "_blank";
        a.rel = "noopener noreferrer";
      }
    });
  }

  function decorateCode(root) {
    root.querySelectorAll("pre > code").forEach(function (block) {
      if (HAS_HL && block.textContent.length < 20000) {
        try { hljs.highlightElement(block); } catch (e) {}
      }
    });
    root.querySelectorAll("pre").forEach(function (pre) {
      if (pre.querySelector(".code-copy")) return;
      var bar = document.createElement("div");
      bar.className = "code-bar";
      var btn = document.createElement("button");
      btn.type = "button";
      btn.className = "code-copy";
      btn.textContent = "Copy";
      btn.setAttribute("aria-label", "Copy code to clipboard");
      btn.addEventListener("click", function () {
        var code = pre.querySelector("code");
        var text = code ? code.textContent : pre.textContent;
        navigator.clipboard.writeText(text || "").then(function () {
          btn.textContent = "Copied ✓";
          setTimeout(function () { btn.textContent = "Copy"; }, 1600);
        }).catch(function () {
          btn.textContent = "Press Ctrl+C";
          setTimeout(function () { btn.textContent = "Copy"; }, 1600);
        });
      });
      bar.appendChild(btn);
      pre.insertBefore(bar, pre.firstChild);
    });
    /* Wrap tables so they can scroll on small screens. */
    root.querySelectorAll("table").forEach(function (t) {
      if (t.parentElement && t.parentElement.classList.contains("tbl-wrap-md")) return;
      var wrap = document.createElement("div");
      wrap.className = "tbl-wrap-md";
      t.replaceWith(wrap);
      wrap.appendChild(t);
    });
  }

  function decorateMath(root) {
    if (!HAS_KATEX || !HAS_AUTO) return;
    try {
      renderMathInElement(root, {
        delimiters: [
          { left: "$$", right: "$$", display: true },
          { left: "$", right: "$", display: false },
          { left: "\\(", right: "\\)", display: false },
          { left: "\\[", right: "\\]", display: true },
        ],
        throwOnError: false,
        ignoredTags: ["script", "noscript", "style", "textarea", "pre", "code", "option"],
        errorCallback: function () {},
      });
    } catch (e) { /* never break the page over math */ }
  }

  function renderInto(el, markdown, opts) {
    if (!el) return "";
    opts = opts || {};
    var html = toHtml(markdown);
    if (opts.append) {
      var bucket = document.createElement("div");
      bucket.innerHTML = html;
      while (bucket.firstChild) el.appendChild(bucket.firstChild);
    } else {
      el.innerHTML = html;
    }
    decorateLinks(el);
    decorateCitations(el);
    decorateCode(el);
    decorateMath(el);
    return html;
  }

  function renderToString(markdown) { return toHtml(markdown); }

  /* Plain-text view of markdown (for aria-live / copy buttons). */
  function plain(markdown) {
    var d = document.createElement("div");
    d.innerHTML = toHtml(markdown);
    return (d.textContent || "").trim();
  }

  window.SK = window.SK || {};
  window.SK.render = {
    renderInto: renderInto,
    renderToString: renderToString,
    plain: plain,
    normalizeMath: normalizeMath,
  };
})();
