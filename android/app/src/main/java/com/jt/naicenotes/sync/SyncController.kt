package com.jt.naicenotes.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jt.naicenotes.BuildConfig
import com.jt.naicenotes.NaiceNotesApp
import com.jt.naicenotes.data.db.AppDatabase
import com.jt.naicenotes.data.entity.Section
import com.jt.naicenotes.data.sync.AuthStore
import com.jt.naicenotes.data.sync.RemoteException
import com.jt.naicenotes.data.sync.RoomSyncStore
import com.jt.naicenotes.data.sync.SignedOutException
import com.jt.naicenotes.data.sync.SupabaseClient
import com.jt.naicenotes.data.sync.SyncEngine
import com.jt.naicenotes.data.sync.inviteUrl
import com.jt.naicenotes.ui.util.UiPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

sealed interface SyncStatus {
    /** This build has no SUPABASE_URL / SUPABASE_ANON_KEY. */
    data object Unconfigured : SyncStatus
    data object SignedOut : SyncStatus
    data class Idle(val email: String, val lastSyncedAt: Long?, val refused: Int = 0) : SyncStatus
    data class Syncing(val email: String) : SyncStatus
    data class Failed(val email: String, val message: String, val lastSyncedAt: Long?) : SyncStatus
}

/**
 * Owns the sync lifecycle: when a run happens, that only one runs at a time, and what the UI
 * shows. The engine itself knows nothing about Android.
 *
 * Triggers — Android has no realtime channel, so remote edits arrive on the next of these:
 * - every local write ([requestSoon], debounced, so a burst of edits is one run);
 * - the app coming to the foreground, and every [FOREGROUND_INTERVAL_MS] while it stays there
 *   (wired in MainActivity);
 * - [SyncWorker], every 15 minutes in the background, which also keeps the widget fresh.
 *
 * Runs are folded: requests that arrive while one is running collapse into a single follow-up.
 */
class SyncController(
    context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    url: String,
    anonKey: String,
    /** Called after a pull changed local rows — the app re-renders the widget there. */
    private val onPulled: suspend (applied: Int, linksToFetch: Boolean) -> Unit,
    /** Called after the phone's notes were cleared (public sign-out, account switch, deletion). */
    private val onWiped: suspend () -> Unit = {},
) {
    private val appContext = context.applicationContext

    /**
     * Whose notes Room holds, in the public build: the account last signed in here. Not in the
     * auth prefs, which a refused refresh clears; this outlives the session on purpose, so the
     * next sign-in can tell whether it's the same person.
     */
    private val owner = appContext.getSharedPreferences(OWNER_PREFS, Context.MODE_PRIVATE)
    private val authStore = AuthStore(context)
    private val client = SupabaseClient(url, anonKey, authStore)
    private val store = RoomSyncStore(db)
    private val engine = SyncEngine(store, client) { Log.w(TAG, it) }

    private val runLock = Mutex()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var debounce: Job? = null
    private var lastSyncedAt: Long? = null

    private val _status = MutableStateFlow(initialStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    val isConfigured: Boolean get() = client.isConfigured

    val hasSession: Boolean get() = client.session != null

    init {
        scope.launch {
            for (request in requests) runOnce()
        }
    }

    private fun initialStatus(): SyncStatus {
        if (!client.isConfigured) return SyncStatus.Unconfigured
        val session = client.session ?: return SyncStatus.SignedOut
        // Public build: a stored session that isn't the owner of what Room holds (a sign-in cut
        // short) shows nothing until the first run has cleared the phone (ensureOwner).
        val stored = owner.getString(K_OWNER, null)
        if (BuildConfig.REQUIRE_SIGN_IN && stored != null && stored != session.userId) return SyncStatus.SignedOut
        return SyncStatus.Idle(session.email, null)
    }

    /** After a local write: wait for the burst to settle, then sync. */
    fun requestSoon() {
        if (client.session == null) return
        debounce?.cancel()
        debounce = scope.launch {
            delay(LOCAL_WRITE_DEBOUNCE_MS)
            requests.trySend(Unit)
        }
    }

    fun requestNow() {
        if (client.session == null) return
        requests.trySend(Unit)
    }

    /** One run, awaited — for the background worker. */
    suspend fun syncNow() = runOnce()

    private suspend fun runOnce() = runLock.withLock {
        val session = client.session ?: run {
            if (client.isConfigured) _status.value = SyncStatus.SignedOut
            return@withLock
        }
        // However this session came about (a sign-in cut short by the process dying, say), the
        // public build never syncs one account's session over another account's notes.
        ensureOwner(session.userId, freshSignIn = false)
        _status.value = SyncStatus.Syncing(session.email)
        // When the run started, not when it ended: its pull read the server after this instant,
        // so "synced after now" (the Later gate in HomeScreen) holds exactly.
        val startedAt = System.currentTimeMillis()
        try {
            val outcome = engine.sync()
            lastSyncedAt = startedAt
            _status.value = SyncStatus.Idle(session.email, lastSyncedAt, outcome.refused)
            if (outcome.applied > 0 || outcome.linksToFetch) onPulled(outcome.applied, outcome.linksToFetch)
            Log.i(TAG, "Sync ok — ${outcome.applied} applied, ${outcome.refused} refused")
        } catch (e: SignedOutException) {
            _status.value = SyncStatus.SignedOut
        } catch (e: Exception) {
            // Inline, not as a throwable arg — see CLAUDE.md on logcat dropping stack traces.
            Log.w(TAG, "Sync failed — ${e::class.java.simpleName}: ${e.message}")
            _status.value = SyncStatus.Failed(session.email, e.message ?: e::class.java.simpleName, lastSyncedAt)
        }
    }

    // ── Sharing ──
    //
    // Online-only server calls, unlike every other change: the rules (owner-only delete,
    // invites) live in Postgres. Each one syncs first, so the server has every local edit, and
    // after, so the moved section and its new space show up straight away. Errors are thrown
    // to the dialog rather than queued.

    private val syncDao = db.syncDao()

    /** The spaces from the last pull — enough to tell private, shared-by-me and shared-with-me apart. */
    val spaces = syncDao.observeSpaces()

    val userId: String? get() = client.session?.userId

    val email: String get() = client.session?.email.orEmpty()

    /** When the account was made, for the welcome card; null for sessions from before it was kept. */
    val accountCreatedAt: String? get() = client.session?.createdAt

    suspend fun people(): List<com.jt.naicenotes.data.sync.SpacePerson> = client.spacePeople()

    /**
     * The ingredients on a recipe photo, via the scan-recipe Edge Function. Online-only like
     * sharing, and it needs a session; the caller adds what comes back through the repository,
     * so the new items sync like any other. Failures carry the raw cause — see [scanError].
     */
    suspend fun scanRecipe(jpeg: ByteArray): Result<List<String>> =
        runCatching { client.scanRecipe(jpeg) }
            .onFailure { Log.w(TAG, "Recipe scan failed — ${it::class.java.simpleName}: ${it.message}") }

    /**
     * What a voice memo should change, via the voice-notes Edge Function. Online-only like
     * [scanRecipe]; the caller shows the proposal for review and applies it through the
     * repository. Logged on failure by class and message only, never the audio or the lists.
     */
    suspend fun voiceNotes(m4a: ByteArray, context: com.jt.naicenotes.data.voice.WireContext) =
        runCatching { client.voiceNotes(m4a, context) }
            .onFailure {
                // A decode failure's message quotes the response, transcript and notes included.
                val detail = if (it is kotlinx.serialization.SerializationException) "" else ": ${it.message?.take(200)}"
                Log.w(TAG, "Voice note failed — ${it::class.java.simpleName}$detail")
            }

    suspend fun share(section: Section, email: String) {
        syncOrThrow()
        val to = email.trim().lowercase()
        client.shareSection(section.uuid, to)
        // Best-effort, like the PWA: the share has happened whether or not the email lands.
        runCatching { client.sendInvite(section.uuid, to) }
            .onFailure { Log.w(TAG, "Invite email failed — ${it::class.java.simpleName}: ${it.message}") }
        syncOrThrow()
    }

    suspend fun unshare(section: Section) {
        syncOrThrow()
        client.unshareSection(section.uuid)
        syncDao.personalSpaceId()?.let { syncDao.setSectionSpace(section.uuid, it) }
        syncOrThrow()
    }

    suspend fun leave(section: Section) {
        val space = section.spaceId ?: return
        syncOrThrow()
        client.leaveSpace(space)
        syncOrThrow() // the space is gone from the listing, so the pull drops the section here
    }

    /** Like [runOnce], but a failure reaches the caller instead of only the status line. */
    private suspend fun syncOrThrow() {
        runOnce()
        val s = _status.value
        if (s is SyncStatus.Failed) throw com.jt.naicenotes.data.sync.RemoteException(s.message, permanent = false)
        if (s is SyncStatus.SignedOut) throw SignedOutException()
    }

    // ── Account ──

    suspend fun requestCode(email: String) = client.requestCode(email.trim().lowercase())

    /**
     * In the public build, under the run lock so no sync can start in between: if Room holds
     * another account's notes (or notes of nobody known), they go before this account syncs.
     * A session can end without [signOut] — a sign-out everywhere from the web, a deleted
     * account, a revoked token — and then only this check stands between the last person's
     * notes and the next one's account. The same account signing back in keeps its unsynced notes.
     */
    suspend fun verifyCode(email: String, code: String) {
        runLock.withLock {
            val session = client.verifyCode(email.trim().lowercase(), code.trim())
            ensureOwner(session.userId, freshSignIn = true)
            _accountDeleted.value = false
            lastSyncedAt = null
            _status.value = SyncStatus.Idle(session.email, null)
        }
        requestNow()
    }

    /**
     * Public build only, under [runLock]: if Room holds another account's notes, they go, and
     * [userId] becomes the owner. Same account: nothing happens. Notes of nobody recorded go
     * only on a [freshSignIn]; a sync run adopts them instead, so a signed-in install from
     * before the owner was kept doesn't lose its unsynced notes to its first run after updating.
     */
    private suspend fun ensureOwner(userId: String, freshSignIn: Boolean) {
        if (!BuildConfig.REQUIRE_SIGN_IN) return
        val previous = owner.getString(K_OWNER, null)
        if (previous == userId) return
        if (previous != null || (freshSignIn && syncDao.sectionCount() > 0)) {
            Log.i(TAG, "Signed in as another account: clearing this phone first")
            withContext(NonCancellable) { wipeLocal() }
        }
        owner.edit().putString(K_OWNER, userId).commit()
    }

    /** Every table, the account's UI prefs, and the widget. Call under [runLock]. */
    private suspend fun wipeLocal() {
        withContext(Dispatchers.IO) { db.clearAllTables() }
        UiPrefs.clearAll(appContext)
        onWiped()
    }

    /**
     * The public build (`REQUIRE_SIGN_IN`) shows a sign-in screen while signed out, as the PWA
     * does; a build without sync config stays local-only either way.
     */
    val requiresSignIn: Boolean get() = BuildConfig.REQUIRE_SIGN_IN && client.isConfigured

    /** Set once an account is deleted here, for the sign-in screen to say so; cleared on sign-in. */
    private val _accountDeleted = MutableStateFlow(false)
    val accountDeleted: StateFlow<Boolean> = _accountDeleted.asStateFlow()

    /**
     * Local changes not on the server yet, for the sign-out warning: dirty rows and deletes,
     * plus what the server refused in the last run (kept here, no longer marked dirty).
     */
    suspend fun unsyncedChanges(): Int =
        syncDao.unsyncedCount() + ((_status.value as? SyncStatus.Idle)?.refused ?: 0)

    /** Your invite link (`https://naice-notes.com/invite/#<code>`). Online-only. */
    suspend fun inviteLink(): String = inviteUrl(client.inviteCode())

    /**
     * An earlier delete failed on the network, so the server may have deleted the account and
     * only the reply got lost. Then a retry comes back signed out, and that means "done".
     */
    private var deleteMayHaveLanded = false

    /**
     * Deletes the account on the server, then everything on this phone: every table (the Claude
     * section too, in the personal build) and the session. Under [runLock], so no sync run can
     * push or pull in between. The server deletes first: if that fails, nothing here is touched.
     *
     * Signed out on its own is *not* taken as deleted: a sign-out everywhere from the web gives
     * the same answer, and wiping then would lose notes that haven't synced.
     */
    suspend fun deleteAccount() = runLock.withLock {
        debounce?.cancel()
        try {
            client.deleteAccount()
        } catch (e: SignedOutException) {
            if (!deleteMayHaveLanded) throw e
            Log.i(TAG, "Delete account: signed out after a lost reply, taking it as deleted")
        } catch (e: RemoteException) {
            if (!e.permanent) deleteMayHaveLanded = true
            throw e
        }
        // The account is gone on the server; from here on this always ends signed out.
        try {
            client.forgetSession()
            owner.edit().remove(K_OWNER).commit()
            withContext(NonCancellable) { wipeLocal() }
        } catch (e: Exception) {
            Log.w(TAG, "Delete account: local wipe failed — ${e::class.java.simpleName}: ${e.message}")
        } finally {
            deleteMayHaveLanded = false
            lastSyncedAt = null
            _accountDeleted.value = true
            _status.value = SyncStatus.SignedOut
        }
    }

    /**
     * The personal build keeps every note and forgets only the link to the server. The public
     * build clears the phone, like the PWA: otherwise the next account to sign in on it would
     * upload the last one's notes into its own.
     */
    suspend fun signOut() = withContext(NonCancellable) {
        // Not cancellable: a sign-out cut short after the session went but before the wipe
        // would leave the notes behind with nobody signed in. And the wipe comes first, so even
        // a crash leaves at worst a signed-in, empty phone that pulls everything back.
        runLock.withLock {
            debounce?.cancel()
            if (BuildConfig.REQUIRE_SIGN_IN) {
                wipeLocal()
                owner.edit().remove(K_OWNER).commit()
                client.signOut()
            } else {
                client.signOut()
                store.forgetServer()
            }
            lastSyncedAt = null
            _status.value = SyncStatus.SignedOut
        }
    }

    companion object {
        private const val TAG = "NaiceNotes"
        private const val LOCAL_WRITE_DEBOUNCE_MS = 1_500L
        private const val OWNER_PREFS = "naice_data_owner"
        private const val K_OWNER = "user_id"
        const val FOREGROUND_INTERVAL_MS = 60_000L

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("naice-sync", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/** The 15-minute background pull. Same in-process controller, so it can't overlap a foreground run. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as NaiceNotesApp).sync.syncNow()
        return Result.success()
    }
}
