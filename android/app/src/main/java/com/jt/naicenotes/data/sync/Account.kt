package com.jt.naicenotes.data.sync

import java.time.Instant
import java.time.OffsetDateTime

// Invite links and account deletion, a port of pwa/src/data/account.ts (same wording, same
// rules). The server side is supabase/migrations/20261129000000_invite_links.sql and
// supabase/functions/delete-account. Online-only calls, like sharing.

/** The public site. Not a backend address: it's the product's name, and on every invite. */
const val WEB_HOST = "naice-notes.com"

/** What the share sheet sends along with the link, as the PWA's `shareInvite`. */
const val INVITE_TEXT = "Join me on Naice Notes. It's the only notes app you'll ever need."

/**
 * The link people share: /invite/ is a static page with its own link preview that forwards to
 * the app. The code goes after the #, so it never reaches the server or a link-preview fetcher.
 */
fun inviteUrl(code: String, host: String = WEB_HOST): String = "https://$host/invite/#$code"

/** Typing DELETE in any case, so keyboard auto-capitalisation doesn't get in the way. */
fun confirmsDelete(text: String): Boolean = text.trim().lowercase() == "delete"

/** First character of the address, upper-cased: the avatar for an account without a picture. */
fun initialOf(email: String): String =
    email.trim().codePoints().findFirst().let { if (it.isPresent) String(Character.toChars(it.asInt)).uppercase() else "?" }

/** An account made in the last day gets the welcome card, as on the web. */
const val NEW_ACCOUNT_MS = 24L * 60 * 60 * 1000

/**
 * [createdAt] is GoTrue's ISO timestamp, with `Z` or an offset; null or unreadable (sessions
 * saved before the date was kept) means not new.
 */
fun isNewAccount(createdAt: String?, now: Long): Boolean {
    val created = createdAt?.let {
        runCatching { Instant.parse(it) }.recoverCatching { _ -> OffsetDateTime.parse(it).toInstant() }.getOrNull()
    } ?: return false
    return now - created.toEpochMilli() in 0 until NEW_ACCOUNT_MS
}

const val OFFLINE_MESSAGE = "You're offline. This needs a connection."

/** A human message for a failed invite link, matching the PWA's wording. */
fun inviteError(e: Throwable): String = when {
    e is RemoteException && e.message.orEmpty().startsWith("network:") -> OFFLINE_MESSAGE
    e is SignedOutException -> "Sign in again to get your invite link."
    else -> "Something went wrong. Try again in a moment."
}

/** A human message for a failed account deletion, matching the PWA's wording. */
fun deleteAccountError(e: Throwable): String = when {
    e is RemoteException && e.message.orEmpty().startsWith("network:") -> OFFLINE_MESSAGE
    e is SignedOutException -> "Sign in again to delete your account."
    else -> "Couldn't delete the account. Try again in a moment."
}
