package com.jt.naicenotes

import android.app.Application
import android.util.Log
import com.jt.naicenotes.data.db.AppDatabase
import com.jt.naicenotes.data.remote.LinkPreviewClient
import com.jt.naicenotes.data.remote.PermanentFetchException
import com.jt.naicenotes.data.repo.NotesRepository
import com.jt.naicenotes.inbox.createInboxPush
import com.jt.naicenotes.sync.SyncController
import com.jt.naicenotes.widget.ClassicWidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NaiceNotesApp : Application() {

    lateinit var repository: NotesRepository
        private set

    lateinit var sync: SyncController
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val linkPreviews = LinkPreviewClient()

    // "Send to Claude". A no-op in the public `standard` build, which has none of its code.
    private val inboxPush = createInboxPush(repository = { repository }, scope = appScope)

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        sync = SyncController(
            context = this,
            db = db,
            scope = appScope,
            url = BuildConfig.SUPABASE_URL,
            anonKey = BuildConfig.SUPABASE_ANON_KEY,
            onPulled = { applied, linksToFetch ->
                if (applied > 0) ClassicWidgetRenderer.renderAll(applicationContext)
                // Links added on the web arrive titleless — browsers can't fetch other sites'
                // metadata (CORS). Fetching here syncs the title back to the PWA.
                if (linksToFetch) retryMissingLinkPreviews()
            },
            onWiped = { ClassicWidgetRenderer.renderAll(applicationContext) },
        )
        repository = NotesRepository(
            db = db,
            onChange = {
                ClassicWidgetRenderer.renderAll(applicationContext)
                sync.requestSoon()
            },
            onLinkDetected = ::fetchLinkPreview,
            onInboxItem = inboxPush::push,
        )
        appScope.launch {
            seedIfEmpty()
            retryMissingLinkPreviews()
            inboxPush.retryPending()
        }
        if (sync.isConfigured) SyncController.schedulePeriodic(this)
    }

    /**
     * Best-effort enrichment: on failure the item keeps showing its raw URL and gets
     * another attempt on next launch via [retryMissingLinkPreviews].
     */
    private fun fetchLinkPreview(itemId: Long, url: String) {
        appScope.launch {
            linkPreviews.fetch(url)
                .onSuccess { preview ->
                    repository.setLinkPreview(itemId, preview.title, preview.imageUrl)
                }
                .onFailure { error ->
                    // Exception inline rather than as a throwable arg: logcat sometimes
                    // drops the stack-trace continuation lines under a tag filter, which
                    // makes the actual cause invisible exactly when it's needed.
                    Log.w(
                        TAG,
                        "Link preview failed for $url — " +
                            "${error::class.java.simpleName}: ${error.message}",
                    )
                    // Permanent failures stop retrying; the item falls back to its
                    // URL-derived label. Transient ones stay eligible for next launch.
                    if (error is PermanentFetchException) {
                        repository.markLinkFetchFailed(itemId)
                    }
                }
        }
    }

    /** Send to Claude with no Claude section to keep the receipt in: pushed, never stored. */
    fun pushTextDirectly(text: String) = inboxPush.pushText(text)

    /** Covers links shared while offline, or sites that were briefly failing. */
    private suspend fun retryMissingLinkPreviews() {
        val pending = repository.linksMissingPreview()
        Log.i(TAG, "Link preview retry queue: ${pending.size}")
        pending
            .take(MAX_RETRIES_PER_LAUNCH)
            .forEach { item -> item.linkUrl?.let { fetchLinkPreview(item.id, it) } }
    }

    private suspend fun seedIfEmpty() {
        // Not once signed in: an empty phone that's about to pull its notes shouldn't upload
        // two placeholder sections into the account first.
        // Nor in the public build, which starts at sign-in: the server makes the example lists.
        if (repository.sectionCount() == 0 && !sync.hasSession && !sync.requiresSignIn) {
            repository.addSection(name = "Shopping")
            repository.addSection(name = "Work")
        }
    }

    companion object {
        private const val TAG = "NaiceNotes"

        /** Keep a cold start cheap even if a lot of links failed while offline. */
        private const val MAX_RETRIES_PER_LAUNCH = 10
    }
}
