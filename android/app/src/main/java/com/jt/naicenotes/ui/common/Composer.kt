package com.jt.naicenotes.ui.common

import android.Manifest
import android.content.pm.PackageManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jt.naicenotes.R
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.ui.theme.ArmedGreen
import com.jt.naicenotes.ui.theme.Brand
import com.jt.naicenotes.ui.theme.HintBackground
import com.jt.naicenotes.ui.theme.HintText
import com.jt.naicenotes.ui.theme.RecordingRed
import com.jt.naicenotes.ui.voice.VoiceRecorder
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/** Finger travel that cancels (left) or locks (up) a held recording, as in WhatsApp. */
private val CANCEL_DISTANCE = 110.dp
private val LOCK_DISTANCE = 80.dp

/** A press shorter than this was a tap: it shows the hint instead of sending. */
private const val MIN_HOLD_MS = 500L

/** A memo stops and sends itself at two minutes, the voice-notes function's limit. */
private const val MAX_RECORDING_MS = 120_000L

private const val BARS = 28

private const val HOLD_HINT = "Hold to record, release to send"

private sealed interface Recording {
    /** The finger is still down; [dx]/[dy] are how far it slid left/up (≤ 0), in px. */
    data class Held(val dx: Float, val dy: Float) : Recording

    /** Slid up into the lock: recording hands-free, the mic is now the send button. */
    data object Locked : Recording
}

/** The memo in progress, outside Compose state: the gesture and the timer both reach it. */
private class RecordingSession {
    var recorder: VoiceRecorder? = null

    /** The press in progress on the mic: when it started and whether it began while locked. */
    var pressAt: Long = 0L
    var pressWasLocked: Boolean = false
    var pressed: Boolean = false
}

/**
 * Boxed composer with its own tool rail: the input, then timer, recipe scan and the Claude
 * checkbox, and send. Used by the home screen, the widget's quick-add and the share target, so
 * adding a note looks the same from everywhere; each passes only the tools it has.
 *
 * The timer arms green and clears on submit — unlike the sticky Claude checkbox. A note that leaves
 * for Claude never comes back, so whichever of the two is armed puts the other out of reach.
 *
 * With nothing typed and [onVoice] given, send becomes a mic (WhatsApp's gesture, as in the PWA):
 * hold to record and let go to send, slide left to throw it away, slide up to lock and keep
 * recording hands-free. A plain tap only shows the hint. The mic stays one node for the whole hold
 * so the gesture that started it sees the release.
 */
@Composable
fun Composer(
    section: Section,
    now: Long,
    onSubmit: (text: String, schedule: PendingSchedule, sendToClaude: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    initialText: String = "",
    showClaude: Boolean = false,
    onScan: (() -> Unit)? = null,
    onVoice: ((File) -> Unit)? = null,
    onVoiceError: (String) -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    val brand = Brand.colors
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val cancelPx = with(density) { CANCEL_DISTANCE.toPx() }
    val lockPx = with(density) { LOCK_DISTANCE.toPx() }

    var text by rememberSaveable { mutableStateOf(initialText) }
    // Sticky on purpose: capturing a run of tasks for Claude shouldn't mean re-arming the
    // toggle for every one of them.
    var sendToClaude by rememberSaveable { mutableStateOf(false) }
    // Not sticky, unlike the Claude checkbox: a due date belongs to one note, and inheriting
    // it silently is a bug you don't notice until the evidence is below a divider.
    var schedule by remember { mutableStateOf(PendingSchedule()) }
    var schedulingOpen by remember { mutableStateOf(false) }

    var recording by remember { mutableStateOf<Recording?>(null) }
    var levels by remember { mutableStateOf(emptyList<Float>()) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var hint by remember { mutableStateOf<String?>(null) }
    val session = remember { RecordingSession() }
    val latestOnVoice by rememberUpdatedState(onVoice)
    val latestOnVoiceError by rememberUpdatedState(onVoiceError)

    val showMic = onVoice != null && text.isBlank() && !sendToClaude

    fun submit() {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed, schedule, sendToClaude)
            text = ""
            schedule = PendingSchedule()
        }
    }

    // ── Recording ──

    fun reset() {
        session.recorder = null
        session.pressed = false
        recording = null
        levels = emptyList()
        elapsed = 0L
    }

    fun begin(locked: Boolean) {
        if (session.recorder != null) return
        val r = VoiceRecorder(context)
        try {
            r.start()
        } catch (e: Exception) {
            latestOnVoiceError("Couldn't start the microphone.")
            return
        }
        session.recorder = r
        hint = null
        recording = if (locked) Recording.Locked else Recording.Held(0f, 0f)
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun cancel() {
        session.recorder?.cancel()
        reset()
    }

    fun send() {
        val r = session.recorder ?: return
        reset()
        val audio = r.finish()
        if (audio != null) {
            latestOnVoice?.invoke(audio)
        } else {
            latestOnVoiceError("Nothing was recorded. Hold a little longer and try again.")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hint = if (granted) HOLD_HINT else "Allow the microphone to record voice notes."
    }

    fun down() {
        val current = recording
        if (current == null &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        session.pressed = true
        session.pressAt = System.currentTimeMillis()
        session.pressWasLocked = current == Recording.Locked
        if (current == null) begin(locked = false)
    }

    fun move(dxRaw: Float, dyRaw: Float) {
        if (!session.pressed || recording !is Recording.Held) return
        val dx = min(0f, dxRaw)
        val dy = min(0f, dyRaw)
        when {
            dx < -cancelPx -> cancel()
            dy < -lockPx -> {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                recording = Recording.Locked
            }
            else -> recording = Recording.Held(dx, dy)
        }
    }

    fun up() {
        val wasPressed = session.pressed
        session.pressed = false
        val current = recording
        if (!wasPressed || current == null) return
        if (session.pressWasLocked) {
            send() // the mic is the send button while locked
            return
        }
        if (current == Recording.Locked) return // just slid up into the lock
        if (System.currentTimeMillis() - session.pressAt >= MIN_HOLD_MS) {
            send()
        } else {
            cancel()
            hint = HOLD_HINT
        }
    }

    // Timer, level bars and the two-minute cap.
    LaunchedEffect(recording != null) {
        if (recording == null) return@LaunchedEffect
        while (true) {
            delay(100)
            val r = session.recorder ?: break
            val ms = System.currentTimeMillis() - r.startedAt
            elapsed = ms
            levels = (levels + r.level()).takeLast(BARS)
            if (ms >= MAX_RECORDING_MS) {
                send()
                break
            }
        }
    }

    // Leaving the app ends the recording: send what there is rather than lose it, unless it was
    // too short to be anything. Leaving the screen throws it away.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_STOP) return@LifecycleEventObserver
            val r = session.recorder ?: return@LifecycleEventObserver
            if (System.currentTimeMillis() - r.startedAt >= MIN_HOLD_MS) send() else cancel()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.recorder?.cancel()
            session.recorder = null
        }
    }

    LaunchedEffect(hint) {
        if (hint != null) {
            delay(2_500)
            hint = null
        }
    }

    if (schedulingOpen) {
        ScheduleDialog(
            initial = schedule,
            now = now,
            onDismiss = { schedulingOpen = false },
            onConfirm = { schedule = it; schedulingOpen = false },
        )
    }

    val shape = RoundedCornerShape(14.dp)
    val held = recording as? Recording.Held
    val borderColor = when {
        recording != null -> RecordingRed
        text.isNotEmpty() -> brand.accent
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .border(width = 1.5.dp, color = borderColor, shape = shape),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                // BasicTextField rather than Material's TextField: the latter forces a 56dp min
                // height, which eats list rows once the keyboard is up.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 3.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (text.isEmpty()) {
                        Text(
                            text = when {
                                sendToClaude -> "Send to Claude"
                                schedule.isArmed -> "Add to ${section.name}, scheduled"
                                section.hasEmoji -> "Add to ${section.glyph} ${section.name}"
                                else -> "Add to ${section.name}"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(brand.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { submit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier),
                    )
                }
                // Covers the input rather than replacing it, so a raised keyboard stays up.
                if (recording != null) {
                    VoiceStatus(
                        elapsed = elapsed,
                        levels = levels,
                        modifier = Modifier
                            .matchParentSize()
                            .background(MaterialTheme.colorScheme.surface),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                when {
                    recording == Recording.Locked -> ToolButton(
                        onClick = { cancel() },
                        description = "Delete recording",
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    held != null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(40.dp)
                            .padding(start = 4.dp)
                            .graphicsLayer {
                                translationX = held.dx
                                alpha = (1f + held.dx / cancelPx).coerceIn(0f, 1f)
                            },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            "Slide to cancel",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> {
                        ToolButton(
                            onClick = { schedulingOpen = true },
                            enabled = !sendToClaude,
                            armed = schedule.isArmed,
                            description = when {
                                sendToClaude -> "Timer unavailable while sending to Claude"
                                schedule.isArmed -> "Timer set — tap to change"
                                else -> "Timer"
                            },
                        ) {
                            Icon(
                                Icons.Filled.DateRange,
                                contentDescription = null,
                                tint = when {
                                    sendToClaude -> MaterialTheme.colorScheme.outlineVariant
                                    schedule.isArmed -> ArmedGreen
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        if (onScan != null) {
                            ToolButton(onClick = onScan, description = "Scan recipe") {
                                Icon(
                                    painter = painterResource(R.drawable.ic_photo_camera),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                        if (showClaude) {
                            ClaudeToggle(
                                on = sendToClaude,
                                enabled = !schedule.isArmed,
                                onToggle = { sendToClaude = !sendToClaude },
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (recording != null || showMic) {
                    MicButton(
                        held = held != null,
                        locked = recording == Recording.Locked,
                        onDown = { down() },
                        onMove = { dx, dy -> move(dx, dy) },
                        onUp = { up() },
                        onCancel = { if (recording is Recording.Held) cancel() },
                    )
                } else {
                    SendButton(enabled = text.isNotBlank(), onClick = { submit() })
                }
            }
        }

        // Above the composer, over the list: the lock rides over the mic while held, the hint
        // sits where the lock would.
        if (held != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 6.dp)
                    .floatAbove(10.dp)
                    .graphicsLayer {
                        translationY = held.dy
                        alpha = min(1f, 0.6f - held.dy / lockPx)
                    }
                    .width(40.dp)
                    .shadow(2.dp, RoundedCornerShape(20.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(top = 8.dp, bottom = 4.dp),
            ) {
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                Icon(Icons.Filled.Lock, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            }
        }
        val shownHint = hint
        if (shownHint != null && recording == null) {
            Text(
                text = shownHint,
                color = HintText,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .floatAbove(8.dp)
                    .widthIn(max = 280.dp)
                    .shadow(4.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(HintBackground)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = shownHint },
            )
        }
    }
}

/**
 * Places the content above the top of where it's laid out, [gap] clear of it, without taking any
 * height itself: the lock and the hint sit over the list, not inside the composer.
 */
private fun Modifier.floatAbove(gap: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(placeable.width, 0) {
        placeable.place(0, -placeable.height - gap.roundToPx())
    }
}

@Composable
private fun ToolButton(
    onClick: () -> Unit,
    description: String,
    enabled: Boolean = true,
    armed: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .then(if (armed) Modifier.background(ArmedGreen.copy(alpha = 0.18f)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = description
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * Available in every section: where a note goes is decided per note, not by a setting on the
 * section you happen to be standing in. Still offered with no Claude section configured — the
 * note is sent either way, it just can't be kept, and the confirmation says so.
 */
@Composable
private fun ClaudeToggle(on: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val brand = Brand.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onToggle)
            .padding(horizontal = 7.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (on) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Send to Claude, on",
                tint = brand.accent,
                modifier = Modifier.size(17.dp),
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_widget_check_off),
                contentDescription = if (enabled) "Send to Claude, off" else "Send to Claude unavailable while a timer is set",
                tint = if (enabled) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(17.dp),
            )
        }
        Text(
            text = "Claude",
            style = MaterialTheme.typography.labelLarge,
            color = when {
                on -> brand.accentInk
                !enabled -> MaterialTheme.colorScheme.outlineVariant
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun SendButton(enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (enabled) Brand.colors.accent else MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                contentDescription = "Add"
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Filled.Send,
            contentDescription = null,
            tint = if (enabled) Color.White else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(17.dp),
        )
    }
}

/**
 * The mic, and while locked the send button for the memo. One node through the whole gesture:
 * the press that starts a recording is the one whose release sends it.
 */
@Composable
private fun MicButton(
    held: Boolean,
    locked: Boolean,
    onDown: () -> Unit,
    onMove: (dx: Float, dy: Float) -> Unit,
    onUp: () -> Unit,
    onCancel: () -> Unit,
) {
    val down by rememberUpdatedState(onDown)
    val move by rememberUpdatedState(onMove)
    val up by rememberUpdatedState(onUp)
    val cancelled by rememberUpdatedState(onCancel)
    val scale by animateFloatAsState(if (held) 1.4f else 1f, tween(150), label = "micScale")
    val fill by animateColorAsState(if (held) RecordingRed else Brand.colors.accent, tween(150), label = "micFill")

    Box(
        modifier = Modifier
            .size(40.dp)
            // Before the scale, so the finger's travel is measured unscaled.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    first.consume()
                    down()
                    var released = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == first.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            released = true
                            break
                        }
                        change.consume()
                        val delta = change.position - first.position
                        move(delta.x, delta.y)
                    }
                    if (released) up() else cancelled()
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(fill)
            .semantics {
                contentDescription = if (locked) "Send recording" else "Record a voice note"
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        if (locked) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
        } else {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}

/** Red dot, elapsed time and the level bars, over the input while recording. */
@Composable
private fun VoiceStatus(elapsed: Long, levels: List<Float>, modifier: Modifier = Modifier) {
    val blink = rememberInfiniteTransition(label = "recDot")
    val dotAlpha by blink.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "recDotAlpha",
    )
    val seconds = elapsed / 1000
    Row(
        modifier = modifier.padding(start = 14.dp, end = 14.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .graphicsLayer { alpha = dotAlpha }
                .clip(CircleShape)
                .background(RecordingRed),
        )
        Text(
            text = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}",
            style = TextStyle(fontSize = 15.sp, fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.widthIn(min = 38.dp),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .height(24.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val padded = List(BARS - levels.size) { 0f } + levels
            padded.forEach { level ->
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(maxOf(3, (level * 22).roundToInt()).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brand.colors.accent),
                )
            }
        }
    }
}
