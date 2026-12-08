package com.jt.naicenotes.inbox

import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.repo.NotesRepository
import kotlinx.coroutines.CoroutineScope

/** The public build has no inbox push: no code, no URL, no secret. See [InboxPush]. */
@Suppress("UNUSED_PARAMETER")
fun createInboxPush(repository: () -> NotesRepository, scope: CoroutineScope): InboxPush = NoInboxPush

private object NoInboxPush : InboxPush {
    override fun push(item: Item, sectionName: String) = Unit
    override fun pushText(text: String) = Unit
    override suspend fun retryPending() = Unit
}
