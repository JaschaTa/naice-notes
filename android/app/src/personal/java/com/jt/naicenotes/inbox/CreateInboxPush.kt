package com.jt.naicenotes.inbox

import android.util.Log
import com.jt.naicenotes.BuildConfig
import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.remote.InboxPayload
import com.jt.naicenotes.data.remote.InboxPushClient
import com.jt.naicenotes.data.remote.LinkDetector
import com.jt.naicenotes.data.remote.inboxDedupeKey
import com.jt.naicenotes.data.remote.inboxTitle
import com.jt.naicenotes.data.repo.NotesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [repository] is a provider because the repository's own `onInboxItem` callback is this
 * object, so it's created first and reads the repository only once a push happens.
 */
fun createInboxPush(repository: () -> NotesRepository, scope: CoroutineScope): InboxPush =
    VaultInboxPush(
        client = InboxPushClient(
            url = BuildConfig.INBOX_PUSH_URL,
            jwtSecret = BuildConfig.INBOX_PUSH_JWT_SECRET,
        ),
        repository = repository,
        scope = scope,
    )

private class VaultInboxPush(
    private val client: InboxPushClient,
    private val repository: () -> NotesRepository,
    private val scope: CoroutineScope,
) : InboxPush {

    /**
     * Best-effort like link previews, but with no permanent-failure path: if this never lands
     * the note keeps its NULL `pushedAt` and gets picked up again by [retryPending] on the next
     * launch. Dropping a captured task would be worse than retrying a hopeless one.
     */
    override fun push(item: Item, sectionName: String) {
        if (!client.isConfigured) return
        scope.launch {
            val payload = InboxPayload(
                title = inboxTitle(item),
                text = item.text,
                section = sectionName,
                createdAt = item.createdAt,
                linkUrl = item.linkUrl,
                clientId = "naice-notes/${BuildConfig.VERSION_NAME}",
                // Derived from immutable fields only, so a retry can't create a second issue.
                dedupeKey = inboxDedupeKey(item.id, item.createdAt),
            )
            client.push(payload)
                .onSuccess { iid ->
                    if (item.id != DIRECT_PUSH_SENTINEL_ID) repository().markPushed(item.id)
                    Log.i(TAG, "Pushed item ${item.id} to inbox${iid?.let { " as #$it" }.orEmpty()}")
                }
                .onFailure { error ->
                    // Exception inline rather than as a throwable arg: logcat can drop the
                    // stack-trace lines under a tag filter (android/CLAUDE.md).
                    Log.w(
                        TAG,
                        "Inbox push failed for item ${item.id} — " +
                            "${error::class.java.simpleName}: ${error.message}",
                    )
                }
        }
    }

    /**
     * The note is pushed but never stored, so unlike [push] from a section there's no row for
     * [retryPending] to pick up — a failure here is lost rather than retried. That's the
     * accepted cost of sending without somewhere to keep the receipt.
     */
    override fun pushText(text: String) {
        push(
            item = Item(
                id = DIRECT_PUSH_SENTINEL_ID,
                sectionId = DIRECT_PUSH_SENTINEL_ID,
                text = text,
                position = 0,
                linkUrl = LinkDetector.findUrl(text),
            ),
            sectionName = DIRECT_PUSH_SECTION_NAME,
        )
    }

    /** Covers notes captured while offline, or a webhook that was briefly unreachable. */
    override suspend fun retryPending() {
        if (!client.isConfigured) return
        val pending = repository().pendingInboxItems()
        if (pending.isEmpty()) return
        Log.i(TAG, "Inbox push retry queue: ${pending.size}")
        pending
            .take(MAX_RETRIES_PER_LAUNCH)
            .forEach { push(it.item, it.sectionName) }
    }

    private companion object {
        const val TAG = "NaiceNotes"

        /** Keep a cold start cheap, as for link previews. */
        const val MAX_RETRIES_PER_LAUNCH = 10

        /** Marks a payload built from text alone. Room ids start at 1, so it can't collide. */
        const val DIRECT_PUSH_SENTINEL_ID = 0L
        const val DIRECT_PUSH_SECTION_NAME = "(no Claude section)"
    }
}
