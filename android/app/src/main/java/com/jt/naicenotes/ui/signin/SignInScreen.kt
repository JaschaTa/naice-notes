package com.jt.naicenotes.ui.signin

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jt.naicenotes.R
import com.jt.naicenotes.data.sync.RemoteException
import com.jt.naicenotes.data.sync.WEB_HOST
import com.jt.naicenotes.data.sync.signInError
import com.jt.naicenotes.sync.SyncController
import com.jt.naicenotes.ui.theme.Brand
import kotlinx.coroutines.launch

/** The PWA's wording for an address that isn't invited. */
private const val NO_ACCOUNT =
    "There's no account with this address. Naice Notes is invite-only: ask a friend who uses it for their invite link."

private const val CODE_LENGTH = 6

/** [signInError]'s human messages; anything raw from the server becomes a generic one, as on the web. */
private fun friendlyError(e: Throwable): String {
    val generic = "Something went wrong. Try again in a moment."
    if (e !is RemoteException) return generic
    val m = signInError(e)
    return if (m.startsWith("HTTP") || m.contains("network:")) generic else m
}

/**
 * The public build's first screen while signed out (`REQUIRE_SIGN_IN`), a port of the PWA's
 * `SignIn`: email → 6-digit code, never a link. Only signing in: an account is created on the
 * web with an invite link (the server only creates one for an invited address), and this says so.
 */
@Composable
fun SignInScreen(sync: SyncController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deleted by sync.accountDeleted.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var codeSent by rememberSaveable { mutableStateOf(false) }
    var busy by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun sendCode() {
        if (busy || !email.contains('@')) return
        busy = true
        error = null
        scope.launch {
            try {
                sync.requestCode(email)
                codeSent = true
            } catch (e: Exception) {
                error = if (e.message.orEmpty().contains("invite-only", ignoreCase = true)) NO_ACCOUNT else friendlyError(e)
            } finally {
                busy = false
            }
        }
    }

    fun verify() {
        if (busy || code.length < CODE_LENGTH) return
        busy = true
        error = null
        scope.launch {
            try {
                sync.verifyCode(email, code)
            } catch (e: Exception) {
                val m = e.message.orEmpty()
                error = if (e is RemoteException && e.permanent && (m.contains("expired", true) || m.contains("invalid", true))) {
                    "That code didn’t work. Check it, or request a new one."
                } else {
                    friendlyError(e)
                }
            } finally {
                busy = false
            }
        }
    }

    fun open(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // No browser: nothing to fall back to.
        }
    }

    // A Surface, so text that names no colour is on-surface rather than black in dark mode.
    Surface(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Image(
                painter = painterResource(R.drawable.ic_naicenotes_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Spacer(Modifier.height(20.dp))

            if (deleted) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 20.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(16.dp),
                ) {
                    Text("Your account is deleted", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        "Everything is gone from our server and from this phone. Thanks for trying Naice Notes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (!codeSent) {
                Text("Sign in", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; error = null },
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendCode() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = ::sendCode, enabled = !busy && email.contains('@'), modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Sending…" else "Send code")
                }
            } else {
                Text("Check your email", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold))
                Text(
                    "We sent a 6-digit code to ${email.trim()}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.filter(Char::isDigit).take(8); error = null },
                    label = { Text("Code") },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { verify() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = ::verify, enabled = !busy && code.length >= CODE_LENGTH, modifier = Modifier.fillMaxWidth()) {
                    Text(if (busy) "Checking…" else "Continue")
                }
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    TextButton(enabled = !busy, onClick = { codeSent = false; code = ""; error = null }) { Text("Use a different email") }
                    TextButton(enabled = !busy, onClick = ::sendCode) { Text("Resend") }
                }
            }

            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Text(
                "New here? Naice Notes is invite-only: ask a friend who uses it for their invite link, and create your account by opening it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
            Row(modifier = Modifier.padding(top = 12.dp)) {
                TextButton(onClick = { open("https://$WEB_HOST/privacy/en/") }) {
                    Text("Privacy", color = Brand.colors.accentInk)
                }
                TextButton(onClick = { open("https://$WEB_HOST/impressum/") }) {
                    Text("Impressum", color = Brand.colors.accentInk)
                }
            }
        }
    }
}
}
