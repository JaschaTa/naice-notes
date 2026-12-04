import type { Section } from '../data/model.ts'
import type { SectionCounts } from '../data/schedule.ts'
import { Tile } from './Tile.tsx'
import { useRowGestures } from './useRowGestures.ts'

/** A quiet sidebar in the app's own neutrals, set off from the list by a hairline like the header's. */
export function Rail({ sections, sharedIds, activeId, dropTargetId, counts, collapsed, me, onSelect, onAdd, onReorder, onAccount }: {
  sections: Section[]
  /** Sections someone else can see too; their tiles carry a marker. */
  sharedIds: Set<string>
  activeId: string | null
  /** The section a dragged note is held over. */
  dropTargetId: string | null
  counts: Map<string, SectionCounts>
  collapsed: boolean
  onSelect: (id: string) => void
  onAdd: () => void
  onReorder: (id: string, to: number) => void
  /** The signed-in email; its first letter marks the Account button at the foot of the rail. */
  me: string
  onAccount: () => void
}) {
  const { bind, drag, offsetFor } = useRowGestures({
    ids: sections.map((s) => s.id),
    onReorder: (id, to) => onReorder(id, to),
  })

  return (
    <nav class={collapsed ? 'rail collapsed' : 'rail'} aria-label="Sections" aria-hidden={collapsed}>
      {sections.map((s) => {
        const active = s.id === activeId
        const c = counts.get(s.id)
        const dy = offsetFor(s.id)
        const cls = ['rail-entry', drag?.id === s.id && 'dragging', dropTargetId === s.id && 'drop-target'].filter(Boolean).join(' ')
        return (
          // Every other section takes a note dragged out of the list (ItemList's sectionAt).
          <button key={s.id} {...bind(s.id)} data-drop-section={active ? undefined : s.id} class={cls}
            style={{ transform: dy ? `translateY(${dy}px)` : undefined, transition: drag && drag.id !== s.id ? 'transform .15s' : undefined }}
            onClick={() => onSelect(s.id)} aria-current={active ? 'page' : undefined} aria-label={sharedIds.has(s.id) ? `${s.name} (shared)` : s.name}>
            {active && <span class="rail-indicator" />}
            <Tile section={s} active={active} shared={sharedIds.has(s.id)} />
            {c && c.open > 0 && (
              <span class="badge">
                <span>{c.open > 99 ? '99+' : c.open}</span>
              </span>
            )}
            <span class={active ? 'rail-name active' : 'rail-name'}>{s.name}</span>
          </button>
        )
      })}
      <div class="rail-add">
        <button class="tile" onClick={onAdd} aria-label="New section">+</button>
      </div>
      <button class="rail-me" onClick={onAccount} aria-label="Account">
        <span class="avatar" aria-hidden="true">{initial(me)}</span>
        <span class="rail-name active">You</span>
      </button>
    </nav>
  )
}

/** First letter of the address, the usual avatar for an account without a picture. */
export function initial(email: string): string {
  return (Array.from(email.trim())[0] ?? '?').toUpperCase()
}
