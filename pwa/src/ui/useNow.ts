import { useEffect, useState } from 'preact/hooks'

/** setTimeout's ceiling is about 24.8 days; a later wake is re-planned after each re-read anyway. */
const MAX_WAIT_MS = 6 * 60 * 60 * 1000

/**
 * The clock the list/Later split is judged against, re-read when the app comes back to the
 * foreground — the same rule as Android's rememberNow() — and at `wakeAt`, the moment the next
 * note in Later comes back, so it shows up while the app is open. Hoist it once per screen:
 * anything reading Date.now() inline can disagree with it within a frame. No ticker beyond that
 * on purpose: it would reshuffle the list under a finger mid-drag.
 */
export function useNow(wakeAt: number | null = null): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const onVisible = () => { if (document.visibilityState === 'visible') setNow(Date.now()) }
    document.addEventListener('visibilitychange', onVisible)
    return () => document.removeEventListener('visibilitychange', onVisible)
  }, [])
  useEffect(() => {
    if (wakeAt == null) return
    const t = setTimeout(() => setNow(Date.now()), Math.min(MAX_WAIT_MS, Math.max(0, wakeAt - Date.now()) + 50))
    return () => clearTimeout(t)
  }, [wakeAt, now])
  return now
}
