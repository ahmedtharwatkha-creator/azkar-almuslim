const V='lq-v1',SHELL=['./','index.html','manifest.json','icon-l-192.png','icon-l-512.png'];
self.addEventListener('install',e=>e.waitUntil(caches.open(V).then(c=>c.addAll(SHELL)).then(()=>self.skipWaiting())));
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(ks=>Promise.all(ks.filter(k=>k!==V).map(k=>caches.delete(k)))).then(()=>clients.claim())));
const EXT=/android\.quran\.com|cdn\.jsdelivr\.net|api\.quran\.com|api\.mp3quran\.net|mp3quran\.net\/api/;
self.addEventListener('fetch',e=>{
const r=e.request;if(r.method!=='GET'||r.headers.has('range')||r.destination==='audio'||r.destination==='video')return;
const u=new URL(r.url);
if(u.origin===location.origin){
e.respondWith(fetch(r).then(res=>{if(res&&res.ok){const cp=res.clone();caches.open(V).then(c=>c.put(r.mode==='navigate'?'index.html':r,cp))}return res}).catch(()=>caches.match(r,{ignoreSearch:true}).then(m=>m||caches.match('index.html'))));
return}
if(EXT.test(u.href)){
e.respondWith(caches.match(r).then(m=>m||fetch(r).then(res=>{if(res&&(res.ok||res.type==='opaque')){const cp=res.clone();caches.open(V).then(c=>c.put(r,cp))}return res})));
}});
self.addEventListener('notificationclick',e=>{e.notification.close();e.waitUntil(clients.matchAll({type:'window'}).then(l=>l.length?l[0].focus():clients.openWindow('./')))});
