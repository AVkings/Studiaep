const fs=require('fs');
const p='frontend/assets/css/main.css';
const block=`
/* app download bar sits above the mobile dock */
.app-dl-bar { bottom: 0; }
@media (max-width: 959px) {
  .app-dl-bar { bottom: var(--dock-h, 56px); }
  body { padding-bottom: calc(var(--dock-h) + 44px); }
}
`;
fs.appendFileSync(p,block);
console.log('ok');
