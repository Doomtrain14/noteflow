import Foundation
import LocalAuthentication
import SwiftUI

@MainActor
final class NoteFlowViewModel: ObservableObject {
    let store = LocalStore()
    lazy var api = PocketBaseClient(
        getBaseURL: { [weak self] in self?.store.serverURL ?? LocalStore.defaultServerURL },
        getToken: { [weak self] in self?.store.authToken }
    )

    @Published var isAuthenticated: Bool = false
    @Published var user: NoteUser?
    @Published var serverURL: String
    @Published var themeMode: NoteFlowThemeMode
    @Published var accentHex: String
    @Published var activeTab: NoteFlowTab = .notes {
        didSet { if activeTab != oldValue { tabBarMinimized = false } }
    }
    @Published var tabBarMinimized: Bool = false
    @Published var notes: [Note] = []
    @Published var sections: [NoteSection] = []
    @Published var activeNoteId: String?
    @Published var searchQuery: String = ""
    @Published var quickFilter: QuickFilter = .all
    @Published var sortOrder: SortOrder = .updatedAt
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

    private var saveTask: Task<Void, Never>?

    init() {
        self.serverURL = store.serverURL
        self.themeMode = store.themeMode
        self.accentHex = store.accentHex
        self.biometricEnabled = store.biometricEnabled
        if let token = store.authToken, !token.isEmpty, let cached = store.cachedUser {
            self.isAuthenticated = true
            self.user = cached
            self.notes = store.loadNotes()
            self.sections = store.loadSections()
            self.pendingOpsCount = store.loadQueue().count
            Task { await refreshAndSync() }
        }
    }

    var activeNotes: [Note] { notes.filter { $0.deletedAt == nil } }
    var trashedNotes: [Note] { notes.filter { $0.deletedAt != nil } }
    var lockedNotes: [Note] { activeNotes.filter(\.isLocked) }
    var hasPinCode: Bool { PinHasher.pinLength(record: user?.notesPin) != nil }
    var pinCodeLength: Int? { PinHasher.pinLength(record: user?.notesPin) }
    var activeNote: Note? { notes.first { $0.id == activeNoteId } }

    func setTabBarMinimized(_ minimized: Bool) {
        if tabBarMinimized != minimized { tabBarMinimized = minimized }
    }

    var allTags: [(tag: String, count: Int)] {
        var counts: [String: Int] = [:]
        for n in activeNotes {
            if n.isLocked && !pinUnlocked { continue }
            for t in n.tags { counts[t, default: 0] += 1 }
        }
        return counts.map { ($0.key, $0.value) }.sorted { $0.count != $1.count ? $0.count > $1.count : $0.tag < $1.tag }
    }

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
            if let secId = activeSectionId, n.sectionId != secId { return false }
            if let tag = activeTag, !n.tags.contains(tag) { return false }
            if q.isEmpty { return true }
            if n.title.lowercased().contains(q) { return true }
            if n.isLocked && !pinUnlocked { return false }
            if n.tags.contains(where: { $0.lowercased().contains(q) }) { return true }
            return n.plainTextSummary.lowercased().contains(q)
        }.sorted { a, b in
            if a.isPinned != b.isPinned { return a.isPinned }
            switch sortOrder {
            case .title:
                return (a.title.isEmpty ? "Untitled" : a.title).localizedCaseInsensitiveCompare(b.title.isEmpty ? "Untitled" : b.title) == .orderedAscending
            case .createdAt:
                return a.createdAt > b.createdAt
            case .updatedAt:
                return a.updatedAt > b.updatedAt
            }
        }
    }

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

    func updateServerURL(_ raw: String) async {
        let normalized = LocalStore.normalizeServerURL(raw)
        store.serverURL = normalized
        serverURL = normalized
        let ok = await api.healthCheck(serverURL: normalized)
        if ok {
            bannerMessage = "Connected to NoteFlow server"
        } else {
            errorMessage = "Saved, but server did not respond to /api/health"
        }
    }

    func login(identifier: String, password: String) async {
        isLoading = true
        errorMessage = nil
        do {
            let (token, u) = try await api.login(identifier: identifier, password: password)
            store.authToken = token
            store.cachedUser = u
            user = u
            isAuthenticated = true
            isLoading = false
            await syncNow()
        } catch {
            isLoading = false
            errorMessage = error.localizedDescription
        }
    }

    func register(username: String, email: String, password: String) async {
        isLoading = true
        errorMessage = nil
        do {
            let (token, u) = try await api.register(username: username, email: email, password: password)
            store.authToken = token
            store.cachedUser = u
            user = u
            isAuthenticated = true
            isLoading = false
            await syncNow()
        } catch {
            isLoading = false
            errorMessage = error.localizedDescription
        }
    }

    func logout() {
        store.clearSession()
        isAuthenticated = false
        user = nil
        notes = []
        sections = []
        activeNoteId = nil
        pinUnlocked = false
        pendingOpsCount = 0
    }

    private func refreshAndSync() async {
        if let (token, refreshed) = try? await api.authRefresh() {
            store.authToken = token
            store.cachedUser = refreshed
            user = refreshed
        }
        await syncNow()
    }

    private func enqueue(_ op: QueuedOp) {
        var current = store.loadQueue()
        if op.type == "update" {
            if let idx = current.firstIndex(where: { $0.recordId == op.recordId && $0.collection == op.collection && ($0.type == "create" || $0.type == "update") }) {
                let prev = current[idx]
                current[idx] = QueuedOp(id: prev.id, type: prev.type, collection: prev.collection, recordId: prev.recordId, payloadJson: op.payloadJson, baseUpdatedAt: prev.baseUpdatedAt ?? op.baseUpdatedAt, queuedAt: op.queuedAt)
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

    func syncNow() async {
        guard let user else { return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            try await flushQueue()
            async let remoteNotesTask = api.fetchNotes(userId: user.id)
            async let remoteSectionsTask = api.fetchSections(userId: user.id)
            let (remoteNotes, remoteSections) = try await (remoteNotesTask, remoteSectionsTask)
            let queuedCreateIds = Set(store.loadQueue().filter { $0.type == "create" && $0.collection == "notes" }.map(\.recordId))
            let localOnly = notes.filter { note in
                queuedCreateIds.contains(note.id) && !remoteNotes.contains(where: { $0.id == note.id })
            }
            let merged = remoteNotes + localOnly
            notes = merged
            sections = remoteSections
            isOffline = false
            store.saveNotes(merged)
            store.saveSections(remoteSections)
            pendingOpsCount = store.loadQueue().count
        } catch {
            if !(error is APIError) {
                isOffline = true
            } else {
                errorMessage = error.localizedDescription
            }
        }
    }

    private func flushQueue() async throws {
        var remaining = store.loadQueue()
        let idx = 0
        while idx < remaining.count {
            let op = remaining[idx]
            do {
                switch op.type {
                case "create":
                    try await api.createRecord(collection: op.collection, payloadJSON: op.payloadJson)
                case "update":
                    if op.collection == "notes", let baseUpd = op.baseUpdatedAt,
                       let remote = try? await api.fetchNote(id: op.recordId),
                       remote.updatedAt > baseUpd,
                       let local = notes.first(where: { $0.id == op.recordId }) {
                        let copy = Note(
                            id: UUID().uuidString.lowercased(),
                            userId: local.userId,
                            title: "\(local.title.isEmpty ? "Untitled" : local.title) (Conflict Copy)",
                            blocks: local.blocks,
                            tags: local.tags,
                            color: local.color,
                            isPinned: false,
                            isLocked: local.isLocked,
                            sectionId: local.sectionId,
                            shareToken: nil,
                            shareCanEdit: false,
                            deletedAt: nil,
                            createdAt: local.createdAt,
                            updatedAt: ISO8601DateFormatter().string(from: Date())
                        )
                        try await api.createRecord(collection: "notes", payloadJSON: api.noteToCreateJSON(copy))
                    } else {
                        try await api.updateRecord(collection: op.collection, recordId: op.recordId, payloadJSON: op.payloadJson)
                    }
                case "delete":
                    try await api.deleteRecord(collection: op.collection, recordId: op.recordId)
                default:
                    break
                }
                remaining.remove(at: idx)
            } catch {
                if !(error is APIError) { break }
                remaining.remove(at: idx)
            }
        }
        store.saveQueue(remaining)
        pendingOpsCount = remaining.count
    }

    @discardableResult
    func createNote(locked: Bool = false) -> Note? {
        guard let user else { return nil }
        let now = ISO8601DateFormatter().string(from: Date())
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

        let payload = api.noteToCreateJSON(note)
        Task {
            do {
                try await api.createRecord(collection: "notes", payloadJSON: payload)
            } catch {
                if !(error is APIError) {
                    isOffline = true
                    enqueue(QueuedOp(id: UUID().uuidString, type: "create", collection: "notes", recordId: note.id, payloadJson: payload, baseUpdatedAt: nil, queuedAt: now))
                }
            }
        }
        return note
    }

    func updateNote(_ updated: Note, debounce: Bool = true) {
        let baseUpd = notes.first(where: { $0.id == updated.id })?.updatedAt
        let now = ISO8601DateFormatter().string(from: Date())
        var stamped = updated
        stamped.updatedAt = now
        if let idx = notes.firstIndex(where: { $0.id == stamped.id }) {
            notes[idx] = stamped
            store.saveNotes(notes)
        }
        let payload = api.noteToUpdateJSON(stamped)
        let push: @MainActor () async -> Void = {
            do {
                try await self.api.updateRecord(collection: "notes", recordId: stamped.id, payloadJSON: payload)
                self.isOffline = false
            } catch {
                if !(error is APIError) {
                    self.isOffline = true
                    self.enqueue(QueuedOp(id: UUID().uuidString, type: "update", collection: "notes", recordId: stamped.id, payloadJson: payload, baseUpdatedAt: baseUpd, queuedAt: now))
                }
            }
        }
        if debounce {
            saveTask?.cancel()
            saveTask = Task {
                try? await Task.sleep(nanoseconds: 320_000_000)
                guard !Task.isCancelled else { return }
                await push()
            }
        } else {
            Task { await push() }
        }
    }

    func trashNote(_ id: String) {
        guard var note = notes.first(where: { $0.id == id }) else { return }
        note.deletedAt = ISO8601DateFormatter().string(from: Date())
        if activeNoteId == id { activeNoteId = nil }
        updateNote(note, debounce: false)
    }

    func restoreNote(_ id: String) {
        guard var note = notes.first(where: { $0.id == id }) else { return }
        note.deletedAt = nil
        updateNote(note, debounce: false)
    }

    func permanentlyDeleteNote(_ id: String) {
        let target = notes.first(where: { $0.id == id })
        notes.removeAll { $0.id == id }
        if activeNoteId == id { activeNoteId = nil }
        store.saveNotes(notes)
        Task {
            for b in target?.blocks ?? [] {
                if let sp = b.storagePath, !sp.isEmpty {
                    if b.type == "photo" { try? await api.deleteRecord(collection: "note_photos", recordId: sp) }
                    if b.type == "file" { try? await api.deleteRecord(collection: "note_attachments", recordId: sp) }
                }
            }
            try? await api.deleteRecord(collection: "notes", recordId: id)
        }
    }

    func createSection(name: String) {
        guard let user else { return }
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        let id = UUID().uuidString.lowercased()
        let now = ISO8601DateFormatter().string(from: Date())
        let sec = NoteSection(id: id, name: clean, userId: user.id, createdAt: now)
        sections.append(sec)
        store.saveSections(sections)
        let data = (try? JSONSerialization.data(withJSONObject: ["id": id, "user": user.id, "name": clean])) ?? Data("{}".utf8)
        let payload = String(decoding: data, as: UTF8.self)
        Task {
            do {
                try await api.createRecord(collection: "sections", payloadJSON: payload)
            } catch {
                if !(error is APIError) {
                    enqueue(QueuedOp(id: UUID().uuidString, type: "create", collection: "sections", recordId: id, payloadJson: payload, baseUpdatedAt: nil, queuedAt: now))
                }
            }
        }
    }

    func deleteSection(_ id: String) {
        sections.removeAll { $0.id == id }
        for i in notes.indices where notes[i].sectionId == id { notes[i].sectionId = nil }
        if activeSectionId == id { activeSectionId = nil }
        store.saveSections(sections)
        store.saveNotes(notes)
        Task { try? await api.deleteRecord(collection: "sections", recordId: id) }
    }

    func uploadPhoto(to noteId: String, filename: String, mimeType: String, data: Data) async {
        guard let user else { return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            let (url, storagePath) = try await api.uploadPhoto(userId: user.id, filename: filename, mimeType: mimeType, data: data)
            if var note = notes.first(where: { $0.id == noteId }) {
                note.blocks.append(NoteBlock(type: "photo", url: url, storagePath: storagePath, caption: ""))
                updateNote(note, debounce: false)
                bannerMessage = "Photo added"
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func uploadAttachment(to noteId: String, filename: String, mimeType: String, data: Data) async {
        guard let user else { return }
        isSyncing = true
        defer { isSyncing = false }
        do {
            let (url, storagePath, size) = try await api.uploadAttachment(userId: user.id, filename: filename, mimeType: mimeType, data: data)
            if var note = notes.first(where: { $0.id == noteId }) {
                note.blocks.append(NoteBlock(type: "file", url: url, storagePath: storagePath, filename: filename, mimeType: mimeType, size: size))
                updateNote(note, debounce: false)
                bannerMessage = "Attachment added"
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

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
            errorMessage = error.localizedDescription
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

    func onBackground() {
        if user?.autoRelock == true && pinUnlocked {
            pinUnlocked = false
        }
    }
}
