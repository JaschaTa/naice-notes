package com.jt.naicenotes.ui.voice

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jt.naicenotes.R
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.sync.voiceError
import com.jt.naicenotes.data.voice.VoiceChange
import com.jt.naicenotes.data.voice.VoiceResult
import com.jt.naicenotes.data.voice.VoiceTarget
import com.jt.naicenotes.data.voice.buildContext
import com.jt.naicenotes.data.voice.item
import com.jt.naicenotes.data.voice.resolveProposal
import com.jt.naicenotes.ui.common.PendingSchedule
import com.jt.naicenotes.ui.common.ScheduleDialog
import com.jt.naicenotes.ui.common.SectionTile
import com.jt.naicenotes.ui.theme.ArmedGreen
import com.jt.naicenotes.ui.theme.BRAND_COLOR
import com.jt.naicenotes.ui.theme.Brand
import com.jt.naicenotes.ui.util.formatDueRelative
import com.jt.naicenotes.ui.util.rememberApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One proposed change as the review holds it: kept or not, with the user's edits. */
private data class Row(val change: VoiceChange, val include: Boolean)

private sealed interface SheetState {
    data object Analysing : SheetState
    data class Review(val transcript: String, val rows: List<Row>) : SheetState
    data class Failed(val message: String) : SheetState
}

/** A group in the review: an existing list, or one the proposal creates (by its row index). */
private sealed interface Group {
    data class Existing(val section: Section) : Group
    data class New(val change: VoiceChange.NewList, val index: Int) : Group
}

/**
 * A voice memo's proposal for review, grouped by list — a port of the PWA's `VoiceSheet`. A
 * waiting state while the model listens, then lines to untick or edit. New notes are editable and
 * carry a date chip that opens the timer dialog; tick-offs, unticks and timer changes on existing
 * notes can only be kept or dropped. Lists shared with others are marked, so nothing lands in one
 * unnoticed. Nothing is written until Apply, and then in one batch the caller can undo.
 *
 * Owns [audio] and deletes it when it closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceSheet(
    audio: File,
    currentSectionId: Long?,
    onApplied: (VoiceResult, List<VoiceChange>) -> Unit,
    onClose: () -> Unit,
) {
    val app = rememberApp()
    val repo = app.repository
    val sync = app.sync
    val scope = rememberCoroutineScope()
    val sections by repo.observeSections().collectAsStateWithLifecycle(initialValue = emptyList())
    val spaces by remember(sync) { sync.spaces }.collectAsStateWithLifecycle(initialValue = emptyList())
    val sharedSpaces = spaces.filter { it.kind == "shared" }.mapTo(mutableSetOf()) { it.id }

    var state by remember { mutableStateOf<SheetState>(SheetState.Analysing) }
    var attempt by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(audio) { onDispose { audio.delete() } }

    LaunchedEffect(audio, attempt) {
        state = SheetState.Analysing
        state = try {
            val bytes = withContext(Dispatchers.IO) { audio.readBytes() }
            val ctx = buildContext(repo.observeSections().first(), repo.listAllItems(), currentSectionId, System.currentTimeMillis())
            val wire = sync.voiceNotes(bytes, ctx.wire).getOrThrow()
            // Matched against the lists as they are now, not as they were when it was sent.
            val p = resolveProposal(wire, ctx, repo.observeSections().first(), repo.listAllItems(), System.currentTimeMillis())
            SheetState.Review(p.transcript, p.changes.map { Row(it, include = it !is VoiceChange.Existing) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SheetState.Failed(voiceError(e))
        }
    }

    val review = state as? SheetState.Review
    // A reviewed proposal is work: only Discard or Apply closes it, not a stray tap on the scrim.
    val guarded = !closing && review != null && review.rows.isNotEmpty() &&
        !review.rows.all { it.change is VoiceChange.Existing }
    val guardedNow by rememberUpdatedState(guarded)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !guardedNow },
    )

    fun close() {
        closing = true
        scope.launch { sheetState.hide() }.invokeOnCompletion { onClose() }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .imePadding(),
        ) {
            when (val s = state) {
                SheetState.Analysing -> {
                    Title("Listening…")
                    ListeningWave()
                    Text(
                        "Sorting your notes into lists…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Actions { TextButton(onClick = { close() }) { Text("Cancel") } }
                }
                is SheetState.Failed -> {
                    Title("Couldn't sort that")
                    Text(s.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Actions {
                        TextButton(onClick = { close() }) { Text("Discard") }
                        TextButton(onClick = { attempt++ }) { Text("Try again") }
                    }
                }
                is SheetState.Review -> if (s.rows.isEmpty()) {
                    Title("Nothing to change")
                    Text(
                        "That didn't sound like a note, a list, or something done.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (s.transcript.isNotEmpty()) Transcript(s.transcript, Modifier.padding(top = 10.dp))
                    Actions { TextButton(onClick = { close() }) { Text("Close") } }
                } else {
                    ReviewContent(
                        review = s,
                        sections = sections,
                        sharedSpaces = sharedSpaces,
                        busy = busy,
                        onUpdate = { i, row -> state = s.copy(rows = s.rows.toMutableList().also { it[i] = row }) },
                        onEditDate = { editing = it },
                        onDiscard = { close() },
                        onApply = { changes ->
                            busy = true
                            scope.launch {
                                val result = repo.applyVoice(changes)
                                onApplied(result, changes)
                                close()
                            }
                        },
                    )
                }
            }
        }
    }

    val editIndex = editing
    val editRow = editIndex?.let { review?.rows?.getOrNull(it) }
    val dated = editRow?.change
    if (review != null && editIndex != null && (dated is VoiceChange.Add || dated is VoiceChange.Schedule)) {
        val (dueAt, repeatWeeks) = when (dated) {
            is VoiceChange.Add -> dated.dueAt to dated.repeatWeeks
            is VoiceChange.Schedule -> dated.dueAt to dated.repeatWeeks
            else -> null to null
        }
        ScheduleDialog(
            initial = PendingSchedule(dueAt, repeatWeeks),
            now = System.currentTimeMillis(),
            onDismiss = { editing = null },
            onConfirm = { picked ->
                val next = when (dated) {
                    is VoiceChange.Add -> dated.copy(dueAt = picked.dueAt, repeatWeeks = picked.repeatWeeks)
                    is VoiceChange.Schedule -> dated.copy(dueAt = picked.dueAt, repeatWeeks = picked.repeatWeeks)
                    else -> dated
                }
                state = review.copy(rows = review.rows.toMutableList().also { it[editIndex] = editRow.copy(change = next) })
                editing = null
            },
        )
    }
}

@Composable
private fun ColumnScope.ReviewContent(
    review: SheetState.Review,
    sections: List<Section>,
    sharedSpaces: Set<String>,
    busy: Boolean,
    onUpdate: (Int, Row) -> Unit,
    onEditDate: (Int) -> Unit,
    onDiscard: () -> Unit,
    onApply: (List<VoiceChange>) -> Unit,
) {
    val rows = review.rows
    fun listOn(key: String) = rows.any { it.change is VoiceChange.NewList && it.change.key == key && it.include }
    fun counts(r: Row): Boolean {
        val c = r.change
        if (!r.include) return false
        if (c is VoiceChange.Add) {
            val t = c.target
            if (t is VoiceTarget.ToNewList && !listOn(t.key)) return false
            if (c.text.isBlank()) return false
        }
        return true
    }
    val chosen = rows.filter(::counts)
    // Only notes already on their lists: nothing to apply, the sheet just says what was heard.
    val onlyExisting = rows.all { it.change is VoiceChange.Existing }

    // Existing lists in rail order, then the new ones in the order proposed.
    val groups = sections.filter { s -> rows.any { sectionOf(it.change) == s.id } }.map { Group.Existing(it) } +
        rows.mapIndexedNotNull { i, r -> (r.change as? VoiceChange.NewList)?.let { Group.New(it, i) } }

    Title(if (onlyExisting) "Already on your lists" else "Review changes")
    Column(
        modifier = Modifier
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
    ) {
        if (review.transcript.isNotEmpty()) Heard(review.transcript)
        groups.forEach { g ->
            val on = when (g) {
                is Group.Existing -> true
                is Group.New -> rows[g.index].include
            }
            val tile = when (g) {
                is Group.Existing -> g.section
                is Group.New -> Section(name = g.change.name, color = BRAND_COLOR, emoji = g.change.emoji)
            }
            Column(modifier = Modifier.padding(top = 14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                ) {
                    SectionTile(
                        section = tile,
                        size = 30.dp,
                        corner = 10.dp,
                        emojiSize = 16.sp,
                        letterSize = 14.sp,
                        letterWeight = FontWeight.Bold,
                        modifier = Modifier.alpha(if (on) 1f else 0.45f),
                    )
                    Text(
                        text = tile.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .alpha(if (on) 1f else 0.45f),
                    )
                    when (g) {
                        is Group.New -> Badge("New list", Brand.colors.accent.copy(alpha = 0.16f))
                        is Group.Existing -> if (g.section.spaceId in sharedSpaces) {
                            Badge("Shared", MaterialTheme.colorScheme.surfaceContainerHigh, shared = true)
                        }
                    }
                    if (g is Group.New) {
                        Spacer(Modifier.weight(1f))
                        Toggle(
                            on = on,
                            description = if (on) "Don't create this list" else "Create this list",
                            onClick = { onUpdate(g.index, rows[g.index].copy(include = !on)) },
                        )
                    }
                }
                rows.forEachIndexed { i, r ->
                    val belongs = when (g) {
                        is Group.Existing -> sectionOf(r.change) == g.section.id
                        is Group.New -> (r.change as? VoiceChange.Add)?.target == VoiceTarget.ToNewList(g.change.key)
                    }
                    if (!belongs) return@forEachIndexed
                    ChangeLine(
                        row = r,
                        disabled = !on,
                        onToggle = { onUpdate(i, r.copy(include = !r.include)) },
                        onText = { text -> (r.change as? VoiceChange.Add)?.let { onUpdate(i, r.copy(change = it.copy(text = text))) } },
                        onDate = { onEditDate(i) },
                    )
                }
            }
        }
    }
    Actions {
        if (onlyExisting) {
            Button(onClick = onDiscard) { Text("Close") }
        } else {
            TextButton(onClick = onDiscard) { Text("Discard") }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { onApply(chosen.map { (it.change as? VoiceChange.Add)?.let { a -> a.copy(text = a.text.trim()) } ?: it.change }) },
                enabled = !busy && chosen.isNotEmpty(),
            ) {
                Text(if (chosen.isEmpty()) "Apply" else "Apply ${chosen.size} ${if (chosen.size == 1) "change" else "changes"}")
            }
        }
    }
}

@Composable
private fun ChangeLine(
    row: Row,
    disabled: Boolean,
    onToggle: () -> Unit,
    onText: (String) -> Unit,
    onDate: () -> Unit,
) {
    val c = row.change
    val on = (row.include || c is VoiceChange.Existing) && !disabled
    val textColor = when {
        !on -> MaterialTheme.colorScheme.outline
        c is VoiceChange.Check || c is VoiceChange.Existing -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    val divider = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(divider, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            },
    ) {
        if (c is VoiceChange.Existing) {
            // Nothing to keep or drop: the note is already there. A quiet mark instead of a toggle.
            Box(modifier = Modifier.size(width = 36.dp, height = 40.dp), contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )
            }
        } else {
            Toggle(
                on = row.include,
                enabled = !disabled,
                description = if (row.include) "Leave out" else "Include",
                onClick = onToggle,
            )
        }
        Spacer(Modifier.width(6.dp))
        val style = MaterialTheme.typography.bodyLarge.copy(
            color = textColor,
            lineHeight = 20.sp,
            textDecoration = if (c is VoiceChange.Check) TextDecoration.LineThrough else TextDecoration.None,
        )
        if (c is VoiceChange.Add) {
            BasicTextField(
                value = c.text,
                onValueChange = onText,
                enabled = !disabled,
                textStyle = style,
                cursorBrush = SolidColor(Brand.colors.accent),
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp)
                    .semantics { contentDescription = "New note" },
            )
        } else {
            Text(
                text = c.item?.displayText.orEmpty(),
                style = style,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
            )
        }
        val chipAlpha = if (on) 1f else 0.5f
        when (c) {
            is VoiceChange.Check -> Chip("Done", Modifier.alpha(chipAlpha))
            is VoiceChange.Reset -> Chip("Done · next ${formatDueRelative(c.dueAt, System.currentTimeMillis())}", Modifier.alpha(chipAlpha))
            is VoiceChange.Uncheck -> Chip("Needed again", Modifier.alpha(chipAlpha))
            is VoiceChange.Existing -> Chip("Already on the list")
            is VoiceChange.Activate -> Chip("Not due yet · make active", Modifier.alpha(chipAlpha), dated = true)
            else -> Unit
        }
        // A dated change shows its date as a chip; an undated new note only a quiet calendar.
        val (dueAt, repeatWeeks) = when (c) {
            is VoiceChange.Add -> c.dueAt to c.repeatWeeks
            is VoiceChange.Schedule -> c.dueAt to c.repeatWeeks
            else -> null to null
        }
        if (c is VoiceChange.Add || c is VoiceChange.Schedule) {
            val label = scheduleLabel(dueAt, repeatWeeks)
            if (label != null || c is VoiceChange.Schedule) {
                Chip(
                    text = label ?: "No timer",
                    modifier = Modifier.alpha(chipAlpha),
                    dated = true,
                    onClick = if (on) onDate else null,
                )
            } else {
                Box(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = on, onClick = onDate)
                        .alpha(if (on) 1f else 0.4f)
                        .semantics { contentDescription = "Add a timer" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.DateRange, contentDescription = null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun Toggle(on: Boolean, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = if (enabled) Brand.colors.accent else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp),
            )
        } else {
            Icon(
                painterResource(R.drawable.ic_widget_check_off),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun Chip(
    text: String,
    modifier: Modifier = Modifier,
    dated: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = if (dated) ArmedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = modifier
            .padding(start = 4.dp, top = 9.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (dated) ArmedGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun Badge(text: String, background: androidx.compose.ui.graphics.Color, shared: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        if (shared) {
            Icon(
                painterResource(R.drawable.ic_people),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (shared) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun Actions(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/** "What I heard", folded away: the proposal is the point, the transcript is there to check it. */
@Composable
private fun Heard(transcript: String) {
    var open by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { open = !open }
            .padding(vertical = 6.dp),
    ) {
        Text(
            "What I heard",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
    if (open) Transcript(transcript)
}

@Composable
private fun Transcript(text: String, modifier: Modifier = Modifier) {
    val bar = MaterialTheme.colorScheme.outlineVariant
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .drawBehind { drawRect(bar, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) }
            .padding(start = 15.dp, top = 4.dp, bottom = 4.dp),
    )
}

/** Nine coral bars rising and falling in turn while the model listens. */
@Composable
private fun ListeningWave() {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(9) { i ->
            val height by transition.animateFloat(
                initialValue = 14f,
                targetValue = 56f,
                animationSpec = infiniteRepeatable(
                    animation = tween(500, delayMillis = 0),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = androidx.compose.animation.core.StartOffset(i * 90),
                ),
                label = "bar$i",
            )
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .heightIn(min = 14.dp)
                    .height(height.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Brand.colors.accent),
            )
        }
    }
}

/** The section an existing-list change belongs to, or null for new lists and their notes. */
private fun sectionOf(c: VoiceChange): Long? = when (c) {
    is VoiceChange.NewList -> null
    is VoiceChange.Add -> (c.target as? VoiceTarget.ToSection)?.sectionId
    else -> c.item?.sectionId
}

/** "Fri, 4 Dec · every 2 weeks", "every week", or null when there's no timer. */
private fun scheduleLabel(dueAt: Long?, repeatWeeks: Int?): String? {
    val parts = listOfNotNull(
        dueAt?.let { DateTimeFormatter.ofPattern("EEE, d MMM").format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())) },
        repeatWeeks?.let { if (it == 1) "every week" else "every $it weeks" },
    )
    return parts.joinToString(" · ").ifEmpty { null }
}
