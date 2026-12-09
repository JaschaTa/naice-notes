package com.jt.naicenotes.share

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jt.naicenotes.NaiceNotesApp
import com.jt.naicenotes.data.remote.LinkDetector
import com.jt.naicenotes.ui.common.QuickAddPanel
import com.jt.naicenotes.ui.theme.NaiceNotesTheme
import com.jt.naicenotes.widget.WidgetPrefs
import kotlinx.coroutines.launch

/**
 * Share target for `text/plain`. Opens the same sheet as the widget's + ([QuickAddPanel]) over
 * whatever app the user shared from, with the shared text in the composer, then hands it to the
 * repository — which detects any URL and kicks off the preview fetch on its own.
 *
 * Declared with `taskAffinity=""` in the manifest so it never gets stacked into
 * MainActivity's task and drag the whole app up behind it.
 */
class ShareTargetActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NaiceNotesApp
        // The public build has nothing to add to while signed out: send them to sign in.
        if (app.sync.requiresSignIn && !app.sync.hasSession) {
            Toast.makeText(this, "Sign in to Naice Notes first", Toast.LENGTH_SHORT).show()
            startActivity(
                android.content.Intent(this, com.jt.naicenotes.MainActivity::class.java)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            finish()
            return
        }

        val shared = readSharedText(intent)
        if (shared.isNullOrBlank()) {
            Toast.makeText(this, "Nothing to add", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setContent {
            NaiceNotesTheme {
                QuickAddPanel(
                    initialText = shared,
                    initialSectionId = { WidgetPrefs.getSelectedId(this@ShareTargetActivity) },
                    onSubmit = { sectionId, text, schedule ->
                        app.appScope.launch {
                            app.repository.addItem(sectionId, text, schedule.dueAt, schedule.repeatWeeks)
                        }
                        Toast.makeText(this@ShareTargetActivity, "Added", Toast.LENGTH_SHORT).show()
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    /**
     * Shares arrive in inconsistent shapes: some apps send a bare URL, others
     * "Title — https://…", others put the URL in the subject. Prefer a URL wherever it is,
     * and fall back to the raw text so plain-text shares still work.
     */
    private fun readSharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        val body = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim()

        val url = body?.let { LinkDetector.findUrl(it) } ?: subject?.let { LinkDetector.findUrl(it) }
        return url ?: body?.takeIf { it.isNotBlank() } ?: subject
    }
}
