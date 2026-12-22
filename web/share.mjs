// Android нередко присылает ссылку внутри текста, а поле url оставляет пустым.
const links =
  /(?:https?:\/\/[^\s<>"'«»“”]+|(?<![\w.@/-])(?:(?:www\.|m\.|music\.)?youtube(?:-nocookie)?\.com|youtu\.be|(?:www\.)?rutube\.ru|music\.yandex\.(?:ru|com|by|kz|uz))\/[^\s<>"'«»“”]+)/gi

function route(url) {
  if (url.username || url.password || url.port) return null
  const host = url.hostname.toLowerCase()
  if (/^(?:(?:www|m|music)\.)?youtube(?:-nocookie)?\.com$/.test(host) || host === 'youtu.be') {
    const parts = url.pathname.split('/').filter(Boolean)
    const video =
      host === 'youtu.be'
        ? parts[0]
        : ['shorts', 'embed', 'live', 'v', 'e'].includes(parts[0])
          ? parts[1]
          : url.searchParams.get('v')
    const target = new URL('https://www.youtube.com/')
    if (video && /^[\w-]{11}$/.test(video)) {
      target.pathname = '/watch'
      target.searchParams.set('v', video)
      for (const key of ['t', 'start', 'list', 'index']) {
        const value = url.searchParams.get(key)
        if (value) target.searchParams.set(key, value)
      }
      target.hash = url.hash
    } else {
      target.pathname = url.pathname
      target.search = url.search
    }
    return { name: 'SmartTube', pkg: 'org.smarttube.stable', data: target.href }
  }
  const suffix = url.pathname + url.search + url.hash
  if (/^music\.yandex\.(ru|com|by|kz|uz)$/.test(host))
    return { name: 'Кинопоиск', pkg: 'ru.kinopoisk.tv', data: 'kpatv://music' + suffix }
  if (/^(?:www\.|m\.)?rutube\.ru$/.test(host))
    return { name: 'Rutube', pkg: 'ru.rutube.app', data: 'rutube://rutube.ru' + suffix }
  return null
}

export function parseShare(...fields) {
  let first = null
  for (const field of fields) {
    for (const match of String(field ?? '').matchAll(links)) {
      const raw = match[0].replace(/[.,;:!?…\])}]+$/u, '')
      let url
      try {
        url = new URL(/^https?:/i.test(raw) ? raw : 'https://' + raw)
      } catch {
        continue
      }
      const result = route(url)
      if (result) return { ...result, url: url.href }
      first ??= { url: url.href }
    }
  }
  return first
}
