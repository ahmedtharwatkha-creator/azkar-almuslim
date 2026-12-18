const V='lq-v12',PG='lq-pages',SHELL=['./','index.html','manifest.json','icon-l-192.png','icon-l-512.png','og-lq3.jpg','fonts/amiri-arabic-700-normal.woff2','fonts/cairo-arabic-400-normal.woff2','fonts/cairo-arabic-600-normal.woff2','fonts/cairo-latin-400-normal.woff2','fonts/cairo-latin-600-normal.woff2'];
self.addEventListener('install',e=>e.waitUntil(caches.open(V).then(c=>Promise.all(SHELL.map(u=>c.add(new Request(u,{cache:'reload'})).catch(()=>{})))).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==V&&k!==PG).map(k=>caches.delete(k)))).then(()=>clients.claim())));
const API=/api\.quran\.com|cdn\.jsdelivr\.net\/gh\/spa5k|api\.mp3quran\.net|mp3quran\.net\/api/;
const PAGES=/android\.quran\.com\/data\/|quran-pages-images/;
function key(u){return u.origin+u.pathname}
self.addEventListener('fetch',e=>{
const r=e.request;if(r.method!=='GET'||r.headers.has('range')||r.destination==='audio'||r.destination==='video')return;
const u=new URL(r.url);
if(u.origin===location.origin){
// فحص الإصدار يروح للنت مباشرة من غير أي نسخة محفوظة
if(/version\.json$/.test(u.pathname)||u.searchParams.has('_'))return;
const html=r.mode==='navigate'||/\/$|\.html$/.test(u.pathname);
e.respondWith(caches.open(V).then(c=>{
const net=fetch(r,{cache:'no-store'}).then(res=>{if(res&&res.ok)c.put(key(u),res.clone());return res});
const cached=()=>c.match(key(u),{ignoreSearch:true}).then(m=>m||c.match('index.html'));
// الصفحة نفسها: نستنى النت لحد 15 ثانية، وما نرجعش للنسخة القديمة إلا لو النت فاصل
const slow=new Promise(ok=>setTimeout(()=>ok(null),html?15000:4000));
return Promise.race([net.catch(()=>null),slow]).then(res=>res||cached().then(m=>m||net.catch(()=>Response.error())))}));
return}
if(PAGES.test(r.url)){
e.respondWith(caches.open(PG).then(c=>c.match(r.url)).then(m=>m||fetch(r)));
return}
if(API.test(r.url)){
e.respondWith(caches.open(V).then(c=>c.match(r.url).then(m=>m||fetch(r).then(res=>{if(res&&res.ok&&res.type!=='opaque')c.put(r.url,res.clone());return res}))));
}});
self.addEventListener('notificationclick',e=>{e.notification.close();e.waitUntil(clients.matchAll({type:'window'}).then(l=>l.length?l[0].focus():clients.openWindow('./')))});
