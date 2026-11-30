/* One-off page polish: consistent favicon, theme colour, fonts and footer brand. */
const fs = require("fs");
const path = require("path");

const dir = path.join(__dirname, "..", "frontend");
const files = fs.readdirSync(dir).filter((f) => f.endsWith(".html"));

const icon =
  '<link rel="icon" href="data:image/svg+xml,%3Csvg xmlns=\'http://www.w3.org/2000/svg\' viewBox=\'0 0 64 64\'%3E%3Cdefs%3E%3ClinearGradient id=\'g\' x1=\'0\' y1=\'0\' x2=\'1\' y2=\'1\'%3E%3Cstop stop-color=\'%236d5ef8\'/%3E%3Cstop offset=\'1\' stop-color=\'%23ff5c8a\'/%3E%3C/linearGradient%3E%3C/defs%3E%3Crect width=\'64\' height=\'64\' rx=\'18\' fill=\'url(%23g)\'/%3E%3Cpath d=\'M14 18h9l9 22 9-22h9L38 50h-12L14 18z\' fill=\'white\'/%3E%3C/svg%3E" />';

for (const name of files) {
  const file = path.join(dir, name);
  let html = fs.readFileSync(file, "utf8");
  const before = html;

  // Replace the old Inter-only font link; main.css @import loads all three families.
  html = html.replace(/<link href="https:\/\/fonts\.googleapis\.com\/css2\?family=Inter[^>]*>\s*/g, "");

  if (!/name="theme-color"/.test(html)) {
    html = html.replace(/(<meta name="viewport"[^>]*>)/i, "$1\n<meta name=\"theme-color\" content=\"#6d5ef8\" />");
  }
  if (!/rel="icon"/.test(html)) {
    html = html.replace(/(<meta name="viewport"[^>]*>)/i, "$1\n" + icon);
  }
  if (!/AVkings/.test(html)) {
    html = html.replace(/(©\s*2026\s*StudiKitEZ\s*·\s*)(Learn calmly\.)/g, "$1Built by AVkings · $2");
    if (!/AVkings/.test(html)) {
      html = html.replace(/<title>([^<]*)<\/title>/, "<title>$1</title>\n<meta name=\"generator\" content=\"AVkings Engine\" />");
    }
  }
  if (html !== before) {
    fs.writeFileSync(file, html);
    console.log("polished", name);
  }
}
