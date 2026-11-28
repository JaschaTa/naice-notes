package com.jt.naicenotes

import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.util.nextDueAt
import com.jt.naicenotes.data.util.startOfDayIn
import com.jt.naicenotes.data.voice.VoiceChange
import com.jt.naicenotes.data.voice.VoiceTarget
import com.jt.naicenotes.data.voice.WireAdd
import com.jt.naicenotes.data.voice.WireContext
import com.jt.naicenotes.data.voice.WireItem
import com.jt.naicenotes.data.voice.WireList
import com.jt.naicenotes.data.voice.WireNewList
import com.jt.naicenotes.data.voice.WireProposal
import com.jt.naicenotes.data.voice.WireSchedule
import com.jt.naicenotes.data.voice.buildContext
import com.jt.naicenotes.data.voice.resolveProposal
import com.jt.naicenotes.data.voice.summarize
import com.jt.naicenotes.data.voice.toDateInputValue
import com.jt.naicenotes.ui.theme.BRAND_COLOR
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * The voice-notes proposal logic, against the same cases as the PWA's `voice.test.ts`: what goes
 * to the function (refs, order, dates) and how its answer maps back to rows. Zone is pinned to
 * Berlin, as the PWA's test run is.
 */
class VoiceTest {

    private val zone = ZoneId.of("Europe/Berlin")

    /** Friday 27 Nov 2026, 15:30 local. */
    private val now = LocalDateTime.of(2026, 11, 27, 15, 30).atZone(zone).toInstant().toEpochMilli()

    private fun midnight(y: Int, m: Int, d: Int) =
        LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli()

    private val shop = Section(id = 1, name = "Einkauf", color = BRAND_COLOR, emoji = "🛒", sortKey = "a0", createdAt = 1)
    private val todo = Section(id = 2, name = "To-do", color = BRAND_COLOR, sortKey = "a1", createdAt = 1)
    private val claude = Section(id = 3, name = "Claude", color = BRAND_COLOR, sortKey = "a2", createdAt = 1, remoteKind = Section.REMOTE_KIND_CLAUDE)
    private val bread = Item(id = 10, sectionId = 1, text = "Brot", sortKey = "a1", createdAt = 1)
    private val milk = Item(id = 11, sectionId = 1, text = "Milch", isChecked = true, sortKey = "a0", createdAt = 1)
    private val link = Item(
        id = 12, sectionId = 1, text = "https://example.com/x", sortKey = "a2", createdAt = 1,
        linkUrl = "https://example.com/x", linkTitle = "Mozzarella 125 g",
    )
    private val sheets = Item(
        id = 13, sectionId = 2, text = "Bettwäsche", sortKey = "a0", createdAt = 1,
        dueAt = startOfDayIn(now, 3, zone), repeatWeeks = 2,
    )
    private val sent = Item(id = 14, sectionId = 3, text = "Ask about the report", sortKey = "a0", createdAt = 1)

    // Out of rail order on purpose, as a stored list might be.
    private val sections = listOf(todo, claude, shop)
    private val items = listOf(bread, milk, link, sheets, sent)

    private fun wire(
        newLists: List<WireNewList> = emptyList(),
        add: List<WireAdd> = emptyList(),
        check: List<String> = emptyList(),
        uncheck: List<String> = emptyList(),
        existing: List<String> = emptyList(),
        schedule: List<WireSchedule> = emptyList(),
    ) = WireProposal("t", newLists, add, check, uncheck, existing, schedule)

    @Test
    fun `sends lists and notes in screen order under short refs, without the Claude section`() {
        val ctx = buildContext(sections, items, currentId = 2, now = now, zone = zone)
        assertEquals(
            WireContext(
                today = "2026-11-27", weekday = "Friday", current = "s2",
                lists = listOf(
                    WireList(
                        "s1", "Einkauf", "🛒",
                        listOf(
                            WireItem("i1", "Milch", checked = true, due = null, repeatWeeks = null),
                            WireItem("i2", "Brot", checked = false, due = null, repeatWeeks = null),
                            WireItem("i3", "Mozzarella 125 g", checked = false, due = null, repeatWeeks = null),
                        ),
                    ),
                    WireList(
                        "s2", "To-do", null,
                        listOf(WireItem("i4", "Bettwäsche", false, toDateInputValue(sheets.dueAt!!, zone), 2)),
                    ),
                ),
            ),
            ctx.wire,
        )
        assertEquals(listOf(1L, 10L, 13L), listOf(ctx.refs["s1"], ctx.refs["i2"], ctx.refs["i4"]))
    }

    @Test
    fun `maps refs back to rows and drops what no longer applies`() {
        val ctx = buildContext(sections, items, null, now, zone)
        // Meanwhile: To-do was deleted on another device, and Brot ticked off.
        val laterSections = listOf(shop)
        val laterItems = items.filterNot { it.sectionId == 2L }.map { if (it.id == bread.id) it.copy(isChecked = true) else it }
        val p = resolveProposal(
            wire(
                newLists = listOf(WireNewList("n1", " Urlaub ", "🏖️")),
                add = listOf(
                    WireAdd("s1", "Eier"),
                    WireAdd("s2", "Mama anrufen", due = "2026-12-04"),
                    WireAdd("n1", "Pass"),
                    WireAdd("s9", "nowhere"),
                ),
                check = listOf("i2", "i99"),
                uncheck = listOf("i1"),
            ),
            ctx, laterSections, laterItems, now, zone,
        )
        assertEquals(
            listOf(
                VoiceChange.NewList("n1", "Urlaub", "🏖️"),
                VoiceChange.Add(VoiceTarget.ToSection(1), "Eier", null, null),
                VoiceChange.Add(VoiceTarget.ToNewList("n1"), "Pass", null, null),
                VoiceChange.Uncheck(milk),
            ),
            p.changes,
        )
    }

    @Test
    fun `turns dates into local midnights, and a repeat without a date into due today`() {
        val ctx = buildContext(sections, items, null, now, zone)
        val p = resolveProposal(
            wire(
                add = listOf(
                    WireAdd("s1", "a", due = "2026-12-04"),
                    WireAdd("s1", "b", repeatWeeks = 3),
                    WireAdd("s1", "c", due = "Friday", repeatWeeks = 99),
                ),
            ),
            ctx, sections, items, now, zone,
        )
        assertEquals(
            listOf(midnight(2026, 12, 4) to null, startOfDayIn(now, 0, zone) to 3, null to null),
            p.changes.map { (it as VoiceChange.Add).dueAt to it.repeatWeeks },
        )
    }

    @Test
    fun `done on a repeating note restarts its cycle instead of ticking it off`() {
        val ctx = buildContext(sections, items, null, now, zone)
        val p = resolveProposal(
            wire(check = listOf("i4"), schedule = listOf(WireSchedule("i4", "2026-12-24", 2))),
            ctx, sections, items, now, zone,
        )
        assertEquals(listOf(VoiceChange.Reset(sheets, nextDueAt(now, 2, zone))), p.changes)
    }

    @Test
    fun `shows notes that are already there, and makes a waiting one active now`() {
        val ctx = buildContext(sections, items, null, now, zone)
        // i2 Brot is open; i4 Bettwäsche is waiting (due in 3 days); i1 Milch is ticked off.
        val p = resolveProposal(wire(existing = listOf("i2", "i4", "i1", "i99")), ctx, sections, items, now, zone)
        assertEquals(listOf(VoiceChange.Existing(bread), VoiceChange.Activate(sheets, now)), p.changes)
    }

    @Test
    fun `keeps a real schedule change and drops one that changes nothing`() {
        val ctx = buildContext(sections, items, null, now, zone)
        val same = toDateInputValue(sheets.dueAt!!, zone)
        assertEquals(
            emptyList<VoiceChange>(),
            resolveProposal(wire(schedule = listOf(WireSchedule("i4", same, 2))), ctx, sections, items, now, zone).changes,
        )
        assertEquals(
            listOf(VoiceChange.Schedule(bread, midnight(2026, 12, 31), null)),
            resolveProposal(wire(schedule = listOf(WireSchedule("i2", "2026-12-31"))), ctx, sections, items, now, zone).changes,
        )
    }

    @Test
    fun `never files anything in the Claude section, even by a guessed id`() {
        val ctx = buildContext(sections, items, null, now, zone)
        // s3 / i5 would be the Claude section and its note if they had been sent; they weren't.
        val p = resolveProposal(wire(add = listOf(WireAdd("s3", "x")), check = listOf("i5")), ctx, sections, items, now, zone)
        assertEquals(emptyList<VoiceChange>(), p.changes)
    }

    @Test
    fun `summarises a proposal for the snackbar`() {
        assertEquals(
            "Added 2 · ticked off 2 · 1 back on the list · 1 timer changed · 1 new list",
            summarize(
                listOf(
                    VoiceChange.NewList("n1", "Urlaub", null),
                    VoiceChange.Add(VoiceTarget.ToNewList("n1"), "Pass", null, null),
                    VoiceChange.Add(VoiceTarget.ToSection(1), "Eier", null, null),
                    VoiceChange.Check(bread),
                    VoiceChange.Reset(sheets, 0),
                    VoiceChange.Uncheck(milk),
                    VoiceChange.Schedule(link, null, null),
                ),
            ),
        )
        assertEquals("2 made active", summarize(listOf(VoiceChange.Activate(bread, 0), VoiceChange.Activate(sheets, 0))))
    }
}
