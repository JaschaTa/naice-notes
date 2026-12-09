package com.jt.naicenotes.widget

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jt.naicenotes.NaiceNotesApp
import com.jt.naicenotes.data.voice.singleTarget
import com.jt.naicenotes.data.voice.summarize
import com.jt.naicenotes.ui.common.QuickAddPanel
import com.jt.naicenotes.ui.theme.NaiceNotesTheme
import kotlinx.coroutines.launch

/**
 * The widget's +: the app's composer in a sheet over the home screen, with the section tiles above
 * it (see [QuickAddPanel]). One note and it closes, as the old dialog did; the widget behind
 * re-renders on the add and jumps to the section it went to.
 *
 * Edge-to-edge so the sheet can sit on the keyboard: the window never resizes, Compose takes the
 * IME inset (`adjustResize` in the manifest makes sure it is reported).
 */
class QuickAddActivity : ComponentActivity() {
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
        setContent {
            NaiceNotesTheme {
                QuickAddPanel(
                    initialSectionId = { WidgetPrefs.getSelectedId(this@QuickAddActivity) },
                    voice = true,
                    onSubmit = { sectionId, text, schedule ->
                        app.appScope.launch {
                            // Jump the widget to the section we're adding to, then add the item —
                            // addItem's onChange triggers a widget re-render that reads this updated
                            // selection, so the new item shows.
                            WidgetPrefs.setSelectedId(applicationContext, sectionId)
                            app.repository.addItem(sectionId, text, schedule.dueAt, schedule.repeatWeeks)
                        }
                        finish()
                    },
                    onVoiceApplied = { result, changes ->
                        // No room for an undo here once the sheet is gone; the review was the check.
                        Toast.makeText(this@QuickAddActivity, summarize(changes), Toast.LENGTH_SHORT).show()
                        singleTarget(result, changes)?.let { target ->
                            app.appScope.launch {
                                WidgetPrefs.setSelectedId(applicationContext, target)
                                ClassicWidgetRenderer.renderAll(applicationContext)
                            }
                        }
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }
}
