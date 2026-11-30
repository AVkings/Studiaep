/* SEO — 100% search-friendly baseline injected on every page.
   - canonical, og:*, twitter:*, robots
   - noindex on private app pages
   - JSON-LD: Organization + WebSite (+ WebPage) */
(function () {
  try {
    var SITE = (window.__SK__ && window.__SK__.siteUrl) || "https://studikitesz.pages.dev";
    var BRAND = "StudiKitEZ";
    var head = document.head || document.getElementsByTagName("head")[0];
    if (!head) return;

    var path = (location.pathname || "/").replace(/\/+$/, "") || "/";
    var canonical = SITE + (path === "/" ? "/" : path);
    var title = document.title || BRAND;
    var descEl = document.querySelector('meta[name="description"]');
    var desc = (descEl && descEl.getAttribute("content")) ||
      "StudiKitEZ — curated batches, free first lectures, live classes, notes and community. Learn calmly.";

    // private pages -> noindex
    var PRIVATE = /(dashboard|msgs|focus|forcemsg|banned|maintenance|onboarding|admin|app-auth|generate|app|404)\.html$|\/app\b/i;
    var isPrivate = PRIVATE.test(path) || /[?&](admin|app-auth)/i.test(location.search);

    function ensureMeta(attr, key, value) {
      if (value == null || value === "") return;
      var sel = attr + '="' + key + '"';
      var el = document.querySelector("meta[" + sel + "]");
      if (!el) { el = document.createElement("meta"); el.setAttribute(attr, key); head.appendChild(el); }
      el.setAttribute("content", value);
    }

    // <html lang>
    if (!document.documentElement.getAttribute("lang")) document.documentElement.setAttribute("lang", "en");

    // canonical
    var canon = document.querySelector('link[rel="canonical"]');
    if (!canon) { canon = document.createElement("link"); canon.setAttribute("rel", "canonical"); head.appendChild(canon); }
    canon.setAttribute("href", canonical);

    ensureMeta("name", "robots", isPrivate ? "noindex, nofollow" : "index, follow, max-image-preview:large, max-snippet:-1, max-video-preview:-1");
    ensureMeta("name", "description", desc);
    ensureMeta("name", "author", BRAND);
    ensureMeta("name", "application-name", BRAND);
    ensureMeta("name", "generator", BRAND);
    ensureMeta("name", "theme-color", "#090909");

    // Open Graph
    ensureMeta("property", "og:type", "website");
    ensureMeta("property", "og:site_name", BRAND);
    ensureMeta("property", "og:title", title);
    ensureMeta("property", "og:description", desc);
    ensureMeta("property", "og:url", canonical);
    ensureMeta("property", "og:locale", "en_IN");
    // Twitter
    ensureMeta("name", "twitter:card", "summary_large_image");
    ensureMeta("name", "twitter:title", title);
    ensureMeta("name", "twitter:description", desc);
    ensureMeta("name", "twitter:site", "@studikitesz");

    // JSON-LD structured data
    function ld(obj) {
      var s = document.createElement("script");
      s.type = "application/ld+json";
      s.textContent = JSON.stringify(obj);
      head.appendChild(s);
    }
    if (!document.querySelector('script[data-sk-ld="org"]')) {
      var org = document.createElement("script");
      org.type = "application/ld+json"; org.setAttribute("data-sk-ld", "org");
      org.textContent = JSON.stringify({
        "@context": "https://schema.org",
        "@type": "Organization",
        name: BRAND,
        url: SITE,
        logo: SITE + "/assets/img/og.png",
      });
      head.appendChild(org);
    }
    if (!document.querySelector('script[data-sk-ld="site"]')) {
      var site = document.createElement("script");
      site.type = "application/ld+json"; site.setAttribute("data-sk-ld", "site");
      site.textContent = JSON.stringify({
        "@context": "https://schema.org",
        "@type": "WebSite",
        name: BRAND,
        url: SITE,
        potentialAction: {
          "@type": "SearchAction",
          target: { "@type": "EntryPoint", urlTemplate: SITE + "/index.html?q={search_term_string}" },
          "query-input": "required name=search_term_string",
        },
      });
      head.appendChild(site);
    }
    void ld;
  } catch (e) { /* SEO must never break the page */ }
})();
