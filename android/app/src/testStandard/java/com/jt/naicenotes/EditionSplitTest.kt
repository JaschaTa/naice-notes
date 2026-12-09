package com.jt.naicenotes

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The public `standard` build must carry none of the vault inbox push: no webhook fields in
 * BuildConfig, no push client or JWT signer on the classpath. A later edit that moves the inbox
 * fields back into defaultConfig, or a push class back into src/main, fails here instead of
 * shipping the work webhook and its secret in a public APK (android/CLAUDE.md, "Build").
 */
class EditionSplitTest {

    @Test
    fun `standard BuildConfig has no inbox fields`() {
        val inboxFields = BuildConfig::class.java.declaredFields.map { it.name }.filter { it.startsWith("INBOX_PUSH") }
        assertTrue("inbox fields in standard BuildConfig: $inboxFields", inboxFields.isEmpty())
        assertFalse(BuildConfig.CLAUDE)
        // The public build starts at sign-in and clears the phone on sign-out.
        assertTrue(BuildConfig.REQUIRE_SIGN_IN)
    }

    @Test
    fun `standard has no inbox push classes`() {
        listOf(
            "com.jt.naicenotes.data.remote.InboxPushClient",
            "com.jt.naicenotes.data.remote.JwtSigner",
            "com.jt.naicenotes.inbox.VaultInboxPush",
        ).forEach { name ->
            val present = runCatching { Class.forName(name) }.isSuccess
            assertFalse("$name is on the standard classpath", present)
        }
    }
}
