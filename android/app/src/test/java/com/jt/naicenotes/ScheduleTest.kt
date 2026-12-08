package com.jt.naicenotes

import com.jt.naicenotes.data.db.SectionItemBucket
import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.sync.FractionalIndex
import com.jt.naicenotes.data.util.cameBack
import com.jt.naicenotes.data.util.comeBackKeys
import com.jt.naicenotes.data.util.countsBySection
import com.jt.naicenotes.data.util.nextComeBack
import com.jt.naicenotes.data.util.showNowKey
import com.jt.naicenotes.ui.util.formatDay
import com.jt.naicenotes.ui.util.formatSince
import com.jt.naicenotes.data.util.nextDueAt
import com.jt.naicenotes.data.util.totalsBySection
import com.jt.naicenotes.data.util.startOfDayIn
import com.jt.naicenotes.data.util.utcDateToLocalStartOfDay
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The schedule's arithmetic and the counts fold. Both are places where being quietly wrong
 * looks exactly like being right: a badge off by one reads as a miscount, and a repeat that
 * drifts an hour only becomes visible months later when it lands on the wrong day.
 */
class ScheduleTest {

    private val berlin = ZoneId.of("Europe/Berlin")

    private fun item(dueAt: Long? = null, repeatWeeks: Int? = null) =
        Item(id = 1, sectionId = 1, text = "t", position = 0, dueAt = dueAt, repeatWeeks = repeatWeeks)

    // ---- Item state ----

    @Test
    fun `an unscheduled item is neither due nor waiting`() {
        val plain = item()
        assertFalse(plain.isDue(NOW))
        assertFalse(plain.isWaiting(NOW))
        assertFalse(plain.isScheduled)
    }

    @Test
    fun `a due date exactly now counts as due, not waiting`() {
        val edge = item(dueAt = NOW)
        assertTrue(edge.isDue(NOW))
        assertFalse(edge.isWaiting(NOW))
    }

    @Test
    fun `a repeat with no due date is scheduled but not waiting`() {
        val recurring = item(repeatWeeks = 2)
        assertTrue(recurring.isScheduled)
        assertTrue(recurring.isRecurring)
        assertFalse(recurring.isWaiting(NOW))
    }

    // ---- countsBySection ----

    @Test
    fun `a note that came back counts as open like any other`() {
        val counts = countsBySection(
            listOf(
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = null, count = 3),
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = NOW - 1, count = 2),
            ),
            now = NOW,
        )
        assertEquals(5, counts.getValue(1).open)
    }

    @Test
    fun `waiting items don't count`() {
        val counts = countsBySection(
            listOf(
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = null, count = 1),
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = NOW + 1, count = 4),
            ),
            now = NOW,
        )
        assertEquals(1, counts.getValue(1).open)
    }

    @Test
    fun `a section with nothing but waiting items is absent rather than zero`() {
        val counts = countsBySection(
            listOf(SectionItemBucket(sectionId = 7, isChecked = false, dueAt = NOW + 1, count = 2)),
            now = NOW,
        )
        assertNull(counts[7])
    }

    @Test
    fun `checked items don't count`() {
        val counts = countsBySection(
            listOf(
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = null, count = 2),
                SectionItemBucket(sectionId = 1, isChecked = true, dueAt = null, count = 5),
                SectionItemBucket(sectionId = 1, isChecked = true, dueAt = NOW - 1, count = 3),
            ),
            now = NOW,
        )
        assertEquals(2, counts.getValue(1).open)
    }

    // ---- totalsBySection ----

    @Test
    fun `clear totals ignore the clock and count everything stored`() {
        val totals = totalsBySection(
            listOf(
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = null, count = 2),
                SectionItemBucket(sectionId = 1, isChecked = true, dueAt = null, count = 5),
                // Still waiting, so invisible in the list — but clearing the section removes it.
                SectionItemBucket(sectionId = 1, isChecked = false, dueAt = NOW + 1, count = 3),
            ),
        )
        assertEquals(5, totals.getValue(1).checked)
        assertEquals(10, totals.getValue(1).total)
    }

    // ---- Coming back from Later (PWA schedule.test.ts "coming back from Later") ----

    private fun at(dueAt: Long?, isChecked: Boolean = false, id: Long = 1, sectionId: Long = 1, sortKey: String = "a0") =
        Item(id = id, sectionId = sectionId, text = "t$id", position = 0, dueAt = dueAt, isChecked = isChecked, sortKey = sortKey)

    @Test
    fun `only notes whose date passed since the last look come back`() {
        val items = listOf(at(NOW - 10, id = 1), at(NOW - 5, id = 2), at(NOW, id = 3), at(NOW + 1, id = 4), at(null, id = 5))
        assertEquals(listOf(2L, 3L), cameBack(items, since = NOW - 6, now = NOW).map { it.id })
    }

    @Test
    fun `a ticked note stays where it is`() {
        assertTrue(cameBack(listOf(at(NOW - 1, isChecked = true)), since = NOW - 6, now = NOW).isEmpty())
    }

    @Test
    fun `the screen wakes for the soonest note still waiting`() {
        assertEquals(NOW + 3, nextComeBack(listOf(at(NOW + 9), at(NOW - 1), at(NOW + 3), at(null)), NOW))
        assertNull(nextComeBack(listOf(at(NOW - 1)), NOW))
    }

    /**
     * PWA sync.test.ts: "notes that came back go above everything else, most recent first;
     * others stay put" — here on the keys the repository writes.
     */
    @Test
    fun `notes that came back go above everything else, most recent first, and nothing else moves`() {
        val live = listOf(
            at(null, id = 1, sortKey = "a0"), // plain
            at(900, id = 2, sortKey = "a1"), // still waiting
            at(100, id = 3, sortKey = "a2"), // came back earlier
            at(300, id = 4, sortKey = "a3"), // back 1
            at(400, id = 5, sortKey = "a4"), // back 2
        )
        val keys = comeBackKeys(live, since = 200, now = 500).toMap()
        assertEquals(setOf(4L, 5L), keys.keys)
        val order = live.map { it.id to (keys[it.id] ?: it.sortKey) }.sortedBy { it.second }.map { it.first }
        assertEquals(listOf(5L, 4L, 1L, 2L, 3L), order)
    }

    @Test
    fun `coming back is per section`() {
        val live = listOf(at(null, id = 1, sectionId = 1, sortKey = "a0"), at(300, id = 2, sectionId = 2, sortKey = "a5"))
        val key = comeBackKeys(live, since = 200, now = 500).single()
        assertEquals(2L, key.first)
        // Section 2 has nothing else, so any key will do; section 1's note doesn't count.
        assertTrue(FractionalIndex.isValid(key.second))
    }

    @Test
    fun `show now puts the note above every other one of its section`() {
        val section = listOf(at(null, id = 1, sortKey = "a0"), at(NOW + 1, id = 2, sortKey = "a1"))
        assertTrue(showNowKey(section, id = 2) < "a0")
        // Already first: still above the next one, not above itself.
        assertTrue(showNowKey(section, id = 1) < "a1")
    }

    // ---- formatSince (PWA schedule.test.ts) ----

    @Test
    fun `formatSince counts calendar days and names the weekday within the week`() {
        val now = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli() // Thu, Berlin
        assertEquals(
            listOf("today", "since yesterday", "since Tue", "since Fri"),
            listOf(0, 1, 2, 6).map { formatSince(now - it * DAY, now, berlin, Locale.UK) },
        )
    }

    @Test
    fun `formatSince shows the date for a week or more`() {
        val now = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()
        assertEquals("since 24 Nov", formatSince(now - 9 * DAY, now, berlin, Locale.UK))
    }

    @Test
    fun `just after midnight, last night is yesterday`() {
        assertEquals(
            "since yesterday",
            formatSince(
                Instant.parse("2026-12-02T22:30:00Z").toEpochMilli(),
                Instant.parse("2026-12-02T23:10:00Z").toEpochMilli(),
                berlin,
                Locale.UK,
            ),
        )
    }

    @Test
    fun `formatDay is the weekday, day and month`() {
        assertEquals("Thu 10 Dec", formatDay(Instant.parse("2026-12-10T09:00:00Z").toEpochMilli(), berlin, Locale.UK))
    }

    // ---- nextDueAt ----

    @Test
    fun `a repeat crossing the DST boundary keeps its wall-clock time`() {
        // 2026-10-20 09:00 Berlin, +2 weeks lands on 2026-11-03, after the clocks go back.
        val start = Instant.parse("2026-10-20T07:00:00Z").toEpochMilli()
        val next = nextDueAt(start, repeatWeeks = 2, zone = berlin)
        val local = Instant.ofEpochMilli(next).atZone(berlin)
        assertEquals("2026-11-03T09:00", local.toLocalDateTime().toString())
        // Plain millisecond arithmetic would land an hour out.
        assertTrue(next != start + 2 * 7 * 24 * 60 * 60 * 1000L)
    }

    // ---- start of day ----

    @Test
    fun `a quick pick lands on midnight of the target day, not the current time of day`() {
        val lateEvening = Instant.parse("2026-09-19T21:40:00Z").toEpochMilli()
        val inTwoWeeks = startOfDayIn(lateEvening, days = 14, zone = berlin)
        val local = Instant.ofEpochMilli(inTwoWeeks).atZone(berlin)
        assertEquals("2026-10-03T00:00", local.toLocalDateTime().toString())
    }

    @Test
    fun `a picked date is read as local midnight, not UTC midnight`() {
        // The picker reports UTC midnight; east of Greenwich the raw value is the evening
        // before, which would make the note come due a day early.
        val utcMidnight = Instant.parse("2026-10-03T00:00:00Z").toEpochMilli()
        val local = Instant.ofEpochMilli(utcDateToLocalStartOfDay(utcMidnight, berlin))
            .atZone(berlin)
        assertEquals("2026-10-03T00:00", local.toLocalDateTime().toString())
    }

    private companion object {
        /** 2026-09-19 12:00 UTC. */
        const val NOW = 1789819200000L
        const val DAY = 86_400_000L
    }
}
