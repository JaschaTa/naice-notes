import type { SupabaseClient } from '@supabase/supabase-js'
import { useEffect, useState } from 'preact/hooks'
import { checkInvite, InvalidInvite, redeemInvite } from '../data/account.ts'

/**
 * The terms people accept when they create an account. null while the terms are parked
 * (docs/legal/README.md): no checkbox then. Set it to the terms' date when they go live; the
 * value travels with the sign-up as user metadata. Metadata is client-writable, so the server has to
 * copy it into its own record at account creation (handle_new_user); it isn't proof on its own.
 */
export const TERMS_VERSION: string | null = null

const NO_ACCOUNT = 'There\'s no account with this address. Naice Notes is invite-only: ask a friend who uses it for their invite link.'

/**
 * Create your account (with an invite) or sign in. Both are email → 6-digit code; never a link,
 * because on iOS a link opens Safari, not the installed app.
 *
 * Creating an account first lets the email in through the invite link (redeem_invite_link), then
 * requests the code. Signing in requests the code straight away. The server only creates an
 * account for an invited address (hook_before_user_created), so a typo in Sign in can't make one,
 * while people invited by email to a shared list still get in through Sign in.
 */
export function SignIn({ sb, invite, onInviteGone }: {
  sb: SupabaseClient
  invite: string | null
  /** The link turned out dead while signing up. */
  onInviteGone: () => void
}) {
  const [mode, setMode] = useState<'create' | 'signin'>(invite ? 'create' : 'signin')
  const [email, setEmail] = useState('')
  const [terms, setTerms] = useState(false)
  const [code, setCode] = useState('')
  const [step, setStep] = useState<'email' | 'code'>('email')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<{ text: string; offerCreate?: boolean } | null>(null)
  const creating = mode === 'create' && invite != null

  function switchTo(next: 'create' | 'signin') { setMode(next); setError(null) }

  async function sendCode(e: Event) {
    e.preventDefault()
    setBusy(true); setError(null)
    try {
      if (creating) await redeemInvite(sb, invite, email.trim())
    } catch (err) {
      setBusy(false)
      if (err instanceof InvalidInvite) onInviteGone()
      else setError({ text: (err as Error).message })
      return
    }
    const { error } = await sb.auth.signInWithOtp({
      email: email.trim(),
      options: { shouldCreateUser: true, ...(creating && TERMS_VERSION ? { data: { terms_version: TERMS_VERSION } } : {}) },
    })
    setBusy(false)
    if (!error) setStep('code')
    else if (error.message.includes('invite-only')) setError({ text: NO_ACCOUNT, offerCreate: invite != null && !creating })
    else setError({ text: error.message })
  }

  async function verify(e: Event) {
    e.preventDefault()
    setBusy(true); setError(null)
    const { error } = await sb.auth.verifyOtp({ email: email.trim(), token: code.trim(), type: 'email' })
    setBusy(false)
    if (error) setError({ text: error.message.includes('expired') || error.message.includes('invalid') ? 'That code didn’t work. Check it, or request a new one.' : error.message })
  }

  const errorLine = error && (
    <p class="error" role="alert">
      {error.text}
      {error.offerCreate && <> <button type="button" class="text-link" onClick={() => switchTo('create')}>Create your account</button></>}
    </p>
  )

  if (step === 'code') {
    return (
      <>
        <h1>Check your email</h1>
        <p class="muted">We sent a 6-digit code to {email}.</p>
        <section class="card signin">
          <form onSubmit={verify}>
            <label>Code
              <input class="field" inputMode="numeric" autocomplete="one-time-code" pattern="[0-9]*" maxLength={8} required
                value={code} onInput={(e) => setCode(e.currentTarget.value.replace(/\D/g, ''))} />
            </label>
            <button class="btn" disabled={busy || code.length < 6}>{busy ? 'Checking…' : 'Continue'}</button>
            <button type="button" class="link" onClick={() => { setStep('email'); setCode('') }}>Use a different email</button>
          </form>
          {errorLine}
        </section>
      </>
    )
  }

  const canSend = email.includes('@') && !busy && (!creating || !TERMS_VERSION || terms)
  return (
    <>
      {creating && <p class="invite-chip">You've been invited</p>}
      <h1>{creating ? 'Create your account' : 'Sign in'}</h1>
      <section class="card signin">
        <form onSubmit={sendCode}>
          <label>{creating ? 'Your email' : 'Email'}
            <input class="field" type="email" autocomplete="email" required value={email}
              onInput={(e) => setEmail(e.currentTarget.value)} />
          </label>
          {creating && TERMS_VERSION && (
            <label class="check-row">
              <input type="checkbox" checked={terms} onChange={(e) => setTerms(e.currentTarget.checked)} />
              <span>I agree to the <a href="/terms/en/" target="_blank" rel="noopener">Terms of use</a>.</span>
            </label>
          )}
          <button class="btn" disabled={!canSend}>{busy ? 'Sending…' : 'Send code'}</button>
          {creating && (
            <p class="hint">No password: we email you a 6-digit code. How we handle your data: <a href="/privacy/en/" target="_blank" rel="noopener">Privacy policy</a>.</p>
          )}
        </form>
        {errorLine}
      </section>
      <p class="auth-switch">
        {creating
          ? <>Already have an account? <button type="button" class="text-link" onClick={() => switchTo('signin')}>Sign in</button></>
          : invite
            ? <>New here? <button type="button" class="text-link" onClick={() => switchTo('create')}>Create your account</button></>
            : 'New here? Naice Notes is invite-only: ask a friend who uses it for their invite link.'}
      </p>
    </>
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
      <h1>This invite link doesn't work anymore</h1>
      <p class="muted">Ask the friend who sent it for a new one.</p>
      <section class="card">
        <h2>Already have an account?</h2>
        <button class="btn outline wide" onClick={onSignIn}>Sign in</button>
      </section>
    </>
  )
}
