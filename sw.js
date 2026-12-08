// ตัวล้าง: แทนที่ Service Worker เก่าที่หน้าแรก แล้วถอนตัวเองออก
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const k of await caches.keys()) if (k.startsWith('chan-niyai-v1') || k.startsWith('chan-niyai-v2')) await caches.delete(k);
  await self.registration.unregister();
  for (const c of await self.clients.matchAll({ type: 'window' })) c.navigate(c.url);
})()));
