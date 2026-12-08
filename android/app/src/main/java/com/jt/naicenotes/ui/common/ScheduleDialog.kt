package com.jt.naicenotes.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jt.naicenotes.data.util.startOfDayIn
import com.jt.naicenotes.data.util.utcDateToLocalStartOfDay
import com.jt.naicenotes.ui.util.formatDay
import com.jt.naicenotes.ui.util.formatWeeks
import java.time.Instant
import java.time.ZoneOffset

/**
 * A schedule waiting to be attached to the note being composed. Armed means the composer's
 * button lights up and the next submit carries it.
 */
data class PendingSchedule(val dueAt: Long? = null, val repeatWeeks: Int? = null) {
    val isArmed: Boolean get() = dueAt != null || repeatWeeks != null
}

/** "Show it": null is now (on the list), otherwise local midnight that many days out. */
private val SHOW = listOf("Now" to null, "Tomorrow" to 1L, "In 1 week" to 7L, "In 2 weeks" to 14L, "In a month" to 30L)
private val REPEAT = listOf("Never" to null, "Every week" to 1, "Every 2 weeks" to 2, "Every 4 weeks" to 4)
private const val MAX_REPEAT_WEEKS = 52

/**
 * When a note shows up and whether ticking it brings it back, with a sentence saying what will
 * happen. A port of the PWA's `ScheduleSheet` (same wording, same rules). A date is a "show
 * from" date: the note waits in Later until then, it isn't a deadline. Repeats count from the
 * day you tick the note off, every 1–52 weeks.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleSheet(
    initial: PendingSchedule,
    canClear: Boolean,
    onSet: (PendingSchedule) -> Unit,
    onDismiss: () -> Unit,
    subject: String? = null,
) {
    val now = remember { System.currentTimeMillis() }
    // A date that has passed is "Now": the note is on the list already.
    var dueAt by remember { mutableStateOf(initial.dueAt?.takeIf { it > now }) }
    var repeat by remember { mutableStateOf(initial.repeatWeeks) }
    var custom by remember { mutableStateOf(initial.repeatWeeks != null && REPEAT.none { it.second == initial.repeatWeeks }) }
    var pickingDate by remember { mutableStateOf(false) }
    fun showValue(days: Long?): Long? = days?.let { startOfDayIn(now, it) }
    val presetHit = SHOW.any { showValue(it.second) == dueAt }

    if (pickingDate) {
        val tomorrow = startOfDayIn(now, 1)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = dueAt?.let { localToUtcDate(it) },
            // Later only holds what's still to come: tomorrow onwards.
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcDateToLocalStartOfDay(utcTimeMillis) >= tomorrow
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { picked ->
                            // Today or earlier means "now".
                            dueAt = utcDateToLocalStartOfDay(picked).takeIf { it > now }
                        }
                        pickingDate = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = pickerState) }
    }

    GripSheet(onDismiss = onDismiss, label = "Schedule") { close ->
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Schedule",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(bottom = 4.dp),
            )
            subject?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            SheetLabel("Show it")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                SHOW.forEach { (label, days) ->
                    FilterChip(
                        selected = showValue(days) == dueAt,
                        onClick = { dueAt = showValue(days) },
                        label = { Text(label) },
                    )
                }
                val picked = dueAt
                FilterChip(
                    selected = !presetHit,
                    onClick = { pickingDate = true },
                    label = { Text(if (!presetHit && picked != null) formatDay(picked) else "Pick a date…") },
                )
            }

            SheetLabel("Repeat")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                REPEAT.forEach { (label, weeks) ->
                    FilterChip(
                        selected = !custom && repeat == weeks,
                        onClick = { custom = false; repeat = weeks },
                        label = { Text(label) },
                    )
                }
                FilterChip(
                    selected = custom,
                    onClick = { custom = true; repeat = repeat ?: 3 },
                    label = { Text("Custom…") },
                )
            }
            val weeks = repeat
            if (custom && weeks != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = weeks > 1, onClick = { repeat = (weeks - 1).coerceAtLeast(1) }) {
                        Text("−", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        if (weeks == 1) "every week" else "every $weeks weeks",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    IconButton(enabled = weeks < MAX_REPEAT_WEEKS, onClick = { repeat = (weeks + 1).coerceAtMost(MAX_REPEAT_WEEKS) }) {
                        Text("+", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            Text(
                summary(dueAt, repeat),
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canClear) {
                    TextButton(onClick = { onSet(PendingSchedule()); close() }) {
                        Text("Remove", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = close) { Text("Cancel") }
                TextButton(
                    onClick = {
                        // Left on "Now", a note that came back keeps its old date, so it can still
                        // say how long it's been back.
                        val past = initial.dueAt?.takeIf { it <= now }
                        onSet(PendingSchedule(dueAt ?: past, repeat))
                        close()
                    },
                ) { Text("Save") }
            }
        }
    }
}

/** What saving does, in a sentence, with the date and interval in bold. */
private fun summary(dueAt: Long?, repeat: Int?): AnnotatedString = buildAnnotatedString {
    fun bold(text: String) = withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text) }
    fun comesBack() {
        if (repeat == null) return
        append(" Each time you tick it off, it goes to Later and comes back ")
        bold(formatWeeks(repeat))
        append(" later.")
    }
    if (dueAt == null) {
        if (repeat == null) {
            append("Stays on your list.")
        } else {
            append("On your list now.")
            comesBack()
        }
    } else {
        append("Waits in Later until ")
        bold(formatDay(dueAt))
        append(", then comes back to the top of your list.")
        comesBack()
    }
}

@Composable
private fun SheetLabel(text: String) = Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp),
    color = MaterialTheme.colorScheme.outline,
    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
)

/** The picker wants the day as UTC midnight: the inverse of [utcDateToLocalStartOfDay]. */
private fun localToUtcDate(localMidnight: Long): Long =
    Instant.ofEpochMilli(localMidnight).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
