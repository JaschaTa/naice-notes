// Port of Android's data/util/Schedule.kt, ui/util/DateFormat.kt and the due-state rules on Item.
// All calendar arithmetic is in the device's local time zone, like ZoneId.systemDefault() there.
import type { Item } from './model.ts'

const DAY_MS = 86_400_000

export const isScheduled = (i: Pick<Item, 'dueAt' | 'repeatWeeks'>) => i.dueAt != null || i.repeatWeeks != null
export const isRecurring = (i: Pick<Item, 'repeatWeeks'>) => i.repeatWeeks != null
/** isDue and isWaiting are not complements: a note with no dueAt is neither. */
export const isDue = (i: Pick<Item, 'dueAt'>, now: number) => i.dueAt != null && i.dueAt <= now
export const isWaiting = (i: Pick<Item, 'dueAt'>, now: number) => i.dueAt != null && i.dueAt > now

export interface SectionCounts { open: number }

/**
 * Open notes per section at `now`. A note that came back from Later is an ordinary open note, so
 * there is no separate due count. Waiting and checked notes don't count, and a section with
 * nothing open is absent rather than present with zero.
 */
export function countsBySection(items: Pick<Item, 'sectionId' | 'isChecked' | 'dueAt'>[], now: number): Map<string, SectionCounts> {
  const counts = new Map<string, SectionCounts>()
  for (const i of items) {
    if (i.isChecked || isWaiting(i, now)) continue
    counts.set(i.sectionId, { open: (counts.get(i.sectionId)?.open ?? 0) + 1 })
  }
  return counts
}

/**
 * Open notes whose date passed after `since` and by `now`: they just came back from Later and go
 * to the top of their list. `since` is the clock this device last judged the list with, so each
 * note comes back once per device, however long the app was closed.
 */
export function cameBack<T extends Pick<Item, 'isChecked' | 'dueAt'>>(items: T[], since: number, now: number): T[] {
  return items.filter((i) => !i.isChecked && i.dueAt != null && i.dueAt > since && i.dueAt <= now)
}

/** The soonest date still in Later, for waking the screen when that note comes back. */
export function nextComeBack(items: Pick<Item, 'dueAt'>[], now: number): number | null {
  let next: number | null = null
  for (const i of items) if (i.dueAt != null && i.dueAt > now && (next == null || i.dueAt < next)) next = i.dueAt
  return next
}

/** Checked and total per section, ignoring the clock — clearing removes waiting notes too. */
export function totalsBySection(items: Pick<Item, 'sectionId' | 'isChecked'>[]): Map<string, { checked: number; total: number }> {
  const totals = new Map<string, { checked: number; total: number }>()
  for (const i of items) {
    const t = totals.get(i.sectionId) ?? { checked: 0, total: 0 }
    totals.set(i.sectionId, { checked: t.checked + (i.isChecked ? 1 : 0), total: t.total + 1 })
  }
  return totals
}

/**
 * When a repeating note is next owed: calendar weeks, not 7 × 24 h. setDate works on the local
 * calendar, so a repeat crossing a DST change keeps its wall-clock time instead of drifting an hour.
 */
export function nextDueAt(from: number, repeatWeeks: number): number {
  const d = new Date(from)
  d.setDate(d.getDate() + repeatWeeks * 7)
  return d.getTime()
}

/** Local midnight `days` days after `from` — "in 2 weeks" means that day, not that hour of it. */
export function startOfDayIn(from: number, days: number): number {
  const d = new Date(from)
  d.setDate(d.getDate() + days)
  d.setHours(0, 0, 0, 0)
  return d.getTime()
}

/** A <input type="date"> value ("2026-10-03") as local midnight. */
export function dateInputToLocalStartOfDay(value: string): number {
  const [y, m, d] = value.split('-').map(Number)
  return new Date(y, m - 1, d).getTime()
}

/** Local date of an instant as "YYYY-MM-DD", for <input type="date">. */
export function toDateInputValue(at: number): string {
  const d = new Date(at)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** Whole calendar days between the two local dates (DST days are 23 or 25 h, hence the round). */
function calendarDaysBetween(from: number, to: number): number {
  return Math.round((startOfDayIn(to, 0) - startOfDayIn(from, 0)) / DAY_MS)
}

/** "today", "tomorrow", "in 5d", "in 3w", "yesterday", "3d ago" — same rules as Android. */
export function formatDueRelative(dueAt: number, now: number): string {
  const days = calendarDaysBetween(now, dueAt)
  if (days === 0) return 'today'
  if (days === 1) return 'tomorrow'
  if (days === -1) return 'yesterday'
  if (days < -1) return `${-days}d ago`
  if (days <= 13) return `in ${days}d`
  return `in ${Math.floor(days / 7)}w`
}

/** "today", "since yesterday", "since Tue" (within the week), "since 24 Nov": how long a note has been back. */
export function formatSince(at: number, now: number, locale?: string): string {
  const days = calendarDaysBetween(at, now)
  if (days <= 0) return 'today'
  if (days === 1) return 'since yesterday'
  if (days < 7) return `since ${new Intl.DateTimeFormat(locale, { weekday: 'short' }).format(at)}`
  return `since ${new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'short' }).format(at)}`
}

/** "Thu 10 Dec": the day a note comes back, without the year the tooltip has no room for. */
export function formatDay(at: number, locale?: string): string {
  return new Intl.DateTimeFormat(locale, { weekday: 'short', day: 'numeric', month: 'short' }).format(at)
}

/** "a week", "3 weeks": a repeat interval in a sentence. */
export const formatWeeks = (n: number) => (n === 1 ? 'a week' : `${n} weeks`)

/** "Repeats weekly", "Repeats every 3 weeks". */
export const repeatLabel = (n: number) => (n === 1 ? 'Repeats weekly' : `Repeats every ${n} weeks`)

/** The due date itself; a due date has no useful time of day. */
export function formatDueDate(dueAt: number, locale?: string): string {
  return new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'short', year: 'numeric' }).format(dueAt)
}
