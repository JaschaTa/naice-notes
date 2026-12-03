import type { ComponentChildren } from 'preact'
import { useEffect, useRef, useState } from 'preact/hooks'

/** A drag this far down (of the sheet's height), or a flick, closes or collapses it. */
const CLOSE_FRACTION = 0.25
const EXPAND_PX = 60
const FLICK_PX_PER_MS = 0.5
const SETTLE_MS = 200
/** Less travel than this on the body was a tap: its click still goes through. */
const TAP_SLOP_PX = 8

/**
 * A bottom sheet — the iOS-native stand-in for Android's dialogs and dropdown menus, and within
 * thumb reach. Tapping the scrim closes it, unless `scrimCloses` is false: for a sheet holding
 * work that a stray tap above it shouldn't throw away. Escape always closes, it's deliberate.
 *
 * Dragging works like iOS's and Android's: up opens the sheet to full height, down closes it (from
 * full height, down first goes back to normal, unless the sheet opened at full height: a page
 * closes in one go). Dragging down closes even when the scrim doesn't, because a drag is as
 * deliberate as Escape. The grip always takes the drag, the body too, as long as it isn't a
 * scroll: down only while the body is scrolled to the top, up only while the sheet isn't at full
 * height yet. Anything else scrolls, as do sideways moves, and fields keep their own gestures.
 *
 * Touch events, not pointer events, for the reason in useRowGestures.ts. iOS also ignores a
 * cancel once its own scroll has begun, so the body decides on the very first move.
 */
export function Sheet({ onClose, children, label, scrimCloses = true, full = false }: {
  onClose: () => void; children: ComponentChildren; label?: string; scrimCloses?: boolean
  /** Open at full height (a page rather than a dialog); dragging down closes it. */
  full?: boolean
}) {
  const ref = useRef<HTMLDivElement>(null)
  const bodyRef = useRef<HTMLDivElement>(null)
  const [expanded, setExpanded] = useState(full)
  /** The drag in progress; `v` is the speed of the latest movement (px/ms, + is down), for flicks. */
  const drag = useRef<{ y0: number; h0: number; dy: number; lastY: number; lastT: number; v: number } | null>(null)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onClose])

  function start(y: number) {
    const el = ref.current
    if (!el) return
    drag.current = { y0: y, h0: el.getBoundingClientRect().height, dy: 0, lastY: y, lastT: Date.now(), v: 0 }
    el.style.transition = 'none'
    el.style.animation = 'none'
  }

  function move(y: number) {
    const d = drag.current
    const el = ref.current
    if (!d || !el) return
    d.dy = y - d.y0
    const now = Date.now()
    if (now > d.lastT) { d.v = (y - d.lastY) / (now - d.lastT); d.lastY = y; d.lastT = now }
    if (d.dy > 0) {
      el.style.transform = `translateY(${d.dy}px)`
      el.style.height = ''
    } else if (!expanded) {
      // Upwards the sheet grows under the finger, up to the full height it would open to.
      const max = (el.parentElement?.clientHeight ?? window.innerHeight) - topGap()
      el.style.transform = ''
      el.style.maxHeight = 'none'
      el.style.height = `${Math.min(max, d.h0 - d.dy)}px`
    }
  }

  function end() {
    const d = drag.current
    const el = ref.current
    drag.current = null
    if (!d || !el) return
    // A finger that stopped before lifting isn't flicking.
    const speed = Date.now() - d.lastT < 100 ? d.v : 0
    el.style.transition = `transform ${SETTLE_MS}ms ease, height ${SETTLE_MS}ms ease`
    const down = d.dy > d.h0 * CLOSE_FRACTION || speed > FLICK_PX_PER_MS
    const up = -d.dy > EXPAND_PX || speed < -FLICK_PX_PER_MS
    if (d.dy > 0 && down && (!expanded || full)) {
      el.style.transform = 'translateY(100%)'
      setTimeout(onClose, SETTLE_MS)
      return
    }
    el.style.transform = ''
    if (d.dy > 0 && down) setExpanded(false)
    else if (d.dy < 0 && up) setExpanded(true)
    // Hand the height back to the classes (normal or expanded); the transition settles it.
    el.style.height = ''
    el.style.maxHeight = ''
  }

  /** A touch on the body: undecided until its first move, then the sheet's drag or a scroll. */
  const touch = useRef<{ x: number; y: number; mode: 'pending' | 'sheet' | 'scroll' } | null>(null)

  function bodyStart(e: TouchEvent) {
    const t = e.touches[0]
    const field = (e.target as Element).closest('input, textarea, select, [contenteditable]')
    touch.current = e.touches.length === 1 && !field ? { x: t.clientX, y: t.clientY, mode: 'pending' } : null
  }

  function bodyMove(e: TouchEvent) {
    const tc = touch.current
    const body = bodyRef.current
    if (!tc || !body) return
    const t = e.touches[0]
    if (tc.mode === 'pending') {
      const dx = t.clientX - tc.x
      const dy = t.clientY - tc.y
      if (!dx && !dy) return
      const vertical = Math.abs(dy) > Math.abs(dx)
      tc.mode = vertical && ((dy > 0 && body.scrollTop <= 0) || (dy < 0 && !expanded)) ? 'sheet' : 'scroll'
      if (tc.mode === 'sheet') start(tc.y)
    }
    if (tc.mode === 'sheet') { e.preventDefault(); move(t.clientY) }
  }

  function bodyEnd(e: TouchEvent) {
    const tc = touch.current
    touch.current = null
    if (tc?.mode !== 'sheet') return
    // A real drag mustn't also click the button it started on; a tap that wobbled still does.
    if (Math.abs(drag.current?.dy ?? 0) >= TAP_SLOP_PX) e.preventDefault()
    end()
  }

  function mouseDown(e: MouseEvent) {
    if (e.button !== 0) return
    e.preventDefault()
    start(e.clientY)
    const onMove = (m: MouseEvent) => move(m.clientY)
    const onUp = () => { window.removeEventListener('mousemove', onMove); window.removeEventListener('mouseup', onUp); end() }
    window.addEventListener('mousemove', onMove)
    window.addEventListener('mouseup', onUp)
  }

  return (
    <div class="scrim" onClick={(e) => { if (scrimCloses && e.target === e.currentTarget) onClose() }}>
      <div ref={ref} class={expanded ? 'sheet expanded' : 'sheet'} role="dialog" aria-modal="true" aria-label={label}>
        <div class="sheet-handle" aria-hidden="true"
          onTouchStart={(e) => { e.preventDefault(); start(e.touches[0].clientY) }}
          onTouchMove={(e) => { e.preventDefault(); move(e.touches[0].clientY) }}
          onTouchEnd={(e) => { e.preventDefault(); end() }}
          onTouchCancel={() => end()}
          onMouseDown={mouseDown}>
          <div class="sheet-grip" />
        </div>
        <div ref={bodyRef} class="sheet-body" onTouchStart={bodyStart} onTouchMove={bodyMove}
          onTouchEnd={bodyEnd} onTouchCancel={() => { if (touch.current?.mode === 'sheet') end(); touch.current = null }}>
          {children}
        </div>
      </div>
    </div>
  )
}

/** Room left above a full-height sheet: the status bar plus a strip of the screen behind. */
function topGap(): number {
  const probe = document.createElement('div')
  probe.style.cssText = 'position:fixed;top:0;height:env(safe-area-inset-top);visibility:hidden'
  document.body.append(probe)
  const inset = probe.getBoundingClientRect().height
  probe.remove()
  return inset + 12
}

export interface MenuEntry { label: string; onSelect: () => void; danger?: boolean }

export function MenuSheet({ title, entries, onClose }: { title?: string; entries: MenuEntry[]; onClose: () => void }) {
  return (
    <Sheet onClose={onClose} label={title}>
      {title && <p class="sub">{title}</p>}
      {entries.map((e) => (
        <button key={e.label} class={e.danger ? 'menu-item danger' : 'menu-item'} onClick={() => { onClose(); e.onSelect() }}>
          {e.label}
        </button>
      ))}
    </Sheet>
  )
}

export function ConfirmSheet({ title, message, confirm, onConfirm, onClose, danger = true }: {
  title: string; message: ComponentChildren; confirm: string; onConfirm: () => void; onClose: () => void
  /** Red for something you can't take back; false for a plain yes. */
  danger?: boolean
}) {
  return (
    <Sheet onClose={onClose} label={title}>
      <h2>{title}</h2>
      <p class="sub">{message}</p>
      <div class="sheet-actions">
        <button class="btn text" onClick={onClose}>Cancel</button>
        <button class={danger ? 'btn text danger' : 'btn text'} onClick={() => { onClose(); onConfirm() }}>{confirm}</button>
      </div>
    </Sheet>
  )
}
