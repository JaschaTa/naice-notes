package com.jt.naicenotes.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

/** Waits longer than this are re-planned after each re-read anyway. */
private const val MAX_WAIT_MS = 6 * 60 * 60 * 1000L

/**
 * The clock the list/Later split is judged against, a port of the PWA's `useNow`: re-read when
 * the app comes back to the foreground, and at [wakeAt] — the moment the next note in Later comes
 * back — so it shows up while the app is open. Nothing else ticks on purpose: a foreground ticker
 * would reshuffle the list under a finger mid-drag.
 *
 * Hoist this **once** per screen and pass the value down. Anything that calls
 * `System.currentTimeMillis()` inline instead can disagree with it within a single frame, and
 * a list whose partition disagrees with its own counts is the bug this exists to prevent.
 */
@Composable
fun rememberNow(wakeAt: Long? = null): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        now.longValue = System.currentTimeMillis()
    }
    LaunchedEffect(wakeAt, now.longValue) {
        if (wakeAt == null) return@LaunchedEffect
        delay(minOf(MAX_WAIT_MS, maxOf(0L, wakeAt - System.currentTimeMillis()) + 50))
        now.longValue = System.currentTimeMillis()
    }
    return now
}
