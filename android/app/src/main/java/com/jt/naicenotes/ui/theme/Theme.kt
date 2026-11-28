package com.jt.naicenotes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext

/**
 * Dynamic (Material You) neutrals with the brand coral as the one accent. There is no
 * fixed-palette fallback: minSdk is 34, so dynamic colour is guaranteed.
 *
 * Only the roles that carry an accent are overridden — `primary` (text buttons, switches, the
 * date picker, focused fields), `inversePrimary` (the snackbar action) and `secondaryContainer`
 * (a selected filter chip) — so dialogs and pickers wear coral like the PWA's sheets, while
 * surfaces, outlines and text still follow the wallpaper. Section colours are not used for
 * painting any more; see [BRAND_COLOR].
 */
@Composable
fun NaiceNotesTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val scheme = if (darkTheme) {
        dynamic.copy(
            primary = Coral,
            onPrimary = Color(0xFF131316),
            inversePrimary = CoralDeep,
            secondaryContainer = Coral.copy(alpha = 0.18f).compositeOver(dynamic.surface),
            onSecondaryContainer = dynamic.onSurface,
        )
    } else {
        dynamic.copy(
            primary = CoralDeep,
            onPrimary = Color.White,
            inversePrimary = Coral,
            secondaryContainer = Coral.copy(alpha = 0.18f).compositeOver(dynamic.surface),
            onSecondaryContainer = dynamic.onSurface,
        )
    }
    CompositionLocalProvider(LocalBrandColors provides if (darkTheme) DarkBrand else LightBrand) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography,
            content = content,
        )
    }
}
