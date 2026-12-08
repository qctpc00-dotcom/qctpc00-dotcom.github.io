/* Service Worker — เตือนวันหมดอายุ
 * เปลี่ยนเลขเวอร์ชันทุกครั้งที่แก้ไขไฟล์ เพื่อให้เครื่องผู้ใช้โหลดของใหม่ */
const VERSION = 'v1.1.0';
const CACHE = `expiry-reminder-${VERSION}`;

const APP_SHELL = [
  './',
  './index.html',
  './manifest.webmanifest',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './icons/icon-maskable-512.png',
  './icons/apple-touch-icon.png',
  './icons/favicon-64.png'
];

self.addEventListener('install', (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    await cache.addAll(APP_SHELL);
    self.skipWaiting();
  })());
});

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys
      .filter(k => k.startsWith('expiry-reminder-') && k !== CACHE)
      .map(k => caches.delete(k)));
    await self.clients.claim();
  })());
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);

  // หน้าแอป: ลองโหลดของใหม่ก่อน ถ้าไม่มีเน็ตใช้ของที่เก็บไว้
  if (req.mode === 'navigate') {
    event.respondWith((async () => {
      try {
        const res = await fetch(req);
        const cache = await caches.open(CACHE);
        cache.put('./index.html', res.clone());
        return res;
      } catch (e) {
        return (await caches.match('./index.html')) || Response.error();
      }
    })());
    return;
  }

  // ไฟล์ของแอปเอง + ฟอนต์: ใช้ของที่เก็บไว้ก่อน แล้วค่อยเก็บของใหม่
  const sameScope = url.origin === location.origin && url.pathname.startsWith(new URL('./', location).pathname);
  const isFont = url.hostname === 'fonts.googleapis.com' || url.hostname === 'fonts.gstatic.com';
  if (!sameScope && !isFont) return;

  event.respondWith((async () => {
    const cached = await caches.match(req);
    if (cached) return cached;
    try {
      const res = await fetch(req);
      if (res && (res.ok || res.type === 'opaque')) {
        const cache = await caches.open(CACHE);
        cache.put(req, res.clone());
      }
      return res;
    } catch (e) {
      return cached || new Response('', { status: 504 });
    }
  })());
});
