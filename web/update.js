const banner = document.querySelector('#update')
const button = document.querySelector('#applyUpdate')
const draftKey = 'ats-update-draft'

function saveDraft() {
  const draft = {
    page: document.querySelector('[aria-current="page"]')?.dataset.page,
    text: document.querySelector('#message').value,
    query: document.querySelector('#filter').value,
    intent: Object.fromEntries(new FormData(document.querySelector('#intent'))),
    details: document.querySelector('#intent details').open,
  }
  try {
    sessionStorage.setItem(draftKey, JSON.stringify(draft))
  } catch {}
}

export function restoreDraft() {
  let draft
  try {
    draft = JSON.parse(sessionStorage.getItem(draftKey))
    sessionStorage.removeItem(draftKey)
  } catch {
    return
  }
  if (!draft) return
  document.querySelector('#message').value = draft.text
  document.querySelector('#filter').value = draft.query
  const form = document.querySelector('#intent')
  for (const [key, value] of Object.entries(draft.intent)) {
    const field = form.elements.namedItem(key)
    if (!field) continue
    if (key === 'pkg' && value && ![...field.options].some((o) => o.value === value))
      field.add(new Option(value, value))
    field.value = value
  }
  form.querySelector('details').open = draft.details
  for (const tab of document.querySelectorAll('[data-page]')) if (tab.dataset.page === draft.page) tab.click()
}

export async function registerWorker() {
  const sw = navigator.serviceWorker
  if (!sw) throw Error('no_service_worker')
  let controlled = !!sw.controller
  let reloading = false
  sw.addEventListener('controllerchange', () => {
    if (!controlled) {
      controlled = true
      return
    }
    if (reloading) return
    reloading = true
    saveDraft()
    location.reload()
  })
  const registration = await sw.register('/sw.js', { updateViaCache: 'none' })
  function checkWaiting() {
    if (registration.waiting && sw.controller) {
      banner.hidden = false
      button.disabled = false
    }
  }
  function watch() {
    registration.installing?.addEventListener('statechange', checkWaiting)
    checkWaiting()
  }
  registration.addEventListener('updatefound', watch)
  watch()
  button.onclick = () => {
    if (!registration.waiting) return
    button.disabled = true
    registration.waiting.postMessage('APPLY_UPDATE')
  }
  const check = () => {
    if (!document.hidden && !registration.installing && !registration.waiting)
      registration.update().catch(() => {})
  }
  document.addEventListener('visibilitychange', check)
  window.addEventListener('online', check)
  setInterval(check, 60000)
  await sw.ready
}
