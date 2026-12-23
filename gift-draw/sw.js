// เปลี่ยนเลขเวอร์ชันทุกครั้งที่อัปเดตไฟล์ (ลบเฉพาะแคชของแอปนี้ ไม่แตะแอปอื่นในโดเมนเดียวกัน)
const PRE='giftdraw-',VER=PRE+'8',FILES=["./", "anuphan-latin-400-normal.woff2", "anuphan-latin-600-normal.woff2", "anuphan-thai-400-normal.woff2", "anuphan-thai-600-normal.woff2", "manifest.webmanifest", "mitr-latin-500-normal.woff2", "mitr-latin-600-normal.woff2", "mitr-thai-500-normal.woff2", "mitr-thai-600-normal.woff2", "xlsx.min.js", "qr.js", "mqtt.min.js", "icon-180.png", "icon-192.png", "icon-512.png"];
self.addEventListener('install',e=>{self.skipWaiting();e.waitUntil(caches.open(VER).then(c=>c.addAll(FILES)))});
self.addEventListener('activate',e=>e.waitUntil(caches.keys().then(k=>Promise.all(k.filter(x=>x.startsWith(PRE)&&x!==VER).map(x=>caches.delete(x)))).then(()=>clients.claim())));
self.addEventListener('fetch',e=>{const q=e.request;if(q.method!=='GET'||!q.url.startsWith(self.registration.scope))return;
 const old=()=>caches.open(VER).then(c=>c.match(q.mode==='navigate'?'./':q,{ignoreSearch:true}));
 if(q.mode!=='navigate')return e.respondWith(old().then(r=>r||fetch(q)));
 // ถ้าแคชถูกแอปอื่นในโดเมนล้าง ให้โหลดกลับมาใหม่
 e.waitUntil(caches.open(VER).then(async c=>{if(!await c.match('icon-192.png'))await c.addAll(FILES)}).catch(()=>{}));
 const net=fetch(q.url,{cache:'no-cache'}).then(r=>{if(r.ok){const k=r.clone();caches.open(VER).then(c=>c.put('./',k))}return r});net.catch(()=>{});
 e.respondWith(Promise.race([net,new Promise((_,no)=>setTimeout(no,3000))]).catch(()=>old().then(r=>r||net)))});
