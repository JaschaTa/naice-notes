package com.jt.naicenotes

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The personal build keeps working signed out and keeps every note on sign-out. If
 * REQUIRE_SIGN_IN ever slipped to true here, signing out would wipe the only copy of the
 * Claude section and of anything not yet synced.
 */
class PersonalEditionTest {

    @Test
    fun `personal never requires sign-in and keeps the Claude push`() {
        assertFalse(BuildConfig.REQUIRE_SIGN_IN)
        assertTrue(BuildConfig.CLAUDE)
    }
}
