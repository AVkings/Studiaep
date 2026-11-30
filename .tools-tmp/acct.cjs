const fs=require('fs');
const p='frontend/assets/css/main.css';
const block=`
/* prevent horizontal overflow from account button */
.nav-actions, .av-menu, .av-btn { max-width: 100%; overflow: hidden; }
.nav-actions { flex-wrap: wrap; }
.av-btn { max-width: 2.6rem; padding: .25rem; }
@media (max-width: 640px) {
  .nav-actions { gap: .25rem !important; }
  .av-name { display: none !important; }
  .auth-area { max-width: 40vw; overflow: hidden; }
  body { overflow-x: hidden; }
}
`;
fs.appendFileSync(p,block);
console.log('ok');
