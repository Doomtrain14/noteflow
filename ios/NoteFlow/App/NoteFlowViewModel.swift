import Foundation
import LocalAuthentication
import Network
import SwiftUI

@MainActor
final class NoteFlowViewModel: ObservableObject {
    let store = LocalStore()
    let api: PocketBaseClient

    @Published var isAuthenticated: Bool = false
    @Published var user: NoteUser?
    @Published private(set) var serverMode: ServerMode
    @Published private(set) var customServerURL: String
    @Published var themeMode: NoteFlowThemeMode
    @Published var accentHex: String
    @Published var activeTab: NoteFlowTab = .notes
    @Published var notes: [Note] = []
    @Published var sections: [NoteSection] = []
    @Published var activeNoteId: String?
    @Published var searchQuery: String = ""
    @Published var quickFilter: QuickFilter = .all
    @Published var sortOrder: SortOrder {
        didSet { store.sortOrder = sortOrder }
    }
    @Published var notesLayout: NotesLayout {
        didSet { store.notesLayout = notesLayout }
    }
    @Published var notesGrouping: NotesGrouping {
        didSet { store.notesGrouping = notesGrouping }
    }
    @Published var activeSectionId: String?
    @Published var activeTag: String?
    @Published var pinUnlocked: Bool = false
    @Published var biometricEnabled: Bool
    @Published var isLoading: Bool = false
    @Published var isSyncing: Bool = false
    @Published var isOffline: Bool = false
    @Published var pendingOpsCount: Int = 0
    @Published var bannerMessage: String?
    @Published var errorMessage: String?

    /// Pending debounce delays per note. Only the delay is cancellable; requests run in their own task.
    private var saveDelays: [String: Task<Void, Never>] = [:]
    /// Local edit counter per note, used to tell whether a server response still matches the latest edit.
    private var editVersions: [String: Int] = [:]
    /// Notes with local changes the server hasn't acknowledged yet (kept over remote copies when merging).
    private var dirtyNoteIds: Set<String> = []
    /// Notes whose create request is still on the wire; updates wait for it.
    private var pendingCreates: Set<String> = []
    private var syncTask: Task<Void, Never>?
    private var retryTask: Task<Void, Never>?
    private var retryDelaySeconds: UInt64 = 5
    private var pathMonitor: NWPathMonitor?

    init() {
        let initialMode = store.serverMode
        let initialCustom = store.customServerURL
        self.serverMode = initialMode
        self.customServerURL = initialCustom
        self.api = PocketBaseClient(
            baseURL: LocalStore.effectiveServerURL(mode: initialMode, customURL: initialCustom),
            token: store.authToken
        )
        self.themeMode = store.themeMode
        self.accentHex = store.accentHex
        self.biometricEnabled = store.biometricEnabled
        self.sortOrder = store.sortOrder
        self.notesLayout = store.notesLayout
        self.notesGrouping = store.notesGrouping
        if let token = store.authToken, !token.isEmpty, let cached = store.cachedUser {
            self.isAuthenticated = true
            self.user = cached
            self.notes = store.loadNotes()
            self.sections = store.loadSections()
            self.pendingOpsCount = store.loadQueue().count
            Task { await refreshAndSync() }
        }
        startPathMonitor()
    }

    // MARK: Derived state

    var serverURL: String { LocalStore.effectiveServerURL(mode: serverMode, customURL: customServerURL) }
    var serverDisplayName: String { LocalStore.serverDisplayName(mode: serverMode, customURL: customServerURL) }

    var activeNotes: [Note] { notes.filter { $0.deletedAt == nil } }
    var trashedNotes: [Note] { notes.filter { $0.deletedAt != nil } }
    var lockedNotes: [Note] { activeNotes.filter(\.isLocked) }
    var hasPinCode: Bool { PinHasher.pinLength(record: user?.notesPin) != nil }
    var pinCodeLength: Int? { PinHasher.pinLength(record: user?.notesPin) }
    var activeNote: Note? { notes.first { $0.id == activeNoteId } }

    var allTags: [(tag: String, count: Int)] {
        var counts: [String: Int] = [:]
        for n in activeNotes {
            if n.isLocked && !pinUnlocked { continue }
            for t in n.tags { counts[t, default: 0] += 1 }
        }
        return counts.map { ($0.key, $0.value) }.sorted { $0.count != $1.count ? $0.count > $1.count : $0.tag < $1.tag }
    }

    /// Notes matching the active quick filter, folder/tag filter and search (unsorted).
    var filteredNotes: [Note] {
        let source = quickFilter == .trash ? trashedNotes : activeNotes
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return source.filter { n in
            switch quickFilter {
            case .pinned where !n.isPinned: return false
            case .checklists where !n.hasChecklists: return false
            case .attachments where !n.hasAttachments: return false
            default: break
            }
            if quickFilter != .trash {
                if let secId = activeSectionId, n.sectionId != secId { return false }
                if let tag = activeTag, !n.tags.contains(tag) { return false }
            }
            if q.isEmpty { return true }
            if n.title.lowercased().contains(q) { return true }
            if n.isLocked && !pinUnlocked { return false }
            if n.tags.contains(where: { $0.lowercased().contains(q) }) { return true }
            return n.plainTextSummary.lowercased().contains(q)
        }
    }

    var noteGroups: [NoteGroup] {
        // Locked notes don't reveal their tags while the vault is closed.
        let visible: [Note] = filteredNotes.map { note in
            guard note.isLocked && !pinUnlocked else { return note }
            var copy = note
            copy.tags = []
            return copy
        }
        return NoteOrganizer.group(visible, by: notesGrouping, sort: sortOrder, sections: sections)
    }

    // MARK: Preferences

    func setThemeMode(_ mode: NoteFlowThemeMode) {
        themeMode = mode
        store.themeMode = mode
    }

    func setAccentHex(_ hex: String) {
        accentHex = hex
        store.accentHex = hex
    }

    func setBiometricEnabled(_ enabled: Bool) {
        biometricEnabled = enabled
        store.biometricEnabled = enabled
    }

    // MARK: Server selection

    private func applyServer(mode: ServerMode, customURL: String) {
        let previous = serverURL
        serverMode = mode
        customServerURL = customURL
        store.serverMode = mode
        store.customServerURL = customURL
        api.setBaseURL(serverURL)
        if isAuthenticated && previous.lowercased() != serverURL.lowercased() {
            logout()
            bannerMessage = "Signed out — now using \(serverDisplayName)"
        }
    }

    func useCloudServer() {
        guard serverMode != .cloud else { return }
        applyServer(mode: .cloud, customURL: customServerURL)
    }

    /// Stores a self-hosted URL without checking it (used right before signing in).
    func applyCustomServer(_ raw: String) {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if LocalStore.isCloudAlias(trimmed) {
            applyServer(mode: .cloud, customURL: "")
        } else {
            applyServer(mode: .custom, customURL: LocalStore.normalizeServerURL(trimmed))
        }
    }

    /// Runs `GET {url}/api/health`; on success switches to that server.
    func connectCustomServer(_ raw: String) async -> ServerCheckResult {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return ServerCheckResult(ok: false, message: "Enter your server URL first.") }
        if LocalStore.isCloudAlias(trimmed) {
            let ok = await api.healthCheck(serverURL: LocalStore.defaultServerURL)
            if ok { applyServer(mode: .cloud, customURL: "") }
            return ServerCheckResult(ok: ok, message: ok ? "Connected to NoteFlow Cloud" : "Couldn't reach NoteFlow Cloud")
        }
        let normalized = LocalStore.normalizeServerURL(trimmed)
        let label = LocalStore.hostLabel(normalized) ?? "that server"
        guard URL(string: normalized)?.host != nil else {
            return ServerCheckResult(ok: false, message: "That doesn't look like a valid URL.")
        }
        let ok = await api.healthCheck(serverURL: normalized)
        guard ok else {
            return ServerCheckResult(ok: false, message: "Couldn't reach \(label). Check the URL and try again.")
        }
        applyServer(mode: .custom, customURL: normalized)
        return ServerCheckResult(ok: true, message: "Connected to \(label)")
    }

    // MARK: Auth

    private func friendlyMessage(for error: Error) -> String {
        if NetworkFailure.isConnectivity(error) {
            return "Can't reach \(serverDisplayName). Check your connection and try again."
        }
        if let apiError = error as? APIError { return apiError.message }
        return "Something went wrong talking to \(serverDisplayName)."
    }

    func login(identifier: String, password: String) async {
        isLoading = true
        errorMessage = nil
        do {
            let (token, u) = try await api.login(identifier: identifier, password: password)
            completeSignIn(token: token, user: u)
            await syncNow()
        } catch {
            isLoading = false
            if !NetworkFailure.isCancellation(error) { errorMessage = friendlyMessage(for: error) }
        }
    }

    func register(username: String, email: String, password: String) async {
        isLoading = true
        errorMessage = nil
        do {
            let (token, u) = try await api.register(username: username, email: email, password: password)
            completeSignIn(token: token, user: u)
            await syncNow()
        } catch {
            isLoading = false
            if !NetworkFailure.isCancellation(error) { errorMessage = friendlyMessage(for: error) }
        }
    }

    private func completeSignIn(token: String, user u: NoteUser) {
        store.authToken = token
        store.cachedUser = u
        api.setToken(token)
        user = u
        isOffline = false
        isAuthenticated = true
        isLoading = false
    }

    func logout() {
        for task in saveDelays.values { task.cancel() }
        saveDelays = [:]
        retryTask?.cancel()
        retryTask = nil
        retryDelaySeconds = 5
        store.clearSession()
        api.setToken(nil)
        isAuthenticated = false
        user = nil
        notes = []
        sections = []
        activeNoteId = nil
        activeSectionId = nil
        activeTag = nil
        pinUnlocked = false
        pendingOpsCount = 0
        isOffline = false
        dirtyNoteIds = []
        editVersions = [:]
        pendingCreates = []
    }

    private func refreshAndSync() async {
        do {
            let (token, refreshed) = try await api.authRefresh()
            store.authToken = token
            store.cachedUser = refreshed
            api.setToken(token)
            user = refreshed
        } catch {
            if NetworkFailure.isConnectivity(error) { isOffline = true }
        }
        await syncNow()
    }

    // MARK: Sync

    /// Concurrent callers share one sync run. The work runs in an unstructured task so a cancelled
    /// caller (e.g. SwiftUI's refresh task) never cancels the network requests.
    func syncNow(userInitiated: Bool = false) async {
        if let running = syncTask {
            await running.value
            return
        }
        let task = Task { @MainActor [weak self] in
            guard let self else { return }
            await self.performSync(userInitiated: userInitiated)
        }
        syncTask = task
        await task.value
        syncTask = nil
    }

    private func performSync(userInitiated: Bool) async {
        guard let user, isAuthenticated else { return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            try await flushQueue()
            async let remoteNotesTask = api.fetchNotes(userId: user.id)
            async let remoteSectionsTask = api.fetchSections(userId: user.id)
            let (remoteNotes, remoteSections) = try await (remoteNotesTask, remoteSectionsTask)
            guard isAuthenticated else { return }
            mergeRemote(notes: remoteNotes, sections: remoteSections)
            markRequestSucceeded()
            if userInitiated { bannerMessage = "Synced with \(serverDisplayName)" }
        } catch {
            handleSyncFailure(error, userInitiated: userInitiated)
        }
        pendingOpsCount = store.loadQueue().count
        scheduleRetryIfNeeded()
    }

    private func mergeRemote(notes remoteNotes: [Note], sections remoteSections: [NoteSection]) {
        let queue = store.loadQueue()
        let queuedCreateIds = Set(queue.filter { $0.type == "create" && $0.collection == "notes" }.map(\.recordId))
        let queuedDeleteIds = Set(queue.filter { $0.type == "delete" && $0.collection == "notes" }.map(\.recordId))
        let localById: [String: Note] = Dictionary(notes.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        let remoteIds = Set(remoteNotes.map(\.id))

        var merged: [Note] = []
        for remote in remoteNotes where !queuedDeleteIds.contains(remote.id) {
            if dirtyNoteIds.contains(remote.id), var local = localById[remote.id] {
                local.syncedAt = local.syncedAt ?? remote.syncedAt
                merged.append(local)
            } else {
                merged.append(remote)
            }
        }
        for local in notes where !remoteIds.contains(local.id) {
            if queuedCreateIds.contains(local.id) || pendingCreates.contains(local.id) {
                merged.append(local)
            }
        }
        notes = merged
        sections = remoteSections
        store.saveNotes(merged)
        store.saveSections(remoteSections)
    }

    private func markRequestSucceeded() {
        if isOffline { isOffline = false }
    }

    private func handleSyncFailure(_ error: Error, userInitiated: Bool) {
        if NetworkFailure.isCancellation(error) { return }
        if NetworkFailure.isConnectivity(error) {
            isOffline = true
            if userInitiated { errorMessage = "You're offline — changes will sync when you're back online." }
            return
        }
        if let apiError = error as? APIError, apiError.statusCode == 401 || apiError.statusCode == 403 {
            errorMessage = "Session expired. Please sign in again."
            return
        }
        if userInitiated || error is APIError {
            errorMessage = friendlyMessage(for: error)
        }
    }

    private func scheduleRetryIfNeeded() {
        guard isAuthenticated, isOffline || pendingOpsCount > 0 else {
            retryTask?.cancel()
            retryTask = nil
            retryDelaySeconds = 5
            return
        }
        guard retryTask == nil else { return }
        let delay = retryDelaySeconds
        retryDelaySeconds = min(retryDelaySeconds * 2, 60)
        retryTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: delay * 1_000_000_000)
            guard !Task.isCancelled, let self else { return }
            self.retryTask = nil
            await self.syncNow()
        }
    }

    /// Restart the backoff and sync right away (connectivity regained / app foregrounded).
    private func retryNow() {
        guard isAuthenticated else { return }
        retryTask?.cancel()
        retryTask = nil
        retryDelaySeconds = 5
        Task { await syncNow() }
    }

    private func startPathMonitor() {
        guard pathMonitor == nil else { return }
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { @Sendable [weak self] path in
            let satisfied = path.status == .satisfied
            guard let model = self else { return }
            Task { @MainActor in
                model.handleConnectivityChange(satisfied)
            }
        }
        monitor.start(queue: DispatchQueue(label: "noteflow.network-path"))
        pathMonitor = monitor
    }

    private func handleConnectivityChange(_ satisfied: Bool) {
        guard satisfied, isAuthenticated, isOffline || pendingOpsCount > 0 else { return }
        retryNow()
    }

    func onForeground() {
        guard isAuthenticated else { return }
        retryNow()
    }

    func onBackground() {
        if user?.autoRelock == true && pinUnlocked {
            pinUnlocked = false
        }
    }

    // MARK: Offline queue

    private func enqueue(_ op: QueuedOp) {
        var current = store.loadQueue()
        if op.type == "update" {
            if let idx = current.firstIndex(where: { $0.recordId == op.recordId && $0.collection == op.collection && ($0.type == "create" || $0.type == "update") }) {
                let prev = current[idx]
                var payload = op.payloadJson
                if prev.type == "create", op.collection == "notes", let note = notes.first(where: { $0.id == op.recordId }) {
                    // A queued create must keep its id/user fields, so rebuild it from the latest note.
                    payload = api.noteToCreateJSON(note)
                }
                current[idx] = QueuedOp(id: prev.id, type: prev.type, collection: prev.collection, recordId: prev.recordId, payloadJson: payload, baseUpdatedAt: prev.baseUpdatedAt ?? op.baseUpdatedAt, queuedAt: op.queuedAt)
                store.saveQueue(current)
                pendingOpsCount = current.count
                return
            }
        } else if op.type == "delete" {
            let hadCreate = current.contains { $0.recordId == op.recordId && $0.collection == op.collection && $0.type == "create" }
            current.removeAll { $0.recordId == op.recordId && $0.collection == op.collection }
            if hadCreate {
                store.saveQueue(current)
                pendingOpsCount = current.count
                return
            }
        }
        current.append(op)
        store.saveQueue(current)
        pendingOpsCount = current.count
    }

    private func removeQueued(_ opId: String) {
        var current = store.loadQueue()
        current.removeAll { $0.id == opId }
        store.saveQueue(current)
        pendingOpsCount = current.count
    }

    private func hasQueuedCreate(_ noteId: String) -> Bool {
        store.loadQueue().contains { $0.recordId == noteId && $0.collection == "notes" && $0.type == "create" }
    }

    /// Sends queued operations in order. Stops (and throws) on connectivity errors or cancellation;
    /// ops the server rejects are dropped so they can't block the queue forever.
    private func flushQueue() async throws {
        let snapshot = store.loadQueue()
        for op in snapshot {
            guard store.loadQueue().contains(where: { $0.id == op.id }) else { continue }
            do {
                try await performQueued(op)
                removeQueued(op.id)
                markRequestSucceeded()
            } catch {
                if NetworkFailure.isCancellation(error) || NetworkFailure.isConnectivity(error) { throw error }
                if error is APIError {
                    removeQueued(op.id)
                    if op.collection == "notes" { dirtyNoteIds.remove(op.recordId) }
                    continue
                }
                throw error
            }
        }
    }

    private func performQueued(_ op: QueuedOp) async throws {
        switch op.type {
        case "create":
            let stamp = try await api.createRecord(collection: op.collection, payloadJSON: op.payloadJson)
            if op.collection == "notes" { applyServerStamp(stamp, noteId: op.recordId, version: editVersions[op.recordId] ?? 0) }
        case "update":
            if op.collection == "notes", let conflictCopy = try await conflictCopyIfNeeded(op) {
                try await api.createRecord(collection: "notes", payloadJSON: api.noteToCreateJSON(conflictCopy))
                dirtyNoteIds.remove(op.recordId)
                bannerMessage = "Saved a conflict copy of “\(NoteOrganizer.displayTitle(conflictCopy))”"
            } else {
                let stamp = try await api.updateRecord(collection: op.collection, recordId: op.recordId, payloadJSON: op.payloadJson)
                if op.collection == "notes" { applyServerStamp(stamp, noteId: op.recordId, version: editVersions[op.recordId] ?? 0) }
            }
        case "delete":
            try await api.deleteRecord(collection: op.collection, recordId: op.recordId)
        default:
            break
        }
    }

    /// Returns a "(Conflict Copy)" note when the server copy changed after our last acknowledged version.
    private func conflictCopyIfNeeded(_ op: QueuedOp) async throws -> Note? {
        guard let base = op.baseUpdatedAt, NFDates.parse(base) != nil else { return nil }
        let remote: Note
        do {
            remote = try await api.fetchNote(id: op.recordId)
        } catch {
            if NetworkFailure.isCancellation(error) || NetworkFailure.isConnectivity(error) { throw error }
            return nil
        }
        guard NoteSyncRules.isConflict(remoteUpdated: remote.updatedAt, baseUpdatedAt: base),
              let local = notes.first(where: { $0.id == op.recordId }) else { return nil }
        let now = NFDates.nowString()
        return Note(
            id: UUID().uuidString.lowercased(),
            userId: local.userId,
            title: "\(NoteOrganizer.displayTitle(local)) (Conflict Copy)",
            blocks: local.blocks,
            tags: local.tags,
            color: local.color,
            isPinned: false,
            isLocked: local.isLocked,
            sectionId: local.sectionId,
            shareToken: nil,
            shareCanEdit: false,
            deletedAt: nil,
            createdAt: now,
            updatedAt: now
        )
    }

    /// Stores the server's timestamps on the local note so local `updatedAt` equals server time.
    private func applyServerStamp(_ stamp: RecordStamp, noteId: String, version: Int) {
        let latest = editVersions[noteId] ?? 0
        guard let idx = notes.firstIndex(where: { $0.id == noteId }) else { return }
        if !stamp.updated.isEmpty {
            notes[idx].syncedAt = stamp.updated
            if latest == version { notes[idx].updatedAt = stamp.updated }
        }
        if !stamp.created.isEmpty { notes[idx].createdAt = stamp.created }
        if latest == version { dirtyNoteIds.remove(noteId) }
        store.saveNotes(notes)
    }

    /// Network write failed: cancellation is ignored, server rejections are reported, and
    /// transport failures queue the change (only real connectivity errors mean "offline").
    private func handleWriteFailure(_ error: Error, queue op: QueuedOp) {
        if NetworkFailure.isCancellation(error) { return }
        if let apiError = error as? APIError {
            if op.collection == "notes" { dirtyNoteIds.remove(op.recordId) }
            errorMessage = apiError.message
            return
        }
        if NetworkFailure.isConnectivity(error) { isOffline = true }
        enqueue(op)
        scheduleRetryIfNeeded()
    }

    // MARK: Notes

    @discardableResult
    func createNote(locked: Bool = false) -> Note? {
        guard let user else { return nil }
        let now = NFDates.nowString()
        let note = Note(
            id: UUID().uuidString.lowercased(),
            userId: user.id,
            title: "",
            blocks: [NoteBlock(type: "text", content: "")],
            tags: activeTag.map { [$0] } ?? [],
            color: "default",
            isPinned: false,
            isLocked: locked,
            sectionId: activeSectionId,
            shareToken: nil,
            shareCanEdit: false,
            deletedAt: nil,
            createdAt: now,
            updatedAt: now
        )
        notes.insert(note, at: 0)
        activeNoteId = note.id
        if quickFilter == .trash { quickFilter = .all }
        store.saveNotes(notes)
        editVersions[note.id] = 0
        dirtyNoteIds.insert(note.id)
        pendingCreates.insert(note.id)

        let payload = api.noteToCreateJSON(note)
        let noteId = note.id
        Task { @MainActor [weak self] in
            guard let self else { return }
            do {
                let stamp = try await self.api.createRecord(collection: "notes", payloadJSON: payload)
                self.pendingCreates.remove(noteId)
                self.applyServerStamp(stamp, noteId: noteId, version: 0)
                self.markRequestSucceeded()
            } catch {
                self.pendingCreates.remove(noteId)
                let op = QueuedOp(id: UUID().uuidString, type: "create", collection: "notes", recordId: noteId, payloadJson: payload, baseUpdatedAt: nil, queuedAt: now)
                self.handleWriteFailure(error, queue: op)
            }
        }
        return note
    }

    func updateNote(_ updated: Note, debounce: Bool = true) {
        applyUpdate(updated, debounce: debounce, allowClearDeletedAt: false)
    }

    private func applyUpdate(_ updated: Note, debounce: Bool, allowClearDeletedAt: Bool) {
        guard let idx = notes.firstIndex(where: { $0.id == updated.id }) else { return }
        let existing = notes[idx]
        var stamped = updated
        // Preserve deletedAt against stale editor/autosave writes; only restoreNote clears it.
        if !allowClearDeletedAt, let existingDeleted = existing.deletedAt, !existingDeleted.isEmpty, stamped.deletedAt == nil {
            stamped.deletedAt = existingDeleted
        }
        stamped.updatedAt = NFDates.nowString()
        stamped.syncedAt = existing.syncedAt
        notes[idx] = stamped
        store.saveNotes(notes)

        let noteId = stamped.id
        editVersions[noteId] = (editVersions[noteId] ?? 0) + 1
        dirtyNoteIds.insert(noteId)
        saveDelays[noteId]?.cancel()
        saveDelays[noteId] = nil

        if debounce {
            saveDelays[noteId] = Task { @MainActor [weak self] in
                try? await Task.sleep(nanoseconds: 320_000_000)
                guard !Task.isCancelled, let self else { return }
                self.saveDelays[noteId] = nil
                self.startPush(noteId)
            }
        } else {
            startPush(noteId)
        }
    }

    /// Starts the PATCH in its own task: cancelling a later debounce never cancels a request in flight.
    private func startPush(_ noteId: String) {
        Task { @MainActor [weak self] in
            await self?.pushNote(noteId)
        }
    }

    private func pushNote(_ noteId: String) async {
        var waited = 0
        while pendingCreates.contains(noteId) && waited < 50 {
            try? await Task.sleep(nanoseconds: 200_000_000)
            waited += 1
        }
        guard let note = notes.first(where: { $0.id == noteId }) else { return }
        let version = editVersions[noteId] ?? 0
        let payload = api.noteToUpdateJSON(note)
        let op = QueuedOp(id: UUID().uuidString, type: "update", collection: "notes", recordId: noteId, payloadJson: payload, baseUpdatedAt: note.syncedAt, queuedAt: NFDates.nowString())
        if hasQueuedCreate(noteId) {
            enqueue(op)
            scheduleRetryIfNeeded()
            return
        }
        do {
            let stamp = try await api.updateRecord(collection: "notes", recordId: noteId, payloadJSON: payload)
            applyServerStamp(stamp, noteId: noteId, version: version)
            markRequestSucceeded()
            if pendingOpsCount > 0 { retryNow() }
        } catch {
            handleWriteFailure(error, queue: op)
        }
    }

    func trashNote(_ id: String) {
        saveDelays[id]?.cancel()
        saveDelays[id] = nil
        guard var note = notes.first(where: { $0.id == id }) else { return }
        note.deletedAt = NFDates.nowString()
        if activeNoteId == id { activeNoteId = nil }
        applyUpdate(note, debounce: false, allowClearDeletedAt: false)
    }

    func restoreNote(_ id: String) {
        saveDelays[id]?.cancel()
        saveDelays[id] = nil
        guard var note = notes.first(where: { $0.id == id }) else { return }
        note.deletedAt = nil
        applyUpdate(note, debounce: false, allowClearDeletedAt: true)
    }

    func permanentlyDeleteNote(_ id: String) {
        let target = notes.first(where: { $0.id == id })
        notes.removeAll { $0.id == id }
        if activeNoteId == id { activeNoteId = nil }
        saveDelays[id]?.cancel()
        saveDelays[id] = nil
        dirtyNoteIds.remove(id)
        store.saveNotes(notes)
        Task { @MainActor [weak self] in
            for b in target?.blocks ?? [] {
                if let sp = b.storagePath, !sp.isEmpty {
                    if b.type == "photo" { try? await self?.api.deleteRecord(collection: "note_photos", recordId: sp) }
                    if b.type == "file" { try? await self?.api.deleteRecord(collection: "note_attachments", recordId: sp) }
                }
            }
            guard let self else { return }
            do {
                try await self.api.deleteRecord(collection: "notes", recordId: id)
                self.markRequestSucceeded()
            } catch {
                guard !(error is APIError) else { return }
                let op = QueuedOp(id: UUID().uuidString, type: "delete", collection: "notes", recordId: id, payloadJson: "{}", baseUpdatedAt: nil, queuedAt: NFDates.nowString())
                self.handleWriteFailure(error, queue: op)
            }
        }
    }

    func emptyTrash() {
        let targets = trashedNotes
        guard !targets.isEmpty else { return }
        let targetIds = Set(targets.map(\.id))
        notes.removeAll { targetIds.contains($0.id) }
        if let active = activeNoteId, targetIds.contains(active) { activeNoteId = nil }
        for id in targetIds {
            saveDelays[id]?.cancel()
            saveDelays[id] = nil
            dirtyNoteIds.remove(id)
        }
        store.saveNotes(notes)
        Task { @MainActor [weak self] in
            guard let self else { return }
            for target in targets {
                for b in target.blocks {
                    if let sp = b.storagePath, !sp.isEmpty {
                        if b.type == "photo" { try? await self.api.deleteRecord(collection: "note_photos", recordId: sp) }
                        if b.type == "file" { try? await self.api.deleteRecord(collection: "note_attachments", recordId: sp) }
                    }
                }
                do {
                    try await self.api.deleteRecord(collection: "notes", recordId: target.id)
                    self.markRequestSucceeded()
                } catch {
                    guard !(error is APIError) else { continue }
                    let op = QueuedOp(id: UUID().uuidString, type: "delete", collection: "notes", recordId: target.id, payloadJson: "{}", baseUpdatedAt: nil, queuedAt: NFDates.nowString())
                    self.handleWriteFailure(error, queue: op)
                }
            }
        }
    }

    // MARK: Folders

    func createSection(name: String) {
        guard let user else { return }
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        let id = UUID().uuidString.lowercased()
        let now = NFDates.nowString()
        let sec = NoteSection(id: id, name: clean, userId: user.id, createdAt: now)
        sections.append(sec)
        store.saveSections(sections)
        let data = (try? JSONSerialization.data(withJSONObject: ["id": id, "user": user.id, "name": clean])) ?? Data("{}".utf8)
        let payload = String(decoding: data, as: UTF8.self)
        Task { @MainActor [weak self] in
            guard let self else { return }
            do {
                try await self.api.createRecord(collection: "sections", payloadJSON: payload)
                self.markRequestSucceeded()
            } catch {
                let op = QueuedOp(id: UUID().uuidString, type: "create", collection: "sections", recordId: id, payloadJson: payload, baseUpdatedAt: nil, queuedAt: now)
                self.handleWriteFailure(error, queue: op)
            }
        }
    }

    func deleteSection(_ id: String) {
        sections.removeAll { $0.id == id }
        for i in notes.indices where notes[i].sectionId == id { notes[i].sectionId = nil }
        if activeSectionId == id { activeSectionId = nil }
        store.saveSections(sections)
        store.saveNotes(notes)
        Task { @MainActor [weak self] in
            guard let self else { return }
            do {
                try await self.api.deleteRecord(collection: "sections", recordId: id)
            } catch {
                guard !(error is APIError) else { return }
                let op = QueuedOp(id: UUID().uuidString, type: "delete", collection: "sections", recordId: id, payloadJson: "{}", baseUpdatedAt: nil, queuedAt: NFDates.nowString())
                self.handleWriteFailure(error, queue: op)
            }
        }
    }

    // MARK: Files

    @discardableResult
    func uploadPhoto(
        to noteId: String,
        filename: String,
        mimeType: String,
        data: Data,
        activeBlockId: String? = nil,
        cursorOffset: Int = 0
    ) async -> String? {
        guard let user else { return nil }
        isSyncing = true
        defer { isSyncing = false }
        do {
            let (url, storagePath) = try await api.uploadPhoto(userId: user.id, filename: filename, mimeType: mimeType, data: data)
            if var note = notes.first(where: { $0.id == noteId }) {
                let photo = NoteBlock(type: "photo", url: url, storagePath: storagePath, caption: "")
                let inserted = EditorBlocks.insertBlockAtCursor(
                    blocks: note.blocks,
                    activeBlockId: activeBlockId,
                    cursorOffset: cursorOffset,
                    newBlock: photo
                )
                note.blocks = inserted.blocks
                updateNote(note, debounce: false)
                bannerMessage = "Photo added"
                return inserted.focusBlockId
            }
        } catch {
            if !NetworkFailure.isCancellation(error) { errorMessage = friendlyMessage(for: error) }
        }
        return nil
    }

    @discardableResult
    func uploadAttachment(
        to noteId: String,
        filename: String,
        mimeType: String,
        data: Data,
        activeBlockId: String? = nil,
        cursorOffset: Int = 0
    ) async -> String? {
        guard let user else { return nil }
        isSyncing = true
        defer { isSyncing = false }
        do {
            let (url, storagePath, size) = try await api.uploadAttachment(userId: user.id, filename: filename, mimeType: mimeType, data: data)
            if var note = notes.first(where: { $0.id == noteId }) {
                let file = NoteBlock(type: "file", url: url, storagePath: storagePath, filename: filename, mimeType: mimeType, size: size)
                let inserted = EditorBlocks.insertBlockAtCursor(
                    blocks: note.blocks,
                    activeBlockId: activeBlockId,
                    cursorOffset: cursorOffset,
                    newBlock: file
                )
                note.blocks = inserted.blocks
                updateNote(note, debounce: false)
                bannerMessage = "Attachment added"
                return inserted.focusBlockId
            }
        } catch {
            if !NetworkFailure.isCancellation(error) { errorMessage = friendlyMessage(for: error) }
        }
        return nil
    }

    // MARK: Vault

    func setPinCode(_ pin: String) async -> Bool {
        guard let user else { return false }
        let record = PinHasher.createPinRecord(pin: pin, userId: user.id)
        do {
            let updated = try await api.updateUserFields(userId: user.id, fields: ["notes_pin": record])
            store.cachedUser = updated
            self.user = updated
            self.pinUnlocked = true
            bannerMessage = "Vault PIN saved"
            return true
        } catch {
            errorMessage = friendlyMessage(for: error)
            return false
        }
    }

    func removePinCode() async {
        guard let user else { return }
        if let updated = try? await api.updateUserFields(userId: user.id, fields: ["notes_pin": ""]) {
            store.cachedUser = updated
            self.user = updated
            self.pinUnlocked = false
            bannerMessage = "Vault PIN removed"
        }
    }

    func unlockWithPin(_ pin: String) -> Bool {
        guard let user else { return false }
        let ok = PinHasher.verifyPin(pin: pin, record: user.notesPin, userId: user.id)
        if ok { pinUnlocked = true }
        return ok
    }

    func unlockWithBiometrics() async {
        let context = LAContext()
        var err: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &err) else {
            errorMessage = "Biometrics unavailable on this device."
            return
        }
        do {
            let success = try await context.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: "Unlock your NoteFlow Vault")
            if success { pinUnlocked = true }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func setAutoRelock(_ enabled: Bool) {
        guard var u = user else { return }
        u.autoRelock = enabled
        user = u
        store.cachedUser = u
        Task { _ = try? await api.updateUserFields(userId: u.id, fields: ["auto_relock": enabled]) }
    }
}
