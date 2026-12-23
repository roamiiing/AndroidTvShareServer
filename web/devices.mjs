export function parseAddress(value) {
  const host = value
    .trim()
    .replace(/^http:\/\//i, '')
    .replace(/\/$/, '')
    .replace(/:8888$/, '')
  if (
    !/^(10\.\d+|192\.168|172\.(?:1[6-9]|2\d|3[01]))\.\d+\.\d+$/.test(host) ||
    host.split('.').some((n) => Number(n) > 255 || String(Number(n)) !== n)
  )
    throw Error('Введите локальный IPv4 с экрана ТВ, например 192.168.1.20')
  return host + ':8888'
}

export function readDevices(storage) {
  try {
    storage ??= window.localStorage
    const data = JSON.parse(storage.getItem('televisions'))
    const old = JSON.parse(storage.getItem('tv'))
    const entries = Array.isArray(data?.items) ? data.items : old ? [old] : []
    const items = entries.filter((t) => {
      try {
        return t.id && typeof t.name === 'string' && parseAddress(t.address) === t.address
      } catch {
        return false
      }
    })
    return { items, active: items.find((t) => t.id === data?.active) || items[0] || null }
  } catch {
    return { items: [], active: null }
  }
}

export function remember(items, device) {
  const existing = items.find((t) => t.id === device.id)
  return [{ ...device, alias: existing?.alias || '' }, ...items.filter((t) => t.id !== device.id)]
}

export function remoteUrl(origin, device) {
  const url = new URL('/', origin)
  url.hash = 'tv=' + parseAddress(device.address) + '&id=' + encodeURIComponent(device.id)
  return url.href
}
