package com.jt.naicenotes

import com.jt.naicenotes.data.sync.NEW_ACCOUNT_MS
import com.jt.naicenotes.data.sync.confirmsDelete
import com.jt.naicenotes.data.sync.initialOf
import com.jt.naicenotes.data.sync.inviteUrl
import com.jt.naicenotes.data.sync.isNewAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/**
 * Invite links and the delete confirmation, case for case with the PWA's `account.test.ts`, plus
 * the two Android-only helpers: the avatar initial and the welcome card's one-day window.
 */
class AccountTest {

    @Test
    fun `puts the code after the # of invite`() {
        assertEquals(
            "https://naice-notes.com/invite/#k3F9xQ2mT8vRk3F9xQ2mT8",
            inviteUrl("k3F9xQ2mT8vRk3F9xQ2mT8", "naice-notes.com"),
        )
    }

    @Test
    fun `takes DELETE in any case, with stray spaces`() {
        listOf("DELETE", "delete", "Delete", " Delete ").forEach { assertTrue(it, confirmsDelete(it)) }
    }

    @Test
    fun `refuses anything else`() {
        listOf("", "DELET", "delete!", "remove").forEach { assertFalse(it, confirmsDelete(it)) }
    }

    @Test
    fun `the avatar is the address's first character, upper-cased`() {
        assertEquals("J", initialOf("jo@example.com"))
        assertEquals("J", initialOf("  jo@example.com"))
        assertEquals("?", initialOf(""))
        // One code point, not half a surrogate pair.
        assertEquals("𝒿", initialOf("𝒿o@example.com"))
    }

    @Test
    fun `an account is new for one day after it was made`() {
        val created = Instant.parse("2026-12-08T10:00:00Z")
        val iso = created.toString()
        val at = created.toEpochMilli()
        assertTrue(isNewAccount(iso, at))
        assertTrue(isNewAccount(iso, at + NEW_ACCOUNT_MS - 1))
        assertFalse(isNewAccount(iso, at + NEW_ACCOUNT_MS))
        // GoTrue writes fractions of a second and an offset; both parse.
        assertTrue(isNewAccount("2026-12-08T10:00:00.123456Z", at + 1_000))
        assertTrue(isNewAccount("2026-12-08T10:00:00.123456+00:00", at + 1_000))
    }

    @Test
    fun `older sessions without a date, or a date that can't be read, are not new`() {
        assertFalse(isNewAccount(null, 0))
        assertFalse(isNewAccount("yesterday", 0))
    }
}
