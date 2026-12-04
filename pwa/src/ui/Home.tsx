import { useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks'
import type { Item, Section } from '../data/model.ts'
import type { VoiceResult } from '../data/notes.ts'
import type { VoiceChange } from '../data/voice.ts'
import { bySortKey } from '../data/model.ts'
import { countsBySection, formatDay, formatWeeks, isWaiting, nextComeBack, totalsBySection } from '../data/schedule.ts'
import { displayText, snippet } from '../data/display.ts'
import type { Session } from '../data/session.ts'
import type { SyncStatus } from '../data/sync.ts'
import { MoreVert } from './icons.tsx'
import { Composer } from './Composer.tsx'
import { ItemList, type ItemActions } from './ItemList.tsx'
import { Rail } from './Rail.tsx'
import { ScanSheet } from './ScanSheet.tsx'
import { ScheduleSheet } from './ScheduleSheet.tsx'
import { AccountSheet, DeleteAccountSheet } from './AccountSheet.tsx'
import { InstallSheet } from './InstallSheet.tsx'
import { isInstalled, isIos } from '../platform.ts'
import { ShareSheet, type SectionRole, type ShareStep } from './ShareSheet.tsx'
import { ClearSheet, MoveSheet, SectionSheet } from './SectionSheets.tsx'
import { ConfirmSheet, MenuSheet } from './Sheet.tsx'
import { Snackbar, type SnackbarMessage } from './Snackbar.tsx'
import { Tile } from './Tile.tsx'
import { applyTheme, isTheme, type Theme } from './theme.ts'
import { useLive } from './useLive.ts'
import { useNow } from './useNow.ts'
import { summarize, VoiceSheet } from './VoiceSheet.tsx'

type Open =
  | { kind: 'sectionMenu' } | { kind: 'newSection' } | { kind: 'editSection' } | { kind: 'clear' } | { kind: 'deleteSection' }
  | { kind: 'itemMenu'; item: Item } | { kind: 'timer'; item: Item } | { kind: 'showNow'; item: Item } | { kind: 'move'; item: Item } | { kind: 'account' } | { kind: 'deleteAccount' } | { kind: 'install' }
  | { kind: 'share'; step?: ShareStep } | { kind: 'scan'; file: File } | { kind: 'voice'; audio: Blob }

/** How long a new note stays marked: the CSS flash (`.row.fresh`, 0.7s) plus a little slack. */
const FRESH_MS = 1000

const pref = {
  get: (k: string) => localStorage.getItem(`naice.${k}`),
  set: (k: string, v: string | null) => (v == null ? localStorage.removeItem(`naice.${k}`) : localStorage.setItem(`naice.${k}`, v)),
}

export function Home({ session, isNew, onSignOut, onDeleted }: {
  session: Session
  /** Account made in the last day: shows the welcome card until it's dismissed. */
  isNew: boolean
  onSignOut: () => void
  /** The server deleted the account; the app wipes and signs out. */
  onDeleted: () => void
}) {
  const { store, notes, engine } = session
  const spaces = useLive(store, () => store.spaces(), [])
  const sections = useLive(store, () => notes.sections(), []) ?? []
  // Every live note, once: drives the rail badges, the header counts and the clear totals.
  const liveItems = useLive(store, async () => (await store.all('items')).filter((i) => !i.deletedAt), [])
  const allItems = liveItems ?? []
  // Wakes when the next note in Later is due back, so it comes back while the app is open.
  const now = useNow(nextComeBack(allItems, Date.now()))

  const [selected, setSelected] = useState<string | null>(() => pref.get('section'))
  const section = sections.find((s) => s.id === selected) ?? sections[0] ?? null
  const items = allItems.filter((i) => i.sectionId === section?.id).sort(bySortKey)
  const [collapsed, setCollapsed] = useState(() => pref.get('railCollapsed') === '1')
  const welcomeKey = `welcomed.${session.userId}`
  const [welcome, setWelcome] = useState(() => isNew && !pref.get(welcomeKey))
  const [open, setOpen] = useState<Open | null>(null)
  // Per device, like the rail: the phone and the laptop can want different things.
  const [theme, setTheme] = useState<Theme>(() => { const t = pref.get('theme'); return isTheme(t) ? t : 'system' })
  useLayoutEffect(() => applyTheme(theme), [theme])
  function chooseTheme(t: Theme) { setTheme(t); pref.set('theme', t === 'system' ? null : t) }
  const [snack, setSnack] = useState<SnackbarMessage | null>(null)
  const [dropTarget, setDropTarget] = useState<string | null>(null)
  const [status, setStatus] = useState<SyncStatus>({ state: 'idle', lastSyncedAt: null })
  useEffect(() => engine.onStatus(setStatus), [engine])
  // Notes this device just added glow briefly so you can see where they landed. Ids accumulate
  // and are dropped together once the newest has had its full glow, so a quick second add
  // doesn't cut the first one's short.
  const [fresh, setFresh] = useState<ReadonlySet<string>>(() => new Set())
  const markFresh = (ids: string[]) => setFresh((prev) => new Set([...prev, ...ids]))
  useEffect(() => {
    if (fresh.size === 0) return
    const t = setTimeout(() => setFresh(new Set()), FRESH_MS)
    return () => clearTimeout(t)
  }, [fresh])

  // Notes whose date passed since this device last looked go to the top of their list, with the
  // same flash as a new note. The last look is per device and account; a first run moves nothing.
  // Only on a copy pulled after `now`: the move writes whole rows, and an older copy would undo a
  // tick, delete or edit made on another device or by a member meanwhile. So it waits for a sync
  // that finished after `now` (asking for one if needed), and while offline it doesn't run at all.
  const lastLookKey = `lastLook.${session.userId}`
  useEffect(() => {
    if (liveItems === undefined) return
    const since = Number(pref.get(lastLookKey)) || null
    if (since == null) { pref.set(lastLookKey, String(now)); return }
    if (since >= now || status.state !== 'idle') return
    if (status.lastSyncedAt == null || status.lastSyncedAt < now) { void engine.sync(); return }
    pref.set(lastLookKey, String(now))
    void notes.bringBack(since, now).then((ids) => { if (ids.length > 0) markFresh(ids) })
  }, [now, liveItems === undefined, status])

  // Whether Later is open, per section and device.
  const [, setLaterBump] = useState(0)
  const laterOpen = section != null && pref.get(`laterOpen.${section.id}`) === '1'
  function toggleLater() {
    if (!section) return
    pref.set(`laterOpen.${section.id}`, laterOpen ? null : '1')
    setLaterBump((n) => n + 1)
  }

  const counts = countsBySection(allItems, now)
  const totals = totalsBySection(allItems)
  const personal = spaces?.find((s) => s.kind === 'personal')
  const spaceById = new Map((spaces ?? []).map((s) => [s.id, s]))
  /** Private, shared by me, or shared with me. An unknown space (not synced yet) counts as private. */
  const roleOf = (s: Section): SectionRole => {
    const space = spaceById.get(s.spaceId)
    if (!space || space.kind === 'personal') return 'private'
    return space.createdBy === session.userId ? 'owner' : 'member'
  }
  const sharedIds = new Set(sections.filter((s) => roleOf(s) !== 'private').map((s) => s.id))
  const role = section ? roleOf(section) : 'private'
  const close = () => setOpen(null)

  function select(id: string) { setSelected(id); pref.set('section', id) }
  function toggleRail() { const next = !collapsed; setCollapsed(next); pref.set('railCollapsed', next ? '1' : null) }
  const toast = (text: SnackbarMessage['text'], action?: SnackbarMessage['action'], duration?: number) =>
    setSnack({ id: Date.now(), text, action, duration })
  // One hidden picker for every scan entry point. iOS only opens it from inside the tap that
  // asked, so this is clicked synchronously from the button or menu handler, never from an effect.
  const photoInput = useRef<HTMLInputElement>(null)
  const pickPhoto = () => photoInput.current?.click()

  const actions: ItemActions = {
    toggle: async (item) => {
      if (item.repeatWeeks == null || item.isChecked) { void notes.toggleItem(item); return }
      // A repeating note isn't checked: it goes to Later and says when it comes back.
      const before = item.dueAt
      const next = await notes.doneForNow(item)
      if (next == null) return
      toast(<>Repeating note: back in <b>{formatWeeks(item.repeatWeeks)}</b>, on <b>{formatDay(next)}</b>.</>,
        { label: 'Undo', run: () => void notes.setSchedule(item.id, before, item.repeatWeeks) }, 6000)
    },
    editText: (item, text) => void notes.updateItem(item.id, { text }),
    delete: async (item) => {
      const removed = await notes.deleteItem(item.id)
      // Undo restores the same note, sort key and all, so it returns to where it was.
      if (removed) toast(`Deleted "${snippet(item.text || 'Item', 30)}"`, { label: 'Undo', run: () => void notes.restoreItem(removed) })
    },
    reorder: (id, before, after) => void notes.moveItem(id, before, after),
    openMenu: (item) => setOpen({ kind: 'itemMenu', item }),
    showNow: (item) => setOpen({ kind: 'showNow', item }),
    editSchedule: (item) => setOpen({ kind: 'timer', item }),
    moveTo: (item, sectionId) => void moveTo(item, sectionId),
  }

  /**
   * Drag onto the rail or "Move to section…": the note goes to the top there; you stay where you
   * are. No confirm step, but a move that changes who sees the note says so, a little longer. Between
   * two shared sections only the first message shows: new people seeing it matters more.
   */
  async function moveTo(item: Item, sectionId: string) {
    const target = sections.find((s) => s.id === sectionId)
    const source = sections.find((s) => s.id === item.sectionId)
    const moved = await notes.moveItemToSection(item.id, sectionId)
    if (!moved || !target) return
    const undo = { label: 'Undo', run: () => void notes.undoMove(moved) }
    // Short enough that the longest message below fits the snackbar (three lines) on a small phone.
    const what = `"${snippet(displayText(item), 24)}"`
    // A new id means another space, so different people see it now.
    const otherPeople = moved.to.id !== moved.from.id
    if (otherPeople && roleOf(target) !== 'private') {
      toast(<>Moved {what} to <b>{target.name}</b>. Everyone there can see it now.</>, undo, 6000)
    } else if (otherPeople && source && roleOf(source) !== 'private') {
      toast(<>Moved {what} to <b>{target.name}</b>. Gone for the others in <b>{source.name}</b>.</>, undo, 6000)
    } else {
      toast(<>Moved {what} to <b>{target.name}</b></>, undo)
    }
  }

  /** After a voice memo: show where the new notes went, and offer to take the whole thing back. */
  function voiceApplied(result: VoiceResult, changes: VoiceChange[]) {
    markFresh(result.itemIds)
    const newLists = changes.flatMap((c) => (c.kind === 'newList' ? [c.key] : []))
    const targets = new Set(changes.flatMap((c) => c.kind !== 'add' ? []
      : ['sectionId' in c.target ? c.target.sectionId : result.sectionIds[newLists.indexOf(c.target.newList)]]))
    const [only] = targets
    if (targets.size === 1 && only) select(only)
    toast(summarize(changes), { label: 'Undo', run: () => void notes.undoVoice(result) })
  }

  // Any other section, shared or not: across spaces Notes re-creates the note there.
  const moveTargets = (item: Item) => sections.filter((s) => s.id !== item.sectionId)

  return (
    <div class="app">
      <Rail sections={sections} sharedIds={sharedIds} activeId={section?.id ?? null} dropTargetId={dropTarget} counts={counts} collapsed={collapsed || sections.length === 0}
        me={session.email} onAccount={() => setOpen({ kind: 'account' })}
        onSelect={select} onAdd={() => setOpen({ kind: 'newSection' })}
        onReorder={(id, to) => {
          const rest = sections.filter((s) => s.id !== id)
          void notes.moveSection(id, rest[to - 1] ?? null, rest[to] ?? null)
        }} />

      <main class="main">
        {section ? (
          <>
            <header class="header">
              <button class="rail-toggle" onClick={toggleRail} aria-label={collapsed ? 'Show sections' : 'Hide sections'}>
                <Tile section={section} shared={role !== 'private'} />
              </button>
              <div class="header-text">
                <h1 class="header-name">{section.name}</h1>
                <div class="header-counts">
                  <span class="dot" />
                  <span>{counts.get(section.id)?.open ?? 0} open</span>
                  {status.state !== 'idle' && <span class={`sync-dot ${status.state}`} title={status.state === 'offline' ? 'Offline — changes will sync' : 'Syncing'} />}
                </div>
              </div>
              <button class="icon-btn" aria-label="Section menu" onClick={() => setOpen({ kind: 'sectionMenu' })}><MoreVert size={22} /></button>
            </header>
            <ItemList items={items} now={now} actions={actions} fresh={fresh} laterOpen={laterOpen} onToggleLater={toggleLater} onDropHover={setDropTarget} />
            {welcome && (
              <aside class="welcome" aria-label="Welcome">
                <span aria-hidden="true">👋</span>
                <p><b>Welcome to Naice Notes!</b> These two lists are examples, change or delete them.
                  {isIos() && !isInstalled() && ' To keep the app on your home screen: Safari → Share → Add to Home Screen, then sign in there once more.'}</p>
                <button class="welcome-close" aria-label="Dismiss" onClick={() => { setWelcome(false); pref.set(welcomeKey, '1') }}>✕</button>
              </aside>
            )}
            <Composer key={section.id} section={section}
              onSubmit={(text, s) => void notes.addItem(section.id, text, s).then((it) => {
                markFresh([it.id])
                if (it.dueAt != null && it.dueAt > Date.now()) toast(<>Added to Later, back on <b>{formatDay(it.dueAt)}</b>.</>)
              })} onScan={pickPhoto}
              onVoice={(audio) => setOpen({ kind: 'voice', audio })} onVoiceError={(m) => toast(m)} />
          </>
        ) : (
          <div class="empty">
            <h2>No sections yet</h2>
            <p>Create a section to start jotting things down.</p>
            <button class="btn" disabled={!personal} onClick={() => setOpen({ kind: 'newSection' })}>New section</button>
            <button class="link" style={{ marginTop: 24 }} onClick={() => setOpen({ kind: 'account' })}>Account</button>
          </div>
        )}
      </main>

      {open?.kind === 'sectionMenu' && section && (
        <MenuSheet title={section.name} onClose={close} entries={[
          { label: 'Clear…', onSelect: () => setOpen({ kind: 'clear' }) },
          { label: 'Edit section…', onSelect: () => setOpen({ kind: 'editSection' }) },
          { label: role === 'private' ? 'Share…' : 'Sharing…', onSelect: () => setOpen({ kind: 'share' }) },
          // Only the owner deletes a shared section; the other person can only leave it.
          role === 'member'
            ? { label: 'Leave section', danger: true, onSelect: () => setOpen({ kind: 'share', step: 'leave' }) }
            : { label: 'Delete section', danger: true, onSelect: () => setOpen({ kind: 'deleteSection' }) },
          { label: 'Account', onSelect: () => setOpen({ kind: 'account' }) },
        ]} />
      )}
      {open?.kind === 'newSection' && personal && (
        <SectionSheet onClose={close} onSave={async (d) => {
          select((await notes.addSection(personal.id, d.name, d.emoji)).id)
        }} />
      )}
      {open?.kind === 'editSection' && section && (
        <SectionSheet section={section} onClose={close} onSave={(d) => void notes.updateSection(section.id, d)} />
      )}
      {open?.kind === 'clear' && section && (
        <ClearSheet section={section} checked={totals.get(section.id)?.checked ?? 0} total={totals.get(section.id)?.total ?? 0}
          onClose={close} onClearChecked={() => void notes.clearChecked(section.id)} onClearAll={() => void notes.clearAll(section.id)} />
      )}
      {open?.kind === 'deleteSection' && section && (
        <ConfirmSheet title="Delete section?" confirm="Delete" onClose={close}
          message={role === 'owner'
            ? `"${section.name}" and all its items will be permanently removed, for everyone it's shared with.`
            : `"${section.name}" and all its items will be permanently removed.`}
          onConfirm={() => void notes.deleteSection(section.id)} />
      )}
      {open?.kind === 'share' && section && (
        <ShareSheet section={section} role={role} myEmail={session.email} sharing={session.sharing}
          initialStep={open.step} onDone={(m) => toast(m)} onClose={close} />
      )}
      {open?.kind === 'itemMenu' && (
        <MenuSheet onClose={close} entries={itemMenu(open.item, now, moveTargets(open.item), actions, setOpen)} />
      )}
      {open?.kind === 'timer' && (
        <ScheduleSheet initial={open.item} subject={open.item.text} canClear={open.item.dueAt != null || open.item.repeatWeeks != null}
          onClose={close} onSet={(s) => {
            const wasWaiting = isWaiting(open.item, now)
            void notes.setSchedule(open.item.id, s.dueAt, s.repeatWeeks).then(() => {
              // Out of Later by hand: to the top, as Show now does.
              if (wasWaiting && (s.dueAt == null || s.dueAt <= now)) { void notes.showNow({ ...open.item, ...s }); markFresh([open.item.id]) }
            })
            if (s.dueAt != null && s.dueAt > now && !wasWaiting) toast(<>Moved to Later, back on <b>{formatDay(s.dueAt)}</b>.</>)
          }} />
      )}
      {open?.kind === 'showNow' && (
        <ConfirmSheet title="Show now?" confirm="Show now" danger={false} onClose={close}
          message={<>
            <span class="confirm-subject">{open.item.text}</span>
            It moves to the top of your list today instead of on <b>{formatDay(open.item.dueAt!)}</b>.
            {open.item.repeatWeeks != null && <> It keeps repeating: when you tick it off, it comes back <b>{formatWeeks(open.item.repeatWeeks)}</b> later.</>}
          </>}
          onConfirm={() => { void notes.showNow(open.item); markFresh([open.item.id]) }} />
      )}
      {open?.kind === 'move' && (
        <MoveSheet item={open.item} sections={moveTargets(open.item)} sharedIds={sharedIds} onClose={close}
          onMove={(id) => void moveTo(open.item, id)} />
      )}
      {open?.kind === 'account' && (
        <AccountSheet session={session} status={status} onSignOut={onSignOut} onToast={toast} onClose={close}
          theme={theme} onTheme={chooseTheme} onInstallSteps={() => setOpen({ kind: 'install' })}
          onDelete={() => setOpen({ kind: 'deleteAccount' })} />
      )}
      {open?.kind === 'install' && <InstallSheet onClose={close} />}
      {open?.kind === 'deleteAccount' && (
        <DeleteAccountSheet session={session} sections={sections} roleOf={roleOf} onClose={close}
          onDeleted={() => { close(); onDeleted() }} />
      )}

      {open?.kind === 'scan' && (
        <ScanSheet file={open.file} sections={sections} initialSectionId={section?.id ?? null} scanner={session.scan} notes={notes}
          onPickAnother={pickPhoto} onClose={close}
          onAdded={(id, ids) => {
            const n = ids.length
            select(id)
            markFresh(ids)
            toast(`Added ${n} ${n === 1 ? 'item' : 'items'} to ${sections.find((s) => s.id === id)?.name ?? 'the section'}`)
          }} />
      )}
      {open?.kind === 'voice' && (
        <VoiceSheet audio={open.audio} sections={sections} items={allItems} currentId={section?.id ?? null} sharedIds={sharedIds}
          spaceId={personal?.id ?? null} voice={session.voice} notes={notes} onClose={close} onApplied={voiceApplied} />
      )}
      <input ref={photoInput} type="file" accept="image/*" hidden onChange={(e) => {
        const file = e.currentTarget.files?.[0]
        e.currentTarget.value = '' // so picking the same photo again still fires
        if (file) setOpen({ kind: 'scan', file })
      }} />

      <Snackbar message={snack} onDone={() => setSnack(null)} />
    </div>
  )
}

/**
 * Same entries and order as Android; deliberately no "Edit text" — tapping the text already does it.
 * A note in Later can't be ticked (it isn't on the list yet); it offers Show now instead.
 */
function itemMenu(item: Item, now: number, targets: Section[], actions: ItemActions, setOpen: (o: Open) => void) {
  const scheduled = item.dueAt != null || item.repeatWeeks != null
  const waiting = isWaiting(item, now)
  return [
    waiting
      ? { label: 'Show now…', onSelect: () => actions.showNow(item) }
      : { label: item.isChecked ? 'Mark as open' : 'Mark as done', onSelect: () => actions.toggle(item) },
    { label: scheduled ? 'Edit schedule…' : 'Schedule…', onSelect: () => setOpen({ kind: 'timer', item }) },
    ...(item.linkUrl ? [{ label: 'Open link', onSelect: () => window.open(item.linkUrl!, '_blank', 'noopener') }] : []),
    ...(targets.length > 0 ? [{ label: 'Move to section…', onSelect: () => setOpen({ kind: 'move', item }) }] : []),
    { label: 'Delete', danger: true, onSelect: () => actions.delete(item) },
  ]
}
