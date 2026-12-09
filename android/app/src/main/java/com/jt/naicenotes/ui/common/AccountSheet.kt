package com.jt.naicenotes.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jt.naicenotes.BuildConfig
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.sync.INVITE_TEXT
import com.jt.naicenotes.data.sync.WEB_HOST
import com.jt.naicenotes.data.sync.confirmsDelete
import com.jt.naicenotes.data.sync.deleteAccountError
import com.jt.naicenotes.data.sync.initialOf
import com.jt.naicenotes.data.sync.inviteError
import com.jt.naicenotes.sync.SyncController
import com.jt.naicenotes.sync.SyncStatus
import com.jt.naicenotes.ui.theme.Appearance
import com.jt.naicenotes.ui.theme.AppearancePref
import com.jt.naicenotes.ui.theme.ArmedGreen
import com.jt.naicenotes.ui.theme.Brand
import com.jt.naicenotes.ui.theme.DueAmber
import kotlinx.coroutines.launch

/**
 * Account, signed in: you and your sync state, your invite link, Appearance, About, Sign out
 * and, apart at the very end, Delete account. A port of the PWA's `AccountSheet` (same wording);
 * "Add to home screen" is web-only. A page rather than a dialog: it opens at full height and one
 * swipe down closes it. Signed out, the app shows
 * [AccountDialog] instead, to sign in.
 */
@Composable
fun AccountSheet(
    sync: SyncController,
    onDelete: () -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by sync.status.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf<Int?>(null) }

    GripSheet(onDismiss = onDismiss, label = "Account", full = true) { close ->
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Avatar(sync.email, size = 56.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        sync.email,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SyncState(status)
                }
            }

            InviteCard(
                busy = busy,
                onShare = {
                    busy = true
                    scope.launch {
                        try {
                            shareInvite(context, sync.inviteLink())
                        } catch (e: Exception) {
                            onMessage(inviteError(e))
                        } finally {
                            busy = false
                        }
                    }
                },
            )

            Label("Appearance")
            AppearanceChips()

            Label("About")
            MenuRow("Privacy", external = true) { openUrl(context, "https://$WEB_HOST/privacy/en/") }
            MenuRow("Impressum", external = true) { openUrl(context, "https://$WEB_HOST/impressum/") }
            if (BuildConfig.CONTACT_EMAIL.isNotBlank()) {
                MenuRow("Send feedback", external = true, divider = false) {
                    openUrl(context, "mailto:${BuildConfig.CONTACT_EMAIL}?subject=Naice%20Notes%20feedback")
                }
            }

            // The personal build keeps the notes on this phone when signing out; the public one
            // clears it, like the web, and warns first if something hasn't reached the server.
            Spacer(Modifier.height(18.dp))
            MenuRow("Sign out", divider = false) {
                scope.launch {
                    val pending = if (BuildConfig.REQUIRE_SIGN_IN) sync.unsyncedChanges() else 0
                    if (pending > 0) {
                        confirmSignOut = pending
                    } else {
                        sync.signOut()
                        close()
                    }
                }
            }
            confirmSignOut?.let { pending ->
                AlertDialog(
                    onDismissRequest = { confirmSignOut = null },
                    title = { Text("Sign out?") },
                    text = { Text("$pending change(s) haven't synced yet and will be lost. Sign out anyway?") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                confirmSignOut = null
                                scope.launch {
                                    sync.signOut()
                                    close()
                                }
                            },
                        ) { Text("Sign out", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = { TextButton(onClick = { confirmSignOut = null }) { Text("Cancel") } },
                )
            }
            Spacer(Modifier.height(18.dp))
            MenuRow("Delete account…", color = MaterialTheme.colorScheme.error, divider = false, onClick = onDelete)
            Text(
                "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

/**
 * Spelled out from what's on this phone, especially that sections you share are deleted for the
 * others too. Typing DELETE arms the button. The scrim doesn't close it: a stray tap shouldn't
 * throw away a half-typed confirmation (dragging down and back still do).
 */
@Composable
fun DeleteAccountSheet(
    sync: SyncController,
    sections: List<Section>,
    roleOf: (Section) -> SectionRole,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    /** Other people per shared space, when the server could be asked. */
    var others by remember { mutableStateOf<Map<String, Int>?>(null) }
    LaunchedEffect(Unit) {
        runCatching { sync.people() }.onSuccess { people ->
            val me = sync.email.lowercase()
            others = people.filter { it.email != me }.groupingBy { it.spaceId }.eachCount()
        } // offline: the list just goes without counts
    }

    // The Claude section never reaches the server; it goes with the phone's copy, not this list.
    val listed = sections.filterNot { it.isClaudeSection }
    val own = listed.filter { roleOf(it) == SectionRole.PRIVATE }
    val sharedByMe = listed.filter { roleOf(it) == SectionRole.OWNER }
    val sharedWithMe = listed.filter { roleOf(it) == SectionRole.MEMBER }
    fun people(s: Section): String = when (val n = others?.get(s.spaceId)) {
        null -> "the people you share it with"
        1 -> "1 person"
        else -> "$n people"
    }

    GripSheet(onDismiss = onDismiss, scrimCloses = false, label = "Delete account", full = true) { close ->
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Delete your account?",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Text(
                "This can't be undone. It removes, from our server and this phone:",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val lines = buildList {
                if (own.isNotEmpty()) {
                    add(plain(if (own.size == 1) "Your private section and every note in it" else "Your ${own.size} private sections and every note in them"))
                }
                sharedByMe.forEach { s ->
                    add(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("\"${s.name}\"") }
                            append(", which you share with ${people(s)}. ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("It's deleted for them too.") }
                        },
                    )
                }
                if (sharedWithMe.isNotEmpty()) {
                    val one = sharedWithMe.size == 1
                    add(
                        plain(
                            "Your place in ${sharedWithMe.joinToString(", ") { "\"${it.name}\"" }}. " +
                                "${if (one) "It stays" else "They stay"} with whoever shared ${if (one) "it" else "them"}, " +
                                "and so do the notes you added.",
                        ),
                    )
                }
                if (BuildConfig.CLAUDE && sections.any { it.isClaudeSection }) {
                    add(plain("The Claude section on this phone"))
                }
                add(plain("Your email address, and your invite link stops working"))
            }
            lines.forEachIndexed { i, line ->
                Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 8.dp))
                if (i < lines.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
            }

            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                label = { Text("Type DELETE to confirm") },
                singleLine = true,
                enabled = !busy,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            )
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(enabled = !busy, onClick = close) { Text("Cancel") }
                Button(
                    enabled = !busy && confirmsDelete(typed),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                sync.deleteAccount()
                                onDeleted()
                            } catch (e: Exception) {
                                error = deleteAccountError(e)
                                busy = false
                            }
                        }
                    },
                ) { Text(if (busy) "Deleting…" else "Delete account") }
            }
        }
    }
}

/** The first letter of the address on a dark disc, as the PWA's `.avatar`. */
@Composable
fun Avatar(email: String, size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initialOf(email),
            color = MaterialTheme.colorScheme.surface,
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (size >= 48.dp) 22.sp else 15.sp,
        )
    }
}

@Composable
private fun SyncState(status: SyncStatus) {
    // Failed is what the web calls offline: changes are kept and go on the next try.
    val (dot, text) = when (status) {
        is SyncStatus.Syncing -> MaterialTheme.colorScheme.outline to "Syncing…"
        is SyncStatus.Failed -> DueAmber to "Offline, changes are saved and will sync"
        else -> ArmedGreen to "All changes synced"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (status is SyncStatus.Idle && status.refused > 0) {
        Text(
            "${status.refused} change(s) were refused by the server and kept only on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun InviteCard(busy: Boolean, onShare: () -> Unit) {
    Column(
        modifier = Modifier
            .padding(top = 18.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Brand.colors.accent.copy(alpha = 0.10f))
            .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 14.dp),
    ) {
        Text("Invite friends", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        Text(
            "Naice Notes is invite-only for now. Share your invite link with friends, in a chat or a group.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
        )
        Button(enabled = !busy, onClick = onShare, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Getting your link…" else "Share invite link")
        }
    }
}

/** Automatic · Light · Dark, saved on this phone; the app repaints straight away. */
@Composable
private fun AppearanceChips() {
    val context = LocalContext.current
    val current by remember(context) { AppearancePref.observe(context) }.collectAsStateWithLifecycle()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Appearance.entries.forEach { a ->
            FilterChip(
                selected = a == current,
                onClick = { AppearancePref.set(context, a) },
                label = { Text(a.label) },
            )
        }
    }
}

@Composable
private fun Label(text: String) = Text(
    text.uppercase(),
    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp),
    color = MaterialTheme.colorScheme.outline,
    modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
)

@Composable
private fun MenuRow(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    external: Boolean = false,
    divider: Boolean = true,
    onClick: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            if (external) Text("↗", color = MaterialTheme.colorScheme.outline)
        }
        if (divider) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
    }
}

private fun plain(text: String) = buildAnnotatedString { append(text) }

/** The phone's share sheet (WhatsApp, Messages, …), as the PWA's `navigator.share`. */
private fun shareInvite(context: Context, url: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Naice Notes")
        putExtra(Intent.EXTRA_TEXT, "$INVITE_TEXT $url")
    }
    context.startActivity(Intent.createChooser(send, "Share invite link").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser or mail app: nothing sensible to fall back to.
    }
}
