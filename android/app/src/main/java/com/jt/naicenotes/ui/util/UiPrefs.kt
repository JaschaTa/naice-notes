package com.jt.naicenotes.ui.util

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Its own store rather than a key inside `widget_prefs` — DataStore throws if the same file name
 * is created twice in a process, and these two have nothing to do with each other.
 */
private val Context.uiDataStore by preferencesDataStore(name = "ui_prefs")

/** Durable UI state that isn't worth a database row but should survive a restart. */
object UiPrefs {
    private val RAIL_COLLAPSED = booleanPreferencesKey("rail_collapsed")

    fun observeRailCollapsed(context: Context): Flow<Boolean> =
        context.uiDataStore.data.map { it[RAIL_COLLAPSED] == true }

    suspend fun setRailCollapsed(context: Context, collapsed: Boolean) {
        context.uiDataStore.edit { it[RAIL_COLLAPSED] = collapsed }
    }

    /** Whether this account dismissed the welcome card on this phone, as the PWA's `welcomed.<user>`. */
    fun observeWelcomed(context: Context, userId: String): Flow<Boolean> =
        context.uiDataStore.data.map { it[welcomedKey(userId)] == true }

    suspend fun setWelcomed(context: Context, userId: String) {
        context.uiDataStore.edit { it[welcomedKey(userId)] = true }
    }

    private fun welcomedKey(userId: String) = booleanPreferencesKey("welcomed.$userId")

    /** The public build's sign-out and account switch: nothing of the last account stays, not even its id. */
    suspend fun clearAll(context: Context) {
        context.uiDataStore.edit { it.clear() }
    }

    /** Whether a section's Later is open, per section and phone, as the PWA's `laterOpen.<section>`. Closed by default. */
    fun observeLaterOpen(context: Context, sectionId: Long): Flow<Boolean> =
        context.uiDataStore.data.map { it[laterOpenKey(sectionId)] == true }

    suspend fun setLaterOpen(context: Context, sectionId: Long, open: Boolean) {
        context.uiDataStore.edit { it[laterOpenKey(sectionId)] = open }
    }

    private fun laterOpenKey(sectionId: Long) = booleanPreferencesKey("laterOpen.$sectionId")

    /**
     * The clock this phone last judged the list with, per account (`local` while signed out), as
     * the PWA's `lastLook.<user>`: notes whose date passed since then come back to the top.
     */
    suspend fun lastLook(context: Context, account: String): Long? =
        context.uiDataStore.data.first()[lastLookKey(account)]

    suspend fun setLastLook(context: Context, account: String, at: Long) {
        context.uiDataStore.edit { it[lastLookKey(account)] = at }
    }

    private fun lastLookKey(account: String) = longPreferencesKey("lastLook.$account")
}
