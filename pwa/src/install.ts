import { useEffect, useState } from 'preact/hooks'
import { isInstalled, isIos } from './platform.ts'

/**
 * Chromium's install prompt (Android, desktop Chrome and Edge). It fires once, early, so main.tsx
 * starts listening before anything renders. Not cancelled: Android's own install bar still shows,
 * and calling prompt() later works either way. Safari never fires it, hence the steps on iOS.
 */
interface InstallPromptEvent extends Event { prompt(): Promise<void> }

let deferred: InstallPromptEvent | null = null
const listeners = new Set<() => void>()
const changed = () => listeners.forEach((f) => f())

export function captureInstallPrompt() {
  window.addEventListener('beforeinstallprompt', (e) => { deferred = e as InstallPromptEvent; changed() })
  window.addEventListener('appinstalled', () => { deferred = null; changed() })
}

/**
 * How this browser can get the app onto the home screen: the browser's own install dialog, our
 * steps (iPhone and iPad), or not at all (already installed, Firefox on desktop, …).
 */
export type InstallWay = 'prompt' | 'steps' | null

export function installWay(): InstallWay {
  if (isInstalled()) return null
  if (deferred) return 'prompt'
  return isIos() ? 'steps' : null
}

/** installWay(), kept current: the prompt can arrive after the first render. */
export function useInstallWay(): InstallWay {
  const [, rerender] = useState(0)
  useEffect(() => {
    const f = () => rerender((n) => n + 1)
    listeners.add(f)
    return () => { listeners.delete(f) }
  }, [])
  return installWay()
}

/** Opens the browser's install dialog. An event prompts only once; Chrome sends a new one if it may ask again. */
export async function promptInstall() {
  const e = deferred
  if (!e) return
  deferred = null
  changed()
  await e.prompt()
}
