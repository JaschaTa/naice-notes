package com.jt.naicenotes.data.util

import com.jt.naicenotes.data.db.SectionItemBucket
import com.jt.naicenotes.data.db.keyBefore
import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.sync.FractionalIndex
import java.time.Instant
import java.time.ZoneId

/**
 * Open notes in a section. A note that came back from Later is an ordinary open note, so there
 * is no separate due count (PWA 1.12: a date is a "show from" date, not a deadline).
 */
data class SectionCounts(val open: Int)

/** What the clear dialog needs to name its two options. */
data class SectionTotals(val checked: Int, val total: Int)

/**
 * Folds the item buckets into per-section open counts at [now].
 *
 * The query can't do this itself: it would need `now` as a parameter, and a Room Flow built
 * with a bound argument keeps returning results for the value it was created with. Grouping
 * on `dueAt` instead keeps the aggregate time-independent, and the clock is applied here.
 *
 * A section with nothing open — because it's empty, all done, or all still waiting — is absent
 * from the result rather than present with zero, which is what the badge already expects.
 */
fun countsBySection(buckets: List<SectionItemBucket>, now: Long): Map<Long, SectionCounts> {
    val counts = mutableMapOf<Long, SectionCounts>()
    buckets.forEach { bucket ->
        if (bucket.isChecked) return@forEach
        val dueAt = bucket.dueAt
        if (dueAt != null && dueAt > now) return@forEach
        val current = counts[bucket.sectionId] ?: SectionCounts(open = 0)
        counts[bucket.sectionId] = SectionCounts(open = current.open + bucket.count)
    }
    return counts
}

/**
 * Checked and overall note counts per section. Unlike [countsBySection] this ignores the clock
 * entirely — clearing a section removes what's stored, whether or not it's come due yet.
 */
fun totalsBySection(buckets: List<SectionItemBucket>): Map<Long, SectionTotals> {
    val totals = mutableMapOf<Long, SectionTotals>()
    buckets.forEach { bucket ->
        val current = totals[bucket.sectionId] ?: SectionTotals(checked = 0, total = 0)
        totals[bucket.sectionId] = SectionTotals(
            checked = current.checked + if (bucket.isChecked) bucket.count else 0,
            total = current.total + bucket.count,
        )
    }
    return totals
}

/**
 * When a repeating note is next owed, counted in calendar weeks from [from].
 *
 * Deliberately not `weeks * 7 * 24 * 60 * 60 * 1000`: across a DST boundary that lands an
 * hour off, and a fortnightly chore drifts an hour twice a year until it crosses midnight
 * and lands on the wrong day.
 */
fun nextDueAt(from: Long, repeatWeeks: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(from)
        .atZone(zone)
        .plusWeeks(repeatWeeks.toLong())
        .toInstant()
        .toEpochMilli()

/**
 * Reinterprets a `DatePicker` selection as local midnight.
 *
 * The picker reports the chosen day as UTC midnight, so east of Greenwich the raw value is
 * the evening before — the note would come due a day early.
 */
fun utcDateToLocalStartOfDay(utcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(utcMillis)
        .atZone(ZoneId.of("UTC"))
        .toLocalDate()
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

/**
 * Midnight [days] days after [from], for the composer's quick picks — "in 2 weeks" means that
 * day, not that hour of it, so a note set at 23:50 doesn't come due late the following evening.
 */
fun startOfDayIn(from: Long, days: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(from)
        .atZone(zone)
        .plusDays(days)
        .toLocalDate()
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

// ── Coming back from Later (ports of cameBack / nextComeBack / Notes.bringBack in the PWA) ──

/**
 * Open notes whose date passed after [since] and by [now]: they just came back from Later and go
 * to the top of their list. [since] is the clock this phone last judged the list with, so each
 * note comes back once per phone, however long the app was closed.
 */
fun cameBack(items: List<Item>, since: Long, now: Long): List<Item> =
    items.filter { !it.isChecked && it.dueAt != null && it.dueAt > since && it.dueAt <= now }

/** The soonest date still in Later, for waking the screen when that note comes back. */
fun nextComeBack(items: List<Item>, now: Long): Long? =
    items.mapNotNull { it.dueAt }.filter { it > now }.minOrNull()

/**
 * The new sort keys for the notes that came back: above everything else in their section, the
 * most recent first; nothing else moves. [live] is every note, in list order (`ITEM_ORDER`).
 */
fun comeBackKeys(live: List<Item>, since: Long, now: Long): List<Pair<Long, String>> {
    val back = cameBack(live, since, now).sortedByDescending { it.dueAt }
    if (back.isEmpty()) return emptyList()
    val ids = back.mapTo(mutableSetOf()) { it.id }
    return back.groupBy { it.sectionId }.flatMap { (sectionId, moving) ->
        val first = live.firstOrNull { it.sectionId == sectionId && it.id !in ids }?.sortKey
        val keys = FractionalIndex.nKeysBetween(null, first?.takeIf(FractionalIndex::isValid), moving.size)
        moving.mapIndexed { n, item -> item.id to keys[n] }
    }
}

/** "Show now": a key above every other note of the section ([sectionItems] in list order). */
fun showNowKey(sectionItems: List<Item>, id: Long): String =
    keyBefore(sectionItems.firstOrNull { it.id != id }?.sortKey)
