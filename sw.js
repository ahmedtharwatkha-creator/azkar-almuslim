const V='lq-v2',PG='lq-pages',SHELL=['./','index.html','manifest.json','icon-l-192.png','icon-l-512.png','og-lq2.jpg'];
self.addEventListener('install',e=>e.waitUntil(caches.open(V).then(c=>Promise.all(SHELL.map(u=>c.add(u).catch(()=>{})))).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==V&&k!==PG).map(k=>caches.delete(k)))).then(()=>clients.claim())));
const API=/api\.quran\.com|cdn\.jsdelivr\.net\/gh\/spa5k|api\.mp3quran\.net|mp3quran\.net\/api/;
const PAGES=/android\.quran\.com\/data\/|quran-pages-images/;
function key(u){return u.origin+u.pathname}
self.addEventListener('fetch',e=>{
const r=e.request;if(r.method!=='GET'||r.headers.has('range')||r.destination==='audio'||r.destination==='video')return;
const u=new URL(r.url);
if(u.origin===location.origin){
e.respondWith(caches.open(V).then(c=>c.match(key(u),{ignoreSearch:true}).then(m=>{
const net=fetch(r).then(res=>{if(res&&res.ok)c.put(key(u),res.clone());return res}).catch(()=>null);
if(m){e.waitUntil(net);return m}
return net.then(res=>res||c.match('index.html'))})));
return}
if(PAGES.test(r.url)){
e.respondWith(caches.open(PG).then(c=>c.match(r.url)).then(m=>m||fetch(r)));
return}
if(API.test(r.url)){
e.respondWith(caches.open(V).then(c=>c.match(r.url).then(m=>m||fetch(r).then(res=>{if(res&&res.ok&&res.type!=='opaque')c.put(r.url,res.clone());return res}))));
}});
self.addEventListener('notificationclick',e=>{e.notification.close();e.waitUntil(clients.matchAll({type:'window'}).then(l=>l.length?l[0].focus():clients.openWindow('./')))});
