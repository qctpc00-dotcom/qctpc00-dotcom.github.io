// Service Worker — ชั้นนิยาย
// - หน้าแอป: โหลดจากเน็ตก่อน (ได้เวอร์ชันล่าสุด) ถ้าออฟไลน์ใช้ของในแคช
// - ไฟล์อื่นของแอป: ใช้ของในแคชก่อน
// - รับไฟล์ที่แชร์มาจากแอปอื่น (Android) แล้วส่งต่อให้หน้าแอป
const V = 'chan-niyai-v11';
const ASSETS = ['./', './index.html', './manifest.json', './icon-192.png', './icon-512.png', './pdf.min.js', './pdf.worker.min.js', './jszip.min.js', './epub.min.js'];
const INBOX = 'share-inbox';

self.addEventListener('install', e => {
  e.waitUntil(caches.open(V).then(c => c.addAll(ASSETS)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== V && k !== INBOX).map(k => caches.delete(k)))).then(() => self.clients.claim()));
});

self.addEventListener('fetch', e => {
  const req = e.request;
  const url = new URL(req.url);

  // ไฟล์ที่แชร์เข้ามา (Web Share Target)
  if (req.method === 'POST' && url.pathname.endsWith('/share-target')) {
    e.respondWith((async () => {
      let n = 0;
      try {
        const fd = await req.formData();
        const c = await caches.open(INBOX);
        for (const f of fd.getAll('pdf')) {
          if (!f || !f.size) continue;
          await c.put(new Request('./inbox/' + Date.now() + '-' + n++), new Response(f, {
            headers: { 'content-type': f.type || 'application/octet-stream', 'x-name': encodeURIComponent(f.name || 'shared') }
          }));
        }
      } catch (err) {}
      return Response.redirect('./?shared=' + n, 303);
    })());
    return;
  }

  if (req.method !== 'GET' || url.origin !== self.location.origin) return;

  if (req.mode === 'navigate') {
    e.respondWith(fetch(req).then(res => {
      if (res.ok) { const copy = res.clone(); caches.open(V).then(c => c.put('./index.html', copy)); }
      return res;
    }).catch(() => caches.match('./index.html')));
    return;
  }

  e.respondWith(caches.match(req, { ignoreSearch: true }).then(hit => hit || fetch(req).then(res => {
    if (res.ok && res.type === 'basic') { const copy = res.clone(); caches.open(V).then(c => c.put(req, copy)); }
    return res;
  })));
});
