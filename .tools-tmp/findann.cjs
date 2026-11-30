const s=require('fs').readFileSync('frontend/assets/js/ui.js','utf8');
const idx=s.indexOf('function nextAnn()');
console.log(s.slice(idx, idx+720));
