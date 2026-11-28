package com.jt.naicenotes.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The brand coral as stored in `sections.color`, the same signed ARGB int as the PWA's
 * `BRAND_COLOR` (`0xfff0806a | 0`). Neither app paints with the column any more, but it syncs,
 * so new sections are still written with a value.
 */
const val BRAND_COLOR: Int = 0xFFF0806A.toInt()

/** The brand coral, for fills: ticks, the send and mic buttons, tile washes. */
val Coral = Color(0xFFF0806A)

/** Coral deep enough for text on a light surface (4.9:1 on white). */
val CoralDeep = Color(0xFFD4503A)

/**
 * "This came due". Fixed rather than coral: due-ness has to mean the same thing everywhere and
 * must never read as the app's accent.
 */
val DueAmber = Color(0xFFFFB300)

/** A schedule is armed (composer timer, voice review dates). One colour for "on". */
val ArmedGreen = Color(0xFF4CAF50)

/** Recording, as in every voice-message UI. */
val RecordingRed = Color(0xFFE53935)

/** Dark bubble for snackbar-style hints, the same in both themes. */
val HintBackground = Color(0xFF313033)
val HintText = Color(0xFFF4EFF4)

/**
 * The fixed colours that sit beside the dynamic Material You neutrals. Mirrors the PWA's tokens
 * (`--accent`, `--accent-ink`, `--rail-bg`) so both apps read the same.
 */
@Immutable
data class BrandColors(
    /** Coral for fills. */
    val accent: Color,
    /** Coral for text and letters on the surface: deeper in light mode, the brand coral in dark. */
    val accentInk: Color,
    /** The section rail: a light grey sidebar in light mode, near-black in dark. */
    val rail: Color,
    /** Text on the rail's count badge, which is filled with [accentInk]. */
    val onBadge: Color,
)

internal val LightBrand = BrandColors(
    accent = Coral,
    accentInk = CoralDeep,
    rail = Color(0xFFF4F3F6),
    onBadge = Color.White,
)

internal val DarkBrand = BrandColors(
    accent = Coral,
    accentInk = Coral,
    rail = Color(0xFF0E0E11),
    onBadge = Color(0xFF131316),
)

internal val LocalBrandColors = staticCompositionLocalOf { LightBrand }

object Brand {
    val colors: BrandColors
        @Composable get() = LocalBrandColors.current
}
