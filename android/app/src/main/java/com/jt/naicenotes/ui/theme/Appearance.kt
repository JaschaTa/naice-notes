package com.jt.naicenotes.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The Appearance setting in Account, as the PWA's `theme.ts`: follow the phone (the default), or always light or dark. */
enum class Appearance(val label: String, val stored: String) {
    SYSTEM("Automatic", "system"),
    LIGHT("Light", "light"),
    DARK("Dark", "dark"),
    ;

    companion object {
        fun from(stored: String?): Appearance = entries.firstOrNull { it.stored == stored } ?: SYSTEM
    }
}

/**
 * Where the setting lives, per phone. Plain SharedPreferences rather than [com.jt.naicenotes.ui.util.UiPrefs]'
 * DataStore: the theme has to be known for the very first frame, and DataStore only answers
 * asynchronously, so a phone set to Dark would flash light on every launch.
 */
object AppearancePref {
    private const val PREFS = "ui_appearance"
    private const val KEY = "appearance"

    @Volatile
    private var state: MutableStateFlow<Appearance>? = null

    fun observe(context: Context): StateFlow<Appearance> = flow(context).asStateFlow()

    fun set(context: Context, appearance: Appearance) {
        prefs(context).edit().putString(KEY, appearance.stored).apply()
        flow(context).value = appearance
    }

    private fun flow(context: Context): MutableStateFlow<Appearance> =
        state ?: synchronized(this) {
            state ?: MutableStateFlow(Appearance.from(prefs(context).getString(KEY, null))).also { state = it }
        }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
