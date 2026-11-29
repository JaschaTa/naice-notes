import type { Session as AuthSession } from '@supabase/supabase-js'
import type { ComponentChildren } from 'preact'
import { useEffect, useLayoutEffect, useState } from 'preact/hooks'
import { inviteCodeFromHash } from './data/account.ts'
import { startSession, type Session } from './data/session.ts'
import { supabase } from './lib/supabase.ts'
import { isInstalled, isIos } from './platform.ts'
import { Home } from './ui/Home.tsx'
import { applyTheme } from './ui/theme.ts'
import { DeadInvite, SignIn, useInviteCheck } from './ui/SignIn.tsx'

const INVITE_KEY = 'naice.invite'
const NEW_ACCOUNT_MS = 24 * 60 * 60 * 1000

/**
 * /invite/ forwards to /app/#invite=<code>. The code moves to sessionStorage (survives a reload
 * of this tab, not this tab's end) and out of the address bar, so it isn't bookmarked or added
 * to the home screen with the app.
 */
function takeInvite(): string | null {
  const fromHash = inviteCodeFromHash(location.hash)
  if (fromHash) {
    sessionStorage.setItem(INVITE_KEY, fromHash)
    history.replaceState(null, '', location.pathname + location.search)
  }
  return sessionStorage.getItem(INVITE_KEY)
}

export function App() {
  const [auth, setAuth] = useState<AuthSession | null | undefined>(undefined)
  const [session, setSession] = useState<Session | null>(null)
  const [invite, setInvite] = useState<string | null>(takeInvite)
  const inviteState = useInviteCheck(supabase, invite)
  const [deadInvite, setDeadInvite] = useState(false) // found dead on redeem, after the first check
  const [deleted, setDeleted] = useState(false)
  const dropInvite = () => { sessionStorage.removeItem(INVITE_KEY); setInvite(null) }

  useEffect(() => {
    if (!supabase) return
    void supabase.auth.getSession().then(({ data }) => setAuth(data.session))
    const { data } = supabase.auth.onAuthStateChange((_event, s) => setAuth(s))
    return () => data.subscription.unsubscribe()
  }, [])

  // Dev-only sample data at /app/?demo (see dev/demo.ts); the DEV check removes it from production builds.
  const demo = import.meta.env.DEV && new URLSearchParams(location.search).has('demo')
  useEffect(() => {
    if (!demo) return
    let s: Session | null = null
    void import('./dev/demo.ts').then((m) => m.startDemoSession()).then((x) => { s = x; setSession(x) })
    return () => s?.close()
  }, [])

  const userId = auth?.user.id
  useEffect(() => {
    if (!supabase || !userId) return
    sessionStorage.removeItem(INVITE_KEY) // signed in: the link has done its job
    let current: Session | null = null
    let cancelled = false
    void startSession(supabase, userId, auth!.user.email ?? '').then((s) => {
      if (cancelled) s.close()
      else { current = s; setSession(s) }
    })
    return () => { cancelled = true; current?.close(); setSession(null) }
  }, [userId])

  async function signOut() {
    if (!supabase || !session) return
    const pending = (await session.store.dirty('items')).length + (await session.store.dirty('sections')).length
    if (pending && !confirm(`${pending} change(s) haven't synced yet and will be lost. Sign out anyway?`)) return
    await session.store.wipe()
    await supabase.auth.signOut()
  }

  /** The server has deleted the account; forget it here too. */
  async function accountDeleted() {
    if (!supabase || !session) return
    setDeleted(true)
    try {
      await session.store.wipe()
    } finally {
      await supabase.auth.signOut({ scope: 'local' }) // the server session is already gone
    }
  }

  const isNew = auth ? Date.now() - Date.parse(auth.user.created_at) < NEW_ACCOUNT_MS : false

  if (demo) return session ? <Home session={session} isNew onSignOut={() => {}} onDeleted={() => {}} /> : <Shell><p class="muted">Loading demo…</p></Shell>
  if (!supabase) return <Shell><p class="error">This build has no backend configured.</p></Shell>
  if (auth === undefined) return <Shell><p class="muted">Loading…</p></Shell>
  if (!auth && invite && (inviteState === 'invalid' || deadInvite)) {
    return <Shell bare><DeadInvite onSignIn={dropInvite} /></Shell>
  }
  if (!auth) {
    return (
      <Shell bare>
        {deleted && (
          <section class="card" role="status">
            <h2>Your account is deleted</h2>
            <p class="muted">Everything is gone from our server and from this device. Thanks for trying Naice Notes.</p>
          </section>
        )}
        {/* With an invite, sign up first, here in the browser: an app added to the home screen
            before that wouldn't have the link. The welcome card says how to add it afterwards. */}
        {!invite && <InstallHint />}
        <SignIn sb={supabase} invite={invite} onInviteGone={() => setDeadInvite(true)} />
      </Shell>
    )
  }
  if (!session) return <Shell><p class="muted">Opening your notes…</p></Shell>
  return <Home session={session} isNew={isNew} onSignOut={signOut} onDeleted={accountDeleted} />
}

/** Signed out, the app is always light, like the landing page it comes from (see theme.ts). */
function useLightMode() {
  useLayoutEffect(() => applyTheme('light'), [])
}

/** The signed-out screens. `bare`: the content brings its own heading. */
function Shell({ children, bare = false }: { children: ComponentChildren; bare?: boolean }) {
  useLightMode()
  return (
    <main class="shell">
      <img class="logo" src="/icon-192.png" alt="" width="80" height="80" />
      {!bare && <h1>Naice Notes</h1>}
      {children}
      <footer>
        <nav class="legal-links" aria-label="Legal">
          <a href="/impressum/">Impressum</a>
          <a href="/privacy/" hreflang="de">Datenschutz</a>
          <a href="/privacy/en/">Privacy</a>
        </nav>
        <span>v{__APP_VERSION__}</span>
      </footer>
    </main>
  )
}

function InstallHint() {
  if (!isIos() || isInstalled()) return null
  return (
    <section class="card">
      <h2>Add to your home screen</h2>
      <ol>
        <li>Tap the <strong>Share</strong> button in Safari</li>
        <li>Choose <strong>Add to Home Screen</strong></li>
        <li>Open Naice Notes from its new icon</li>
      </ol>
    </section>
  )
}
