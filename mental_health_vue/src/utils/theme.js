let currentMode = 'light'
let mediaQuery = null
let mediaListener = null

function resolveDark(mode) {
  if (mode === 'dark') return true
  if (mode === 'system' && typeof window !== 'undefined' && window.matchMedia) {
    return window.matchMedia('(prefers-color-scheme: dark)').matches
  }
  return false
}

function syncDom() {
  if (typeof document === 'undefined') return
  const dark = resolveDark(currentMode)
  document.documentElement.classList.toggle('dark', dark)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
}

/**
 * 应用界面主题：light / dark / system
 */
export function applyTheme(mode = 'light') {
  currentMode = ['light', 'dark', 'system'].includes(mode) ? mode : 'light'
  syncDom()

  if (typeof window !== 'undefined' && window.matchMedia) {
    if (!mediaQuery) {
      mediaQuery = window.matchMedia('(prefers-color-scheme: dark)')
      mediaListener = () => {
        if (currentMode === 'system') syncDom()
      }
      mediaQuery.addEventListener?.('change', mediaListener)
    }
  }
}
