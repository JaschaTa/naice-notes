package com.jt.naicenotes.data.voice

import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.util.nextDueAt
import com.jt.naicenotes.data.util.startOfDayIn
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

// Voice notes: a recording plus every list goes to the voice-notes Edge Function (supabase/
// functions), which asks a model what should change. The answer is a proposal the user reviews;
// NotesRepository.applyVoice writes the part they keep. Online-only like recipe scan; the changes
// sync like any edit. A port of pwa/src/data/voice.ts, tested by VoiceTest against the same cases.
//
// The function never sees ids. Lists go out as s1, s2…, notes as i1, i2…, and the model names
// lists it proposes n1, n2…; `refs` maps the first two back. Anything that doesn't resolve to a
// row when the answer arrives is dropped here, so the review only shows what can be applied.

// ── The wire format (supabase/functions/voice-notes/core.ts) ──

@Serializable
data class WireItem(
    val ref: String,
    val text: String,
    val checked: Boolean,
    val due: String?,
    val repeatWeeks: Int?,
)

@Serializable
data class WireList(
    val ref: String,
    val name: String,
    val emoji: String?,
    val items: List<WireItem>,
)

@Serializable
data class WireContext(
    val today: String,
    val weekday: String,
    val current: String?,
    val lists: List<WireList>,
)

/** Every field defaults: the answer comes over the network, and a missing part means "none". */
@Serializable
data class WireProposal(
    val transcript: String = "",
    val newLists: List<WireNewList> = emptyList(),
    val add: List<WireAdd> = emptyList(),
    val check: List<String> = emptyList(),
    val uncheck: List<String> = emptyList(),
    val existing: List<String> = emptyList(),
    val schedule: List<WireSchedule> = emptyList(),
)

@Serializable
data class WireNewList(val ref: String = "", val name: String = "", val emoji: String? = null)

@Serializable
data class WireAdd(
    val list: String = "",
    val text: String = "",
    val due: String? = null,
    val repeatWeeks: Int? = null,
)

@Serializable
data class WireSchedule(val item: String = "", val due: String? = null, val repeatWeeks: Int? = null)

data class VoiceContext(
    val wire: WireContext,
    /** s…/i… ref → local section or item id. */
    val refs: Map<String, Long>,
)

/** Rail order and list order: sort key bytewise, then age, then uuid, as in the DAOs. */
private val sectionOrder = compareBy<Section>({ it.sortKey }, { it.createdAt }, { it.uuid })
private val itemOrder = compareBy<Item>({ it.sortKey }, { it.createdAt }, { it.uuid })

/**
 * Every list and note, lists in rail order and notes in list order, so the model reads them the
 * way the user sees them. A link note goes out as its title, which is what the user would say.
 *
 * The Claude section stays out: its notes are receipts of something already sent, and a note
 * filed there by voice would be pushed to the vault inbox.
 */
fun buildContext(
    sections: List<Section>,
    items: List<Item>,
    currentId: Long?,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): VoiceContext {
    val refs = mutableMapOf<String, Long>()
    val bySection = items.groupBy { it.sectionId }
    var s = 0
    var n = 0
    var current: String? = null
    val lists = sections.filterNot { it.isClaudeSection }.sortedWith(sectionOrder).map { section ->
        val ref = "s${++s}"
        refs[ref] = section.id
        if (section.id == currentId) current = ref
        WireList(
            ref = ref,
            name = section.name,
            emoji = section.emoji?.trim()?.takeIf { it.isNotEmpty() },
            items = bySection[section.id].orEmpty().sortedWith(itemOrder).map { item ->
                val iref = "i${++n}"
                refs[iref] = item.id
                WireItem(
                    ref = iref,
                    text = item.displayText,
                    checked = item.isChecked,
                    due = item.dueAt?.let { toDateInputValue(it, zone) },
                    repeatWeeks = item.repeatWeeks,
                )
            },
        )
    }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val weekday = today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    return VoiceContext(WireContext(today.toString(), weekday, current, lists), refs)
}

// ── What the review shows and applyVoice writes ──

/** Where a new note goes: an existing section, or a list from the same proposal. */
sealed interface VoiceTarget {
    data class ToSection(val sectionId: Long) : VoiceTarget
    data class ToNewList(val key: String) : VoiceTarget
}

sealed interface VoiceChange {
    /** A list the proposal creates. Always in the brand colour, so it carries none here. */
    data class NewList(val key: String, val name: String, val emoji: String?) : VoiceChange

    data class Add(
        val target: VoiceTarget,
        val text: String,
        val dueAt: Long?,
        val repeatWeeks: Int?,
    ) : VoiceChange

    data class Check(val item: Item) : VoiceChange

    /** "Done" on a repeating note: the cycle restarts from now, like the tooltip's Reset timer. */
    data class Reset(val item: Item, val dueAt: Long) : VoiceChange

    data class Uncheck(val item: Item) : VoiceChange

    data class Schedule(val item: Item, val dueAt: Long?, val repeatWeeks: Int?) : VoiceChange

    /** Mentioned, but already open on its list: shown so it doesn't seem unheard; applies nothing. */
    data class Existing(val item: Item) : VoiceChange

    /** Mentioned while waiting ("Not due yet"): needed now, like the tooltip's Make active now. */
    data class Activate(val item: Item, val dueAt: Long) : VoiceChange
}

/** The existing note a change is about, or null for new lists and new notes. */
val VoiceChange.item: Item?
    get() = when (this) {
        is VoiceChange.Check -> item
        is VoiceChange.Reset -> item
        is VoiceChange.Uncheck -> item
        is VoiceChange.Schedule -> item
        is VoiceChange.Existing -> item
        is VoiceChange.Activate -> item
        is VoiceChange.NewList, is VoiceChange.Add -> null
    }

data class VoiceProposal(val transcript: String, val changes: List<VoiceChange>)

/** What applyVoice did, for undoVoice: the rows it created and the notes it changed, as they were. */
data class VoiceResult(val sectionIds: List<Long>, val itemIds: List<Long>, val before: List<Item>)

private val DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")

private fun weeks(v: Int?): Int? = v?.takeIf { it in 1..52 }

private fun date(v: String?): LocalDate? =
    v?.takeIf { DATE.matches(it) }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** A date → local midnight; a repeat without a date is due today, as in ScheduleDialog. */
private fun toDue(due: LocalDate?, repeatWeeks: Int?, now: Long, zone: ZoneId): Long? = when {
    due != null -> due.atStartOfDay(zone).toInstant().toEpochMilli()
    repeatWeeks != null -> startOfDayIn(now, 0, zone)
    else -> null
}

/**
 * The function's answer against the lists as they are now. The function already dropped unknown
 * refs; this also drops what changed while it was thinking (a list deleted, a note ticked off
 * elsewhere), and checks values again, since the answer comes over the network.
 */
fun resolveProposal(
    wire: WireProposal,
    ctx: VoiceContext,
    sections: List<Section>,
    items: List<Item>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): VoiceProposal {
    val liveSection = sections.filterNot { it.isClaudeSection }.mapTo(mutableSetOf()) { it.id }
    val liveItem = items.associateBy { it.id }
    fun item(ref: String?): Item? = ref?.let { ctx.refs[it] }?.let { liveItem[it] }
    val changes = mutableListOf<VoiceChange>()
    val touched = mutableSetOf<Long>()

    val newLists = wire.newLists.filter { it.ref.isNotEmpty() && it.name.isNotBlank() }
    newLists.forEach { n ->
        changes += VoiceChange.NewList(
            key = n.ref,
            name = n.name.trim(),
            emoji = n.emoji?.trim()?.takeIf { it.isNotEmpty() },
        )
    }
    val newKeys = newLists.mapTo(mutableSetOf()) { it.ref }

    wire.add.forEach { a ->
        val text = a.text.trim()
        if (text.isEmpty()) return@forEach
        val sectionId = ctx.refs[a.list]
        val target = when {
            sectionId != null && sectionId in liveSection -> VoiceTarget.ToSection(sectionId)
            a.list in newKeys -> VoiceTarget.ToNewList(a.list)
            else -> return@forEach
        }
        val repeatWeeks = weeks(a.repeatWeeks)
        changes += VoiceChange.Add(target, text, toDue(date(a.due), repeatWeeks, now, zone), repeatWeeks)
    }

    wire.check.forEach { ref ->
        val i = item(ref) ?: return@forEach
        if (i.isChecked || i.id in touched) return@forEach
        touched += i.id
        val weeks = i.repeatWeeks
        changes += if (weeks != null) {
            VoiceChange.Reset(i, nextDueAt(now, weeks, zone))
        } else {
            VoiceChange.Check(i)
        }
    }
    wire.uncheck.forEach { ref ->
        val i = item(ref) ?: return@forEach
        if (!i.isChecked || i.id in touched) return@forEach
        touched += i.id
        changes += VoiceChange.Uncheck(i)
    }
    wire.schedule.forEach { s ->
        val i = item(s.item) ?: return@forEach
        // A reset already sets this note's next date; a second date for it would contradict that.
        if (changes.any { it is VoiceChange.Reset && it.item.id == i.id }) return@forEach
        val repeatWeeks = weeks(s.repeatWeeks)
        val dueAt = toDue(date(s.due), repeatWeeks, now, zone)
        if (dueAt == i.dueAt && repeatWeeks == i.repeatWeeks) return@forEach
        if (changes.any { it is VoiceChange.Schedule && it.item.id == i.id }) return@forEach
        changes += VoiceChange.Schedule(i, dueAt, repeatWeeks)
    }
    wire.existing.forEach { ref ->
        val i = item(ref) ?: return@forEach
        if (i.isChecked || i.id in touched) return@forEach
        if (changes.any { it is VoiceChange.Schedule && it.item.id == i.id }) return@forEach
        touched += i.id
        changes += if (i.isWaiting(now)) VoiceChange.Activate(i, now) else VoiceChange.Existing(i)
    }

    return VoiceProposal(wire.transcript.trim(), changes)
}

/** For the snackbar: "Added 3 · ticked off 2 · 1 new list". */
fun summarize(changes: List<VoiceChange>): String {
    fun n(predicate: (VoiceChange) -> Boolean) = changes.count(predicate)
    fun plural(k: Int, one: String, many: String) = "$k ${if (k == 1) one else many}"
    val add = n { it is VoiceChange.Add }
    val ticked = n { it is VoiceChange.Check || it is VoiceChange.Reset }
    val unticked = n { it is VoiceChange.Uncheck }
    val timers = n { it is VoiceChange.Schedule }
    val activated = n { it is VoiceChange.Activate }
    val lists = n { it is VoiceChange.NewList }
    val text = listOfNotNull(
        "added $add".takeIf { add > 0 },
        "ticked off $ticked".takeIf { ticked > 0 },
        "$unticked back on the list".takeIf { unticked > 0 },
        plural(timers, "timer changed", "timers changed").takeIf { timers > 0 },
        "$activated made active".takeIf { activated > 0 },
        plural(lists, "new list", "new lists").takeIf { lists > 0 },
    ).joinToString(" · ")
    return text.replaceFirstChar { it.uppercase() }
}

/**
 * The one list a voice note's new notes all went to, if they went to one: the app (or the widget)
 * switches there so you can see them land. New lists are matched to the ids applyVoice made, in
 * the order the proposal named them.
 */
fun singleTarget(result: VoiceResult, changes: List<VoiceChange>): Long? {
    val newLists = changes.filterIsInstance<VoiceChange.NewList>().map { it.key }
    val targets = changes.filterIsInstance<VoiceChange.Add>().mapNotNull { add ->
        when (val t = add.target) {
            is VoiceTarget.ToSection -> t.sectionId
            is VoiceTarget.ToNewList -> result.sectionIds.getOrNull(newLists.indexOf(t.key))
        }
    }.toSet()
    return targets.singleOrNull()
}

/** Local date of an instant as "YYYY-MM-DD", the wire's date format. */
fun toDateInputValue(at: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(at).atZone(zone).toLocalDate().toString()
