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
  if (
    url.origin === self.location.origin &&
    url.pathname === '/share' &&
    event.request.method === 'POST' &&
    event.request.mode === 'navigate'
  ) {
    event.respondWith(receiveShare(event.request))
    return
  }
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

// Одноразовая передача из Android в окно PWA. Ссылка не попадает на Vercel.
// Простой переход по внешней ссылке не может создать такую запись.
async function receiveShare(request) {
  if (request.headers.get('Sec-Fetch-Site') === 'cross-site')
    return Response.redirect(self.location.origin, 303)
  const form = await request.formData()
  const fields = ['url', 'text', 'title'].map((key) => String(form.get(key) || '').slice(0, 16384))
  const id = crypto.randomUUID()
  const cache = await caches.open('share-inbox')
  for (const key of await cache.keys()) {
    const response = await cache.match(key)
    if (response && Date.now() - Number(response.headers.get('created')) > 60000) await cache.delete(key)
  }
  await cache.put(
    '/share/' + id,
    new Response(JSON.stringify(fields), { headers: { created: String(Date.now()) } }),
  )
  return Response.redirect(self.location.origin + '/#received=' + id, 303)
}
