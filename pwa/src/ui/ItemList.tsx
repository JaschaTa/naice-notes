import type { ComponentChildren } from 'preact'
import { useEffect, useRef, useState } from 'preact/hooks'
import { displayText, linkDomain } from '../data/display.ts'
import type { Item } from '../data/model.ts'
import { formatDay, formatSince, formatWeeks, isDue, isWaiting, repeatLabel, startOfDayIn } from '../data/schedule.ts'
import { CheckCircle, ChevronRight, EventIcon, HistoryIcon, LinkIcon, MoreVert, RadioUnchecked, RepeatIcon, ShowNowIcon, Trash } from './icons.tsx'
import { SWIPE_DELETE_FRACTION, useRowGestures, type SwipeView } from './useRowGestures.ts'

export interface ItemActions {
  toggle: (item: Item) => void
  editText: (item: Item, text: string) => void
  delete: (item: Item) => void
  reorder: (id: string, before: Item | null, after: Item | null) => void
  openMenu: (item: Item) => void
  /** Ask, then bring a note from Later onto the list. */
  showNow: (item: Item) => void
  editSchedule: (item: Item) => void
  /** Dropped onto a section in the rail. */
  moveTo: (item: Item, sectionId: string) => void
}

/** How long a ticked repeating note shows its tick before it goes to Later. */
const TICK_MS = 450

/**
 * The list, then a collapsible "Later" with the notes still to come — split once, on one `now`,
 * so a row lands in exactly one place. Later is sorted by the day each note comes back; only the
 * list above it can be dragged.
 */
export function ItemList({ items, now, actions, fresh, laterOpen, onToggleLater, onDropHover }: {
  items: Item[]; now: number; actions: ItemActions; fresh: ReadonlySet<string>
  laterOpen: boolean; onToggleLater: () => void
  /** The section a dragged note is held over, for the rail to light up; null when none. */
  onDropHover: (sectionId: string | null) => void
}) {
  const active = items.filter((i) => !isWaiting(i, now))
  const waiting = items.filter((i) => isWaiting(i, now)).sort((a, b) => a.dueAt! - b.dueAt!)
  const shownWaiting = laterOpen ? waiting : []
  const { bind, drag, swipe, offsetFor } = useRowGestures({
    ids: active.map((i) => i.id),
    swipeIds: [...active, ...shownWaiting].map((i) => i.id),
    onSwipe: (id) => { const it = items.find((i) => i.id === id); if (it) actions.delete(it) },
    onReorder: (id, to) => {
      // Neighbours within the active block only, so a drag never renumbers the block below.
      const rest = active.filter((i) => i.id !== id)
      actions.reorder(id, rest[to - 1] ?? null, rest[to] ?? null)
    },
    dropTargetAt: sectionAt,
    onDrop: (id, sectionId) => { const it = items.find((i) => i.id === id); if (it) actions.moveTo(it, sectionId) },
  })
  const target = drag?.target ?? null
  useEffect(() => onDropHover(target), [target])
  const dragged = target ? items.find((i) => i.id === drag!.id) : undefined

  // Bring the newest addition into view once it has rendered — once per batch, so the list
  // doesn't jump back to it while the glow is still running. The first fresh id in rendered
  // order is the topmost of a scanned batch.
  const listRef = useRef<HTMLDivElement>(null)
  const scrolledFor = useRef<ReadonlySet<string> | null>(null)
  useEffect(() => {
    if (fresh.size === 0 || scrolledFor.current === fresh) return
    const first = [...active, ...shownWaiting].find((i) => fresh.has(i.id))
    if (!first) return
    scrolledFor.current = fresh
    const reduce = matchMedia('(prefers-reduced-motion: reduce)').matches
    listRef.current?.querySelector(`[data-id="${CSS.escape(first.id)}"]`)
      ?.scrollIntoView({ block: 'nearest', behavior: reduce ? 'auto' : 'smooth' })
  })

  const row = (item: Item) => (
    <Row key={item.id} item={item} now={now} actions={actions} bind={bind(item.id)} fresh={fresh.has(item.id)} inLater={isWaiting(item, now)}
      dy={offsetFor(item.id)} dragging={drag?.id === item.id} lifted={!!target && drag?.id === item.id} anyDragging={!!drag}
      swipe={swipe?.id === item.id ? swipe : null} />
  )

  return (
    <div class="list" ref={listRef}>
      {active.map(row)}
      {waiting.length > 0 && (
        <button class={laterOpen ? 'later-head open' : 'later-head'} aria-expanded={laterOpen} onClick={onToggleLater}>
          <ChevronRight />Later<span class="later-count">{waiting.length}</span><span class="later-rule" />
        </button>
      )}
      {shownWaiting.map(row)}
      {/* Over a section the row stays in place and this chip follows the finger: the list clips
          anything dragged out of it sideways. Fixed, so it escapes that clip. */}
      {dragged && drag && <div class="drag-chip" style={{ left: `${drag.x + 14}px`, top: `${drag.y - 20}px` }}>{displayText(dragged)}</div>}
    </div>
  )
}

/** The rail entry under a screen point: entries that take a drop carry data-drop-section. */
function sectionAt(x: number, y: number): string | null {
  for (const el of document.querySelectorAll<HTMLElement>('[data-drop-section]')) {
    const r = el.getBoundingClientRect()
    if (x >= r.left && x < r.right && y >= r.top && y < r.bottom) return el.dataset.dropSection ?? null
  }
  return null
}

function Row({ item, now, actions, bind, dy, swipe, dragging, lifted, anyDragging, fresh, inLater }: {
  item: Item; now: number; actions: ItemActions; bind: object
  dy: number; swipe: SwipeView | null; dragging: boolean; lifted: boolean; anyDragging: boolean; fresh: boolean; inLater: boolean
}) {
  const [editing, setEditing] = useState(false)
  // A ticked repeating note shows its tick for a moment before it goes to Later.
  const [ticking, setTicking] = useState(false)
  const checked = item.isChecked || ticking
  const cls = ['row', checked && 'checked', inLater && 'later', dragging && 'dragging', lifted && 'lifted', fresh && 'fresh'].filter(Boolean).join(' ')
  function tick() {
    if (item.repeatWeeks == null || item.isChecked) { actions.toggle(item); return }
    if (ticking) return
    setTicking(true)
    setTimeout(() => { setTicking(false); actions.toggle(item) }, TICK_MS)
  }
  const transform = swipe ? `translateX(${swipe.dx}px)` : dy ? `translateY(${dy}px)` : undefined
  const wrapCls = ['row-wrap', swipe && 'swiping', swipe?.phase === 'collapse' && 'collapse'].filter(Boolean).join(' ')

  return (
    // Clip only while swiping; otherwise the schedule tooltip must be able to overflow the row.
    <div class={wrapCls} data-id={item.id} style={{ zIndex: dragging ? 3 : undefined }}>
      {swipe && <SwipeBackground swipe={swipe} />}
      <div {...bind} class={cls}
        style={{ transform, transition: swipe ? SWIPE_TRANSITION[swipe.phase] : anyDragging && !dragging ? 'transform .15s' : undefined,
          borderRadius: swipe ? `${Math.min(16, Math.abs(swipe.dx) / 4)}px` : undefined }}>
        {inLater ? (
          // Not on the list yet, so nothing to tick: the only thing to do early is bring it onto the list.
          <button class="check show-now" aria-label="Show now" onClick={() => actions.showNow(item)}><ShowNowIcon /></button>
        ) : (
          <button class="check" aria-label={checked ? 'Mark as open' : 'Mark as done'}
            style={{ color: checked ? 'var(--accent)' : 'var(--outline)' }} onClick={tick}>
            {checked ? <CheckCircle /> : <RadioUnchecked />}
          </button>
        )}

        {item.linkUrl ? (
          <LinkContent item={item} />
        ) : editing ? (
          <InlineEdit text={item.text} onDone={(t) => { setEditing(false); if (t !== null) actions.editText(item, t) }} />
        ) : (
          <button class="row-text" onClick={() => setEditing(true)}>{item.text}</button>
        )}

        {!editing && !ticking && <ScheduleIcon item={item} now={now} actions={actions} />}
        {!editing && (
          <button class="more" aria-label="More" onClick={() => actions.openMenu(item)}><MoreVert /></button>
        )}
      </div>
    </div>
  )
}

// Under the finger the row follows it exactly; released, it springs back or accelerates off.
const SWIPE_TRANSITION: Record<SwipeView['phase'], string> = {
  track: 'none',
  back: 'transform .22s cubic-bezier(.2,.8,.2,1), border-radius .22s',
  out: 'transform .16s cubic-bezier(.4,0,1,1)',
  collapse: 'none',
}

/**
 * What a swiped row uncovers, Gmail-style: a trash icon at the edge it's moving away from, on a
 * neutral ground that grows the icon in as the row travels. Once releasing would delete, the ground
 * turns red and the icon pops, so the point of no return is visible before letting go.
 */
function SwipeBackground({ swipe }: { swipe: SwipeView }) {
  const width = document.querySelector('.list')?.clientWidth ?? 360
  const progress = Math.min(1, Math.abs(swipe.dx) / (width * SWIPE_DELETE_FRACTION))
  const armed = swipe.armed && swipe.phase !== 'back'
  const cls = ['swipe-bg', swipe.dir > 0 && 'left', armed && 'armed'].filter(Boolean).join(' ')
  return (
    <div class={cls} aria-hidden="true">
      <span class="swipe-icon" style={armed ? undefined : { opacity: 0.4 + 0.6 * progress, transform: `scale(${0.7 + 0.3 * progress})` }}>
        <Trash />
      </span>
    </div>
  )
}

/** Enter or blur commits the trimmed text; empty or unchanged reverts. */
function InlineEdit({ text, onDone }: { text: string; onDone: (text: string | null) => void }) {
  const ref = useRef<HTMLInputElement>(null)
  const done = useRef(false)
  useEffect(() => { ref.current?.focus(); ref.current?.setSelectionRange(text.length, text.length) }, [])
  const finish = (value: string | null) => {
    if (done.current) return
    done.current = true
    const t = value?.trim()
    onDone(t && t !== text ? t : null)
  }
  return (
    <input ref={ref} class="row-edit" defaultValue={text} enterKeyHint="done"
      onKeyDown={(e) => {
        if (e.key === 'Enter') finish(e.currentTarget.value)
        if (e.key === 'Escape') finish(null)
      }}
      onBlur={(e) => finish(e.currentTarget.value)} />
  )
}

/** A link row has no edit mode: tapping opens the page, the only thing to do with a URL. */
function LinkContent({ item }: { item: Item }) {
  const [imgFailed, setImgFailed] = useState(false)
  return (
    <a class="link-row" href={item.linkUrl!} target="_blank" rel="noopener noreferrer">
      <span class="thumb">
        <LinkIcon />
        {item.linkImageUrl && !imgFailed && <img src={item.linkImageUrl} alt="" loading="lazy" referrerpolicy="no-referrer" onError={() => setImgFailed(true)} />}
      </span>
      <span class="link-text">
        <div class="link-title">{displayText(item)}</div>
        {linkDomain(item) && <div class="link-domain">{linkDomain(item)}</div>}
      </span>
    </a>
  )
}

/**
 * At most one small icon per row: ↻ if ticking brings the note back, a calendar while a one-off
 * waits in Later, a history clock once it has come back. Tapping shows in words what that means,
 * and always the same one action.
 */
function ScheduleIcon({ item, now, actions }: { item: Item; now: number; actions: ItemActions }) {
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLSpanElement>(null)
  useEffect(() => {
    if (!open) return
    const close = (e: Event) => { if (!ref.current?.contains(e.target as Node)) setOpen(false) }
    document.addEventListener('pointerdown', close)
    // A tooltip left behind by a scroll would point at the wrong row.
    const list = ref.current?.closest('.list')
    const onScroll = () => setOpen(false)
    list?.addEventListener('scroll', onScroll)
    return () => { document.removeEventListener('pointerdown', close); list?.removeEventListener('scroll', onScroll) }
  }, [open])

  const waiting = isWaiting(item, now)
  const cameBack = !waiting && !item.isChecked && isDue(item, now)
  if (item.repeatWeeks == null && !waiting && !cameBack) return null
  const icon = item.repeatWeeks != null ? <RepeatIcon /> : waiting ? <EventIcon /> : <HistoryIcon />
  const { title, lines } = describe(item, now)
  // Near the top of the screen there's no room above the icon.
  const below = open && (ref.current?.getBoundingClientRect().top ?? 999) < 200

  return (
    <span ref={ref} class="sched">
      <button class={open ? 'sched-btn on' : 'sched-btn'} aria-label={title} aria-expanded={open} onClick={() => setOpen(!open)}>{icon}</button>
      {open && (
        <div class={below ? 'tooltip below' : 'tooltip'} role="tooltip">
          <div class="tooltip-title">{title}</div>
          {lines.map((l, n) => <div key={n} class="tooltip-body">{l}</div>)}
          <button class="btn text" onClick={() => { setOpen(false); actions.editSchedule(item) }}>Edit schedule…</button>
        </div>
      )}
    </span>
  )
}

function describe(item: Item, now: number): { title: string; lines: ComponentChildren[] } {
  const repeat = item.repeatWeeks
  if (isWaiting(item, now)) {
    const days = Math.round((startOfDayIn(item.dueAt!, 0) - startOfDayIn(now, 0)) / 86_400_000)
    const when = days === 1 ? 'tomorrow' : `in ${days} days`
    if (repeat != null) return { title: repeatLabel(repeat), lines: [<>Back on <b>{formatDay(item.dueAt!)}</b> ({when}), at the top of your list.</>] }
    return days === 1
      ? { title: 'Back tomorrow', lines: ['At the top of your list.'] }
      : { title: `Back on ${formatDay(item.dueAt!)}`, lines: [`In ${days} days, at the top of your list.`] }
  }
  const back = item.dueAt != null && !item.isChecked ? formatSince(item.dueAt, now) : null
  if (repeat == null) return { title: `Back on your list ${back}`, lines: [] }
  const lines: ComponentChildren[] = []
  if (back) lines.push(back === 'today' ? 'Due today.' : `Due ${back}.`)
  lines.push(<>Once you tick it off, it's due again in <b>{formatWeeks(repeat)}</b>.</>)
  return { title: repeatLabel(repeat), lines }
}
