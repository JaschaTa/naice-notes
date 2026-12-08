package com.jt.naicenotes.ui.theme

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
fun NaiceNotesTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    // Account → Appearance: the phone's setting, or always light or dark.
    val appearance by remember(context) { AppearancePref.observe(context) }.collectAsState()
    val darkTheme = when (appearance) {
        Appearance.SYSTEM -> isSystemInDarkTheme()
        Appearance.LIGHT -> false
        Appearance.DARK -> true
    }
    // The status and navigation bar icons follow the app, not the phone: dark icons on a light
    // app even when the phone is in dark mode, and the other way round.
    val activity = context.findActivity()
    LaunchedEffect(activity, darkTheme) {
        activity?.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme },
        )
    }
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

/** The scrims `enableEdgeToEdge` puts behind three-button navigation by default (androidx.activity). */
private val LIGHT_SCRIM = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
