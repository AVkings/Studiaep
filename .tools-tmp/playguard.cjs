const fs=require('fs');
const p='frontend/assets/js/api.js';
let s=fs.readFileSync(p,'utf8');
s=s.replace(
  'function play(courseId, contentId, key, deviceId, headers, vdcId, title, forceRefresh) {\n    return req("GET", "/api/media/play", {',
  'function play(courseId, contentId, key, deviceId, headers, vdcId, title, forceRefresh) {\n    if (!courseId || !contentId) return Promise.reject(new Error("Missing lecture id"));\n    return req("GET", "/api/media/play", {'
);
fs.writeFileSync(p,s);
console.log('ok');
