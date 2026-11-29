import type { SupabaseClient } from '@supabase/supabase-js'
import { useEffect, useState } from 'preact/hooks'
import { checkInvite, InvalidInvite, redeemInvite } from '../data/account.ts'

const INVITE_ONLY = 'Naice Notes is invite-only for now. If a friend uses it, ask them for an invite link.'

/**
 * Email → 6-digit code. Never a link: on iOS a link opens Safari, not the installed app, and
 * the session would land in the wrong place.
 *
 * With an invite code (from /invite/#<code>), the email is first let in through the link
 * (redeem_invite_link), then the code is requested as usual. The account itself is only created
 * by the code request, so redeeming for an address that already has one changes nothing.
 */
export function SignIn({ sb, invite, onInviteGone }: {
  sb: SupabaseClient
  invite: string | null
  /** The link is dead, or the person chose to sign in without it. */
  onInviteGone: () => void
}) {
  const [email, setEmail] = useState('')
  const [code, setCode] = useState('')
  const [step, setStep] = useState<'email' | 'code'>('email')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function sendCode(e: Event) {
    e.preventDefault()
    setBusy(true); setError(null)
    try {
      if (invite) await redeemInvite(sb, invite, email.trim())
    } catch (err) {
      setBusy(false)
      if (err instanceof InvalidInvite) onInviteGone()
      else setError((err as Error).message)
      return
    }
    const { error } = await sb.auth.signInWithOtp({ email: email.trim(), options: { shouldCreateUser: true } })
    setBusy(false)
    if (error) setError(error.message.includes('invite-only') ? INVITE_ONLY : error.message)
    else setStep('code')
  }

  async function verify(e: Event) {
    e.preventDefault()
    setBusy(true); setError(null)
    const { error } = await sb.auth.verifyOtp({ email: email.trim(), token: code.trim(), type: 'email' })
    setBusy(false)
    if (error) setError(error.message.includes('expired') || error.message.includes('invalid') ? 'That code didn’t work. Check it, or request a new one.' : error.message)
  }

  return (
    <section class="card signin">
      {step === 'email' ? (
        <form onSubmit={sendCode}>
          {!invite && <h2>Sign in</h2>}
          <label>{invite ? 'Your email' : 'Email'}
            <input class="field" type="email" autocomplete="email" required value={email}
              onInput={(e) => setEmail(e.currentTarget.value)} />
          </label>
          <button class="btn" disabled={busy || !email.includes('@')}>{busy ? 'Sending…' : 'Send code'}</button>
          {invite && (
            <p class="hint">We send you a 6-digit code, no password. Your address is only used to sign you in. <a href="/privacy/en/">Privacy</a></p>
          )}
        </form>
      ) : (
        <form onSubmit={verify}>
          <h2>Check your email</h2>
          <p class="muted">We sent a 6-digit code to {email}.</p>
          <label>Code
            <input class="field" inputMode="numeric" autocomplete="one-time-code" pattern="[0-9]*" maxLength={8} required
              value={code} onInput={(e) => setCode(e.currentTarget.value.replace(/\D/g, ''))} />
          </label>
          <button class="btn" disabled={busy || code.length < 6}>{busy ? 'Checking…' : 'Sign in'}</button>
          <button type="button" class="link" onClick={() => { setStep('email'); setCode('') }}>Use a different email</button>
        </form>
      )}
      {error && <p class="error" role="alert">{error}</p>}
    </section>
  )
}

/** Checks the link once on arrival, so a dead one says so before anyone types. */
export function useInviteCheck(sb: SupabaseClient | null, invite: string | null): 'checking' | 'valid' | 'invalid' {
  const [state, setState] = useState<'checking' | 'valid' | 'invalid'>(invite ? 'checking' : 'valid')
  useEffect(() => {
    if (!sb || !invite) return
    let live = true
    setState('checking')
    // Offline or the server is unsure: let them try, the redeem will tell.
    void checkInvite(sb, invite).then((r) => { if (live) setState(r === 'invalid' ? 'invalid' : 'valid') })
    return () => { live = false }
  }, [sb, invite])
  return state
}

export function DeadInvite({ onSignIn }: { onSignIn: () => void }) {
  return (
    <>
      <p class="muted">Ask the friend who sent it for a new one.</p>
      <section class="card">
        <h2>Already have an account?</h2>
        <button class="btn outline wide" onClick={onSignIn}>Sign in</button>
      </section>
    </>
  )
}
