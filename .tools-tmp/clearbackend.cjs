const fs=require('fs'),path=require('path');
const dir='frontend';
function walk(d){let out=[];for(const f of fs.readdirSync(d,{withFileTypes:true})){if(f.name==='node_modules'||f.name==='.wrangler')continue;const p=path.join(d,f.name);if(f.isDirectory())out=out.concat(walk(p));else if(f.name.endsWith('.html'))out.push(p);}return out;}
let n=0;
for(const p of walk(dir)){
  let s=fs.readFileSync(p,'utf8');
  if(!/<meta name="sk-backend"/i.test(s)) continue;
  s=s.replace(/<meta name="sk-backend" content="[^"]*"\s*\/?>/i,'<meta name="sk-backend" content="" />');
  fs.writeFileSync(p,s);n++;
}
console.log('updated',n);
