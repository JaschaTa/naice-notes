package com.jt.naicenotes.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jt.naicenotes.data.voice.VoiceChange
import com.jt.naicenotes.data.voice.VoiceResult
import com.jt.naicenotes.ui.util.rememberApp
import com.jt.naicenotes.ui.util.rememberNow
import com.jt.naicenotes.ui.voice.VoiceSheet
import java.io.File

/**
 * What the widget's + and the share target open over whatever is on screen: a sheet at the bottom,
 * above the keyboard, with the section tiles to pick where the note goes and then the app's own
 * [Composer] — timer, and (signed in, from the widget) the hold-to-record mic. Adding from outside
 * the app looks and works like adding inside it.
 *
 * Tapping outside, or back, dismisses. A typed note is handed to [onSubmit] and the caller closes;
 * a voice note opens the same review sheet as in the app.
 */
@Composable
fun QuickAddPanel(
    initialSectionId: suspend () -> Long?,
    onSubmit: (sectionId: Long, text: String, schedule: PendingSchedule) -> Unit,
    onDismiss: () -> Unit,
    initialText: String = "",
    voice: Boolean = false,
    onVoiceApplied: (VoiceResult, List<VoiceChange>) -> Unit = { _, _ -> },
) {
    val app = rememberApp()
    val sections by app.repository.observeSections().collectAsStateWithLifecycle(initialValue = emptyList())
    val spaces by remember(app) { app.sync.spaces }.collectAsStateWithLifecycle(initialValue = emptyList())
    val sharedSpaces = spaces.filter { it.kind == "shared" }.mapTo(mutableSetOf()) { it.id }
    val now by rememberNow()
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var voiceAudio by remember { mutableStateOf<File?>(null) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()

    // The Claude section is a receipt log for notes sent from the app's composer, not somewhere
    // to file things from outside it.
    val targets = sections.filterNot { it.isClaudeSection }
    val selectedSection = targets.firstOrNull { it.id == selectedId }

    LaunchedEffect(targets) {
        if (targets.isEmpty() || targets.any { it.id == selectedId }) return@LaunchedEffect
        val initial = initialSectionId()
        selectedId = targets.firstOrNull { it.id == initial }?.id ?: targets.first().id
        val index = targets.indexOfFirst { it.id == selectedId }
        if (index > 0) listState.scrollToItem(index)
    }

    // Straight to typing, as the old dialog did.
    LaunchedEffect(selectedSection != null) {
        if (selectedSection != null) {
            focus.requestFocus()
            keyboard?.show()
        }
    }

    val noRipple = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
            .clickable(interactionSource = noRipple, indication = null, onClick = onDismiss)
            .semantics { contentDescription = "Close" },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(MaterialTheme.colorScheme.surface)
                // Swallows taps, so only the scrim around the sheet dismisses.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                .padding(top = 12.dp),
        ) {
          // Same as GripSheet: no Surface sets the content colour, so name it for anything that doesn't.
          CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(targets, key = { it.id }) { section ->
                    val active = section.id == selectedId
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedId = section.id }
                            .padding(top = 6.dp, bottom = 4.dp)
                            .semantics { selected = active },
                    ) {
                        SectionTile(
                            section = section,
                            corner = if (active) 15.dp else 13.dp,
                            active = active,
                            shared = section.spaceId in sharedSpaces,
                        )
                        Text(
                            text = section.name,
                            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(top = 5.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
            if (selectedSection != null) {
                Composer(
                    section = selectedSection,
                    now = now,
                    initialText = initialText,
                    onSubmit = { text, schedule, _ -> onSubmit(selectedSection.id, text, schedule) },
                    onVoice = if (voice && app.sync.hasSession) {
                        { audio -> voiceAudio = audio }
                    } else {
                        null
                    },
                    focusRequester = focus,
                )
            }
          }
        }
    }

    voiceAudio?.let { audio ->
        VoiceSheet(
            audio = audio,
            currentSectionId = selectedId,
            onApplied = onVoiceApplied,
            onClose = { voiceAudio = null },
        )
    }
}
