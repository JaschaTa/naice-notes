import { AuthApiError, AuthRetryableFetchError, type Session } from '@supabase/supabase-js'
import { describe, expect, it } from 'vitest'
import { clearDeviceUser, loadDeviceUser, settleDeviceUser } from './deviceUser.ts'

function memory() {
  const m = new Map<string, string>()
  return {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => void m.set(k, v),
    removeItem: (k: string) => void m.delete(k),
  }
}

const session = {
  access_token: 'a', refresh_token: 'r', expires_in: 3600, token_type: 'bearer',
  user: { id: 'u1', email: 'me@example.com', created_at: '2026-11-01T10:00:00Z', app_metadata: {}, user_metadata: {}, aud: 'authenticated' },
} as Session

const me = { id: 'u1', email: 'me@example.com', createdAt: '2026-11-01T10:00:00Z' }

describe('the device user', () => {
  it('is remembered from a session', () => {
    const s = memory()
    expect(settleDeviceUser(session, null, s)).toEqual(me)
    expect(loadDeviceUser(s)).toEqual(me)
  })

  it('stays when the refresh could not reach the server', () => {
    const s = memory()
    settleDeviceUser(session, null, s)
    expect(settleDeviceUser(null, new AuthRetryableFetchError('Failed to fetch', 0), s)).toEqual(me)
    expect(loadDeviceUser(s)).toEqual(me)
  })

  it('stays unknown offline if there was none', () => {
    expect(settleDeviceUser(null, new AuthRetryableFetchError('Failed to fetch', 0), memory())).toBeNull()
  })

  it('goes when the server rejects the session', () => {
    const s = memory()
    settleDeviceUser(session, null, s)
    expect(settleDeviceUser(null, new AuthApiError('Invalid Refresh Token', 400, 'refresh_token_not_found'), s)).toBeNull()
    expect(loadDeviceUser(s)).toBeNull()
  })

  it('goes when there is simply no session', () => {
    const s = memory()
    settleDeviceUser(session, null, s)
    expect(settleDeviceUser(null, null, s)).toBeNull()
    expect(loadDeviceUser(s)).toBeNull()
  })

  it('goes on sign-out', () => {
    const s = memory()
    settleDeviceUser(session, null, s)
    clearDeviceUser(s)
    expect(loadDeviceUser(s)).toBeNull()
  })

  it('ignores a broken entry', () => {
    const s = memory()
    s.setItem('naice.user', '{not json')
    expect(loadDeviceUser(s)).toBeNull()
    s.setItem('naice.user', '{"email":"x"}')
    expect(loadDeviceUser(s)).toBeNull()
  })
})
