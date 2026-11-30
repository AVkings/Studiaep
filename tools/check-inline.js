/* Syntax-check every inline <script> block in frontend/*.html */
const fs = require("fs");
const path = require("path");
const dir = path.join(__dirname, "..", "frontend");
let bad = 0;
for (const name of fs.readdirSync(dir).filter((f) => f.endsWith(".html"))) {
  const html = fs.readFileSync(path.join(dir, name), "utf8");
  const re = /<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi;
  let m, i = 0;
  while ((m = re.exec(html))) {
    i++;
    try { new Function(m[1]); }
    catch (e) { bad++; console.log(`${name} inline#${i}: ${e.message}`); }
  }
}
console.log(bad ? `${bad} syntax error(s)` : "all inline scripts OK");
