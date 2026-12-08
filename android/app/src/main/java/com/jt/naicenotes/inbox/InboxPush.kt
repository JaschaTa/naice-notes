package com.jt.naicenotes.inbox

import com.jt.naicenotes.data.entity.Item

/**
 * Sending a note to the vault task inbox ("Send to Claude"). Only the `personal` flavor has a
 * real one (`src/personal/.../VaultInboxPush.kt`); the public `standard` build gets a no-op from
 * its own `src/standard`, so the push code and the webhook URL and secret never reach the public
 * APK. Each flavor provides `createInboxPush`.
 */
interface InboxPush {
    /** A note just created in the Claude section. */
    fun push(item: Item, sectionName: String)

    /** Send text with no Claude section to keep the receipt in. Not stored, not retried. */
    fun pushText(text: String)

    /** On launch: notes captured while offline or while the webhook was unreachable. */
    suspend fun retryPending()
}
