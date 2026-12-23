package com.noteflow.app.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noteflow.app.BuildConfig
import com.noteflow.app.data.*
import com.noteflow.app.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

data class ServerCheckResult(val ok: Boolean, val message: String)

data class NoteFlowUiState(
    val isAuthenticated: Boolean = false,
    val user: NoteUser? = null,
    val serverMode: ServerMode = ServerMode.CLOUD,
    val customServerUrl: String = "",
    val isCheckingServer: Boolean = false,
    val serverCheck: ServerCheckResult? = null,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentHex: String = "#448AFF",
    val activeTab: NoteFlowTab = NoteFlowTab.NOTES,
    val notes: List<Note> = emptyList(),
    val sections: List<Section> = emptyList(),
    val activeNoteId: String? = null,
    val searchQuery: String = "",
    val quickFilter: QuickFilter = QuickFilter.ALL,
    val sortOrder: SortOrder = SortOrder.UPDATED_AT,
    val notesLayout: NotesLayout = NotesLayout.LIST,
    val notesGrouping: NoteGrouping = NoteGrouping.NONE,
    val activeSectionId: String? = null,
    val activeTag: String? = null,
    val pinUnlocked: Boolean = false,
    val biometricEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val isOffline: Boolean = false,
    val pendingOpsCount: Int = 0,
    val bannerMessage: String? = null,
    val errorMessage: String? = null
) {
    /** "NoteFlow Cloud" or the self-hosted host; the only way the server is ever shown. */
    val serverLabel: String get() = ServerConfig.displayName(serverMode, customServerUrl)
    val activeNotes: List<Note> get() = notes.filter { it.deletedAt == null }
    val trashedNotes: List<Note> get() = notes.filter { it.deletedAt != null }
    val lockedNotes: List<Note> get() = activeNotes.filter { it.isLocked }
    val hasPinCode: Boolean get() = PinHasher.pinLength(user?.notesPin) != null
    val pinCodeLength: Int? get() = PinHasher.pinLength(user?.notesPin)
    val activeNote: Note? get() = notes.firstOrNull { it.id == activeNoteId }

    val allTags: List<Pair<String, Int>>
        get() {
            val counts = linkedMapOf<String, Int>()
            for (n in activeNotes) {
                if (n.isLocked && !pinUnlocked) continue
                for (t in n.tags) counts[t] = (counts[t] ?: 0) + 1
            }
            return counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key to it.value }
        }

    val filteredNotes: List<Note>
        get() {
            val source = if (quickFilter == QuickFilter.TRASH) trashedNotes else activeNotes
            val q = searchQuery.trim().lowercase()
            val filtered = source.filter { n ->
                when (quickFilter) {
                    QuickFilter.PINNED -> if (!n.isPinned) return@filter false
                    QuickFilter.CHECKLISTS -> if (!n.hasChecklists()) return@filter false
                    QuickFilter.ATTACHMENTS -> if (!n.hasAttachments()) return@filter false
                    else -> {}
                }
                if (quickFilter != QuickFilter.TRASH) {
                    if (activeSectionId != null && n.sectionId != activeSectionId) return@filter false
                    if (activeTag != null && activeTag !in n.tags) return@filter false
                }
                if (q.isEmpty()) return@filter true
                if (n.title.lowercase().contains(q)) return@filter true
                if (n.isLocked && !pinUnlocked) return@filter false
                if (n.tags.any { it.lowercase().contains(q) }) return@filter true
                n.plainTextSummary().lowercase().contains(q)
            }
            return NoteOrganizer.sortNotes(filtered, sortOrder)
        }
}

internal fun mergeNoteUpdate(
    existing: Note?,
    updated: Note,
    allowClearDeletedAt: Boolean = false,
    nowIso: String = Instant.now().toString()
): Note {
    val preservedDeletedAt = when {
        allowClearDeletedAt -> updated.deletedAt
        existing?.deletedAt != null -> existing.deletedAt
        else -> updated.deletedAt
    }
    return updated.copy(
        deletedAt = preservedDeletedAt,
        updatedAt = nowIso,
        createdAt = existing?.createdAt ?: updated.createdAt,
        serverUpdatedAt = existing?.serverUpdatedAt ?: updated.serverUpdatedAt
    )
}

class NoteFlowViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    val api = PocketBaseClient(
        getBaseUrl = { store.serverUrl },
        getToken = { store.authToken }
    )

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<NoteFlowUiState> = _state.asStateFlow()

    private val saveDebouncer = KeyedDebouncer(viewModelScope)
    /** Serialises note/folder writes so requests reach the server in the order they were made. */
    private val saveMutex = Mutex()
    /** Notes with local changes the server hasn't acknowledged yet (value = edit sequence). */
    private val unsyncedEdits = HashMap<String, Long>()
    /** Latest edit sequence per note so a sync started earlier cannot clobber a newer local write. */
    private val lastEditedSeq = HashMap<String, Long>()
    private var editCounter = 0L
    private val deletesInFlight = HashSet<String>()
    private var pendingInsertionAnchor: Pair<String, InsertionAnchor>? = null

    private var syncJob: Job? = null
    private var retryJob: Job? = null
    private var retryAttempt = 0
    private var healthJob: Job? = null

    private val connectivity = application.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            viewModelScope.launch { onConnectivityRestored() }
        }
    }

    init {
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        if (_state.value.isAuthenticated) refreshSessionAndSync()
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        super.onCleared()
    }

    private fun loadInitialState(): NoteFlowUiState {
        val token = store.authToken
        val user = store.cachedUser
        val theme = runCatching { ThemeMode.valueOf(store.themeMode) }.getOrDefault(ThemeMode.LIGHT)
        return NoteFlowUiState(
            isAuthenticated = !token.isNullOrBlank() && user != null,
            user = user,
            serverMode = store.serverMode,
            customServerUrl = store.customServerUrl,
            themeMode = theme,
            accentHex = store.accentHex,
            notes = store.loadNotes(),
            sections = store.loadSections(),
            sortOrder = store.sortOrder,
            notesLayout = store.notesLayout,
            notesGrouping = store.notesGrouping,
            biometricEnabled = store.biometricEnabled,
            pendingOpsCount = store.loadQueue().size
        )
    }

    private fun friendly(error: Throwable, fallback: String): String =
        SyncFailures.userMessage(error, _state.value.serverLabel, fallback)

    private fun showError(message: String) = _state.update { it.copy(errorMessage = message) }

    fun clearMessages() {
        _state.update { it.copy(bannerMessage = null, errorMessage = null) }
    }

    fun selectTab(tab: NoteFlowTab) {
        _state.update { it.copy(activeTab = tab) }
    }

    fun setThemeMode(mode: ThemeMode) {
        store.themeMode = mode.name
        _state.update { it.copy(themeMode = mode) }
    }

    fun setAccentHex(hex: String) {
        store.accentHex = hex
        _state.update { it.copy(accentHex = hex) }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        store.biometricEnabled = enabled
        _state.update { it.copy(biometricEnabled = enabled) }
    }

    fun setSearchQuery(q: String) = _state.update { it.copy(searchQuery = q) }
    fun setQuickFilter(f: QuickFilter) {
        _state.update { it.copy(quickFilter = f) }
        if (f == QuickFilter.TRASH && _state.value.isAuthenticated) {
            syncNow()
        }
    }

    fun setSortOrder(order: SortOrder) {
        store.sortOrder = order
        _state.update { it.copy(sortOrder = order) }
    }

    fun setNotesLayout(layout: NotesLayout) {
        store.notesLayout = layout
        _state.update { it.copy(notesLayout = layout) }
    }

    fun setNotesGrouping(grouping: NoteGrouping) {
        store.notesGrouping = grouping
        _state.update { it.copy(notesGrouping = grouping) }
    }

    fun openFolder(sectionId: String?) = _state.update {
        it.copy(activeSectionId = sectionId, activeTag = null, quickFilter = QuickFilter.ALL, activeTab = NoteFlowTab.NOTES)
    }

    fun openTag(tag: String) = _state.update {
        it.copy(activeTag = tag, activeSectionId = null, quickFilter = QuickFilter.ALL, activeTab = NoteFlowTab.NOTES)
    }

    fun clearFilter() = _state.update { it.copy(activeSectionId = null, activeTag = null) }
    fun setActiveNote(id: String?) = _state.update { it.copy(activeNoteId = id) }

    // region Server selection

    private fun applyServer(mode: ServerMode, customUrl: String) {
        val url = ServerConfig.normalize(customUrl)
        if (mode == ServerMode.CLOUD || url.isEmpty() || ServerConfig.isCloudUrl(url, BuildConfig.NOTEFLOW_SERVER_URL)) {
            store.serverMode = ServerMode.CLOUD
        } else {
            store.customServerUrl = url
            store.serverMode = ServerMode.CUSTOM
        }
        _state.update { it.copy(serverMode = store.serverMode, customServerUrl = store.customServerUrl) }
    }

    /** Sign-in screen: switch back to NoteFlow Cloud immediately. */
    fun useCloudServer() {
        healthJob?.cancel()
        applyServer(ServerMode.CLOUD, "")
        _state.update { it.copy(serverCheck = null, isCheckingServer = false, errorMessage = null) }
    }

    /** Sign-in screen: save the self-hosted address and check `/api/health`. */
    fun connectCustomServer(raw: String) {
        val url = ServerConfig.normalize(raw)
        if (url.isEmpty()) {
            _state.update { it.copy(serverCheck = ServerCheckResult(false, "Enter your server address.")) }
            return
        }
        applyServer(ServerMode.CUSTOM, url)
        checkServer(ServerMode.CUSTOM, url)
    }

    /** Health check only; reports a message that names the server without revealing the cloud address. */
    fun checkServer(mode: ServerMode, raw: String, onResult: (Boolean) -> Unit = {}) {
        val custom = ServerConfig.normalize(raw)
        if (mode == ServerMode.CUSTOM && custom.isEmpty()) {
            _state.update { it.copy(serverCheck = ServerCheckResult(false, "Enter your server address.")) }
            return
        }
        val url = ServerConfig.effectiveUrl(mode, custom, BuildConfig.NOTEFLOW_SERVER_URL)
        val label = if (mode == ServerMode.CLOUD || ServerConfig.isCloudUrl(url, BuildConfig.NOTEFLOW_SERVER_URL)) {
            ServerConfig.CLOUD_LABEL
        } else {
            ServerConfig.hostLabel(url) ?: "your server"
        }
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            _state.update { it.copy(isCheckingServer = true, serverCheck = null) }
            val ok = api.healthCheck(url)
            val message = if (ok) "Connected to $label" else "Couldn't reach $label. Check the address and try again."
            _state.update { it.copy(isCheckingServer = false, serverCheck = ServerCheckResult(ok, message)) }
            onResult(ok)
        }
    }

    fun clearServerCheck() = _state.update { it.copy(serverCheck = null) }

    fun isCurrentServer(mode: ServerMode, raw: String): Boolean =
        ServerConfig.effectiveUrl(mode, raw, BuildConfig.NOTEFLOW_SERVER_URL).equals(store.serverUrl, ignoreCase = true)

    /** Signed in: a different server means a different account, so switching signs out. */
    fun switchServer(mode: ServerMode, raw: String) {
        applyServer(mode, raw)
        logout("Signed out. Sign in to ${_state.value.serverLabel} to continue.")
    }

    // endregion

    // region Auth

    fun login(identifier: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, bannerMessage = null) }
            try {
                val (token, user) = api.login(identifier, password)
                onSignedIn(token, user)
            } catch (e: CancellationException) {
                _state.update { it.copy(isLoading = false) }
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(isLoading = false, errorMessage = friendly(e, "Sign in failed. Please try again.")) }
            }
        }
    }

    fun register(username: String, email: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, bannerMessage = null) }
            try {
                val (token, user) = api.register(username, email, password)
                onSignedIn(token, user)
            } catch (e: CancellationException) {
                _state.update { it.copy(isLoading = false) }
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(isLoading = false, errorMessage = friendly(e, "Registration failed. Please try again.")) }
            }
        }
    }

    private fun onSignedIn(token: String, user: NoteUser) {
        store.authToken = token
        store.cachedUser = user
        _state.update {
            it.copy(isAuthenticated = true, user = user, isLoading = false, isOffline = false, errorMessage = null, bannerMessage = null, serverCheck = null)
        }
        syncNow()
    }

    fun logout(message: String? = null) {
        saveDebouncer.cancelAll()
        syncJob?.cancel()
        retryJob?.cancel()
        retryAttempt = 0
        unsyncedEdits.clear()
        lastEditedSeq.clear()
        pendingInsertionAnchor = null
        store.clearSession()
        _state.update {
            NoteFlowUiState(
                serverMode = store.serverMode,
                customServerUrl = store.customServerUrl,
                themeMode = it.themeMode,
                accentHex = it.accentHex,
                sortOrder = it.sortOrder,
                notesLayout = it.notesLayout,
                notesGrouping = it.notesGrouping,
                biometricEnabled = it.biometricEnabled,
                bannerMessage = message
            )
        }
    }

    private fun refreshSessionAndSync() {
        viewModelScope.launch {
            try {
                val (token, user) = api.authRefresh()
                store.authToken = token
                store.cachedUser = user
                _state.update { it.copy(user = user) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep the cached session; syncNow reports connectivity or server errors.
            }
            syncNow()
        }
    }

    // endregion

    // region Sync & offline queue

    fun onAppForegrounded() {
        if (!_state.value.isAuthenticated) return
        retryAttempt = 0
        syncNow()
    }

    private fun onConnectivityRestored() {
        val s = _state.value
        if (!s.isAuthenticated || !(s.isOffline || s.pendingOpsCount > 0)) return
        retryJob?.cancel()
        retryAttempt = 0
        syncNow()
    }

    fun syncNow() {
        if (_state.value.user == null) return
        if (syncJob?.isActive == true) return
        syncJob = viewModelScope.launch { performSync() }
    }

    private suspend fun performSync() {
        val user = _state.value.user ?: return
        _state.update { it.copy(isSyncing = true) }
        try {
            flushQueue()
            val syncStartSeq = editCounter
            val remoteNotes = api.fetchNotes(user.id)
            val remoteSections = api.fetchSections(user.id)
            mergeRemote(remoteNotes, remoteSections, syncStartSeq)
            retryAttempt = 0
            _state.update { it.copy(isOffline = false) }
            if (store.loadQueue().isNotEmpty()) scheduleRetry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            when (SyncFailures.classify(e)) {
                FailureKind.OFFLINE -> markOffline()
                FailureKind.CANCELLED -> Unit
                else -> {
                    showError(friendly(e, "Sync failed. Please try again."))
                    if (store.loadQueue().isNotEmpty()) scheduleRetry()
                }
            }
        } finally {
            _state.update { it.copy(isSyncing = false, pendingOpsCount = store.loadQueue().size) }
        }
    }

    private fun markOffline() {
        _state.update { it.copy(isOffline = true) }
        scheduleRetry()
    }

    /** Any successful request proves the server is reachable again. */
    private fun markOnline() {
        if (!_state.value.isOffline) return
        _state.update { it.copy(isOffline = false) }
        retryAttempt = 0
        if (store.loadQueue().isNotEmpty()) syncNow()
    }

    private fun scheduleRetry() {
        if (!_state.value.isAuthenticated || retryJob?.isActive == true) return
        val wait = SyncFailures.retryDelayMillis(retryAttempt)
        retryAttempt++
        retryJob = viewModelScope.launch {
            delay(wait)
            val s = _state.value
            if (s.isAuthenticated && (s.isOffline || s.pendingOpsCount > 0)) syncNow()
        }
    }

    private fun saveQueue(ops: List<QueuedOp>) {
        store.saveQueue(ops)
        _state.update { it.copy(pendingOpsCount = ops.size) }
    }

    private fun hasQueuedOps(collection: String, recordId: String): Boolean =
        store.loadQueue().any { it.collection == collection && it.recordId == recordId }

    /**
     * Adds an op, merging edits into a pending create/update of the same record. [createPayload]
     * replaces the payload of a queued create so later edits aren't lost.
     */
    private fun enqueue(op: QueuedOp, createPayload: String? = null) {
        val current = store.loadQueue().toMutableList()
        when (op.type) {
            "update" -> {
                val idx = current.indexOfFirst {
                    it.recordId == op.recordId && it.collection == op.collection && (it.type == "create" || it.type == "update")
                }
                if (idx >= 0) {
                    val existing = current[idx]
                    current[idx] = if (existing.type == "create") {
                        existing.copy(payloadJson = createPayload ?: existing.payloadJson, queuedAt = op.queuedAt)
                    } else {
                        existing.copy(payloadJson = op.payloadJson, queuedAt = op.queuedAt)
                    }
                    saveQueue(current)
                    scheduleRetry()
                    return
                }
            }
            "delete" -> {
                val hadCreate = current.any { it.recordId == op.recordId && it.collection == op.collection && it.type == "create" }
                current.removeAll { it.recordId == op.recordId && it.collection == op.collection }
                if (hadCreate) {
                    saveQueue(current)
                    return
                }
            }
        }
        current += op
        saveQueue(current)
        scheduleRetry()
    }

    private fun removeQueuedOp(opId: String) {
        saveQueue(store.loadQueue().filterNot { it.id == opId })
    }

    private suspend fun flushQueue() {
        while (true) {
            val op = store.loadQueue().firstOrNull() ?: return
            try {
                applyQueuedOp(op)
                removeQueuedOp(op.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val retryable = SyncFailures.classify(e) == FailureKind.OFFLINE ||
                    (e is ApiException && (e.statusCode >= 500 || e.statusCode == 429))
                if (retryable) throw e
                // Rejected by the server: drop it so it can't block the queue, and take the server copy.
                removeQueuedOp(op.id)
                if (op.collection == "notes") unsyncedEdits.remove(op.recordId)
            }
        }
    }

    private suspend fun applyQueuedOp(op: QueuedOp) {
        when (op.type) {
            "create" -> {
                val record = try {
                    api.createRecord(op.collection, op.payloadJson)
                } catch (e: ApiException) {
                    // The create may have landed before the connection dropped: apply it as an update.
                    if (e.statusCode == 400) api.updateRecord(op.collection, op.recordId, op.payloadJson) else throw e
                }
                if (op.collection == "notes") acknowledge(api.noteFromRecord(record))
            }
            "update" -> {
                if (op.collection == "notes" && createConflictCopyIfNeeded(op)) return
                val record = api.updateRecord(op.collection, op.recordId, op.payloadJson)
                if (op.collection == "notes") acknowledge(api.noteFromRecord(record))
            }
            "delete" -> try {
                api.deleteRecord(op.collection, op.recordId)
            } catch (e: ApiException) {
                if (e.statusCode != 404) throw e
            }
        }
    }

    /** Someone else changed the note after our base version: keep theirs and save ours as a copy. */
    private suspend fun createConflictCopyIfNeeded(op: QueuedOp): Boolean {
        val base = op.baseUpdatedAt ?: return false
        val remote = try {
            api.fetchNote(op.recordId)
        } catch (_: ApiException) {
            return false
        }
        if (!PbTime.isRemoteNewer(remote.updatedAt, base)) return false
        val local = _state.value.notes.firstOrNull { it.id == op.recordId } ?: return false
        val copy = local.copy(
            id = UUID.randomUUID().toString(),
            title = "${local.title.ifBlank { "Untitled" }} (Conflict Copy)",
            isPinned = false,
            shareToken = null,
            serverUpdatedAt = null
        )
        val saved = api.noteFromRecord(api.createRecord("notes", api.noteToCreateJson(copy)))
        unsyncedEdits.remove(op.recordId)
        val next = _state.value.notes.map { if (it.id == remote.id) remote else it } + saved
        store.saveNotes(next)
        _state.update { it.copy(notes = next) }
        return true
    }

    /** Stores the server's created/updated on the local note so local time == server time. */
    private fun acknowledge(server: Note) {
        var changed = false
        val next = _state.value.notes.map { n ->
            if (n.id != server.id) {
                n
            } else {
                changed = true
                n.copy(
                    createdAt = server.createdAt.ifBlank { n.createdAt },
                    updatedAt = server.updatedAt.ifBlank { n.updatedAt },
                    serverUpdatedAt = server.serverUpdatedAt ?: n.serverUpdatedAt
                )
            }
        }
        if (!changed) return
        store.saveNotes(next)
        _state.update { it.copy(notes = next) }
    }

    private fun mergeRemote(remoteNotes: List<Note>, remoteSections: List<Section>, syncStartSeq: Long) {
        val ops = store.loadQueue()
        val noteOps = ops.filter { it.collection == "notes" }
        val deletedNotes = noteOps.filter { it.type == "delete" }.map { it.recordId }.toSet() + deletesInFlight
        val editedDuringSync = lastEditedSeq.filterValues { it > syncStartSeq }.keys
        val keepLocal = unsyncedEdits.keys + editedDuringSync + noteOps.map { it.recordId }
        val local = _state.value.notes.associateBy { it.id }
        val remoteIds = remoteNotes.mapTo(HashSet()) { it.id }
        val mergedNotes = remoteNotes
            .filter { it.id !in deletedNotes }
            .map { r -> if (r.id in keepLocal) local[r.id] ?: r else r } +
            local.values.filter { it.id in keepLocal && it.id !in remoteIds && it.id !in deletedNotes }

        val sectionOps = ops.filter { it.collection == "sections" }
        val deletedSections = sectionOps.filter { it.type == "delete" }.map { it.recordId }.toSet()
        val createdSections = sectionOps.filter { it.type == "create" }.map { it.recordId }.toSet()
        val remoteSectionIds = remoteSections.mapTo(HashSet()) { it.id }
        val mergedSections = remoteSections.filter { it.id !in deletedSections } +
            _state.value.sections.filter { it.id in createdSections && it.id !in remoteSectionIds }

        store.saveNotes(mergedNotes)
        store.saveSections(mergedSections)
        _state.update { it.copy(notes = mergedNotes, sections = mergedSections) }
    }

    private fun markUnsynced(noteId: String) {
        val seq = ++editCounter
        unsyncedEdits[noteId] = seq
        lastEditedSeq[noteId] = seq
    }

    /**
     * Decides what to do with a failed write. Cancellation is never offline and never queued; only
     * genuine connectivity failures mark the app offline.
     */
    private inline fun handleWriteFailure(error: Throwable, what: String, queue: () -> Unit) {
        when (SyncFailures.classify(error)) {
            FailureKind.CANCELLED -> Unit
            FailureKind.OFFLINE -> {
                markOffline()
                queue()
            }
            FailureKind.SERVER -> {
                val code = (error as ApiException).statusCode
                if (code >= 500 || code == 429) queue() else showError("$what: ${error.message}")
            }
            FailureKind.OTHER -> queue()
        }
    }

    private fun enqueueNote(note: Note, create: Boolean) {
        val now = Instant.now().toString()
        val createJson = api.noteToCreateJson(note)
        val op = if (create) {
            QueuedOp(UUID.randomUUID().toString(), "create", "notes", note.id, createJson, null, now)
        } else {
            QueuedOp(UUID.randomUUID().toString(), "update", "notes", note.id, api.noteToUpdateJson(note), note.serverUpdatedAt, now)
        }
        enqueue(op, createPayload = createJson)
    }

    /** Sends the latest local copy of a note. Runs in its own job, so debouncing never cancels it. */
    private suspend fun pushNote(id: String, create: Boolean) {
        saveMutex.withLock {
            val note = _state.value.notes.firstOrNull { it.id == id } ?: return
            val seq = unsyncedEdits[id]
            try {
                if (hasQueuedOps("notes", id)) {
                    // Older edits are still queued; stay behind them to keep the order.
                    enqueueNote(note, create)
                } else {
                    val record = if (create) {
                        api.createRecord("notes", api.noteToCreateJson(note))
                    } else {
                        api.updateRecord("notes", id, api.noteToUpdateJson(note))
                    }
                    acknowledge(api.noteFromRecord(record))
                    markOnline()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                handleWriteFailure(e, if (create) "Couldn't create note" else "Couldn't save note") { enqueueNote(note, create) }
            }
            if (unsyncedEdits[id] == seq) unsyncedEdits.remove(id)
        }
    }

    fun createNote(locked: Boolean = false) {
        val user = _state.value.user ?: return
        val id = UUID.randomUUID().toString()
        val now = Instant.now().toString()
        val note = Note(
            id = id,
            userId = user.id,
            title = "",
            blocks = listOf(NoteBlock(id = UUID.randomUUID().toString(), type = "text", content = "")),
            tags = listOfNotNull(_state.value.activeTag),
            color = "default",
            isPinned = false,
            isLocked = locked,
            sectionId = _state.value.activeSectionId,
            createdAt = now,
            updatedAt = now
        )
        val updatedList = listOf(note) + _state.value.notes
        store.saveNotes(updatedList)
        _state.update {
            it.copy(
                notes = updatedList,
                activeNoteId = id,
                activeTab = if (locked) NoteFlowTab.LOCKED else NoteFlowTab.NOTES,
                quickFilter = if (it.quickFilter == QuickFilter.TRASH) QuickFilter.ALL else it.quickFilter
            )
        }
        markUnsynced(id)
        viewModelScope.launch { pushNote(id, create = true) }
    }

    fun updateNote(updated: Note, debounce: Boolean = true) {
        applyNoteUpdate(updated, debounce = debounce, allowClearDeletedAt = false)
    }

    private fun applyNoteUpdate(updated: Note, debounce: Boolean, allowClearDeletedAt: Boolean) {
        val existing = _state.value.notes.firstOrNull { it.id == updated.id }
        val stamped = mergeNoteUpdate(existing, updated, allowClearDeletedAt = allowClearDeletedAt)
        val nextList = _state.value.notes.map { if (it.id == stamped.id) stamped else it }
        store.saveNotes(nextList)
        _state.update { it.copy(notes = nextList) }
        markUnsynced(stamped.id)

        if (debounce) {
            saveDebouncer.submit(stamped.id, 320) { pushNote(stamped.id, create = false) }
        } else {
            saveDebouncer.cancel(stamped.id)
            viewModelScope.launch { pushNote(stamped.id, create = false) }
        }
    }

    fun trashNote(id: String) {
        saveDebouncer.cancel(id)
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        val trashed = note.copy(deletedAt = Instant.now().toString())
        if (_state.value.activeNoteId == id) _state.update { it.copy(activeNoteId = null) }
        applyNoteUpdate(trashed, debounce = false, allowClearDeletedAt = false)
    }

    fun restoreNote(id: String) {
        saveDebouncer.cancel(id)
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        applyNoteUpdate(note.copy(deletedAt = null), debounce = false, allowClearDeletedAt = true)
    }

    private suspend fun deleteNoteMedia(note: Note?) {
        note?.blocks?.forEach { b ->
            val sp = b.storagePath
            if (!sp.isNullOrBlank()) {
                val collection = if (b.type == "photo") "note_photos" else if (b.type == "file") "note_attachments" else null
                if (collection != null) {
                    try {
                        api.deleteRecord(collection, sp)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun permanentlyDeleteNote(id: String) {
        val note = _state.value.notes.firstOrNull { it.id == id }
        val next = _state.value.notes.filterNot { it.id == id }
        store.saveNotes(next)
        _state.update { it.copy(notes = next, activeNoteId = if (it.activeNoteId == id) null else it.activeNoteId) }
        saveDebouncer.cancel(id)
        unsyncedEdits.remove(id)
        val deleteOp = QueuedOp(UUID.randomUUID().toString(), "delete", "notes", id, "{}", null, Instant.now().toString())
        if (hasQueuedOps("notes", id)) {
            enqueue(deleteOp)
            return
        }
        deletesInFlight += id
        viewModelScope.launch {
            saveMutex.withLock {
                try {
                    if (hasQueuedOps("notes", id)) {
                        enqueue(deleteOp)
                    } else {
                        deleteNoteMedia(note)
                        try {
                            api.deleteRecord("notes", id)
                        } catch (e: ApiException) {
                            if (e.statusCode != 404) throw e
                        }
                        markOnline()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    handleWriteFailure(e, "Couldn't delete note") { enqueue(deleteOp) }
                } finally {
                    deletesInFlight -= id
                }
            }
        }
    }

    fun emptyTrash() {
        val trashed = _state.value.trashedNotes
        if (trashed.isEmpty()) return
        val ids = trashed.mapTo(HashSet()) { it.id }
        val next = _state.value.notes.filterNot { it.id in ids }
        store.saveNotes(next)
        _state.update {
            it.copy(
                notes = next,
                activeNoteId = if (it.activeNoteId in ids) null else it.activeNoteId
            )
        }
        val queued = mutableListOf<Note>()
        val direct = mutableListOf<Note>()
        trashed.forEach { note ->
            saveDebouncer.cancel(note.id)
            unsyncedEdits.remove(note.id)
            if (hasQueuedOps("notes", note.id)) queued += note else direct += note
        }
        queued.forEach { note ->
            enqueue(QueuedOp(UUID.randomUUID().toString(), "delete", "notes", note.id, "{}", null, Instant.now().toString()))
        }
        if (direct.isEmpty()) return
        direct.forEach { deletesInFlight += it.id }
        viewModelScope.launch {
            saveMutex.withLock {
                try {
                    for (note in direct) {
                        val deleteOp = QueuedOp(UUID.randomUUID().toString(), "delete", "notes", note.id, "{}", null, Instant.now().toString())
                        try {
                            if (hasQueuedOps("notes", note.id)) {
                                enqueue(deleteOp)
                            } else {
                                deleteNoteMedia(note)
                                try {
                                    api.deleteRecord("notes", note.id)
                                } catch (e: ApiException) {
                                    if (e.statusCode != 404) throw e
                                }
                                markOnline()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            handleWriteFailure(e, "Couldn't empty trash") { enqueue(deleteOp) }
                        } finally {
                            deletesInFlight -= note.id
                        }
                    }
                } finally {
                    direct.forEach { deletesInFlight -= it.id }
                }
            }
        }
    }

    fun setPendingInsertionAnchor(noteId: String, anchor: InsertionAnchor) {
        pendingInsertionAnchor = noteId to anchor
    }

    private fun consumeInsertionAnchor(noteId: String): InsertionAnchor? {
        val current = pendingInsertionAnchor ?: return null
        if (current.first != noteId) return null
        pendingInsertionAnchor = null
        return current.second
    }

    fun uploadPhotoToNote(noteId: String, filename: String, mimeType: String, bytes: ByteArray) {
        val user = _state.value.user ?: return
        val anchor = consumeInsertionAnchor(noteId)
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true) }
            try {
                val (url, storagePath) = api.uploadPhoto(user.id, filename, mimeType, bytes)
                markOnline()
                val note = _state.value.notes.firstOrNull { it.id == noteId }
                if (note != null) {
                    val block = NoteBlock(id = UUID.randomUUID().toString(), type = "photo", url = url, storagePath = storagePath, caption = "")
                    val inserted = EditorBlocks.insertBlockAtCursor(note.blocks, anchor?.blockId, anchor?.cursorOffset, block)
                    updateNote(note.copy(blocks = inserted.blocks), debounce = false)
                    _state.update { it.copy(bannerMessage = "Photo added") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showError(friendly(e, "Photo upload failed."))
            } finally {
                _state.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun uploadAttachmentToNote(noteId: String, filename: String, mimeType: String, bytes: ByteArray) {
        val user = _state.value.user ?: return
        val anchor = consumeInsertionAnchor(noteId)
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true) }
            try {
                val (url, storagePath, size) = api.uploadAttachment(user.id, filename, mimeType, bytes)
                markOnline()
                val note = _state.value.notes.firstOrNull { it.id == noteId }
                if (note != null) {
                    val block = NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "file",
                        url = url,
                        storagePath = storagePath,
                        filename = filename,
                        mimeType = mimeType,
                        size = size
                    )
                    val inserted = EditorBlocks.insertBlockAtCursor(note.blocks, anchor?.blockId, anchor?.cursorOffset, block)
                    updateNote(note.copy(blocks = inserted.blocks), debounce = false)
                    _state.update { it.copy(bannerMessage = "Attachment added") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showError(friendly(e, "Attachment upload failed."))
            } finally {
                _state.update { it.copy(isSyncing = false) }
            }
        }
    }

    fun createSection(name: String) {
        val user = _state.value.user ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return
        val id = UUID.randomUUID().toString()
        val now = Instant.now().toString()
        val sec = Section(id = id, name = clean, userId = user.id, createdAt = now)
        val next = _state.value.sections + sec
        store.saveSections(next)
        _state.update { it.copy(sections = next) }
        val payload = buildJsonObject {
            put("id", id)
            put("user", user.id)
            put("name", clean)
        }.toString()
        viewModelScope.launch {
            saveMutex.withLock {
                try {
                    api.createRecord("sections", payload)
                    markOnline()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    handleWriteFailure(e, "Couldn't create folder") {
                        enqueue(QueuedOp(UUID.randomUUID().toString(), "create", "sections", id, payload, null, now))
                    }
                }
            }
        }
    }

    fun deleteSection(id: String) {
        val nextSections = _state.value.sections.filterNot { it.id == id }
        val nextNotes = _state.value.notes.map { if (it.sectionId == id) it.copy(sectionId = null) else it }
        store.saveSections(nextSections)
        store.saveNotes(nextNotes)
        _state.update {
            it.copy(
                sections = nextSections,
                notes = nextNotes,
                activeSectionId = if (it.activeSectionId == id) null else it.activeSectionId
            )
        }
        val deleteOp = QueuedOp(UUID.randomUUID().toString(), "delete", "sections", id, "{}", null, Instant.now().toString())
        if (hasQueuedOps("sections", id)) {
            enqueue(deleteOp)
            return
        }
        viewModelScope.launch {
            saveMutex.withLock {
                try {
                    try {
                        api.deleteRecord("sections", id)
                    } catch (e: ApiException) {
                        if (e.statusCode != 404) throw e
                    }
                    markOnline()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    handleWriteFailure(e, "Couldn't delete folder") { enqueue(deleteOp) }
                }
            }
        }
    }

    // endregion

    // region Vault

    fun setPinCode(pin: String, onComplete: () -> Unit = {}) {
        val user = _state.value.user ?: return
        val record = PinHasher.createPinRecord(pin, user.id)
        viewModelScope.launch {
            try {
                val updatedUser = api.updateUserFields(user.id, buildJsonObject { put("notes_pin", record) })
                store.cachedUser = updatedUser
                _state.update { it.copy(user = updatedUser, pinUnlocked = true, bannerMessage = "Vault PIN saved") }
                onComplete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showError(friendly(e, "Could not save PIN."))
            }
        }
    }

    fun removePinCode() {
        val user = _state.value.user ?: return
        viewModelScope.launch {
            try {
                val updatedUser = api.updateUserFields(user.id, buildJsonObject { put("notes_pin", "") })
                store.cachedUser = updatedUser
                _state.update { it.copy(user = updatedUser, pinUnlocked = false, bannerMessage = "Vault PIN removed") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showError(friendly(e, "Could not remove PIN."))
            }
        }
    }

    fun unlockWithPin(pin: String): Boolean {
        val user = _state.value.user ?: return false
        val ok = PinHasher.verifyPin(pin, user.notesPin, user.id)
        if (ok) _state.update { it.copy(pinUnlocked = true) }
        return ok
    }

    fun unlockWithBiometricSuccess() {
        _state.update { it.copy(pinUnlocked = true) }
    }

    fun lockVault() {
        _state.update { it.copy(pinUnlocked = false) }
    }

    fun setAutoRelock(enabled: Boolean) {
        val user = _state.value.user ?: return
        val updated = user.copy(autoRelock = enabled)
        store.cachedUser = updated
        _state.update { it.copy(user = updated) }
        viewModelScope.launch {
            try {
                api.updateUserFields(user.id, buildJsonObject { put("auto_relock", enabled) })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }

    fun onAppBackgrounded() {
        // Send debounced edits right away so nothing waits in memory while the app is in the background.
        saveDebouncer.flushAll()
        if (_state.value.user?.autoRelock == true && _state.value.pinUnlocked) {
            lockVault()
        }
    }

    // endregion
}
