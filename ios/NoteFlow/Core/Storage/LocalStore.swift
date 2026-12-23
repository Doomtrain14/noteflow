import Foundation

final class LocalStore {
    private enum Keys {
        static let legacyServerURL = "nf_server_url"
        static let serverMode = "nf_server_mode"
        static let customServerURL = "nf_custom_server_url"
        static let authToken = "nf_auth_token"
        static let cachedUser = "nf_cached_user"
        static let themeMode = "nf_theme_mode"
        static let accentHex = "nf_accent_hex"
        static let biometric = "nf_biometric_enabled"
        static let notesLayout = "nf_notes_layout"
        static let notesGrouping = "nf_notes_grouping"
        static let sortOrder = "nf_sort_order"
    }

    private let defaults = UserDefaults.standard
    private let cacheDir: URL
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        cacheDir = base.appendingPathComponent("NoteFlowCache", isDirectory: true)
        try? FileManager.default.createDirectory(at: cacheDir, withIntermediateDirectories: true)
        migrateServerSettingsIfNeeded()
    }

    // MARK: Server selection

    /// NoteFlow Cloud endpoint (build-time constant). Never shown in the UI.
    static var defaultServerURL: String {
        if let raw = Bundle.main.object(forInfoDictionaryKey: "NoteFlowServerURL") as? String,
           !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           !raw.contains("$(") {
            return normalizeServerURL(raw)
        }
        return "https://notes.doomtrain.org"
    }

    /// Stored values that all mean "NoteFlow Cloud" (including the dead legacy default).
    static let cloudAliases: [String] = ["https://notes.doomtrain.org", "https://noteflow.doomtrain.org"]

    static func normalizeServerURL(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return defaultServerURL }
        let lower = trimmed.lowercased()
        let withScheme = (lower.hasPrefix("http://") || lower.hasPrefix("https://")) ? trimmed : "https://\(trimmed)"
        return withScheme.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    static func isCloudAlias(_ raw: String?) -> Bool {
        let trimmed = (raw ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if trimmed.isEmpty { return true }
        let normalized = normalizeServerURL(trimmed).lowercased()
        if normalized == defaultServerURL.lowercased() { return true }
        return cloudAliases.contains(normalized)
    }

    /// Maps the pre-0.1.6 single `nf_server_url` value onto the cloud/custom pair.
    static func migrateLegacyServer(_ stored: String?) -> (mode: ServerMode, customURL: String) {
        guard let stored, !isCloudAlias(stored) else { return (mode: ServerMode.cloud, customURL: "") }
        return (mode: ServerMode.custom, customURL: normalizeServerURL(stored))
    }

    /// "host[:port]" of a self-hosted URL, or nil when it can't be parsed.
    static func hostLabel(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, let url = URL(string: normalizeServerURL(trimmed)), let host = url.host, !host.isEmpty else { return nil }
        if let port = url.port { return "\(host):\(port)" }
        return host
    }

    /// What the UI shows for a server: never the cloud URL itself.
    static func serverDisplayName(mode: ServerMode, customURL: String) -> String {
        if mode == .cloud || isCloudAlias(customURL) { return "NoteFlow Cloud" }
        return hostLabel(customURL) ?? "Self-hosted server"
    }

    static func effectiveServerURL(mode: ServerMode, customURL: String) -> String {
        if mode == .custom && !isCloudAlias(customURL) { return normalizeServerURL(customURL) }
        return defaultServerURL
    }

    private func migrateServerSettingsIfNeeded() {
        guard defaults.string(forKey: Keys.serverMode) == nil else { return }
        let result = Self.migrateLegacyServer(defaults.string(forKey: Keys.legacyServerURL))
        defaults.set(result.mode.rawValue, forKey: Keys.serverMode)
        if !result.customURL.isEmpty {
            defaults.set(result.customURL, forKey: Keys.customServerURL)
        }
        defaults.removeObject(forKey: Keys.legacyServerURL)
    }

    var serverMode: ServerMode {
        get { ServerMode(rawValue: defaults.string(forKey: Keys.serverMode) ?? "") ?? .cloud }
        set { defaults.set(newValue.rawValue, forKey: Keys.serverMode) }
    }

    var customServerURL: String {
        get { defaults.string(forKey: Keys.customServerURL) ?? "" }
        set { defaults.set(newValue, forKey: Keys.customServerURL) }
    }

    // MARK: Session & preferences

    var authToken: String? {
        get { defaults.string(forKey: Keys.authToken) }
        set { defaults.set(newValue, forKey: Keys.authToken) }
    }

    var cachedUser: NoteUser? {
        get {
            guard let data = defaults.data(forKey: Keys.cachedUser) else { return nil }
            return try? decoder.decode(NoteUser.self, from: data)
        }
        set {
            if let newValue, let data = try? encoder.encode(newValue) {
                defaults.set(data, forKey: Keys.cachedUser)
            } else {
                defaults.removeObject(forKey: Keys.cachedUser)
            }
        }
    }

    var themeMode: NoteFlowThemeMode {
        get { NoteFlowThemeMode(rawValue: defaults.string(forKey: Keys.themeMode) ?? "Light") ?? .light }
        set { defaults.set(newValue.rawValue, forKey: Keys.themeMode) }
    }

    var accentHex: String {
        get { defaults.string(forKey: Keys.accentHex) ?? NoteFlowColors.defaultAccentHex }
        set { defaults.set(newValue, forKey: Keys.accentHex) }
    }

    var biometricEnabled: Bool {
        get { defaults.bool(forKey: Keys.biometric) }
        set { defaults.set(newValue, forKey: Keys.biometric) }
    }

    var notesLayout: NotesLayout {
        get { NotesLayout(rawValue: defaults.string(forKey: Keys.notesLayout) ?? "") ?? .list }
        set { defaults.set(newValue.rawValue, forKey: Keys.notesLayout) }
    }

    var notesGrouping: NotesGrouping {
        get { NotesGrouping(rawValue: defaults.string(forKey: Keys.notesGrouping) ?? "") ?? .none }
        set { defaults.set(newValue.rawValue, forKey: Keys.notesGrouping) }
    }

    var sortOrder: SortOrder {
        get { SortOrder(rawValue: defaults.string(forKey: Keys.sortOrder) ?? "") ?? .updatedAt }
        set { defaults.set(newValue.rawValue, forKey: Keys.sortOrder) }
    }

    // MARK: Offline cache

    func loadNotes() -> [Note] {
        let url = cacheDir.appendingPathComponent("notes.json")
        guard let data = try? Data(contentsOf: url) else { return [] }
        return (try? decoder.decode([Note].self, from: data)) ?? []
    }

    func saveNotes(_ notes: [Note]) {
        let url = cacheDir.appendingPathComponent("notes.json")
        if let data = try? encoder.encode(notes) { try? data.write(to: url, options: .atomic) }
    }

    func loadSections() -> [NoteSection] {
        let url = cacheDir.appendingPathComponent("sections.json")
        guard let data = try? Data(contentsOf: url) else { return [] }
        return (try? decoder.decode([NoteSection].self, from: data)) ?? []
    }

    func saveSections(_ sections: [NoteSection]) {
        let url = cacheDir.appendingPathComponent("sections.json")
        if let data = try? encoder.encode(sections) { try? data.write(to: url, options: .atomic) }
    }

    func loadQueue() -> [QueuedOp] {
        let url = cacheDir.appendingPathComponent("queue.json")
        guard let data = try? Data(contentsOf: url) else { return [] }
        return (try? decoder.decode([QueuedOp].self, from: data)) ?? []
    }

    func saveQueue(_ ops: [QueuedOp]) {
        let url = cacheDir.appendingPathComponent("queue.json")
        if let data = try? encoder.encode(ops) { try? data.write(to: url, options: .atomic) }
    }

    func clearSession() {
        authToken = nil
        cachedUser = nil
        try? FileManager.default.removeItem(at: cacheDir.appendingPathComponent("notes.json"))
        try? FileManager.default.removeItem(at: cacheDir.appendingPathComponent("sections.json"))
        try? FileManager.default.removeItem(at: cacheDir.appendingPathComponent("queue.json"))
    }
}
