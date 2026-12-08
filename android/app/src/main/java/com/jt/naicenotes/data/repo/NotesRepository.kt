package com.jt.naicenotes.data.repo

import androidx.room.withTransaction
import com.jt.naicenotes.data.db.AppDatabase
import com.jt.naicenotes.data.db.SectionItemBucket
import com.jt.naicenotes.data.db.keyAfter
import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.entity.PendingDelete
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.remote.LinkDetector
import com.jt.naicenotes.data.util.comeBackKeys
import com.jt.naicenotes.data.util.nextDueAt
import com.jt.naicenotes.data.util.showNowKey
import com.jt.naicenotes.data.voice.VoiceChange
import com.jt.naicenotes.data.voice.VoiceResult
import com.jt.naicenotes.data.voice.VoiceTarget
import com.jt.naicenotes.data.voice.item
import com.jt.naicenotes.ui.theme.BRAND_COLOR
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Every local write goes through here, which is what makes sync tractable: each mutator marks
 * its rows dirty (the DAOs' `TOUCH`), records deletes in the outbox, and [onChange] asks for a
 * sync. Pulled rows bypass this class entirely ([com.jt.naicenotes.data.sync.RoomSyncStore]),
 * so applying a pull never queues a push of its own.
 */
class NotesRepository(
    private val db: AppDatabase,
    private val onChange: suspend () -> Unit = {},
    /**
     * Called when an added item turns out to contain a URL. The app wires this to a
     * background Open Graph fetch so every add path gets previews without knowing about
     * networking.
     */
    private val onLinkDetected: (itemId: Long, url: String) -> Unit = { _, _ -> },
    /**
     * Called when an item is added to a section that pushes to a remote inbox. Same idea as
     * [onLinkDetected]: every add path — composer, share target, widget quick-add — gets the
     * behaviour without knowing that networking is involved.
     */
    private val onInboxItem: (item: Item, sectionName: String) -> Unit = { _, _ -> },
) {

    private val sections = db.sectionDao()
    private val items = db.itemDao()
    private val outbox = db.syncDao()

    fun observeSections(): Flow<List<Section>> = sections.observeAll()

    fun observeItems(sectionId: Long): Flow<List<Item>> = items.observeBySection(sectionId)

    /**
     * Raw item buckets for the rail badges, header counts and clear totals. Deliberately not folded
     * into counts here: folding needs the current time, and a clock held anywhere behind the
     * Flow is a clock that stops. The UI applies it — see
     * [com.jt.naicenotes.data.util.countsBySection].
     */
    fun observeItemBuckets(): Flow<List<SectionItemBucket>> = items.observeItemBuckets()

    suspend fun listItems(sectionId: Long): List<Item> = items.listBySection(sectionId)

    suspend fun listAllItems(): List<Item> = items.listAll()

    suspend fun sectionCount(): Int = sections.count()

    /** Last in the rail. Every section wears the brand coral, so none is given a colour of its own. */
    suspend fun addSection(name: String, emoji: String? = null): Long {
        val id = sections.insert(
            Section(name = name, color = BRAND_COLOR, emoji = emoji, sortKey = keyAfter(sections.lastKey())),
        )
        onChange()
        return id
    }

    /**
     * Everything a section's dialog can change, in one write. Name, icon and the Claude flag
     * are edited together, and saving them separately would mean several writes and widget
     * re-renders for one press of Save — and, worse, each one overwriting the stale copy the
     * others started from.
     */
    suspend fun updateSection(
        section: Section,
        name: String,
        emoji: String?,
        makeClaudeSection: Boolean,
    ) {
        db.withTransaction {
            if (makeClaudeSection && !section.isClaudeSection) {
                sections.clearRemoteKind(Section.REMOTE_KIND_CLAUDE, exceptId = section.id)
                // The Claude section is device-only, so this one leaves the server: tombstone
                // its server copy, then give it and its notes fresh identities so that
                // tombstone coming back in a pull can't delete the local rows.
                outbox.queueDeletes(listOf(PendingDelete(section.uuid, PendingDelete.KIND_SECTION)))
                sections.detach(section.id, UUID.randomUUID().toString())
                items.idsInSection(section.id).forEach { items.setUuid(it, UUID.randomUUID().toString()) }
            }
            sections.setDetails(
                id = section.id,
                name = name,
                emoji = emoji,
                remoteKind = if (makeClaudeSection) Section.REMOTE_KIND_CLAUDE else section.remoteKind,
            )
        }
        onChange()
    }

    /** The server tombstones the section's items itself; locally they go by foreign-key cascade. */
    suspend fun deleteSection(section: Section) {
        db.withTransaction {
            outbox.queueDeletes(listOf(PendingDelete(section.uuid, PendingDelete.KIND_SECTION)))
            sections.deleteById(section.id)
        }
        onChange()
    }

    suspend fun reorderSections(newOrder: List<Long>) {
        sections.reorder(newOrder)
        onChange()
    }

    /** New items land at the top of the section, not the bottom. */
    suspend fun addItem(
        sectionId: Long,
        text: String,
        dueAt: Long? = null,
        repeatWeeks: Int? = null,
    ): Long {
        val url = LinkDetector.findUrl(text)
        val row = Item(
            sectionId = sectionId,
            text = text,
            linkUrl = url,
            dueAt = dueAt,
            repeatWeeks = repeatWeeks,
        )
        val id = items.insertAtTop(row)
        onChange()
        if (url != null) onLinkDetected(id, url)
        notifyIfClaudeSection(sectionId) { section -> onInboxItem(row.copy(id = id), section.name) }
        return id
    }

    suspend fun setLinkPreview(id: Long, title: String?, imageUrl: String?) {
        items.setLinkPreview(id, title, imageUrl)
        onChange()
    }

    /** Links whose preview never landed — offline at share time, or a transient failure. */
    suspend fun linksMissingPreview(): List<Item> = items.listLinksMissingPreview()

    /** Stop retrying a link whose fetch failed permanently (blocked, gone, no metadata). */
    suspend fun markLinkFetchFailed(id: Long) = items.markLinkFetchFailed(id)

    suspend fun bulkAddItems(sectionId: Long, texts: List<String>): List<Long> {
        if (texts.isEmpty()) return emptyList()
        val rows = texts.map { Item(sectionId = sectionId, text = it) }
        val ids = items.insertAllAtTop(sectionId, rows)
        onChange()
        notifyIfClaudeSection(sectionId) { section ->
            rows.zip(ids).forEach { (row, id) -> onInboxItem(row.copy(id = id), section.name) }
        }
        return ids
    }

    /**
     * Runs [block] only when the target section pushes to a remote inbox. One section lookup
     * per add, and none of the callers need to know whether the section is special.
     */
    private suspend fun notifyIfClaudeSection(sectionId: Long, block: (Section) -> Unit) {
        val section = sections.byId(sectionId) ?: return
        if (section.isClaudeSection) block(section)
    }

    suspend fun markPushed(itemId: Long, at: Long = System.currentTimeMillis()) {
        items.markPushed(itemId, at)
        onChange()
    }

    /**
     * Notes still owed to the inbox, each with its section name. Drives the launch-time
     * retry, so it covers anything captured while offline.
     */
    suspend fun pendingInboxItems(): List<PendingInboxItem> {
        val pending = items.listUnpushedInRemoteSections()
        if (pending.isEmpty()) return emptyList()
        val names = pending.map { it.sectionId }.distinct()
            .mapNotNull { id -> sections.byId(id)?.let { id to it.name } }
            .toMap()
        return pending.mapNotNull { item ->
            names[item.sectionId]?.let { PendingInboxItem(item, it) }
        }
    }

    suspend fun setSchedule(item: Item, dueAt: Long?, repeatWeeks: Int?) {
        items.setSchedule(item.id, dueAt, repeatWeeks)
        onChange()
    }

    /**
     * Ticking a repeating note: it isn't checked, it goes to Later and comes back one interval
     * from [at]. Returns the date it comes back; undo is [setDueAt] with the old one. Only the
     * date is written, so a repeat changed on another device meanwhile isn't overwritten.
     */
    suspend fun doneForNow(item: Item, at: Long = System.currentTimeMillis()): Long? {
        val weeks = item.repeatWeeks ?: return null
        val next = nextDueAt(at, weeks)
        items.setDueAt(item.id, next)
        onChange()
        return next
    }

    suspend fun setDueAt(item: Item, dueAt: Long?) {
        items.setDueAt(item.id, dueAt)
        onChange()
    }

    /**
     * "Show now": a note in Later comes onto the list at once, at the top, repeat kept. The date
     * goes rather than becoming "now", so it doesn't look like one that came back by itself.
     */
    suspend fun showNow(item: Item) {
        db.withTransaction {
            val current = items.byId(item.id) ?: return@withTransaction
            items.showNow(current.id, showNowKey(items.listBySection(current.sectionId), current.id))
        }
        onChange()
    }

    /**
     * Notes whose date passed after [since] and by [now] come back to the top of their list, the
     * most recent first, in one transaction. Returns their ids. It picks the notes from the
     * database, not from the screen, and must only run on a copy pulled after [now]: a push sends
     * the whole row, so an older copy would undo a tick, delete or edit made elsewhere meanwhile.
     */
    suspend fun bringBack(since: Long, now: Long): List<Long> {
        val moved = db.withTransaction {
            comeBackKeys(items.listAll(), since, now).onEach { (id, key) -> items.setSortKey(id, key) }
        }
        if (moved.isNotEmpty()) onChange()
        return moved.map { it.first }
    }

    suspend fun toggleItem(item: Item) {
        items.setChecked(item.id, !item.isChecked)
        onChange()
    }

    suspend fun toggleItemById(id: Long) {
        items.toggleById(id)
        onChange()
    }

    suspend fun updateItemText(item: Item, newText: String) {
        items.setText(item.id, newText)
        onChange()
    }

    suspend fun deleteItem(item: Item) {
        db.withTransaction {
            outbox.queueDeletes(listOf(PendingDelete(item.uuid, PendingDelete.KIND_ITEM)))
            items.deleteById(item.id)
        }
        onChange()
    }

    /**
     * To another section, at its top. Never into the Claude section: the UI doesn't offer it,
     * since a note there that never reached the inbox would be sent by the next launch's retry. Within a space the row just changes section. Rows never
     * change space on the server (supabase/README.md), so across that line the move is a
     * tombstone of the old uuid plus the same local row under a new one: the people who can see
     * only one of the two sections see the note arrive or leave. Returns what [undoMove] needs.
     */
    suspend fun moveItemToSection(item: Item, targetSectionId: Long): MoveResult? {
        if (item.sectionId == targetSectionId) return null
        val result = db.withTransaction {
            val current = items.byId(item.id) ?: return@withTransaction null
            val source = sections.byId(current.sectionId)
            val target = sections.byId(targetSectionId) ?: return@withTransaction null
            val personal = outbox.personalSpaceId()
            val acrossSpaces = source == null || spaceOf(source, personal) != spaceOf(target, personal)
            val uuid = if (acrossSpaces) {
                outbox.queueDeletes(listOf(PendingDelete(current.uuid, PendingDelete.KIND_ITEM)))
                UUID.randomUUID().toString()
            } else {
                current.uuid
            }
            items.moveToSectionTop(current.id, targetSectionId, uuid)
            MoveResult(from = current, uuid = uuid)
        }
        if (result != null) onChange()
        return result
    }

    /**
     * Undo for [moveItemToSection]: the note goes back to its old place, keeping an edit or tick
     * made in between. Across spaces the original uuid is revived (its tombstone withdrawn, or
     * the server row brought back by the next push) and the copy's uuid tombstoned **blank**, so
     * nothing of the note stays behind in the other space. Does nothing if it was deleted meanwhile.
     */
    suspend fun undoMove(move: MoveResult) {
        val done = db.withTransaction {
            val current = items.byId(move.from.id) ?: return@withTransaction false
            // Its old section went meanwhile (deleted, or its space vanished in a pull): stay put.
            sections.byId(move.from.sectionId) ?: return@withTransaction false
            if (move.uuid != move.from.uuid) {
                outbox.queueDeletes(listOf(PendingDelete(current.uuid, PendingDelete.KIND_ITEM_BLANK)))
                outbox.unqueueDelete(move.from.uuid)
            }
            items.setSection(current.id, move.from.sectionId, move.from.sortKey, move.from.uuid)
            true
        }
        if (done) onChange()
    }

    /** Where a section syncs to: unassigned means "personal, at the next sync"; Claude means nowhere. */
    private fun spaceOf(section: Section, personal: String?): String =
        if (section.isClaudeSection) "device" else section.spaceId ?: personal ?: "personal"

    /**
     * Re-insert an item that was just deleted, preserving text, checked state and sort key (so
     * its original place). Same uuid, and its queued tombstone is withdrawn: the server copy is
     * revived instead of deleted and duplicated.
     */
    suspend fun restoreItem(item: Item): Long {
        val id = db.withTransaction {
            outbox.unqueueDelete(item.uuid)
            items.insert(item.copy(id = 0, dirty = true, version = item.version + 1))
        }
        onChange()
        return id
    }

    suspend fun clearCheckedItems(sectionId: Long) {
        db.withTransaction {
            outbox.queueCheckedItemDeletes(sectionId)
            items.deleteCheckedInSection(sectionId)
        }
        onChange()
    }

    /** Empties a section. Irreversible, like [deleteSection] — both sit behind a confirm dialog. */
    suspend fun clearSection(sectionId: Long) {
        db.withTransaction {
            outbox.queueAllItemDeletes(sectionId)
            items.deleteAllInSection(sectionId)
        }
        onChange()
    }

    suspend fun reorderItems(newOrder: List<Long>) {
        items.reorder(newOrder)
        onChange()
    }

    /**
     * Writes what the user kept from a voice note's proposal, in one transaction: new lists last
     * in the rail, new notes at the top of their lists in the order proposed, then the ticks and
     * timers on existing notes. One write, one widget re-render, one sync, and one undo.
     *
     * Rows that went away while the review was open are skipped rather than failing the batch.
     * A note added here never goes to the Claude section: the voice context leaves it out.
     */
    suspend fun applyVoice(changes: List<VoiceChange>): VoiceResult {
        val links = mutableListOf<Pair<Long, String>>()
        val result = db.withTransaction {
            val created = mutableMapOf<String, Long>()
            val sectionIds = mutableListOf<Long>()
            changes.filterIsInstance<VoiceChange.NewList>().forEach { c ->
                val id = sections.insert(
                    Section(name = c.name, color = BRAND_COLOR, emoji = c.emoji, sortKey = keyAfter(sections.lastKey())),
                )
                created[c.key] = id
                sectionIds += id
            }

            val adds = linkedMapOf<Long, MutableList<VoiceChange.Add>>()
            changes.filterIsInstance<VoiceChange.Add>().forEach { c ->
                val sectionId = when (val t = c.target) {
                    is VoiceTarget.ToSection -> t.sectionId
                    is VoiceTarget.ToNewList -> created[t.key]
                } ?: return@forEach
                adds.getOrPut(sectionId) { mutableListOf() } += c
            }
            val itemIds = mutableListOf<Long>()
            adds.forEach { (sectionId, list) ->
                val section = sections.byId(sectionId)
                if (section == null || section.isClaudeSection) return@forEach
                val rows = list.map { c ->
                    Item(
                        sectionId = sectionId,
                        text = c.text,
                        linkUrl = LinkDetector.findUrl(c.text),
                        dueAt = c.dueAt,
                        repeatWeeks = c.repeatWeeks,
                    )
                }
                items.insertAllAtTop(sectionId, rows).zip(rows).forEach { (id, row) ->
                    itemIds += id
                    row.linkUrl?.let { links += id to it }
                }
            }

            // Several changes can name one note; applied in order onto its current state.
            val byItem = linkedMapOf<Long, MutableList<VoiceChange>>()
            changes.forEach { c ->
                if (c is VoiceChange.Existing) return@forEach
                val item = c.item ?: return@forEach
                byItem.getOrPut(item.id) { mutableListOf() } += c
            }
            val before = mutableListOf<Item>()
            byItem.forEach { (id, list) ->
                val current = items.byId(id) ?: return@forEach
                // Moved into the Claude section while the review was open: leave the receipt alone.
                if (sections.byId(current.sectionId)?.isClaudeSection != false) return@forEach
                val next = list.fold(current) { row, c ->
                    when (c) {
                        is VoiceChange.Check -> row.copy(isChecked = true)
                        is VoiceChange.Uncheck -> row.copy(isChecked = false)
                        is VoiceChange.Reset -> row.copy(dueAt = c.dueAt)
                        is VoiceChange.Activate -> row.copy(dueAt = c.dueAt)
                        is VoiceChange.Schedule -> row.copy(dueAt = c.dueAt, repeatWeeks = c.repeatWeeks)
                        else -> row
                    }
                }
                before += current
                items.setState(id, next.isChecked, next.dueAt, next.repeatWeeks)
            }
            VoiceResult(sectionIds, itemIds, before)
        }
        if (result.sectionIds.isNotEmpty() || result.itemIds.isNotEmpty() || result.before.isNotEmpty()) onChange()
        links.forEach { (id, url) -> onLinkDetected(id, url) }
        return result
    }

    /**
     * Undo for [applyVoice]: the new notes and lists go, and every touched note gets back its
     * ticked state and timer. Anything else edited since (a note's text, say) is kept.
     */
    suspend fun undoVoice(result: VoiceResult) {
        db.withTransaction {
            val createdSections = result.sectionIds.toSet()
            result.itemIds.forEach { id ->
                val item = items.byId(id) ?: return@forEach
                // Those go with their section, which the server tombstones together.
                if (item.sectionId in createdSections) return@forEach
                outbox.queueDeletes(listOf(PendingDelete(item.uuid, PendingDelete.KIND_ITEM)))
                items.deleteById(id)
            }
            result.before.forEach { was ->
                if (items.byId(was.id) != null) items.setState(was.id, was.isChecked, was.dueAt, was.repeatWeeks)
            }
            result.sectionIds.forEach { id ->
                val section = sections.byId(id) ?: return@forEach
                outbox.queueDeletes(listOf(PendingDelete(section.uuid, PendingDelete.KIND_SECTION)))
                sections.deleteById(id)
            }
        }
        onChange()
    }
}

/** An item owed to a remote inbox, paired with the section name the inbox wants reported. */
data class PendingInboxItem(val item: Item, val sectionName: String)

/** What [NotesRepository.moveItemToSection] did: the note as it was, and the uuid it has now (another one after a move across spaces). */
data class MoveResult(val from: Item, val uuid: String)
