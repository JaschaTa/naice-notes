// Who is signed in on this device, kept apart from the auth token so the notes open offline.
// supabase-js only hands out a session it can refresh: once the access token has expired (about an
// hour), an offline start would look signed out. The token decides whether sync can run; this
// decides whether the notes show. It goes on sign-out, and when the server rejects the session.
import { isAuthRetryableFetchError, type Session } from '@supabase/supabase-js'

export interface DeviceUser {
  id: string
  email: string
  /** ISO time the account was made, for the welcome card. */
  createdAt: string
}

type KeyValue = Pick<Storage, 'getItem' | 'setItem' | 'removeItem'>

const KEY = 'naice.user'

export function loadDeviceUser(storage: KeyValue = localStorage): DeviceUser | null {
  try {
    const u = JSON.parse(storage.getItem(KEY) ?? 'null') as Partial<DeviceUser> | null
    if (!u || typeof u.id !== 'string' || !u.id) return null
    return { id: u.id, email: String(u.email ?? ''), createdAt: String(u.createdAt ?? '') }
  } catch {
    return null
  }
}

export function clearDeviceUser(storage: KeyValue = localStorage): void {
  storage.removeItem(KEY)
}

/**
 * What an auth result means for this device. A session: that user. No session because the
 * refresh couldn't reach the server (offline, 5xx): whoever was here stays, supabase-js keeps the
 * refresh token and tries again once it can. No session otherwise: signed out.
 */
export function settleDeviceUser(session: Session | null, error: unknown, storage: KeyValue = localStorage): DeviceUser | null {
  if (session) {
    const user: DeviceUser = { id: session.user.id, email: session.user.email ?? '', createdAt: session.user.created_at }
    storage.setItem(KEY, JSON.stringify(user))
    return user
  }
  if (isAuthRetryableFetchError(error)) return loadDeviceUser(storage)
  clearDeviceUser(storage)
  return null
}
