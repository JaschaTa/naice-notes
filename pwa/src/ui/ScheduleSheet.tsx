import { useState } from 'preact/hooks'
import { dateInputToLocalStartOfDay, formatDay, formatWeeks, startOfDayIn, toDateInputValue } from '../data/schedule.ts'
import { Sheet } from './Sheet.tsx'

export interface Schedule { dueAt: number | null; repeatWeeks: number | null }

/** "Show it": null is now (on the list), otherwise local midnight that many days out. */
const SHOW: [string, number | null][] = [['Now', null], ['Tomorrow', 1], ['In 1 week', 7], ['In 2 weeks', 14], ['In a month', 30]]
const REPEAT: [string, number | null][] = [['Never', null], ['Every week', 1], ['Every 2 weeks', 2], ['Every 4 weeks', 4]]

/**
 * When a note shows up and whether ticking it brings it back, with a sentence saying what will
 * happen. A date is a "show from" date: the note waits in Later until then, it isn't a deadline.
 * Repeats count from the day you tick the note off, every 1–52 weeks.
 */
export function ScheduleSheet({ initial, subject, canClear, onSet, onClose }: {
  initial: Schedule; subject?: string; canClear: boolean; onSet: (s: Schedule) => void; onClose: () => void
}) {
  const [now] = useState(() => Date.now())
  // A date that has passed is "Now": the note is on the list already.
  const [dueAt, setDueAt] = useState<number | null>(initial.dueAt != null && initial.dueAt > now ? initial.dueAt : null)
  const [repeat, setRepeat] = useState<number | null>(initial.repeatWeeks)
  const [custom, setCustom] = useState(() => initial.repeatWeeks != null && !REPEAT.some(([, w]) => w === initial.repeatWeeks))
  const showValue = (days: number | null) => (days == null ? null : startOfDayIn(now, days))
  const presetHit = SHOW.some(([, d]) => showValue(d) === dueAt)

  function save() {
    // Left on "Now", a note that came back keeps its old date, so it can still say how long it's been back.
    const keepPast = dueAt == null && initial.dueAt != null && initial.dueAt <= now
    onSet({ dueAt: keepPast ? initial.dueAt : dueAt, repeatWeeks: repeat })
    onClose()
  }

  const comesBack = repeat != null && <> Each time you tick it off, it goes to Later and comes back <b>{formatWeeks(repeat)}</b> later.</>
  const summary = dueAt == null
    ? (repeat == null ? <>Stays on your list.</> : <>On your list now.{comesBack}</>)
    : <>Waits in Later until <b>{formatDay(dueAt)}</b>, then comes back to the top of your list.{comesBack}</>

  return (
    <Sheet onClose={onClose} label="Schedule">
      <h2>Schedule</h2>
      {subject && <p class="sub schedule-subject">{subject}</p>}

      <div class="label">Show it</div>
      <div class="chips">
        {SHOW.map(([label, days]) => (
          <button key={label} type="button" class={showValue(days) === dueAt ? 'chip on' : 'chip'} onClick={() => setDueAt(showValue(days))}>{label}</button>
        ))}
        <label class={!presetHit ? 'chip on' : 'chip'} style={{ position: 'relative' }}>
          {!presetHit && dueAt != null ? formatDay(dueAt) : 'Pick a date…'}
          <input type="date" min={toDateInputValue(startOfDayIn(now, 1))} value={dueAt != null ? toDateInputValue(dueAt) : ''}
            onChange={(e) => {
              const v = e.currentTarget.value
              const at = v ? dateInputToLocalStartOfDay(v) : null
              // Today or earlier means "now": Later only holds what's still to come.
              setDueAt(at != null && at > now ? at : null)
            }}
            // iOS opens its native picker on tap of the (invisible) input; the label routes the tap there.
            style={{ position: 'absolute', inset: 0, opacity: 0, width: '100%', height: '100%', pointerEvents: 'auto' }} />
        </label>
      </div>

      <div class="label">Repeat</div>
      <div class="chips">
        {REPEAT.map(([label, weeks]) => (
          <button key={label} type="button" class={!custom && repeat === weeks ? 'chip on' : 'chip'}
            onClick={() => { setCustom(false); setRepeat(weeks) }}>{label}</button>
        ))}
        <button type="button" class={custom ? 'chip on' : 'chip'} onClick={() => { setCustom(true); setRepeat(repeat ?? 3) }}>Custom…</button>
      </div>
      {custom && repeat != null && (
        <div class="stepper">
          <button type="button" aria-label="Fewer weeks" disabled={repeat <= 1} onClick={() => setRepeat(Math.max(1, repeat - 1))}>−</button>
          <span>{repeat === 1 ? 'every week' : `every ${repeat} weeks`}</span>
          <button type="button" aria-label="More weeks" disabled={repeat >= 52} onClick={() => setRepeat(Math.min(52, repeat + 1))}>+</button>
        </div>
      )}

      <p class="schedule-summary">{summary}</p>

      <div class="sheet-actions">
        {canClear && <button type="button" class="btn text danger" onClick={() => { onSet({ dueAt: null, repeatWeeks: null }); onClose() }}>Remove</button>}
        <span class="grow" />
        <button type="button" class="btn text" onClick={onClose}>Cancel</button>
        <button type="button" class="btn text" onClick={save}>Save</button>
      </div>
    </Sheet>
  )
}
