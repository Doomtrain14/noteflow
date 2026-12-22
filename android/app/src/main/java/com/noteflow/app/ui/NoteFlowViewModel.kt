package com.noteflow.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noteflow.app.data.*
import com.noteflow.app.ui.theme.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.time.Instant
import java.util.UUID

data class NoteFlowUiState(
    val isAuthenticated: Boolean = false,
    val user: NoteUser? = null,
    val serverUrl: String = "",
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentHex: String = "#448AFF",
    val activeTab: NoteFlowTab = NoteFlowTab.NOTES,
    val notes: List<Note> = emptyList(),
    val sections: List<Section> = emptyList(),
    val activeNoteId: String? = null,
    val searchQuery: String = "",
    val quickFilter: QuickFilter = QuickFilter.ALL,
    val sortOrder: SortOrder = SortOrder.UPDATED_AT,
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
            return source.filter { n ->
                when (quickFilter) {
                    QuickFilter.PINNED -> if (!n.isPinned) return@filter false
                    QuickFilter.CHECKLISTS -> if (!n.hasChecklists()) return@filter false
                    QuickFilter.ATTACHMENTS -> if (!n.hasAttachments()) return@filter false
                    else -> {}
                }
                if (activeSectionId != null && n.sectionId != activeSectionId) return@filter false
                if (activeTag != null && activeTag !in n.tags) return@filter false
                if (q.isEmpty()) return@filter true
                if (n.title.lowercase().contains(q)) return@filter true
                if (n.isLocked && !pinUnlocked) return@filter false
                if (n.tags.any { it.lowercase().contains(q) }) return@filter true
                n.plainTextSummary().lowercase().contains(q)
            }.sortedWith(
                compareByDescending<Note> { it.isPinned }.let { cmp ->
                    when (sortOrder) {
                        SortOrder.TITLE -> cmp.thenBy { it.title.ifBlank { "Untitled" }.lowercase() }
                        SortOrder.CREATED_AT -> cmp.thenByDescending { it.createdAt }
                        SortOrder.UPDATED_AT -> cmp.thenByDescending { it.updatedAt }
                    }
                }
            )
        }
}

class NoteFlowViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    val api = PocketBaseClient(
        getBaseUrl = { store.serverUrl },
        getToken = { store.authToken }
    )

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<NoteFlowUiState> = _state.asStateFlow()

    private var saveJob: Job? = null

    init {
        if (_state.value.isAuthenticated) {
            refreshSessionAndSync()
        }
    }

    private fun loadInitialState(): NoteFlowUiState {
        val token = store.authToken
        val user = store.cachedUser
        val theme = runCatching { ThemeMode.valueOf(store.themeMode) }.getOrDefault(ThemeMode.LIGHT)
        return NoteFlowUiState(
            isAuthenticated = !token.isNullOrBlank() && user != null,
            user = user,
            serverUrl = store.serverUrl,
            themeMode = theme,
            accentHex = store.accentHex,
            notes = store.loadNotes(),
            sections = store.loadSections(),
            biometricEnabled = store.biometricEnabled,
            pendingOpsCount = store.loadQueue().size
        )
    }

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
    fun setQuickFilter(f: QuickFilter) = _state.update { it.copy(quickFilter = f) }
    fun cycleSortOrder() = _state.update {
        val next = when (it.sortOrder) {
            SortOrder.UPDATED_AT -> SortOrder.CREATED_AT
            SortOrder.CREATED_AT -> SortOrder.TITLE
            SortOrder.TITLE -> SortOrder.UPDATED_AT
        }
        it.copy(sortOrder = next)
    }

    fun openFolder(sectionId: String?) = _state.update {
        it.copy(activeSectionId = sectionId, activeTag = null, quickFilter = QuickFilter.ALL, activeTab = NoteFlowTab.NOTES)
    }

    fun openTag(tag: String) = _state.update {
        it.copy(activeTag = tag, activeSectionId = null, quickFilter = QuickFilter.ALL, activeTab = NoteFlowTab.NOTES)
    }

    fun clearFilter() = _state.update { it.copy(activeSectionId = null, activeTag = null) }
    fun setActiveNote(id: String?) = _state.update { it.copy(activeNoteId = id) }

    fun updateServerUrl(raw: String, onResult: ((Boolean, String) -> Unit)? = null) {
        val normalized = LocalStore.normalizeServerUrl(raw)
        store.serverUrl = normalized
        _state.update { it.copy(serverUrl = normalized) }
        viewModelScope.launch {
            val ok = api.healthCheck(normalized)
            val msg = if (ok) "Connected to NoteFlow server" else "Saved, but server did not respond to /api/health"
            _state.update {
                if (ok) it.copy(bannerMessage = msg) else it.copy(errorMessage = msg)
            }
            onResult?.invoke(ok, msg)
        }
    }

    fun login(identifier: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { api.login(identifier, password) }
                .onSuccess { (token, user) ->
                    store.authToken = token
                    store.cachedUser = user
                    _state.update { it.copy(isAuthenticated = true, user = user, isLoading = false, errorMessage = null) }
                    syncNow()
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoading = false, errorMessage = err.message ?: "Sign in failed") }
                }
        }
    }

    fun register(username: String, email: String, password: String) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching { api.register(username, email, password) }
                .onSuccess { (token, user) ->
                    store.authToken = token
                    store.cachedUser = user
                    _state.update { it.copy(isAuthenticated = true, user = user, isLoading = false, errorMessage = null) }
                    syncNow()
                }
                .onFailure { err ->
                    _state.update { it.copy(isLoading = false, errorMessage = err.message ?: "Registration failed") }
                }
        }
    }

    fun logout() {
        store.clearSession()
        _state.update {
            NoteFlowUiState(
                serverUrl = store.serverUrl,
                themeMode = it.themeMode,
                accentHex = it.accentHex
            )
        }
    }

    private fun refreshSessionAndSync() {
        viewModelScope.launch {
            runCatching { api.authRefresh() }.onSuccess { (token, user) ->
                store.authToken = token
                store.cachedUser = user
                _state.update { it.copy(user = user) }
            }
            syncNow()
        }
    }

    private fun enqueueOp(op: QueuedOp) {
        val current = store.loadQueue().toMutableList()
        if (op.type == "update") {
            val idx = current.indexOfFirst { it.recordId == op.recordId && it.collection == op.collection && (it.type == "create" || it.type == "update") }
            if (idx >= 0) {
                current[idx] = current[idx].copy(payloadJson = op.payloadJson, queuedAt = op.queuedAt)
                store.saveQueue(current)
                _state.update { it.copy(pendingOpsCount = current.size) }
                return
            }
        } else if (op.type == "delete") {
            val hadCreate = current.any { it.recordId == op.recordId && it.collection == op.collection && it.type == "create" }
            current.removeAll { it.recordId == op.recordId && it.collection == op.collection }
            if (hadCreate) {
                store.saveQueue(current)
                _state.update { it.copy(pendingOpsCount = current.size) }
                return
            }
        }
        current.add(op)
        store.saveQueue(current)
        _state.update { it.copy(pendingOpsCount = current.size) }
    }

    fun syncNow() {
        val user = _state.value.user ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true) }
            try {
                flushQueue(user)
                val remoteNotes = api.fetchNotes(user.id)
                val remoteSections = api.fetchSections(user.id)
                val queuedCreateIds = store.loadQueue()
                    .filter { it.type == "create" && it.collection == "notes" }
                    .map { it.recordId }
                    .toSet()
                val localOnly = _state.value.notes.filter { it.id in queuedCreateIds && remoteNotes.none { r -> r.id == it.id } }
                val mergedNotes = remoteNotes + localOnly
                store.saveNotes(mergedNotes)
                store.saveSections(remoteSections)
                _state.update {
                    it.copy(
                        notes = mergedNotes,
                        sections = remoteSections,
                        isSyncing = false,
                        isOffline = false,
                        pendingOpsCount = store.loadQueue().size
                    )
                }
            } catch (err: Throwable) {
                val offline = err !is ApiException
                _state.update {
                    it.copy(
                        isSyncing = false,
                        isOffline = offline,
                        errorMessage = if (offline) null else err.message
                    )
                }
            }
        }
    }

    private suspend fun flushQueue(user: NoteUser) {
        val ops = store.loadQueue().toMutableList()
        val iterator = ops.iterator()
        while (iterator.hasNext()) {
            val op = iterator.next()
            try {
                when (op.type) {
                    "create" -> api.createRecord(op.collection, op.payloadJson)
                    "update" -> {
                        if (op.collection == "notes" && !op.baseUpdatedAt.isNullOrBlank()) {
                            val remote = runCatching { api.fetchNote(op.recordId) }.getOrNull()
                            if (remote != null && remote.updatedAt > op.baseUpdatedAt) {
                                val local = _state.value.notes.firstOrNull { it.id == op.recordId }
                                if (local != null) {
                                    val copy = local.copy(
                                        id = UUID.randomUUID().toString(),
                                        title = "${local.title.ifBlank { "Untitled" }} (Conflict Copy)",
                                        isPinned = false
                                    )
                                    api.createRecord("notes", api.noteToCreateJson(copy))
                                    iterator.remove()
                                    continue
                                }
                            }
                        }
                        api.updateRecord(op.collection, op.recordId, op.payloadJson)
                    }
                    "delete" -> api.deleteRecord(op.collection, op.recordId)
                }
                iterator.remove()
            } catch (err: Throwable) {
                if (err is IOException && err !is ApiException) break
                iterator.remove()
            }
        }
        store.saveQueue(ops)
        _state.update { it.copy(pendingOpsCount = ops.size) }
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
        val payload = api.noteToCreateJson(note)
        viewModelScope.launch {
            try {
                api.createRecord("notes", payload)
            } catch (err: Throwable) {
                if (err !is ApiException) {
                    _state.update { it.copy(isOffline = true) }
                    enqueueOp(QueuedOp(UUID.randomUUID().toString(), "create", "notes", id, payload, null, now))
                }
            }
        }
    }

    fun updateNote(updated: Note, debounce: Boolean = true) {
        val existing = _state.value.notes.firstOrNull { it.id == updated.id }
        val baseUpdated = existing?.updatedAt
        val now = Instant.now().toString()
        val stamped = updated.copy(updatedAt = now)
        val nextList = _state.value.notes.map { if (it.id == stamped.id) stamped else it }
        store.saveNotes(nextList)
        _state.update { it.copy(notes = nextList) }

        val push: suspend () -> Unit = {
            val payload = api.noteToUpdateJson(stamped)
            try {
                api.updateRecord("notes", stamped.id, payload)
                _state.update { it.copy(isOffline = false) }
            } catch (err: Throwable) {
                if (err !is ApiException) {
                    _state.update { it.copy(isOffline = true) }
                    enqueueOp(QueuedOp(UUID.randomUUID().toString(), "update", "notes", stamped.id, payload, baseUpdated, now))
                }
            }
        }

        if (debounce) {
            saveJob?.cancel()
            saveJob = viewModelScope.launch {
                delay(320)
                push()
            }
        } else {
            viewModelScope.launch { push() }
        }
    }

    fun trashNote(id: String) {
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        val trashed = note.copy(deletedAt = Instant.now().toString())
        if (_state.value.activeNoteId == id) _state.update { it.copy(activeNoteId = null) }
        updateNote(trashed, debounce = false)
    }

    fun restoreNote(id: String) {
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        updateNote(note.copy(deletedAt = null), debounce = false)
    }

    fun permanentlyDeleteNote(id: String) {
        val note = _state.value.notes.firstOrNull { it.id == id }
        val next = _state.value.notes.filterNot { it.id == id }
        store.saveNotes(next)
        _state.update { it.copy(notes = next, activeNoteId = if (it.activeNoteId == id) null else it.activeNoteId) }
        viewModelScope.launch {
            note?.blocks?.forEach { b ->
                val sp = b.storagePath
                if (!sp.isNullOrBlank()) {
                    if (b.type == "photo") runCatching { api.deleteRecord("note_photos", sp) }
                    if (b.type == "file") runCatching { api.deleteRecord("note_attachments", sp) }
                }
            }
            runCatching { api.deleteRecord("notes", id) }
        }
    }

    fun uploadPhotoToNote(noteId: String, filename: String, mimeType: String, bytes: ByteArray) {
        val user = _state.value.user ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true) }
            runCatching { api.uploadPhoto(user.id, filename, mimeType, bytes) }
                .onSuccess { (url, storagePath) ->
                    val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return@onSuccess
                    val block = NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "photo",
                        url = url,
                        storagePath = storagePath,
                        caption = ""
                    )
                    updateNote(note.copy(blocks = note.blocks + block), debounce = false)
                    _state.update { it.copy(isSyncing = false, bannerMessage = "Photo added") }
                }
                .onFailure { err ->
                    _state.update { it.copy(isSyncing = false, errorMessage = err.message ?: "Photo upload failed") }
                }
        }
    }

    fun uploadAttachmentToNote(noteId: String, filename: String, mimeType: String, bytes: ByteArray) {
        val user = _state.value.user ?: return
        viewModelScope.launch {
            _state.update { it.copy(isSyncing = true) }
            runCatching { api.uploadAttachment(user.id, filename, mimeType, bytes) }
                .onSuccess { (url, storagePath, size) ->
                    val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return@onSuccess
                    val block = NoteBlock(
                        id = UUID.randomUUID().toString(),
                        type = "file",
                        url = url,
                        storagePath = storagePath,
                        filename = filename,
                        mimeType = mimeType,
                        size = size
                    )
                    updateNote(note.copy(blocks = note.blocks + block), debounce = false)
                    _state.update { it.copy(isSyncing = false, bannerMessage = "Attachment added") }
                }
                .onFailure { err ->
                    _state.update { it.copy(isSyncing = false, errorMessage = err.message ?: "Attachment upload failed") }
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
            try {
                api.createRecord("sections", payload)
            } catch (err: Throwable) {
                if (err !is ApiException) {
                    enqueueOp(QueuedOp(UUID.randomUUID().toString(), "create", "sections", id, payload, null, now))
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
        viewModelScope.launch {
            runCatching { api.deleteRecord("sections", id) }
        }
    }

    fun setPinCode(pin: String, onComplete: () -> Unit = {}) {
        val user = _state.value.user ?: return
        val record = PinHasher.createPinRecord(pin, user.id)
        viewModelScope.launch {
            runCatching {
                api.updateUserFields(user.id, buildJsonObject { put("notes_pin", record) })
            }.onSuccess { updatedUser ->
                store.cachedUser = updatedUser
                _state.update { it.copy(user = updatedUser, pinUnlocked = true, bannerMessage = "Vault PIN saved") }
                onComplete()
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.message ?: "Could not save PIN") }
            }
        }
    }

    fun removePinCode() {
        val user = _state.value.user ?: return
        viewModelScope.launch {
            runCatching {
                api.updateUserFields(user.id, buildJsonObject { put("notes_pin", "") })
            }.onSuccess { updatedUser ->
                store.cachedUser = updatedUser
                _state.update { it.copy(user = updatedUser, pinUnlocked = false, bannerMessage = "Vault PIN removed") }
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
            runCatching { api.updateUserFields(user.id, buildJsonObject { put("auto_relock", enabled) }) }
        }
    }

    fun onAppBackgrounded() {
        if (_state.value.user?.autoRelock == true && _state.value.pinUnlocked) {
            lockVault()
        }
    }
}
