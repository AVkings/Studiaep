/* Cloudflare Pages function: dynamic sitemap with all public course pages.
   GET /sitemap.xml */
const fallbackImage = "https://studikitesz.pages.dev/assets/img/og.png";

function slugify(title) {
  return String(title || "course").normalize("NFKD").replace(/[\u0300-\u036f]/g, "")
    .toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "");
}

function esc(s) {
  return String(s == null ? "" : s)
    .replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
}

const STATIC_URLS = [
  { loc: "/", priority: "1.0", changefreq: "daily" },
  { loc: "/index.html", priority: "0.9", changefreq: "daily" },
  { loc: "/contact.html", priority: "0.5", changefreq: "monthly" },
  { loc: "/posts.html", priority: "0.6", changefreq: "hourly" },
  { loc: "/tutorial.html", priority: "0.6", changefreq: "monthly" },
  { loc: "/app.html", priority: "0.4", changefreq: "monthly" },
  { loc: "/login.html", priority: "0.3", changefreq: "yearly" },
];

export async function onRequestGet(context) {
  const requestUrl = new URL(context.request.url);
  const origin = requestUrl.origin;

  let batches = [];
  try {
    const catalogResponse = await context.env.ASSETS.fetch(new URL("/batches.json", origin));
    if (catalogResponse.ok) {
      const catalog = await catalogResponse.json();
      batches = [].concat(catalog.new || [], catalog.old || []);
    }
  } catch { /* static fallback below */ }
  // Also try live catalog from the backend if available.
  if (!batches.length && context.env.BACKEND_URL) {
    try {
      const r = await fetch(context.env.BACKEND_URL + "/api/courses/batches");
      if (r.ok) { const j = await r.json(); batches = [].concat(j.new || [], j.old || []); }
    } catch {}
  }

  const seen = new Set();
  const urls = STATIC_URLS.map((u) => `  <url><loc>${esc(origin + u.loc)}</loc><changefreq>${u.changefreq}</changefreq><priority>${u.priority}</priority></url>`);

  for (const b of batches) {
    const slug = slugify(b.title);
    if (!slug || seen.has(slug)) continue;
    seen.add(slug);
    const loc = origin + "/course/" + slug;
    const img = typeof b.thumbnail === "string" && b.thumbnail.startsWith("https://") ? b.thumbnail : fallbackImage;
    urls.push(
      `  <url><loc>${esc(loc)}</loc><changefreq>weekly</changefreq><priority>0.8</priority>` +
      `<image:image><image:loc>${esc(img)}</image:loc></image:image></url>`
    );
  }

  const body =
    '<?xml version="1.0" encoding="UTF-8"?>\n' +
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:image="http://www.google.com/schemas/sitemap-image/1.1">\n' +
    urls.join("\n") + "\n</urlset>\n";

  return new Response(body, {
    headers: { "content-type": "application/xml; charset=utf-8", "cache-control": "public, max-age=3600" },
  });
}
