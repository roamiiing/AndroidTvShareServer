// One gesture owns the key until release. Keep the original TV even if the user switches devices.
export function bindKeys({ buttons, target, send, tap, report }) {
  let active
  let queue = Promise.resolve()
  let capturedButton

  function enqueue(press, action) {
    queue = queue.then(async () => {
      if (action === 'keep' && active !== press) return
      if (action === 'down' && (press.cancelled || target() !== press.tv)) {
        press.skipped = true
        return
      }
      if (press.skipped) return
      try {
        await send(press.tv, { key: press.key, action, pressId: press.id })
        if (action === 'down') navigator.vibrate?.(12)
      } catch (error) {
        if (active === press) finish(true)
        if (!press.failed) report(error.message)
        press.failed = true
      }
    })
  }

  function finish(cancelled = false) {
    const press = active
    if (!press) return
    active = null
    press.cancelled = cancelled
    clearInterval(press.timer)
    press.button.classList.remove('held')
    enqueue(press, cancelled ? 'cancel' : 'up')
  }

  function begin(button, source) {
    const tv = target()
    if (!tv) return false
    finish(true)
    const id = crypto.getRandomValues(new Uint32Array(1))[0] || 1
    const press = { button, source, tv, key: button.dataset.key, id }
    active = press
    button.classList.add('held')
    enqueue(press, 'down')
    press.timer = setInterval(() => {
      if (active !== press || press.pending) return
      press.pending = true
      enqueue(press, 'keep')
      queue.then(() => {
        press.pending = false
      })
    }, 180)
    return true
  }

  for (const button of buttons) {
    button.addEventListener('pointerdown', (e) => {
      if (!e.isPrimary || e.button !== 0) return
      capturedButton = null
      if (!target()) return
      capturedButton = button
      button.setPointerCapture(e.pointerId)
      begin(button, e.pointerId)
    })
    for (const event of ['pointerup', 'pointercancel', 'lostpointercapture']) {
      button.addEventListener(event, (e) => {
        if (active?.source === e.pointerId) finish(event !== 'pointerup')
      })
    }
    button.addEventListener('contextmenu', (e) => e.preventDefault())
    button.addEventListener('click', (e) => {
      if (e.detail === 0 || capturedButton !== button) tap(button.dataset.key)
      capturedButton = null
    })
  }
  window.addEventListener('blur', () => finish(true))
  window.addEventListener('pagehide', () => finish(true))
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) finish(true)
  })
  return {
    cancel: () => finish(true),
    keydown(key, e) {
      if (e.repeat && active?.source === e.code) return
      const button = buttons.find((b) => b.dataset.key === key)
      if (!begin(button, e.code)) tap(key)
    },
    keyup(e) {
      if (active?.source === e.code) finish()
    },
  }
}
