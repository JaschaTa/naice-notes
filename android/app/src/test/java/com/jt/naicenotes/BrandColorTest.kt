package com.jt.naicenotes

import androidx.compose.ui.graphics.toArgb
import com.jt.naicenotes.ui.theme.BRAND_COLOR
import com.jt.naicenotes.ui.theme.Coral
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * New sections are written with the brand colour, and `sections.color` syncs. The PWA writes
 * `0xfff0806a | 0`, so both apps must store exactly the same signed int, and it must be the
 * coral both of them paint with.
 */
class BrandColorTest {

    @Test
    fun `brand colour is stored as the PWA stores it`() {
        assertEquals(-1015702, BRAND_COLOR)
    }

    @Test
    fun `brand colour is the coral the app paints with`() {
        assertEquals(BRAND_COLOR, Coral.toArgb())
    }
}
