const fs = require('fs');
const p = 'lib/verify.js';
let s = fs.readFileSync(p, 'utf8');
s = s.replace(
  '    await assertNotBanned(u.uid, u.idToken);\n    return { uid: u.uid, via: "google" };',
  '    await assertNotBanned(u.uid, u.idToken);\n    if (courseId && !(await isEnrolled(u.uid, courseId))) {\n      throw Object.assign(new Error("You are not enrolled in this batch"), { status: 403 });\n    }\n    return { uid: u.uid, via: "google" };'
);
s = s.replace(
  '    const u = checkSession(sess);\n    await assertNotBanned(u.uid);\n    return { uid: u.uid, via: u.provider };',
  '    const u = checkSession(sess);\n    await assertNotBanned(u.uid);\n    if (courseId && !(await isEnrolled(u.uid, courseId))) {\n      throw Object.assign(new Error("You are not enrolled in this batch"), { status: 403 });\n    }\n    return { uid: u.uid, via: u.provider };'
);
fs.writeFileSync(p, s);
console.log('done');
