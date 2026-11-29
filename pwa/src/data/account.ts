// Invite links and account deletion (supabase/migrations/20261129000000_invite_links.sql,
// supabase/functions/delete-account). Online-only server calls, like sharing.
import type { SupabaseClient } from '@supabase/supabase-js'

/** Signed-in calls, kept apart so the demo can stand in for them. */
export interface AccountRemote {
  /** The caller's personal invite code; the server makes one on first use. */
  inviteCode(): Promise<string>
  deleteAccount(): Promise<void>
}

export const OFFLINE = 'You\'re offline. This needs a connection.'
const FAILED = 'Something went wrong. Try again in a moment.'

export class SupabaseAccount implements AccountRemote {
  private sb: SupabaseClient
  constructor(sb: SupabaseClient) { this.sb = sb }

  async inviteCode(): Promise<string> {
    let result
    try { result = await this.sb.rpc('my_invite_link') } catch { throw new Error(OFFLINE) }
    if (result.error) throw new Error(/fetch|network/i.test(result.error.message) ? OFFLINE : FAILED)
    return result.data as string
  }

  async deleteAccount(): Promise<void> {
    let result
    try { result = await this.sb.functions.invoke('delete-account', { body: { confirm: 'DELETE' } }) } catch { throw new Error(OFFLINE) }
    if (result.error) {
      const status = (result.error as { context?: { status?: number } }).context?.status
      throw new Error(status ? 'Couldn\'t delete the account. Try again in a moment.' : OFFLINE)
    }
  }
}

/**
 * The link people share: /invite/ is a static page with its own link preview that forwards to the
 * app. The code goes after the #, so it never reaches the server or a link-preview fetcher.
 */
export function inviteUrl(code: string, origin: string): string {
  return `${origin}/invite/#${code}`
}

/** The code from the app's `#invite=<code>` (what /invite/ forwards to), or null. */
export function inviteCodeFromHash(hash: string): string | null {
  const m = /^#invite=([A-Za-z0-9_-]{20,64})$/.exec(hash)
  return m ? m[1] : null
}

/** Typing DELETE in any case, so iOS' auto-capitalisation doesn't get in the way. */
export function confirmsDelete(text: string): boolean {
  return text.trim().toLowerCase() === 'delete'
}

export type ShareOutcome = 'shared' | 'copied' | 'cancelled'

/** The phone's share menu where there is one (WhatsApp, Messages, …), else the clipboard. */
export async function shareInvite(url: string): Promise<ShareOutcome> {
  const data = { title: 'Naice Notes', text: 'Join me on Naice Notes. It\'s the only notes app you\'ll ever need.', url }
  if (navigator.share && (!navigator.canShare || navigator.canShare(data))) {
    try {
      await navigator.share(data)
      return 'shared'
    } catch (e) {
      if ((e as Error).name === 'AbortError') return 'cancelled'
      // Anything else (not allowed here, no handler): fall back to copying.
    }
  }
  await navigator.clipboard.writeText(url)
  return 'copied'
}

// ── Before sign-up (no session; anon key) ──

export type InviteCheck = 'valid' | 'invalid' | 'unknown'

export async function checkInvite(sb: SupabaseClient, code: string): Promise<InviteCheck> {
  try {
    const { data, error } = await sb.rpc('invite_link_valid', { p_code: code })
    if (error) return 'unknown'
    return data === true ? 'valid' : 'invalid'
  } catch {
    return 'unknown'
  }
}

/** Lets this email create an account. Throws 'invalid' for a dead link, otherwise a message to show. */
export async function redeemInvite(sb: SupabaseClient, code: string, email: string): Promise<void> {
  let result
  try { result = await sb.rpc('redeem_invite_link', { p_code: code, p_email: email }) } catch { throw new Error(OFFLINE) }
  if (!result.error) return
  const message = result.error.message
  if (message.includes('invite link not valid')) throw new InvalidInvite()
  if (message.includes('not an email address')) throw new Error('That doesn\'t look like an email address.')
  throw new Error(/fetch|network/i.test(message) ? OFFLINE : FAILED)
}

export class InvalidInvite extends Error {
  constructor() { super('This invite link doesn\'t work anymore.') }
}
