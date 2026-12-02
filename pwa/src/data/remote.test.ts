import type { SupabaseClient } from '@supabase/supabase-js'
import { describe, expect, it } from 'vitest'
import { RemoteError, SupabaseRemote } from './remote.ts'

/** A client whose session is gone (offline after expiry) and that fails the test if it's asked to send. */
function noSession() {
  let sent = 0
  const from = () => { sent++; throw new Error('sent a request without a session') }
  const sb = { auth: { getSession: async () => ({ data: { session: null }, error: null }) }, from } as unknown as SupabaseClient
  return { remote: new SupabaseRemote(sb), sent: () => sent }
}

describe('SupabaseRemote without a session', () => {
  it('waits instead of pushing with the anon key, so the outbox is kept', async () => {
    const { remote, sent } = noSession()
    const e = await remote.upsertItems([{ id: 'x' }] as never).catch((x: unknown) => x)
    expect(e).toBeInstanceOf(RemoteError)
    expect((e as RemoteError).permanent).toBe(false)
    await expect(remote.upsertSections([{ id: 'y' }] as never)).rejects.toMatchObject({ permanent: false })
    expect(sent()).toBe(0)
  })

  it('waits instead of pulling', async () => {
    const { remote, sent } = noSession()
    await expect(remote.listSpaces()).rejects.toMatchObject({ permanent: false })
    await expect(remote.horizon()).rejects.toMatchObject({ permanent: false })
    await expect(remote.itemsSince(0)).rejects.toMatchObject({ permanent: false })
    expect(sent()).toBe(0)
  })
})
