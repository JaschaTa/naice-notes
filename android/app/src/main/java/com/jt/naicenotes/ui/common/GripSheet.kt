package com.jt.naicenotes.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.launch
import kotlin.math.min

/** A drag this far down (of the sheet's height), or a flick, closes or collapses it. */
private const val CLOSE_FRACTION = 0.25f
private val EXPAND_DISTANCE = 60.dp
private const val FLICK_DP_PER_MS = 0.5f
private const val SETTLE_MS = 200

/** A normal (not expanded) sheet is at most this much of the screen, as the PWA's `.sheet`. */
private const val MAX_FRACTION = 0.88f

/** The drag in progress: the height it started from and how far it has gone (+ is down), in px. */
private class SheetDrag {
    var active = false
    var h0 = 0f
    var dy = 0f
}

/**
 * A bottom sheet, a port of the PWA's `pwa/src/ui/Sheet.tsx` with the same thresholds. Dragging
 * up opens it to full height, down closes it; from full height, down first goes back to normal,
 * unless the sheet opened at full height ([full]: a page rather than a dialog, which closes in
 * one go).
 *
 * The grip always takes the drag, and so does the body, as long as it isn't a scroll: down only
 * while the body is scrolled to the top, up only while the sheet isn't at full height yet. That's
 * nested scrolling — the sheet gets what the content's own scroll leaves over — so "scrolled to
 * the top" needs no bookkeeping, and a drag cancels the tap it started on, as the web's 8 px rule
 * does. A body without a scroller of its own still drags, through an empty one around it.
 *
 * Tapping the scrim closes it unless [scrimCloses] is false — for a sheet holding work a stray
 * tap shouldn't throw away. Dragging down and back still close: both are deliberate.
 *
 * Material's ModalBottomSheet was used first and didn't fit: guarding it against the scrim also
 * stopped the drag (it snapped back), and it has no state taller than its content.
 *
 * [content] gets `close`, which plays the sheet out before calling [onDismiss].
 */
@Composable
fun GripSheet(
    onDismiss: () -> Unit,
    scrimCloses: Boolean = true,
    label: String? = null,
    full: Boolean = false,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Starts far below the screen; rises once the sheet's height is known.
    val offset = remember { Animatable(100_000f) }
    val scrim = remember { Animatable(0f) }
    var expanded by remember { mutableStateOf(full) }
    /** The sheet's height while a drag (or its settle) sizes it, in px; null when the layout does. */
    var dragHeight by remember { mutableStateOf<Float?>(null) }
    var sheetHeight by remember { mutableFloatStateOf(0f) }
    var fullHeight by remember { mutableFloatStateOf(0f) }
    var grip by remember { mutableStateOf(Rect.Zero) }
    var closing by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestScrimCloses by rememberUpdatedState(scrimCloses)
    val drag = remember { SheetDrag() }
    val expandPx = with(density) { EXPAND_DISTANCE.toPx() }
    val flick = FLICK_DP_PER_MS * density.density

    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            launch { scrim.animateTo(0f, tween(SETTLE_MS)) }
            offset.animateTo(sheetHeight + 1f, tween(SETTLE_MS))
            latestDismiss()
        }
    }

    fun startDrag() {
        drag.active = true
        drag.h0 = sheetHeight
        drag.dy = 0f
    }

    /** Down moves the sheet; up grows it under the finger, up to full height. */
    fun dragBy(delta: Float) {
        drag.dy += delta
        val dy = drag.dy
        if (dy > 0f) {
            dragHeight = null
            scope.launch { offset.snapTo(dy) }
        } else {
            scope.launch { offset.snapTo(0f) }
            if (!expanded) dragHeight = min(fullHeight, drag.h0 - dy)
        }
    }

    /** [speed] in px per ms, + is down. */
    fun endDrag(speed: Float) {
        drag.active = false
        val dy = drag.dy
        val goesDown = dy > drag.h0 * CLOSE_FRACTION || speed > flick
        val goesUp = -dy > expandPx || speed < -flick
        if (dy > 0f && goesDown && (!expanded || full)) {
            close()
            return
        }
        scope.launch { offset.animateTo(0f, tween(SETTLE_MS)) }
        if (dy > 0f && goesDown) {
            expanded = false
        } else if (dy < 0f && goesUp) {
            expanded = true
        }
        // Settle the height: on to full height, or back to where it started.
        val from = dragHeight
        if (from != null) {
            val to = if (expanded) fullHeight else drag.h0
            scope.launch {
                Animatable(from).animateTo(to, tween(SETTLE_MS)) { dragHeight = value }
                dragHeight = null
            }
        }
    }

    // The body's drags: what the content's own scroll doesn't take.
    val bodyDrag = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || closing) return Offset.Zero
                val y = available.y
                // Already moving the sheet: it keeps the finger, either way.
                if (drag.active) {
                    dragBy(y)
                    return Offset(0f, y)
                }
                // Up while the sheet isn't at full height yet: it grows before anything scrolls.
                if (y < 0f && !expanded) {
                    startDrag()
                    dragBy(y)
                    return Offset(0f, y)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || closing) return Offset.Zero
                // Down with the content already at its top.
                if (available.y > 0f && !drag.active) {
                    startDrag()
                    dragBy(available.y)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!drag.active) return Velocity.Zero
                endDrag(available.y / 1000f)
                return available
            }
        }
    }

    LaunchedEffect(sheetHeight > 0f) {
        if (sheetHeight <= 0f) return@LaunchedEffect
        offset.snapTo(sheetHeight)
        launch { scrim.animateTo(1f, tween(SETTLE_MS)) }
        offset.animateTo(0f, tween(SETTLE_MS))
    }

    Dialog(
        onDismissRequest = { close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The scrim is drawn here, fading with the sheet; the platform's own dim would double it.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        val topGap = WindowInsets.statusBars.getTop(density) + with(density) { 12.dp.toPx() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { fullHeight = it.height - topGap }
                // The grip: on the full-screen box, which never moves, so the finger's travel is
                // measured against the screen rather than against the sheet it is moving.
                // Initial pass: a drag that starts on the grip is the sheet's, not its content's.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (closing || !grip.contains(down.position)) return@awaitEachGesture
                        down.consume()
                        startDrag()
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragBy(change.position.y - down.position.y - drag.dy)
                        }
                        endDrag(tracker.calculateVelocity().y / 1000f)
                    }
                },
        ) {
            val maxNormal = maxHeight * MAX_FRACTION
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrim.value }
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { if (latestScrimCloses) close() },
            )
            val height = dragHeight
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        when {
                            height != null -> Modifier.height(with(density) { height.toDp() })
                            expanded -> Modifier.height(with(density) { fullHeight.toDp() })
                            else -> Modifier.heightIn(max = maxNormal)
                        },
                    )
                    .onSizeChanged { sheetHeight = it.height.toFloat() }
                    .graphicsLayer { translationY = offset.value }
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    // Swallows taps, so only the scrim around the sheet reaches the scrim.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .nestedScroll(bodyDrag)
                    .semantics { if (label != null) paneTitle = label },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { grip = it.boundsInRoot() }
                        .padding(top = 8.dp, bottom = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        // An empty scroller, so a body without one of its own drags the sheet too.
                        .scrollable(rememberScrollableState { 0f }, Orientation.Vertical)
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                ) {
                    // No Surface here, so nothing else sets the content colour: without this,
                    // text and icons that don't name a colour come out black in dark mode.
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                        content(::close)
                    }
                }
            }
        }
    }
}
