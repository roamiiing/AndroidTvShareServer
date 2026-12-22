// При сборке подставляются отпечаток и точный список статических файлов.
const cacheName = 'ats-__VERSION__'
const shell = __FILES__
self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(cacheName).then((cache) => cache.addAll(shell)))
})
self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      for (const name of await caches.keys()) {
        if (name.startsWith('ats-') && name !== cacheName) await caches.delete(name)
      }
      await self.clients.claim()
    })(),
  )
})
self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url)
  // Запросы к телевизору всегда идут напрямую и не попадают в кэш.
  if (event.request.method !== 'GET' || url.origin !== self.location.origin) return
  const path = event.request.mode === 'navigate' ? '/' : url.pathname
  if (shell.includes(path))
    event.respondWith(
      caches.open(cacheName).then(async (cache) => (await cache.match(path)) || fetch(event.request)),
    )
})

self.addEventListener('message', (event) => {
  if (event.data === 'APPLY_UPDATE') event.waitUntil(self.skipWaiting())
})
