/** The Appearance setting in Account: follow the device (the default), or always light or dark. */
export type Theme = 'system' | 'light' | 'dark'

export const THEMES: { value: Theme; label: string }[] = [
  { value: 'system', label: 'Automatic' },
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
]

/** The surface colours, for the browser bars (Android paints them in `theme-color`). */
const BAR = { light: '#ffffff', dark: '#131316' }

/**
 * Dark mode is the `.dark` class on <html> (index.css), never the media query alone, so the
 * setting can override the device. With 'system' it follows the device live until the returned
 * function stops it. Signed out the app is always light, like the landing page it comes from.
 */
export function applyTheme(theme: Theme): () => void {
  const root = document.documentElement
  const device = matchMedia('(prefers-color-scheme: dark)')
  const metas = [...document.querySelectorAll<HTMLMetaElement>('meta[name="theme-color"]')]
  const set = () => {
    const dark = theme === 'dark' || (theme === 'system' && device.matches)
    root.classList.toggle('dark', dark)
    // Both metas (one per media query) get the same colour, so the setting wins over the device.
    metas.forEach((m) => { m.content = dark ? BAR.dark : BAR.light })
  }
  set()
  if (theme !== 'system') return () => {}
  device.addEventListener('change', set)
  return () => device.removeEventListener('change', set)
}

export function isTheme(v: string | null): v is Theme {
  return v === 'system' || v === 'light' || v === 'dark'
}
