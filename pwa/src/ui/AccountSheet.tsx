import { useEffect, useState } from 'preact/hooks'
import { confirmsDelete, inviteUrl, shareInvite } from '../data/account.ts'
import type { Section } from '../data/model.ts'
import type { Session } from '../data/session.ts'
import type { SyncStatus } from '../data/sync.ts'
import { ShareIcon } from './icons.tsx'
import { promptInstall, useInstallWay } from '../install.ts'
import { initial } from './Rail.tsx'
import { Sheet } from './Sheet.tsx'
import { THEMES, type Theme } from './theme.ts'

/**
 * Account, a full-height sheet: you and your sync state, your invite link, Appearance, "Add to
 * home screen" (in a browser tab only), About, Sign out, and at the very end, apart from Sign out,
 * Delete account.
 */
export function AccountSheet({ session, status, theme, onTheme, onInstallSteps, onSignOut, onDelete, onToast, onClose }: {
  session: Session
  status: SyncStatus
  theme: Theme
  onTheme: (theme: Theme) => void
  /** iPhone and iPad: how to add the app, since Safari can't be asked to. */
  onInstallSteps: () => void
  onSignOut: () => void
  onDelete: () => void
  onToast: (text: string) => void
  onClose: () => void
}) {
  const [busy, setBusy] = useState(false)
  const install = useInstallWay()
  const state = status.state === 'offline' ? 'Offline, changes are saved and will sync'
    : status.state === 'syncing' ? 'Syncing…' : 'All changes synced'

  async function invite() {
    setBusy(true)
    try {
      const url = inviteUrl(await session.account.inviteCode(), location.origin)
      const outcome = await shareInvite(url)
      if (outcome === 'copied') onToast('Invite link copied')
    } catch (e) {
      onToast((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <Sheet onClose={onClose} label="Account" full>
      <div class="me-head">
        <span class="avatar big" aria-hidden="true">{initial(session.email)}</span>
        <div class="me-who">
          <div class="me-email">{session.email}</div>
          <div class="me-state"><span class={`state-dot ${status.state}`} />{state}</div>
        </div>
      </div>

      <section class="invite-card">
        <h3>Invite friends</h3>
        <p>Naice Notes is invite-only for now. Share your invite link with friends, in a chat or a group.</p>
        <button class="btn wide" disabled={busy} onClick={() => void invite()}>
          <ShareIcon /> {busy ? 'Getting your link…' : 'Share invite link'}
        </button>
      </section>

      <div class="label" id="appearance">Appearance</div>
      <div class="chips" role="radiogroup" aria-labelledby="appearance">
        {THEMES.map((t) => (
          <button key={t.value} class={t.value === theme ? 'chip on' : 'chip'} role="radio"
            aria-checked={t.value === theme} onClick={() => onTheme(t.value)}>{t.label}</button>
        ))}
      </div>

      {install && (
        <button class="menu-item install-row" onClick={install === 'prompt' ? () => void promptInstall() : onInstallSteps}>
          {install === 'steps' || matchMedia('(pointer: coarse)').matches ? 'Add to home screen' : 'Install app'}
          {install === 'steps' && <span class="chev">›</span>}
        </button>
      )}

      <div class="label">About</div>
      <a class="menu-item" href="/privacy/en/" target="_blank" rel="noopener">Privacy<span class="chev">↗</span></a>
      <a class="menu-item" href="/impressum/" target="_blank" rel="noopener">Impressum<span class="chev">↗</span></a>
      {__CONTACT_EMAIL__ && (
        <a class="menu-item" href={`mailto:${__CONTACT_EMAIL__}?subject=Naice%20Notes%20feedback`}>Send feedback<span class="chev">↗</span></a>
      )}

      <button class="menu-item account-out" onClick={() => { onClose(); onSignOut() }}>Sign out</button>
      <button class="menu-item danger account-delete" onClick={onDelete}>Delete account…</button>
      <p class="version">Version {__APP_VERSION__}</p>
    </Sheet>
  )
}

/**
 * Spelled out from what's on this device, especially that sections you share are deleted for
 * the others too. Typing DELETE arms the button.
 */
export function DeleteAccountSheet({ session, sections, roleOf, onDeleted, onClose }: {
  session: Session
  sections: Section[]
  roleOf: (s: Section) => 'private' | 'owner' | 'member'
  onDeleted: () => void
  onClose: () => void
}) {
  const [typed, setTyped] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  /** Other people per shared space, when the server could be asked. */
  const [others, setOthers] = useState<Map<string, number> | null>(null)
  useEffect(() => {
    let live = true
    session.sharing.people().then((people) => {
      const m = new Map<string, number>()
      for (const p of people) if (p.email !== session.email) m.set(p.spaceId, (m.get(p.spaceId) ?? 0) + 1)
      if (live) setOthers(m)
    }).catch(() => { /* offline: the list just goes without counts */ })
    return () => { live = false }
  }, [session])

  const own = sections.filter((s) => roleOf(s) === 'private')
  const sharedByMe = sections.filter((s) => roleOf(s) === 'owner')
  const sharedWithMe = sections.filter((s) => roleOf(s) === 'member')
  const people = (s: Section) => {
    const n = others?.get(s.spaceId)
    return n == null ? 'the people you share it with' : n === 1 ? '1 person' : `${n} people`
  }

  async function remove() {
    setBusy(true); setError(null)
    try {
      await session.account.deleteAccount()
      onDeleted()
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <Sheet onClose={onClose} label="Delete account" full scrimCloses={false}>
      <h2>Delete your account?</h2>
      <p class="sub">This can't be undone. It removes, from our server and this device:</p>
      <ul class="delete-list">
        {own.length > 0 && <li>{own.length === 1 ? 'Your private section' : `Your ${own.length} private sections`} and every note in them</li>}
        {sharedByMe.map((s) => (
          <li key={s.id}><b>"{s.name}"</b>, which you share with {people(s)}. <b>It's deleted for them too.</b></li>
        ))}
        {sharedWithMe.length > 0 && (
          <li>Your place in {sharedWithMe.map((s) => `"${s.name}"`).join(', ')}. {sharedWithMe.length === 1 ? 'It stays' : 'They stay'} with whoever shared {sharedWithMe.length === 1 ? 'it' : 'them'}, and so do the notes you added.</li>
        )}
        <li>Your email address, and your invite link stops working</li>
      </ul>
      <label class="label" for="confirm-delete">Type DELETE to confirm</label>
      <input id="confirm-delete" class="field" autocomplete="off" autocapitalize="characters" spellcheck={false}
        value={typed} onInput={(e) => setTyped(e.currentTarget.value)} />
      {error && <p class="error" role="alert">{error}</p>}
      <div class="sheet-actions">
        <button class="btn text" disabled={busy} onClick={onClose}>Cancel</button>
        <button class="btn danger-fill" disabled={busy || !confirmsDelete(typed)} onClick={() => void remove()}>
          {busy ? 'Deleting…' : 'Delete account'}
        </button>
      </div>
    </Sheet>
  )
}
