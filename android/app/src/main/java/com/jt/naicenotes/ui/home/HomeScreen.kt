package com.jt.naicenotes.ui.home

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.jt.naicenotes.BuildConfig
import com.jt.naicenotes.data.sync.isNewAccount
import com.jt.naicenotes.widget.ClassicWidgetRenderer
import com.jt.naicenotes.R
import com.jt.naicenotes.data.entity.Item
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.remote.UserAgents
import com.jt.naicenotes.data.util.SectionCounts
import com.jt.naicenotes.data.util.SectionTotals
import com.jt.naicenotes.data.util.countsBySection
import com.jt.naicenotes.data.util.totalsBySection
import com.jt.naicenotes.ui.common.ConfirmDeleteDialog
import com.jt.naicenotes.ui.common.PendingSchedule
import com.jt.naicenotes.ui.common.ScheduleDialog
import com.jt.naicenotes.ui.common.ClearItemsDialog
import com.jt.naicenotes.ui.common.AccountDialog
import com.jt.naicenotes.ui.common.AccountSheet
import com.jt.naicenotes.ui.common.Avatar
import com.jt.naicenotes.ui.common.DeleteAccountSheet
import com.jt.naicenotes.ui.common.SectionRole
import com.jt.naicenotes.ui.common.ShareDialog
import com.jt.naicenotes.ui.common.ShareStep
import com.jt.naicenotes.ui.common.SectionDialog
import com.jt.naicenotes.ui.common.SectionEdit
import com.jt.naicenotes.ui.common.SectionTile
import com.jt.naicenotes.ui.common.Composer
import com.jt.naicenotes.data.voice.singleTarget
import com.jt.naicenotes.data.voice.summarize
import com.jt.naicenotes.ui.theme.Brand
import com.jt.naicenotes.ui.theme.DueAmber
import com.jt.naicenotes.ui.voice.VoiceSheet
import java.io.File
import com.jt.naicenotes.ui.util.UiPrefs
import com.jt.naicenotes.ui.util.formatDueDate
import com.jt.naicenotes.ui.util.formatDueRelative
import com.jt.naicenotes.ui.util.formatPushedAt
import com.jt.naicenotes.ui.util.rememberApp
import com.jt.naicenotes.ui.util.rememberNow
import com.jt.naicenotes.ui.util.reorderWithin
import com.jt.naicenotes.ui.util.rememberRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.flowOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.abs

/**
 * Fraction of a row's width the finger must actually travel before a swipe deletes.
 * Guards against accidental deletes; raise it to make swiping stiffer still.
 */
private const val SWIPE_DELETE_FRACTION = 0.45f

/**
 * Width of the section rail. Every section stays visible and one tap away, which is what the
 * horizontally-scrolling pill row couldn't promise once there were more than a handful.
 */
private val RAIL_WIDTH = 70.dp

/**
 * "This came due". Fixed rather than the coral: due-ness has to mean the same thing in every
 * section, and must never read as the app's accent.
 */
private val DUE_COLOR = DueAmber

/** Leading bar on a due row, drawn rather than laid out so it can't shift the content. */
private val DUE_BAR_WIDTH = 3.dp

/**
 * A note this device just added gets a short light flash: snaps on, holds a beat, fades — 0.7s,
 * the same curve as the PWA's `.row.fresh`. The wash is `onSurface`, not the section accent, so
 * it reads as "new" and never as a section or the due amber: near-white in dark mode, grey in
 * light mode, where white wouldn't show. [FRESH_MS] keeps the ids a little past the flash, so a
 * row that composes late still gets the whole thing.
 */
private const val FRESH_ALPHA = 0.30f
private const val FRESH_RISE_MS = 50
private const val FRESH_HOLD_MS = 125L
private const val FRESH_FADE_MS = 525
private const val FRESH_MS = 1_000L

private sealed interface HomeDialog {
    data object NewSection : HomeDialog
    data object EditSection : HomeDialog
    data object DeleteSection : HomeDialog
    data object ClearItems : HomeDialog
    data class MoveItem(val item: Item) : HomeDialog
    data class EditTimer(val item: Item) : HomeDialog
    data object Account : HomeDialog
    data object DeleteAccount : HomeDialog
    data object AccountDeleted : HomeDialog
    data class Share(val step: ShareStep = ShareStep.MAIN) : HomeDialog
    data class Voice(val audio: File) : HomeDialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    initialSectionId: Long? = null,
    jumpToSectionId: Long? = null,
    jumpHighlightIds: Set<Long> = emptySet(),
    onJumped: () -> Unit = {},
    onScan: (Long?) -> Unit = {},
) {
    val repo = rememberRepository()
    val scope = rememberCoroutineScope()
    val sections by repo.observeSections().collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val itemBuckets by remember(repo) { repo.observeItemBuckets() }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    // One clock for the whole screen: the list partition, the badges and the header all have
    // to agree on what "now" is, or a row can be below the divider while the count says it
    // isn't.
    val now by rememberNow()
    val counts = countsBySection(itemBuckets, now)
    val totals = totalsBySection(itemBuckets)

    // Notes this device just added, highlighted until the newest has had its full flash. Ids
    // accumulate rather than replace, so a quick second add doesn't cut the first one short.
    var freshIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    LaunchedEffect(freshIds) {
        if (freshIds.isEmpty()) return@LaunchedEffect
        delay(FRESH_MS)
        freshIds = emptySet()
    }

    // Collapsing the rail hands its 70dp back to the list — worth it while reading or writing
    // long items. Persisted, because it's a preference rather than a transient mode.
    val context = LocalContext.current
    val railCollapsed by remember(context) { UiPrefs.observeRailCollapsed(context) }
        .collectAsStateWithLifecycle(initialValue = false)
    val railWidth by animateDpAsState(
        targetValue = if (railCollapsed) 0.dp else RAIL_WIDTH,
        label = "railWidth",
    )

    // If the app was launched from the widget (logo tap), the widget passes
    // its currently-active section id in. Whenever that changes (cold start or
    // onNewIntent), align the in-app selection to it.
    LaunchedEffect(initialSectionId) {
        if (initialSectionId != null) selectedId = initialSectionId
    }

    // A recipe scan just added items somewhere — show that section. Consumed once, so
    // returning to Home later doesn't yank the selection back.
    LaunchedEffect(jumpToSectionId) {
        if (jumpToSectionId != null) {
            selectedId = jumpToSectionId
            freshIds = freshIds + jumpHighlightIds
            onJumped()
        }
    }

    LaunchedEffect(sections) {
        // Skip the fallback while sections haven't loaded yet — otherwise we'd
        // override an explicit `initialSectionId` because an empty list trivially
        // contains nothing.
        if (sections.isEmpty()) return@LaunchedEffect
        if (selectedId == null || sections.none { it.id == selectedId }) {
            selectedId = sections.firstOrNull()?.id
        }
    }

    val selectedSection = sections.firstOrNull { it.id == selectedId }
    val accent = Brand.colors.accent
    val claudeSection = sections.firstOrNull { it.isClaudeSection }
    val app = rememberApp()

    // Private, shared by me, or shared with me — from the spaces seen in the last pull. A
    // section whose space isn't known yet (not synced) counts as private, as in the PWA.
    val spaces by remember(app) { app.sync.spaces }.collectAsStateWithLifecycle(initialValue = emptyList())
    val syncStatus by app.sync.status.collectAsStateWithLifecycle()
    val signedIn = syncStatus !is com.jt.naicenotes.sync.SyncStatus.SignedOut &&
        syncStatus !is com.jt.naicenotes.sync.SyncStatus.Unconfigured
    fun roleOf(section: Section): SectionRole {
        val space = spaces.firstOrNull { it.id == section.spaceId }
        return when {
            space == null || space.kind != "shared" -> SectionRole.PRIVATE
            space.createdBy == app.sync.userId -> SectionRole.OWNER
            else -> SectionRole.MEMBER
        }
    }
    val sharedIds = sections.filter { roleOf(it) != SectionRole.PRIVATE }.mapTo(mutableSetOf()) { it.id }

    // The welcome card, for an account made in the last day until it's dismissed (per account
    // and phone), as on the web. The example lists it mentions are made by the server.
    val userId = app.sync.userId
    val welcomed by remember(userId) { userId?.let { UiPrefs.observeWelcomed(context, it) } ?: flowOf(true) }
        .collectAsStateWithLifecycle(initialValue = true)
    val showWelcome = signedIn && userId != null && !welcomed && isNewAccount(app.sync.accountCreatedAt, now)

    Scaffold(
        // The activity is edge-to-edge, so the window never resizes for the keyboard
        // and Compose owns the inset. Union rather than stacking a separate
        // imePadding(): per side this takes the larger of the two, so the bottom is
        // the nav bar when the keyboard is closed and the IME height when it's open —
        // never the sum, which is what squeezed the list to nothing.
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.ime),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        if (sections.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                EmptyState(onCreate = { dialog = HomeDialog.NewSection })
            }
        } else if (selectedSection != null) {
            // The rail runs the full height, under the status and navigation bars, and pads its
            // own list instead; only the column beside it takes the insets.
            Row(modifier = Modifier.fillMaxSize()) {
                // Dropped entirely at zero width rather than kept as a 0dp LazyColumn.
                if (railWidth > 0.dp) {
                    SectionRail(
                        width = railWidth,
                        insets = PaddingValues(
                            top = padding.calculateTopPadding(),
                            bottom = padding.calculateBottomPadding(),
                        ),
                        sections = sections,
                        selectedId = selectedSection.id,
                        counts = counts,
                        sharedIds = sharedIds,
                        onSelect = { selectedId = it },
                        onNew = { dialog = HomeDialog.NewSection },
                        accountEmail = if (signedIn) app.sync.email else null,
                        onAccount = { dialog = HomeDialog.Account },
                        onReorder = { newOrder ->
                            scope.launch { repo.reorderSections(newOrder) }
                        },
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            top = padding.calculateTopPadding(),
                            bottom = padding.calculateBottomPadding(),
                            end = padding.calculateEndPadding(LocalLayoutDirection.current),
                            start = if (railWidth > 0.dp) 0.dp else padding.calculateStartPadding(LocalLayoutDirection.current),
                        ),
                ) {
                    ChannelHeader(
                        section = selectedSection,
                        counts = counts[selectedSection.id] ?: SectionCounts(open = 0, due = 0),
                        accent = accent,
                        railCollapsed = railCollapsed,
                        onToggleRail = {
                            scope.launch { UiPrefs.setRailCollapsed(context, !railCollapsed) }
                        },
                        onClear = { dialog = HomeDialog.ClearItems },
                        onEdit = { dialog = HomeDialog.EditSection },
                        onDelete = { dialog = HomeDialog.DeleteSection },
                        onAccount = { dialog = HomeDialog.Account },
                        role = roleOf(selectedSection),
                        shared = selectedSection.id in sharedIds,
                        // A server call, so only once signed in; never the Claude section,
                        // which doesn't leave the device.
                        canShare = signedIn && !selectedSection.isClaudeSection,
                        onShare = { step -> dialog = HomeDialog.Share(step) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ItemsList(
                        sectionId = selectedSection.id,
                        accent = accent,
                        repo = repo,
                        scope = scope,
                        modifier = Modifier.weight(1f),
                        canMove = sections.size > 1,
                        isClaudeSection = selectedSection.isClaudeSection,
                        now = now,
                        freshIds = freshIds,
                        onMoveRequested = { dialog = HomeDialog.MoveItem(it) },
                        onEditTimerRequested = { dialog = HomeDialog.EditTimer(it) },
                        onItemDeleted = { deletedItem ->
                            scope.launch {
                                repo.deleteItem(deletedItem)
                                // Dismiss any previous undo snackbar so the latest
                                // delete always gets the full undo window.
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val label = deletedItem.text.take(30).ifBlank { "Item" }
                                val result = snackbarHostState.showSnackbar(
                                    message = "Deleted \"$label\"",
                                    actionLabel = "Undo",
                                    duration = SnackbarDuration.Short,
                                    withDismissAction = false,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    repo.restoreItem(deletedItem)
                                }
                            }
                        },
                    )
                    if (showWelcome && userId != null) {
                        WelcomeCard(onDismiss = { scope.launch { UiPrefs.setWelcomed(context, userId) } })
                    }
                    Composer(
                        section = selectedSection,
                        now = now,
                        // Off in the public `standard` build, which has no inbox push.
                        showClaude = BuildConfig.CLAUDE,
                        onScan = { onScan(selectedSection.id) },
                        // Voice notes go through the sync session, so the mic needs one.
                        onVoice = if (signedIn) {
                            { audio -> dialog = HomeDialog.Voice(audio) }
                        } else {
                            null
                        },
                        onVoiceError = { message ->
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                            }
                        },
                        onSubmit = { text, schedule, sendToClaude ->
                            scope.launch {
                                when {
                                    !sendToClaude -> {
                                        val id = repo.addItem(
                                            sectionId = selectedSection.id,
                                            text = text,
                                            dueAt = schedule.dueAt,
                                            repeatWeeks = schedule.repeatWeeks,
                                        )
                                        freshIds = freshIds + id
                                    }
                                    claudeSection != null -> repo.addItem(claudeSection.id, text)
                                    // Nowhere to file the receipt, so the note is pushed
                                    // without being stored at all.
                                    else -> app.pushTextDirectly(text)
                                }
                                if (sendToClaude) {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        message = if (claudeSection != null) {
                                            "Sent to Claude"
                                        } else {
                                            "Sent to Claude — add a Claude section to track sent notes"
                                        },
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (dialog == HomeDialog.Account) {
        if (signedIn) {
            AccountSheet(
                sync = app.sync,
                onDelete = { dialog = HomeDialog.DeleteAccount },
                onMessage = { message ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                    }
                },
                onDismiss = { dialog = null },
            )
        } else {
            AccountDialog(sync = app.sync, onDismiss = { dialog = null })
        }
    }
    if (dialog == HomeDialog.DeleteAccount) {
        DeleteAccountSheet(
            sync = app.sync,
            sections = sections,
            roleOf = ::roleOf,
            onDeleted = {
                scope.launch { ClassicWidgetRenderer.renderAll(context.applicationContext) }
                dialog = HomeDialog.AccountDeleted
            },
            onDismiss = { dialog = null },
        )
    }
    if (dialog == HomeDialog.AccountDeleted) {
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Your account is deleted") },
            text = { Text("Everything is gone from our server and from this phone. Thanks for trying Naice Notes.") },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("OK") } },
        )
    }
    (dialog as? HomeDialog.Voice)?.let { voice ->
        VoiceSheet(
            audio = voice.audio,
            currentSectionId = selectedSection?.id,
            onApplied = { result, changes ->
                freshIds = freshIds + result.itemIds
                // Show where the new notes went when they all went to one list.
                singleTarget(result, changes)?.let { selectedId = it }
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val outcome = snackbarHostState.showSnackbar(
                        message = summarize(changes),
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Long,
                    )
                    if (outcome == SnackbarResult.ActionPerformed) repo.undoVoice(result)
                }
            },
            onClose = { dialog = null },
        )
    }
    (dialog as? HomeDialog.Share)?.let { share ->
        selectedSection?.let { section ->
            ShareDialog(
                section = section,
                role = roleOf(section),
                myEmail = app.sync.email,
                sync = app.sync,
                initialStep = share.step,
                onDone = { message ->
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
                    }
                },
                onDismiss = { dialog = null },
            )
        }
    }

    HomeDialogs(
        dialog = dialog,
        selectedSection = selectedSection,
        sections = sections,
        onDismiss = { dialog = null },
        onMoveItem = { item, targetId ->
            scope.launch { repo.moveItemToSection(item, targetId) }
            dialog = null
        },
        onSetTimer = { item, schedule ->
            scope.launch { repo.setSchedule(item, schedule.dueAt, schedule.repeatWeeks) }
            dialog = null
        },
        now = now,
        totals = selectedSection?.let { totals[it.id] } ?: SectionTotals(checked = 0, total = 0),
        onCreateSection = { edit ->
            scope.launch {
                selectedId = repo.addSection(edit.name, edit.emoji)
            }
            dialog = null
        },
        onEditSection = { edit ->
            selectedSection?.let {
                scope.launch {
                    repo.updateSection(it, edit.name, edit.emoji, edit.makeClaudeSection)
                }
            }
            dialog = null
        },
        onDeleteSection = {
            selectedSection?.let { scope.launch { repo.deleteSection(it) } }
            dialog = null
        },
        onClearChecked = {
            selectedSection?.let { scope.launch { repo.clearCheckedItems(it.id) } }
            dialog = null
        },
        onClearAllNotes = {
            selectedSection?.let { scope.launch { repo.clearSection(it.id) } }
            dialog = null
        },
    )
}

/**
 * Section title plus the per-section menu the bottom toolbar used to hold. Names no longer fit
 * on the rail tiles, so this line is where the active section is spelled out.
 */
@Composable
private fun ChannelHeader(
    section: Section,
    counts: SectionCounts,
    accent: Color,
    railCollapsed: Boolean,
    onToggleRail: () -> Unit,
    onClear: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onAccount: () -> Unit,
    role: SectionRole,
    shared: Boolean,
    canShare: Boolean,
    onShare: (ShareStep) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RailToggle(
            section = section,
            collapsed = railCollapsed,
            shared = shared,
            onClick = onToggleRail,
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // No glyph here — the toggle to the left carries it in both states, and a
                // letter fallback next to the name it came from reads as "T ToDos".
                Text(
                    text = section.name,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = "${counts.open} open",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (counts.due > 0) {
                    Text(
                        text = "· ${counts.due} due",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = DUE_COLOR,
                    )
                }
                if (role != SectionRole.PRIVATE) {
                    Text(
                        text = "· shared",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (section.isClaudeSection) {
                    Text(
                        text = "· 🤖",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { contentDescription = "Claude section" },
                    )
                }
            }
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "Section actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                // Three entries, not six. Name, icon and the Claude flag are all
                // properties of one section and are edited in one dialog; the two ways of
                // emptying it are one choice, not two menu items a tap apart.
                DropdownMenuItem(
                    text = { Text("Clear…") },
                    onClick = { menuOpen = false; onClear() },
                )
                DropdownMenuItem(
                    text = { Text("Edit section…") },
                    onClick = { menuOpen = false; onEdit() },
                )
                if (canShare) {
                    DropdownMenuItem(
                        text = { Text(if (role == SectionRole.PRIVATE) "Share…" else "Sharing…") },
                        onClick = { menuOpen = false; onShare(ShareStep.MAIN) },
                    )
                }
                // Only the owner deletes a shared section; the other person can only leave it.
                if (role == SectionRole.MEMBER) {
                    DropdownMenuItem(
                        text = { Text("Leave section") },
                        onClick = { menuOpen = false; onShare(ShareStep.LEAVE) },
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text("Delete section") },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
                // App-level rather than about this section, so set apart below a divider.
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Account") },
                    onClick = { menuOpen = false; onAccount() },
                )
            }
        }
    }
}

/**
 * Shows/hides the rail. It's the active section's glyph in both states, never a chevron: the tile
 * always means "this section", and tapping it always toggles the rail. Collapsed, that also keeps
 * the one thing the rail was carrying — which section you're in — visible after it's gone.
 */
@Composable
private fun RailToggle(
    section: Section,
    collapsed: Boolean,
    shared: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (collapsed) "Show sections" else "Hide sections"
            },
        contentAlignment = Alignment.Center,
    ) {
        SectionTile(
            section = section,
            size = 32.dp,
            corner = 10.dp,
            emojiSize = 18.sp,
            letterSize = 14.sp,
            shared = shared,
            markerSize = 15.dp,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SectionRail(
    width: Dp,
    insets: PaddingValues,
    sections: List<Section>,
    selectedId: Long,
    counts: Map<Long, SectionCounts>,
    sharedIds: Set<Long>,
    onSelect: (Long) -> Unit,
    onNew: () -> Unit,
    /** Signed in: whose account the foot shows. Null shows "Sign in". */
    accountEmail: String?,
    onAccount: () -> Unit,
    onReorder: (List<Long>) -> Unit,
) {
    // The Claude section is held out of the reorderable list entirely: it always renders
    // last, below a divider, so its stored position never decides where it sits and a drag
    // can't move it out of place. Everything here degrades to the old behaviour when there
    // isn't one.
    val (claudeSections, normalSections) = sections.partition { it.isClaudeSection }
    val claudeIds = claudeSections.mapTo(mutableSetOf()) { it.id }

    val ordered = remember { mutableStateListOf<Section>() }
    LaunchedEffect(normalSections) {
        val dbIds = normalSections.map { it.id }
        val localIds = ordered.map { it.id }
        if (dbIds != localIds || normalSections.size != ordered.size) {
            ordered.clear()
            ordered.addAll(normalSections)
        } else {
            normalSections.forEachIndexed { idx, s ->
                if (ordered[idx] != s) ordered[idx] = s
            }
        }
    }

    // `ordered` is populated by an effect, so for one frame after a section is designated it
    // still holds the row `claudeSections` already claims — and two `items()` blocks emitting
    // the same key is a hard LazyColumn crash, not a visual glitch. Filtering on the fresh ids
    // keeps the two blocks disjoint in every frame, including that one.
    val railSections = ordered.filter { it.id !in claudeIds }

    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // Only swap real sections — never let drag target the trailing "new" tile slot.
        if (from.index < ordered.size && to.index < ordered.size) {
            ordered.add(to.index, ordered.removeAt(from.index))
        }
    }

    val railColor = Brand.colors.rail
    val line = MaterialTheme.colorScheme.outlineVariant
    // The sections scroll; "You" stays at the foot, below them when there's room and pinned to
    // the bottom when there isn't, as the PWA's `.rail-me`.
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .background(railColor)
            // A hairline on the right sets it off from the list, like the header's bottom line.
            .drawBehind {
                val w = 1.dp.toPx()
                drawRect(line, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
            }
            // Tiles keep their full size while the width animates, so without this they
            // spill over the content during the transition.
            .clipToBounds(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    LazyColumn(
        state = lazyListState,
        modifier = Modifier.weight(1f),
        contentPadding = PaddingValues(
            top = insets.calculateTopPadding() + 8.dp,
            bottom = 8.dp,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        items(railSections, key = { it.id }) { section ->
            ReorderableItem(reorderState, key = section.id) { isDragging ->
                RailTile(
                    section = section,
                    isActive = section.id == selectedId,
                    counts = counts[section.id] ?: SectionCounts(open = 0, due = 0),
                    shared = section.id in sharedIds,
                    dragHandleModifier = Modifier.longPressDraggableHandle(
                        onDragStopped = { onReorder(railSections.map { it.id }) },
                    ),
                    onClick = { onSelect(section.id) },
                )
            }
        }
        if (claudeSections.isNotEmpty() && railSections.isNotEmpty()) {
            item("claude-divider") {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp),
                )
            }
        }
        items(claudeSections, key = { it.id }) { section ->
            RailTile(
                section = section,
                isActive = section.id == selectedId,
                counts = counts[section.id] ?: SectionCounts(open = 0, due = 0),
                onClick = { onSelect(section.id) },
            )
        }
        item("new") { NewSectionTile(onClick = onNew) }
    }
    RailAccount(
        email = accountEmail,
        onClick = onAccount,
        modifier = Modifier.padding(top = 10.dp, bottom = insets.calculateBottomPadding() + 8.dp),
    )
    }
}

/** The foot of the rail: your initial and "You", or "Sign in" while signed out. */
@Composable
private fun RailAccount(email: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Account", onClick = onClick)
            .then(modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (email != null) {
            Avatar(email)
        } else {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = if (email != null) "You" else "Sign in",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.sp),
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/** For a new account: the lists it starts with are examples. Dismissed once per account and phone. */
@Composable
private fun WelcomeCard(onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Brand.colors.accent.copy(alpha = 0.12f))
            .semantics { contentDescription = "Welcome" },
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 36.dp, top = 12.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("👋", fontSize = 13.sp)
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)) {
                        append("Welcome to Naice Notes!")
                    }
                    append(" These two lists are examples, change or delete them.")
                },
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(32.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Dismiss", onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", fontSize = 13.sp, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/**
 * One rail entry: glyph tile, open-count badge, name, and the bar marking the active section.
 * The tile is the shared [SectionTile], so a section looks the same here, in the header, the
 * move picker and the widget.
 */
@Composable
private fun RailTile(
    section: Section,
    isActive: Boolean,
    counts: SectionCounts,
    shared: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val brand = Brand.colors
    val onSurface = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = dragHandleModifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Active indicator, flush to the rail's leading edge.
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(top = 2.dp, bottom = 14.dp)
                    .width(3.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                    .background(onSurface),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.TopEnd) {
                SectionTile(
                    section = section,
                    corner = if (isActive) 15.dp else 13.dp,
                    active = isActive,
                    shared = shared,
                    backdrop = brand.rail,
                )

                // One style for every count: open notes, nothing else. Due ones show in the
                // header and as amber rows, not here.
                if (counts.open > 0) {
                    Box(
                        modifier = Modifier
                            .offset(x = 4.dp, y = (-4).dp)
                            .heightIn(min = 18.dp)
                            .widthIn(min = 18.dp)
                            .clip(CircleShape)
                            .background(brand.rail)
                            .padding(2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 14.dp)
                                .widthIn(min = 14.dp)
                                .clip(CircleShape)
                                .background(brand.accentInk)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (counts.open > 99) "99+" else "${counts.open}",
                                color = brand.onBadge,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 9.sp,
                                ),
                            )
                        }
                    }
                }
            }

            Text(
                text = section.name,
                color = if (isActive) onSurface else MaterialTheme.colorScheme.outline,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = 3.dp)
                    .width(RAIL_WIDTH - 8.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The "+" at the end of the rail: a dashed outline, so it reads as a slot rather than a section. */
@Composable
private fun NewSectionTile(onClick: () -> Unit) {
    val dash = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .drawBehind {
                    val stroke = 1.5.dp.toPx()
                    drawRoundRect(
                        color = dash,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        cornerRadius = CornerRadius(13.dp.toPx() - stroke / 2),
                        style = Stroke(
                            width = stroke,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                        ),
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "New section",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ItemsList(
    sectionId: Long,
    accent: Color,
    repo: com.jt.naicenotes.data.repo.NotesRepository,
    scope: kotlinx.coroutines.CoroutineScope,
    onItemDeleted: (Item) -> Unit,
    canMove: Boolean,
    isClaudeSection: Boolean,
    now: Long,
    freshIds: Set<Long>,
    onMoveRequested: (Item) -> Unit,
    onEditTimerRequested: (Item) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dbItems by remember(sectionId) { repo.observeItems(sectionId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val orderedItems = remember(sectionId) { mutableStateListOf<Item>() }

    LaunchedEffect(dbItems) {
        val dbIds = dbItems.map { it.id }
        val localIds = orderedItems.map { it.id }
        if (dbIds != localIds || dbItems.size != orderedItems.size) {
            // Structural change (add/remove/reorder from DB): replace wholesale
            orderedItems.clear()
            orderedItems.addAll(dbItems)
        } else {
            // Same IDs in same order — sync per-item changes (e.g. isChecked, text)
            dbItems.forEachIndexed { idx, dbItem ->
                if (orderedItems[idx] != dbItem) orderedItems[idx] = dbItem
            }
        }
    }

    // Two blocks from one list and one clock, so they can't disagree: every row lands in
    // exactly one of them. The rail learned this the hard way — two independently sourced
    // lists can hold the same id for a frame, and a LazyColumn treats that as fatal.
    val (active, waiting) = orderedItems.partition { !it.isWaiting(now) }

    val lazyListState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // Indices are rendered positions; the list being mutated is in stored order with
        // waiting rows interleaved, so they have to be matched by id.
        reorderWithin(orderedItems, active, from.index, to.index)?.let { (fromIndex, toIndex) ->
            orderedItems.add(toIndex, orderedItems.removeAt(fromIndex))
        }
    }

    // Bring the newest addition into view once it's in the list — the add and the Room emission
    // race, so wait for it rather than assuming. Rendered index: active rows, the divider, then
    // waiting ones. The first fresh row in that order is the topmost of a scanned batch.
    val currentNow by rememberUpdatedState(now)
    LaunchedEffect(freshIds) {
        if (freshIds.isEmpty()) return@LaunchedEffect
        val index = withTimeoutOrNull(1_000) {
            snapshotFlow {
                val (a, w) = orderedItems.partition { !it.isWaiting(currentNow) }
                val inActive = a.indexOfFirst { it.id in freshIds }
                val inWaiting = w.indexOfFirst { it.id in freshIds }
                when {
                    inActive >= 0 -> inActive
                    inWaiting >= 0 -> a.size + 1 + inWaiting
                    else -> -1
                }
            }.first { it >= 0 }
        } ?: return@LaunchedEffect
        val visible = lazyListState.layoutInfo.visibleItemsInfo
        val first = visible.firstOrNull()?.index ?: 0
        val last = visible.lastOrNull()?.index ?: 0
        if (index < first || index > last) lazyListState.animateScrollToItem(index)
    }

    // The open/done counts moved to the channel header, so the list is now the whole surface.
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
    ) {
        items(active, key = { it.id }) { item ->
            ReorderableItem(reorderableState, key = item.id) { isDragging ->
                ItemRow(
                    item = item,
                    accent = accent,
                    now = now,
                    isFresh = item.id in freshIds,
                    isDragging = isDragging,
                    canMove = canMove,
                    isClaudeSection = isClaudeSection,
                    // Sent notes are receipts, so they don't reorder either.
                    dragHandleModifier = if (isClaudeSection) {
                        Modifier
                    } else {
                        Modifier.longPressDraggableHandle(
                            onDragStopped = {
                                scope.launch {
                                    // Only the active ids: `reorderItems` renumbers exactly
                                    // what it's handed, so waiting rows keep their positions
                                    // and a drag can't reshuffle the block below the divider.
                                    repo.reorderItems(
                                        orderedItems.filterNot { it.isWaiting(now) }.map { it.id },
                                    )
                                }
                            },
                        )
                    },
                    onToggle = { scope.launch { repo.toggleItem(item) } },
                    onDelete = { onItemDeleted(item) },
                    onMove = { onMoveRequested(item) },
                    onEditTimer = { onEditTimerRequested(item) },
                    onRemoveDue = { scope.launch { repo.setSchedule(item, null, null) } },
                    onResetTimer = { scope.launch { repo.resetTimer(item, now) } },
                    onMakeActiveNow = {
                        scope.launch { repo.setSchedule(item, now, item.repeatWeeks) }
                    },
                    onSaveText = { newText ->
                        scope.launch { repo.updateItemText(item, newText) }
                    },
                )
            }
        }

        if (waiting.isNotEmpty()) {
            // A String key can't collide with the Long ids around it.
            item("not-due-divider") { NotDueDivider() }
        }

        items(waiting, key = { it.id }) { item ->
            ItemRow(
                item = item,
                accent = accent,
                now = now,
                isFresh = item.id in freshIds,
                isDragging = false,
                canMove = canMove,
                isClaudeSection = isClaudeSection,
                // Nothing to order down here: the block is sorted by when things come due.
                dragHandleModifier = Modifier,
                onToggle = { scope.launch { repo.toggleItem(item) } },
                onDelete = { onItemDeleted(item) },
                onMove = { onMoveRequested(item) },
                onEditTimer = { onEditTimerRequested(item) },
                onRemoveDue = { scope.launch { repo.setSchedule(item, null, null) } },
                onResetTimer = { scope.launch { repo.resetTimer(item, now) } },
                onMakeActiveNow = {
                    scope.launch { repo.setSchedule(item, now, item.repeatWeeks) }
                },
                onSaveText = { newText ->
                    scope.launch { repo.updateItemText(item, newText) }
                },
            )
        }
    }
}

/**
 * A rule, not a row. A filled band sat at the same weight as the notes under it and read as
 * one of them; a centred label between two rules can only be a boundary.
 */
@Composable
private fun NotDueDivider() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Text(
            text = "NOT DUE YET",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.07.em,
            ),
            color = MaterialTheme.colorScheme.outline,
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ItemRow(
    item: Item,
    accent: Color,
    now: Long,
    isFresh: Boolean,
    isDragging: Boolean,
    canMove: Boolean,
    isClaudeSection: Boolean,
    dragHandleModifier: Modifier,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onEditTimer: () -> Unit,
    onRemoveDue: () -> Unit,
    onResetTimer: () -> Unit,
    onMakeActiveNow: () -> Unit,
    onSaveText: (String) -> Unit,
) {
    val isDue = item.isDue(now)
    val isWaiting = item.isWaiting(now)
    // Material settles a swipe on fling velocity as well as distance, so a quick
    // flick dismisses however short it was — the accidental-delete case. Material3
    // 1.4 exposes no velocity knob, so gate on how far the finger actually travelled
    // before release and veto anything shorter. positionalThreshold covers the
    // slow-drag path; this covers the fling path.
    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val stateHolder = remember { arrayOfNulls<SwipeToDismissBoxState>(1) }

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.Settled) {
                // Always allow springing back to rest.
                true
            } else if (isClaudeSection) {
                // A receipt of something already sent isn't deletable from here.
                false
            } else {
                val travelled = stateHolder[0]
                    ?.let { state -> runCatching { abs(state.requireOffset()) }.getOrDefault(0f) }
                    ?: 0f
                val farEnough = rowWidthPx > 0f &&
                    travelled >= rowWidthPx * SWIPE_DELETE_FRACTION
                if (farEnough) onDelete()
                farEnough
            }
        },
        positionalThreshold = { totalDistance -> totalDistance * SWIPE_DELETE_FRACTION },
    )
    stateHolder[0] = dismissState

    val bg = when {
        isDragging -> MaterialTheme.colorScheme.surfaceContainerHigh
        // Amber wash rather than the section accent: due has to mean the same thing in
        // every section, and nine saturated accents would make it read as the section.
        isDue -> DUE_COLOR.copy(alpha = 0.07f).compositeOver(MaterialTheme.colorScheme.surface)
        else -> MaterialTheme.colorScheme.surface
    }

    // Read only in the draw phase below, so the flash redraws the row without recomposing it.
    val glow = remember { Animatable(0f) }
    val glowColor = MaterialTheme.colorScheme.onSurface
    LaunchedEffect(isFresh) {
        if (isFresh) {
            glow.animateTo(1f, tween(FRESH_RISE_MS, easing = LinearOutSlowInEasing))
            delay(FRESH_HOLD_MS)
            glow.animateTo(0f, tween(FRESH_FADE_MS, easing = LinearOutSlowInEasing))
        } else {
            glow.snapTo(0f)
        }
    }

    var editing by rememberSaveable(item.id) { mutableStateOf(false) }
    var actionsOpen by remember(item.id) { mutableStateOf(false) }
    var draft by remember(item.id, item.text) { mutableStateOf(item.text) }
    var hasBeenFocused by remember(item.id, editing) { mutableStateOf(false) }
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val context = LocalContext.current

    fun commit() {
        val trimmed = draft.trim()
        if (trimmed.isNotEmpty() && trimmed != item.text) {
            onSaveText(trimmed)
        } else {
            draft = item.text
        }
        editing = false
    }

    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
        fontWeight = if (isDue && !item.isChecked) FontWeight.SemiBold else null,
        color = when {
            item.isChecked -> MaterialTheme.colorScheme.onSurfaceVariant
            // Waiting rows read as present-but-inert; it's the one state where the text
            // itself is the signal, since there's no bar or wash down there.
            isWaiting -> MaterialTheme.colorScheme.outline
            else -> MaterialTheme.colorScheme.onSurface
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        modifier = Modifier.onSizeChanged { rowWidthPx = it.width.toFloat() },
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    text = "Delete",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
        Row(
            modifier = dragHandleModifier
                .fillMaxWidth()
                .background(bg)
                .drawBehind {
                    // Over the background, under the content and the due bar.
                    if (glow.value > 0f) drawRect(glowColor.copy(alpha = FRESH_ALPHA * glow.value))
                    if (isDue) {
                        drawRect(
                            color = DUE_COLOR,
                            size = Size(DUE_BAR_WIDTH.toPx(), size.height),
                        )
                    }
                }
                .padding(horizontal = 16.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Compact custom checkbox — smaller than Material Checkbox (which
            // forces a 48dp touch target) so list rows can be tighter.
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .then(if (isClaudeSection) Modifier else Modifier.clickable(onClick = onToggle)),
                contentAlignment = Alignment.Center,
            ) {
                if (item.isChecked) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Checked",
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                } else {
                    // Shared with the widget; identical to Material's
                    // radio_button_unchecked, which material-icons-core omits.
                    Icon(
                        painter = painterResource(R.drawable.ic_widget_check_off),
                        contentDescription = "Unchecked",
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            if (item.isLink && !editing) {
                LinkContent(
                    item = item,
                    onOpen = { openLink(context, item.linkUrl) },
                )
            } else if (editing) {
                androidx.compose.foundation.text.BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commit() }),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged { focus ->
                            if (focus.isFocused) {
                                hasBeenFocused = true
                            } else if (hasBeenFocused && editing) {
                                // Only commit on focus loss AFTER the field was
                                // actually focused — otherwise the initial
                                // unfocused-state callback would commit + exit
                                // edit mode before the user ever sees the field.
                                commit()
                            }
                        },
                )
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
            } else {
                // Tap target wraps the full row-rest area (not just the text glyphs)
                // so short items like "milk" still have a comfortable hit zone.
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 32.dp)
                        .then(
                            if (isClaudeSection) {
                                Modifier
                            } else {
                                Modifier.clickable {
                                    draft = item.text
                                    editing = true
                                }
                            },
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = item.text,
                        style = textStyle,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }
            }
            if (item.isScheduled && !editing) {
                ScheduleBadge(
                    item = item,
                    now = now,
                    onRemoveDue = onRemoveDue,
                    onResetTimer = onResetTimer,
                    onMakeActiveNow = onMakeActiveNow,
                )
            }

            // Delivery receipt. In the Claude section it shows whether or not the push has
            // landed, and is the row's only control — tapping it gives the send details,
            // which is the one thing worth knowing about a note that already left. Elsewhere
            // it stays the passive glyph it has always been.
            if (isClaudeSection && !editing) {
                SendReceipt(item = item)
            } else if (item.isPushed && !editing) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Sent to Claude inbox",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(14.dp),
                )
            }

            // Every other gesture on this row is already spoken for — tap the circle toggles,
            // tap the text edits, long-press drags, swipe deletes — so the actions hang off an
            // explicit button rather than the mockup's press-reveal bar. Same four actions,
            // and unlike the gestures they replace, this one is visible. The Claude section
            // has none of them: every action here edits a note, and these already left.
            if (!editing && !isClaudeSection) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { actionsOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Item actions",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = actionsOpen,
                        onDismissRequest = { actionsOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (item.isChecked) "Mark as open" else "Mark as done") },
                            onClick = { actionsOpen = false; onToggle() },
                        )
                        // The composer can only schedule a note as it's written; this is how
                        // one already on the list gets a timer, changes it, or loses it.
                        DropdownMenuItem(
                            text = { Text(if (item.isScheduled) "Edit timer…" else "Add timer…") },
                            onClick = { actionsOpen = false; onEditTimer() },
                        )
                        if (item.isLink) {
                            DropdownMenuItem(
                                text = { Text("Open link") },
                                onClick = { actionsOpen = false; openLink(context, item.linkUrl) },
                            )
                        }
                        if (canMove) {
                            DropdownMenuItem(
                                text = { Text("Move to section…") },
                                onClick = { actionsOpen = false; onMove() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = { actionsOpen = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact link card: thumbnail + title + domain, two lines tall. Tapping opens the page —
 * the only thing there is to do with it. A URL isn't text worth correcting by hand, so unlike
 * a plain note this row has no edit mode at all.
 */
@Composable
private fun RowScope.LinkContent(
    item: Item,
    onOpen: () -> Unit,
) {
    val dim = item.isChecked
    val strike = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None

    Row(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LinkThumbnail(url = item.linkImageUrl, dim = dim)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.displayText,
                style = MaterialTheme.typography.bodyLarge.copy(textDecoration = strike),
                color = if (dim) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                // One line, per mock A: link rows stay a predictable two lines tall so a
                // few of them can't reflow the list the way variable-height cards would.
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.linkDomain?.let { domain ->
                Text(
                    text = domain,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * A scheduled note's glyph, and the one action that makes sense for the state it's in.
 *
 * Deliberately one action each rather than a menu: there is no un-recur, because a repeating
 * note that you want to stop repeating is a note you want gone. Delete already lives in the
 * row's ⋮ menu and isn't duplicated here.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleBadge(
    item: Item,
    now: Long,
    onRemoveDue: () -> Unit,
    onResetTimer: () -> Unit,
    onMakeActiveNow: () -> Unit,
) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val waiting = item.isWaiting(now)

    val glyph = when {
        waiting -> "⏳"
        item.isRecurring -> "🔁"
        else -> "⏰"
    }

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = tooltipState,
        hasAction = true,
        tooltip = {
            RichTooltip(
                title = {
                    Text(item.dueAt?.let { "Due ${formatDueRelative(it, now)}" } ?: "Repeating")
                },
                action = {
                    val (label, act) = when {
                        waiting -> "Make active now" to onMakeActiveNow
                        item.isRecurring -> "Reset timer" to onResetTimer
                        else -> "Remove due" to onRemoveDue
                    }
                    TextButton(
                        onClick = { tooltipState.dismiss(); act() },
                    ) { Text(label) }
                },
            ) {
                Text(
                    buildString {
                        item.dueAt?.let { append(formatDueDate(it)) }
                        item.repeatWeeks?.let {
                            if (isNotEmpty()) append(" · ")
                            append(if (it == 1) "repeats weekly" else "repeats every $it weeks")
                        }
                    },
                )
            }
        },
    ) {
        Text(
            text = glyph,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .clip(CircleShape)
                .then(
                    if (item.isDue(now)) {
                        Modifier.background(DUE_COLOR.copy(alpha = 0.20f))
                    } else {
                        Modifier
                    },
                )
                .clickable { scope.launch { tooltipState.show() } }
                .padding(5.dp)
                .semantics { contentDescription = "Schedule — tap for details" },
        )
    }
}

/**
 * The Claude section's only control. The arrow says whether the note landed; tapping it says
 * when. A tooltip rather than a dialog — a timestamp doesn't warrant dismissing a modal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendReceipt(item: Item) {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(
                    item.pushedAt
                        ?.let { "Sent ${formatPushedAt(it)}" }
                        ?: "Not sent yet — will retry",
                )
            }
        },
        state = tooltipState,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = if (item.isPushed) {
                "Sent to Claude — tap for the time"
            } else {
                "Not sent yet"
            },
            tint = if (item.isPushed) {
                MaterialTheme.colorScheme.outline
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable { scope.launch { tooltipState.show() } }
                .padding(8.dp),
        )
    }
}

@Composable
private fun LinkThumbnail(url: String?, dim: Boolean) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        // Drawn underneath, always. A loaded image covers it; a failed or pending load
        // leaves it visible, so a broken image can never render as an empty hole.
        Icon(
            painter = painterResource(R.drawable.ic_link),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(url)
                    // Wikimedia (and others) 403 requests from unrecognised clients.
                    .setHeader("User-Agent", UserAgents.BROWSER)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = if (dim) 0.45f else 1f,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun openLink(context: android.content.Context, url: String?) {
    val target = url ?: return
    val intent = Intent(Intent.ACTION_VIEW, target.toUri()).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure { Toast.makeText(context, "No app can open this link", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun EmptyState(onCreate: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("No sections yet", style = MaterialTheme.typography.titleLarge)
            Text(
                "Create a section to start jotting things down.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onCreate) { Text("New section") }
        }
    }
}

@Composable
private fun HomeDialogs(
    dialog: HomeDialog?,
    selectedSection: Section?,
    sections: List<Section>,
    onDismiss: () -> Unit,
    onMoveItem: (Item, Long) -> Unit,
    onSetTimer: (Item, PendingSchedule) -> Unit,
    now: Long,
    totals: SectionTotals,
    onCreateSection: (SectionEdit) -> Unit,
    onEditSection: (SectionEdit) -> Unit,
    onDeleteSection: () -> Unit,
    onClearChecked: () -> Unit,
    onClearAllNotes: () -> Unit,
) {
    when (dialog) {
        HomeDialog.NewSection -> SectionDialog(
            title = "New section",
            confirmLabel = "Create",
            initialName = "",
            initialEmoji = null,
            onDismiss = onDismiss,
            onConfirm = onCreateSection,
        )
        HomeDialog.EditSection -> selectedSection?.let {
            SectionDialog(
                title = "Edit section",
                confirmLabel = "Save",
                initialName = it.name,
                initialEmoji = it.emoji,
                isClaudeSection = it.isClaudeSection,
                showClaudeToggle = BuildConfig.CLAUDE,
                onDismiss = onDismiss,
                onConfirm = onEditSection,
            )
        }
        HomeDialog.DeleteSection -> selectedSection?.let {
            ConfirmDeleteDialog(
                title = "Delete section?",
                message = "\"${it.name}\" and all its items will be permanently removed.",
                onDismiss = onDismiss,
                onConfirm = onDeleteSection,
            )
        }
        HomeDialog.ClearItems -> selectedSection?.let {
            ClearItemsDialog(
                sectionName = it.name,
                checkedCount = totals.checked,
                totalCount = totals.total,
                onDismiss = onDismiss,
                onClearChecked = onClearChecked,
                onClearAll = onClearAllNotes,
            )
        }
        is HomeDialog.MoveItem -> MoveToSectionDialog(
            item = dialog.item,
            sections = sections.filter { it.id != dialog.item.sectionId },
            onDismiss = onDismiss,
            onConfirm = { targetId -> onMoveItem(dialog.item, targetId) },
        )
        is HomeDialog.EditTimer -> ScheduleDialog(
            initial = PendingSchedule(dialog.item.dueAt, dialog.item.repeatWeeks),
            now = now,
            onDismiss = onDismiss,
            onConfirm = { onSetTimer(dialog.item, it) },
        )
        is HomeDialog.Share -> Unit // drawn by HomeScreen, like Account
        is HomeDialog.Voice -> Unit // likewise
        HomeDialog.Account, HomeDialog.DeleteAccount, HomeDialog.AccountDeleted -> Unit // drawn by HomeScreen, which has the app at hand
        null -> Unit
    }
}

/**
 * Section picker for moving an item. Lists every section but the one it's already in, using the
 * same glyph tiles as the rail so the target is recognised rather than read.
 */
@Composable
private fun MoveToSectionDialog(
    item: Item,
    sections: List<Section>,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to section") },
        text = {
            Column {
                Text(
                    text = item.displayText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                sections.forEach { section ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onConfirm(section.id) }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SectionTile(
                            section = section,
                            size = 34.dp,
                            corner = 11.dp,
                            emojiSize = 18.sp,
                            letterSize = 16.sp,
                            letterWeight = FontWeight.Bold,
                            backdrop = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                        Text(
                            text = section.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

