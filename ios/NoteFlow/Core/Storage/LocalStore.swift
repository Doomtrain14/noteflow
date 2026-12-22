import Foundation

final class LocalStore {
    private let defaults = UserDefaults.standard
    private let cacheDir: URL
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        cacheDir = base.appendingPathComponent("NoteFlowCache", isDirectory: true)
        try? FileManager.default.createDirectory(at: cacheDir, withIntermediateDirectories: true)
    }

    static var defaultServerURL: String {
        if let raw = Bundle.main.object(forInfoDictionaryKey: "NoteFlowServerURL") as? String,
           !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return normalizeServerURL(raw)
        }
        return "https://noteflow.doomtrain.org"
    }

    static func normalizeServerURL(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return defaultServerURL }
        let lower = trimmed.lowercased()
        let withScheme = (lower.hasPrefix("http://") || lower.hasPrefix("https://")) ? trimmed : "https://\(trimmed)"
        return withScheme.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
    }

    var serverURL: String {
        get {
            if let s = defaults.string(forKey: "nf_server_url"), !s.isEmpty { return s }
            return Self.defaultServerURL
        }
        set { defaults.set(Self.normalizeServerURL(newValue), forKey: "nf_server_url") }
    }

    var authToken: String? {
        get { defaults.string(forKey: "nf_auth_token") }
        set { defaults.set(newValue, forKey: "nf_auth_token") }
    }

    var cachedUser: NoteUser? {
        get {
            guard let data = defaults.data(forKey: "nf_cached_user") else { return nil }
            return try? decoder.decode(NoteUser.self, from: data)
        }
        set {
            if let newValue, let data = try? encoder.encode(newValue) {
                defaults.set(data, forKey: "nf_cached_user")
            } else {
                defaults.removeObject(forKey: "nf_cached_user")
            }
        }
    }

    var themeMode: NoteFlowThemeMode {
        get { NoteFlowThemeMode(rawValue: defaults.string(forKey: "nf_theme_mode") ?? "Light") ?? .light }
        set { defaults.set(newValue.rawValue, forKey: "nf_theme_mode") }
    }

    var accentHex: String {
        get { defaults.string(forKey: "nf_accent_hex") ?? NoteFlowColors.defaultAccentHex }
        set { defaults.set(newValue, forKey: "nf_accent_hex") }
    }

    var biometricEnabled: Bool {
        get { defaults.bool(forKey: "nf_biometric_enabled") }
        set { defaults.set(newValue, forKey: "nf_biometric_enabled") }
    }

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
