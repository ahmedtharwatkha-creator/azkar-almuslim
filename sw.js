const V='lq-v25',PG='lq-pages',DT='lq-data',MD='lq-media',SHELL=['./','index.html','manifest.json','icon-l3-192.png','icon-l3-512.png','icon-l3-mask-192.png','icon-l3-mask-512.png','apple-touch-l3.png','favicon-l3.png','og-lq4.jpg','fonts/amiri-arabic-700-normal.woff2','fonts/cairo-arabic-400-normal.woff2','fonts/cairo-arabic-600-normal.woff2','fonts/cairo-latin-400-normal.woff2','fonts/cairo-latin-600-normal.woff2'];
// ملفات البيانات الكبيرة (رياض الصالحين والبخاري) بتتحفظ في lq-data عشان ما تتمسحش مع كل تحديث
const DATA=/\/(riyad|riyad-t|bukhari|sharh)\.json$/;
self.addEventListener('install',e=>e.waitUntil(caches.open(V).then(c=>Promise.all(SHELL.map(u=>c.add(new Request(u,{cache:'reload'})).catch(()=>{})))).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==V&&k!==PG&&k!==DT&&k!==MD).map(k=>caches.delete(k)))).then(()=>clients.claim())));
const API=/api\.quran\.com|cdn\.jsdelivr\.net\/gh\/spa5k|api\.mp3quran\.net|mp3quran\.net\/api/;
const PAGES=/android\.quran\.com\/data\/|quran-pages-images/;
const TAF=/^(.*\/tafsir\/[^\/]+\/)(\d+)\/(\d+)\.json$/;
function key(u){return u.origin+u.pathname}
// تشغيل ملف صوت محفوظ مع دعم القفز في الصوت (Range)
async function ranged(res,rng){
 if(!rng)return res;
 const b=await res.arrayBuffer(),n=b.byteLength,m=/bytes=(\d*)-(\d*)/.exec(rng);
 if(!m)return new Response(b,{status:200,headers:{'Content-Type':'audio/mpeg','Content-Length':n,'Accept-Ranges':'bytes'}});
 let s=m[1]===''?Math.max(0,n-(+m[2]||0)):+m[1],e=m[1]===''||m[2]===''?n-1:Math.min(+m[2],n-1);
 if(s>=n||s>e)return new Response(null,{status:416,headers:{'Content-Range':'bytes */'+n}});
 return new Response(b.slice(s,e+1),{status:206,headers:{'Content-Type':'audio/mpeg','Content-Length':e-s+1,'Content-Range':'bytes '+s+'-'+e+'/'+n,'Accept-Ranges':'bytes'}});
}
async function media(r,u){
 const c=await caches.open(MD),k=key(u),rng=r.headers.get('range');
 let m=await c.match(k);
 if(!m){
  try{const res=await fetch(k,{cache:'no-store'});if(!res.ok)return res;await c.put(k,res.clone());m=res}
  catch(e){return fetch(r)}
 }
 return ranged(m,rng);
}
// التفسير: لو الآية مش محفوظة لوحدها، نطلعها من ملف السورة المحفوظ
async function tafsirFromSurah(url){
 const t=TAF.exec(url);if(!t)return null;
 const c=await caches.open(DT),m=await c.match(t[1]+t[2]+'.json');if(!m)return null;
 try{
  const j=await m.json(),a=+t[3];
  const arr=Array.isArray(j)?j:(j.ayahs||j.verses||j.data||j.tafsir||[]);
  for(const x of arr){const n=+(x.ayah||x.verse||x.number||x.aya||x.ayah_number||0);if(n===a){const tx=x.text||x.tafsir||x.content||'';if(tx)return new Response(JSON.stringify({surah:+t[2],ayah:a,text:tx}),{headers:{'Content-Type':'application/json'}})}}
  if(arr.length>=a&&arr[a-1]&&(arr[a-1].text||typeof arr[a-1]==='string')){const x=arr[a-1];return new Response(JSON.stringify({surah:+t[2],ayah:a,text:x.text||x}),{headers:{'Content-Type':'application/json'}})}
 }catch(e){}
 return null;
}
self.addEventListener('fetch',e=>{
const r=e.request;if(r.method!=='GET')return;
const u=new URL(r.url);
if(u.origin===location.origin&&/\/adhan\/[^\/]+\.mp3$/.test(u.pathname)){e.respondWith(media(r,u));return}
if(r.headers.has('range')||r.destination==='audio'||r.destination==='video')return;
if(u.origin===location.origin){
// فحص الإصدار يروح للنت مباشرة من غير أي نسخة محفوظة
if(/version\.json$/.test(u.pathname)||u.searchParams.has('_'))return;
const html=r.mode==='navigate'||/\/$|\.html$/.test(u.pathname),dat=DATA.test(u.pathname);
// الملفات الكبيرة: من المحفوظ على طول، وما نحمّلهاش تاني إلا لو مش موجودة
if(dat){e.respondWith(caches.open(DT).then(c=>c.match(key(u)).then(m=>m||fetch(r,{cache:'no-store'}).then(res=>{if(res&&res.ok)c.put(key(u),res.clone());return res}).catch(()=>c.match(key(u),{ignoreSearch:true}).then(x=>x||Response.error())))));return}
e.respondWith(caches.open(dat?DT:V).then(c=>{
const net=fetch(r,{cache:'no-store'}).then(res=>{if(res&&res.ok)c.put(key(u),res.clone());return res});
const cached=()=>c.match(key(u),{ignoreSearch:true}).then(m=>m||caches.match(key(u),{ignoreSearch:true})).then(m=>m||(dat?null:c.match('index.html')));
// الصفحة نفسها: نستنى النت لحد 15 ثانية، وما نرجعش للنسخة القديمة إلا لو النت فاصل
const slow=new Promise(ok=>setTimeout(()=>ok(null),html?15000:dat?6000:4000));
return Promise.race([net.catch(()=>null),slow]).then(res=>res||cached().then(m=>m||net.catch(()=>Response.error())))}));
return}
if(PAGES.test(r.url)){
e.respondWith(caches.open(PG).then(c=>c.match(r.url)).then(m=>m||fetch(r)));
return}
if(API.test(r.url)){
e.respondWith((async()=>{
 const d=await caches.open(DT);let m=await d.match(r.url);if(m)return m;
 m=await caches.match(r.url);if(m)return m;
 try{const res=await fetch(r);if(res&&res.ok&&res.type!=='opaque')await d.put(r.url,res.clone());if(res.ok)return res;const f=await tafsirFromSurah(r.url);return f||res}
 catch(err){const f=await tafsirFromSurah(r.url);if(f)return f;throw err}
})());
}});
// حديث كل يوم: كروم بيصحّي الملف ده من وقت للتاني للصفحة المتثبّتة، ولو ميعاد الحديث جه بيظهر الإشعار
const dk=d=>d.getFullYear()+'-'+(d.getMonth()+1)+'-'+d.getDate();
async function hday(){
 const c=await caches.open(DT),k=new URL('hday-state.json',self.registration.scope).href,m=await c.match(k);if(!m)return;
 const s=await m.json(),now=new Date();if(!s.on)return;
 const p=s.t.split(':'),d=new Date(now.getFullYear(),now.getMonth(),now.getDate(),+p[0],+p[1]);if(d>now)d.setDate(d.getDate()-1);
 const o=d.getTime();if(o<s.since||s.nd>=o||s.done===dk(d)||s.done===dk(now))return;
 const quiet=now.getHours()<6||now.getHours()>=23,op={body:s.bo||'',icon:'icon-l3-192.png',badge:'icon-l3-192.png',tag:'lq-hday',lang:'ar',dir:'rtl',silent:quiet,actions:[{action:'play',title:'🎧 اسمع الحديث'}]};
 if(!quiet)op.vibrate=[200,100,200];
 await self.registration.showNotification(s.ti||'📜 حديث اليوم',op);
 s.nd=o;await c.put(k,new Response(JSON.stringify(s),{headers:{'Content-Type':'application/json'}}));
}
self.addEventListener('periodicsync',e=>{if(e.tag==='lq-hday')e.waitUntil(hday())});
self.addEventListener('notificationclick',e=>{const h=e.notification.tag==='lq-hday';e.notification.close();
 e.waitUntil(clients.matchAll({type:'window'}).then(async l=>{if(!l.length)return clients.openWindow(h?'./?hd=1':'./');const w=await l[0].focus();if(h)(w||l[0]).postMessage({t:'hday'})}))});
