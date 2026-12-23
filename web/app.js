import { bindKeys } from './keys.js'
import { parseAddress, readDevices, remember, remoteUrl } from './devices.mjs'
import qrcode from './vendor/qrcode.mjs'
import { parseShare } from './share.mjs'
import { registerWorker, restoreDraft } from './update.js'
const $ = (id) => document.getElementById(id)
const all = (selector) => [...document.querySelectorAll(selector)]
function icon(node, name) {
  node.innerHTML = '<svg aria-hidden="true"><use href="/icons.svg#' + name + '"/></svg>'
}
all('[data-icon]').forEach((node) => icon(node, node.dataset.icon))
const messages = {
  hold_unavailable: 'Удержание недоступно. Проверьте локальный ADB на ТВ.',
  adb_key_failed: 'Нет связи с локальным ADB. Повторите нажатие или проверьте подключение на ТВ.',
  accessibility_required: 'На ТВ включите «Пульт и ввод текста» в специальных возможностях.',
  notification_access_required: 'На ТВ откройте «Управление плеером» и разрешите доступ к уведомлениям.',
  no_text_field: 'Сначала выберите поле ввода на телевизоре.',
  password_field: 'Ввод в поле пароля недоступен.',
  fixed_volume: 'Громкость регулируется на внешнем устройстве.',
  no_media_session: 'Сначала запустите видео или музыку на ТВ.',
  seek_unsupported: 'Перемотка недоступна для этого плеера.',
  intent_rejected: 'На телевизоре нет приложения для этой команды или запуск запрещён.',
  app_not_found: 'Приложение не найдено на телевизоре.',
  body_too_large: 'Слишком большой запрос. Сократите текст до 16 КиБ.',
  invalid_extra: 'В дополнениях допустимы только строки, числа и логические значения.',
  text_unsupported: 'Поле не поддерживает замену текста.',
}
let { items: devices, active: saved } = readDevices()
const label = (device) => device.alias || device.name
function persist() {
  try {
    localStorage.setItem('televisions', JSON.stringify({ items: devices, active: saved?.id }))
    localStorage.removeItem('tv')
  } catch {
    note('Браузер не смог сохранить список телевизоров')
  }
}
let tv,
  caps = {},
  apps = [],
  generation = 0,
  pending,
  toastTimer,
  installing
let editing = null
function note(message) {
  clearTimeout(toastTimer)
  $('toast').textContent = message
  $('toast').hidden = false
  toastTimer = setTimeout(() => ($('toast').hidden = true), 4300)
}
class ConnectionError extends Error {}
async function request(host, path, body, method = body === undefined ? 'GET' : 'POST') {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), 5200)
  try {
    const response = await fetch('http://' + host + '/' + path, {
      method,
      signal: controller.signal,
      cache: 'no-store',
      credentials: 'omit',
      redirect: 'error',
      targetAddressSpace: 'local',
      ...(body === undefined
        ? {}
        : { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) }),
    })
    const data = await response.json()
    if (path === 'remote/key' && ['key_unsupported', 'no_focused_element'].includes(data.error)) return {}
    if (!response.ok)
      throw Error(messages[data.error] || 'Телевизор отклонил команду (' + response.status + ').')
    return data
  } catch (error) {
    if (error instanceof TypeError || error.name === 'AbortError')
      throw new ConnectionError(
        'Нет связи с ТВ. Проверьте адрес, общую сеть Wi-Fi и разрешение браузера на доступ к локальной сети.',
      )
    throw error
  } finally {
    clearTimeout(timer)
  }
}
function status(text, online = false) {
  document.body.classList.toggle('online', online)
  $('status').textContent = text
}
function showConnect(problem = '') {
  const adding = !devices.length || !!problem || !!pending
  $('connectTitle').textContent = devices.length ? 'Мои телевизоры' : 'Подключить телевизор'
  $('pairArt').hidden = !!devices.length
  $('pair').hidden = $('pairHelp').hidden = !adding
  $('addDevice').hidden = adding
  $('devices').replaceChildren()
  for (const device of devices) {
    const b = document.createElement('button')
    b.className = 'deviceRow'
    b.setAttribute('aria-pressed', String(device.id === saved?.id))
    const name = document.createElement('span')
    name.textContent = label(device)
    const detail = document.createElement('small')
    detail.textContent = device.address
    name.append(detail)
    const image = document.createElement('i')
    icon(image, device.id === saved?.id ? 'check' : 'tv-minimal')
    b.append(image, name)
    b.onclick = () => {
      pending = null
      connect(device.address, device.id)
    }
    $('devices').append(b)
  }
  $('address').value = pending?.address || (problem ? saved?.address : '') || ''
  $('problem').textContent = problem
  $('manage').hidden = !saved
  $('join').disabled = false
  $('alias').value = saved?.alias || ''
  $('permissions').hidden = !tv || !document.body.classList.contains('online')
  $('adbInfo').hidden = !caps.adbKeys
  const missing = []
  if (!caps.remoteKeys || !caps.textInput) missing.push('«Пульт и ввод текста»')
  if (!caps.mediaSessions) missing.push('«Управление плеером»')
  if (!caps.backgroundLaunch) missing.push('«Настроить запуск из фона»')
  $('access').textContent = missing.length
    ? 'Для всех функций включите в приложении на ТВ ' + missing.join(', ') + '.'
    : 'Все разрешения включены.'
  $('forget').hidden = !saved
  $('join').textContent = 'Подключить'
  $('forget').textContent = saved ? 'Забыть «' + label(saved) + '»' : 'Забыть телевизор'
  if (!$('connect').open) $('connect').showModal()
}
function reset() {
  keys.cancel()
  generation++
  tv = null
  caps = {}
  apps = []
  renderApps()
  $('target').length = 2
  $('target').selectedIndex = 0
  editing = null
  $('filter').value = ''
  $('name').textContent = 'Пульт'
  $('volumeValue').textContent = '—'
  $('level').value = 0
  $('level').disabled = true
  renderMedia({})
  status('Нет подключения')
}
async function connect(address, id) {
  reset()
  const token = generation
  status('Подключение…')
  $('join').disabled = true
  const knownDevice = devices.find((item) => item.address === address && item.id === id)
  $('problem').textContent = ''
  try {
    address = parseAddress(address)
    const [health, info, features] = await Promise.all(
      ['health', 'info', 'capabilities'].map((path) => request(address, path)),
    )
    if (token !== generation) return
    if (
      health.status !== 'ok' ||
      typeof info.id !== 'string' ||
      !info.id ||
      info.id.length > 128 ||
      typeof info.name !== 'string' ||
      info.apiVersion !== 1
    )
      throw Error('По этому адресу нет совместимого сервера.')
    if (id && info.id !== id)
      throw Error(
        'По адресу найден другой телевизор. Сканируйте новый QR-код или забудьте прежнее подключение.',
      )
    devices = remember(devices, { address, id: info.id, name: info.name })
    tv = saved = devices[0]
    pending = null
    persist()
    caps = features
    $('name').textContent = label(tv)
    status('Подключено', true)
    $('connect').close()
    await Promise.all([loadApps(), poll()])
  } catch (err) {
    if (token === generation) {
      if (knownDevice && !pending && err instanceof ConnectionError) {
        tv = saved = knownDevice
        persist()
        $('name').textContent = label(tv)
        status('Нет связи')
        $('connect').close()
      } else {
        status('Нет подключения')
        showConnect(err.message)
      }
    }
  } finally {
    if (token === generation) $('join').disabled = false
  }
}
$('device').onclick = () => showConnect()
$('pair').onsubmit = (e) => {
  e.preventDefault()
  const value = $('address').value
  let address
  try {
    address = parseAddress(value)
  } catch (err) {
    $('problem').textContent = err.message
    return
  }
  const known = pending?.address === address ? pending : devices.find((t) => t.address === address)
  connect(address, known?.address === address ? known.id : null)
}
$('addDevice').onclick = () => {
  $('addDevice').hidden = true
  $('pair').hidden = $('pairHelp').hidden = false
  $('address').value = ''
  $('address').focus()
}
$('rename').onsubmit = (e) => {
  e.preventDefault()
  saved.alias = $('alias').value.trim()
  if (tv) $('name').textContent = label(tv)
  persist()
  showConnect()
}
$('forget').onclick = () => {
  devices = devices.filter((t) => t.id !== saved.id)
  saved = devices[0] || null
  pending = null
  persist()
  reset()
  if (saved) connect(saved.address, saved.id)
  else showConnect()
}
let sharedUrl
$('shareDevice').onclick = () => {
  sharedUrl = remoteUrl(location.origin, saved)
  const code = qrcode(0, 'M')
  code.addData(sharedUrl)
  code.make()
  const canvas = $('qr')
  canvas.width = canvas.height = (code.getModuleCount() + 8) * 10
  const ctx = canvas.getContext('2d')
  ctx.fillStyle = 'white'
  ctx.fillRect(0, 0, canvas.width, canvas.height)
  ctx.fillStyle = 'black'
  for (let y = 0; y < code.getModuleCount(); y++)
    for (let x = 0; x < code.getModuleCount(); x++)
      if (code.isDark(y, x)) ctx.fillRect((x + 4) * 10, (y + 4) * 10, 10, 10)
  $('qrName').textContent = label(saved) + ' · ' + saved.address
  $('copyStatus').textContent = ''
  $('sendDevice').hidden = !navigator.share
  $('qrDialog').showModal()
}
$('copyDevice').onclick = async () => {
  try {
    await navigator.clipboard.writeText(sharedUrl)
    $('copyStatus').textContent = 'Ссылка скопирована'
  } catch {
    $('copyStatus').textContent = sharedUrl
  }
}
$('sendDevice').onclick = async () => {
  try {
    await navigator.share({ title: label(saved), url: sharedUrl })
  } catch (e) {
    if (e.name !== 'AbortError') $('copyStatus').textContent = sharedUrl
  }
}
all('.close').forEach((button) => (button.onclick = () => button.closest('dialog').close()))
function fromLink() {
  const params = new URLSearchParams(location.hash.slice(1))
  if (params.has('received')) {
    history.replaceState(null, '', '/')
    receiveShare(params.get('received')).catch(() => note('Не удалось получить ссылку. Поделитесь ещё раз.'))
  } else if (params.has('tv')) {
    pending = { address: params.get('tv'), id: params.get('id') }
    history.replaceState(null, '', '/')
    connect(pending.address, pending.id)
  } else if (saved) connect(saved.address, saved.id)
  else {
    reset()
    showConnect()
  }
}
window.addEventListener('hashchange', fromLink)
function renderVolume(v) {
  if (editing === 'level') return
  const slider = $('level')
  slider.min = v.min
  slider.max = v.max
  slider.value = v.current
  slider.disabled = !!v.fixed
  $('volumeValue').textContent = v.current
  const mute = document.querySelector('.volume button')
  mute.dataset.command = v.muted ? 'volume/unmute' : 'volume/mute'
  mute.setAttribute('aria-label', v.muted ? 'Включить звук' : 'Выключить звук')
  icon(mute, v.muted ? 'volume-x' : 'volume-2')
}
function time(ms) {
  const s = Math.max(0, Math.floor(ms / 1000))
  return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0')
}
function renderMedia(m) {
  $('title').textContent = m.title || (m.active ? m.package : 'Воспроизведение')
  $('artist').textContent = m.active
    ? [m.artist, m.playing ? 'Играет' : 'Пауза'].filter(Boolean).join(' · ')
    : tv && !caps.mediaSessions
      ? 'Доступ к плееру выключен'
      : ''
  $('progress').hidden = !m.active || !(m.durationMs > 0) || m.positionMs == null
  if (!$('progress').hidden && editing !== 'seek') {
    $('seek').max = m.durationMs
    $('seek').value = m.positionMs
    $('seek').disabled = !m.canSeek
    $('position').textContent = time(m.positionMs)
    $('duration').textContent = time(m.durationMs)
  }
}
let polling = null
async function poll() {
  if (!tv || polling === tv || document.hidden) return
  polling = tv
  const target = tv
  try {
    const [info, features] = await Promise.all(
      ['info', 'capabilities'].map((p) => request(target.address, p)),
    )
    if (target !== tv) return
    if (info.id !== target.id) {
      reset()
      showConnect('Телевизор сменился. Сканируйте QR-код заново.')
      return
    }
    caps = features
    const [volume, media] = await Promise.all([
      request(target.address, 'volume'),
      caps.mediaSessions ? request(target.address, 'media') : {},
    ])
    if (target !== tv) return
    if (!document.body.classList.contains('online')) loadApps()
    renderVolume(volume)
    renderMedia(media)
    status('Подключено', true)
  } catch {
    if (tv === target) status('Нет связи')
  } finally {
    if (polling === target) polling = null
  }
}
async function command(path, body = {}, method = 'POST') {
  if (!tv) {
    showConnect()
    return false
  }
  const target = tv
  try {
    if (!document.body.classList.contains('online')) {
      await poll()
      if (tv !== target || !document.body.classList.contains('online')) throw Error('Нет связи с телевизором')
    }
    const result = await request(target.address, path, body, method)
    if (target !== tv) return false
    if (path.startsWith('volume')) renderVolume(result)
    if (path.startsWith('media/')) setTimeout(poll, 350)
    navigator.vibrate?.(12)
    return true
  } catch (err) {
    note(err.message)
    return false
  }
}
const keys = bindKeys({
  buttons: all('[data-key]'),
  target: () => (caps.keyHold && document.body.classList.contains('online') ? tv : null),
  send: (device, body) => request(device.address, 'remote/key', body),
  tap: (key) => command('remote/key', { key }),
  report: note,
})
all('[data-command]').forEach((b) => (b.onclick = () => command(b.dataset.command)))
for (const id of ['level', 'seek']) {
  const slider = $(id)
  slider.oninput = () => {
    editing = id
    if (id === 'level') $('volumeValue').textContent = slider.value
    else $('position').textContent = time(slider.value)
  }
  slider.onpointercancel = () => {
    editing = null
    poll()
  }
  slider.onchange = async () => {
    editing = null
    if (id === 'level') await command('volume', { level: Number(slider.value) }, 'PUT')
    else await command('media/seek', { positionMs: Number(slider.value) })
  }
}
function renderApps() {
  const query = $('filter').value.toLowerCase().trim()
  $('list').replaceChildren()
  for (const app of apps.filter((a) => (a.name + ' ' + a.package).toLowerCase().includes(query))) {
    const button = document.createElement('button')
    const letter = document.createElement('span')
    letter.textContent = app.name.slice(0, 1)
    const label = document.createElement('div')
    label.textContent = app.name
    const pkg = document.createElement('small')
    pkg.textContent = app.package
    label.append(pkg)
    const arrow = document.createElement('i')
    icon(arrow, 'arrow-right')
    button.append(letter, label, arrow)
    button.onclick = async () => {
      if (await command('apps/launch', { package: app.package })) note('Отправлено на ТВ')
    }
    $('list').append(button)
  }
  if (!$('list').childElementCount)
    $('list').textContent = tv ? 'Нет приложений по запросу' : 'Сначала подключите телевизор'
}
async function loadApps() {
  if (!tv) return
  const target = tv
  try {
    const data = await request(target.address, 'apps')
    if (target !== tv) return
    apps = data
    renderApps()
    const previous = $('target').value
    $('target').length = 2
    apps.forEach((a) => $('target').add(new Option(a.name, a.package)))
    $('target').value = previous
  } catch (err) {
    note(err.message)
  }
}
$('filter').oninput = renderApps
$('typing').onsubmit = async (e) => {
  e.preventDefault()
  if (await command('remote/text', { text: $('message').value })) note('Текст отправлен')
}
$('erase').onclick = async () => {
  if (await command('remote/text', { text: '' })) {
    $('message').value = ''
    note('Поле очищено')
  }
}
const routeHelp = $('routeHint').textContent
function renderRoute() {
  const values = Object.fromEntries(new FormData($('intent')))
  const parsed = parseShare(values.data)
  const automatic =
    !values.pkg &&
    !values.manual.trim() &&
    !values.action.trim() &&
    !values.type.trim() &&
    !values.extras.trim()
  $('routeHint').textContent =
    automatic && parsed?.name
      ? 'Откроется в приложении «' + parsed.name + '»'
      : automatic
        ? routeHelp
        : 'Используются параметры Intent вручную'
  return automatic ? parsed : null
}
$('intent').oninput = renderRoute

async function receiveShare(id) {
  if (!/^[a-f0-9-]{36}$/.test(id)) return
  const inbox = await caches.open('share-inbox')
  const key = '/share/' + id
  const response = await inbox.match(key)
  if (!response || !(await inbox.delete(key)) || Date.now() - Number(response.headers.get('created')) > 60000)
    throw Error('expired')
  const fields = await response.json()
  const parsed = parseShare(...fields)
  $('intent').reset()
  $('link').value = parsed?.url || fields.find(Boolean) || ''
  renderRoute()
  document.querySelector('[data-page=send]').click()
  if (!tv && saved) await connect(saved.address, saved.id)
  if (!tv) {
    showConnect()
    return
  }
  if (!parsed?.pkg) {
    note('Выберите приложение и проверьте ссылку')
    return
  }
  if (await command('intent', { data: parsed.data, pkg: parsed.pkg })) {
    document.querySelector('[data-page=remote]').click()
    note('Отправлено в «' + parsed.name + '»')
  }
}

$('intent').onsubmit = async (e) => {
  e.preventDefault()
  const values = Object.fromEntries(new FormData(e.target))
  const body = {}
  for (const key of ['data', 'type', 'action', 'pkg']) if (values[key].trim()) body[key] = values[key].trim()
  if (body.pkg === ':android') delete body.pkg
  if (values.manual.trim()) body.pkg = values.manual.trim()
  const parsed = renderRoute()
  if (parsed?.pkg) {
    body.data = parsed.data
    body.pkg = parsed.pkg
  } else if (parsed) body.data = parsed.url
  if (!body.data && !body.action) return note('Введите ссылку или укажите действие')
  if (values.extras.trim()) {
    try {
      body.extras = JSON.parse(values.extras)
      if (!body.extras || Array.isArray(body.extras) || typeof body.extras !== 'object') throw Error()
    } catch {
      return note('Введите дополнения как объект JSON')
    }
  }
  if (await command('intent', body)) note('Команда отправлена')
}
all('[data-page]').forEach(
  (button) =>
    (button.onclick = () => {
      keys.cancel()
      all('main section').forEach((section) => (section.hidden = section.id !== button.dataset.page))
      all('[data-page]').forEach((b) => b.removeAttribute('aria-current'))
      button.setAttribute('aria-current', 'page')
      window.scrollTo(0, 0)
      if (['apps', 'send'].includes(button.dataset.page)) loadApps()
    }),
)
document.addEventListener('keydown', (e) => {
  if (
    $('remote').hidden ||
    document.querySelector('dialog[open]') ||
    e.target.matches('input,textarea,select') ||
    (e.target.matches('button') && !e.key.startsWith('Arrow') && !e.target.dataset.key)
  )
    return
  const key = {
    ArrowUp: 'DPAD_UP',
    ArrowDown: 'DPAD_DOWN',
    ArrowLeft: 'DPAD_LEFT',
    ArrowRight: 'DPAD_RIGHT',
    Enter: e.target.dataset.key || 'DPAD_CENTER',
    ' ': e.target.dataset.key,
  }[e.key]
  if (key) {
    e.preventDefault()
    keys.keydown(key, e)
  }
})
document.addEventListener('keyup', keys.keyup)
$('install').onclick = $('helpInstall').onclick = () => $('setup').showModal()
window.addEventListener('beforeinstallprompt', (e) => {
  e.preventDefault()
  installing = e
  $('installNow').hidden = false
})
$('installNow').onclick = async () => {
  if (installing) await installing.prompt()
  installing = null
  $('installNow').hidden = true
}
if (matchMedia('(display-mode: standalone)').matches || navigator.standalone) {
  $('guide').textContent = 'Пульт уже установлен.'
  $('helpInstall').hidden = true
  icon($('install'), 'circle-help')
  $('install').setAttribute('aria-label', 'О пульте')
}
if ('serviceWorker' in navigator) {
  registerWorker()
    .then(() => {
      $('offline').textContent = 'Пульт сохранён для работы без интернета.'
    })
    .catch(
      () =>
        ($('offline').textContent = 'Не удалось сохранить пульт. Обновите страницу при доступном интернете.'),
    )
} else $('offline').textContent = 'Этот браузер не поддерживает офлайн-режим.'
setInterval(poll, 3500)
document.addEventListener('visibilitychange', poll)
window.addEventListener('online', poll)
fromLink()
restoreDraft()
renderRoute()
