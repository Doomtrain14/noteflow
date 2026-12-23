import CoreGraphics
import CryptoKit
import Foundation

private let markdownPatterns: [(pattern: String, template: String, multiline: Bool)] = [
    (#"```[\s\S]*?```"#, " ", false),
    (#"^\s{0,3}#{1,6}\s+"#, "", true),
    (#"^\s{0,3}>\s?"#, "", true),
    (#"^\s*[-*+]\s+\[[ xX]\]\s+"#, "", true),
    (#"^\s*[-*+]\s+"#, "", true),
    (#"^\s*\d+\.\s+"#, "", true),
    (#"!\[([^\]]*)\]\([^)]*\)"#, "$1", false),
    (#"\[([^\]]+)\]\([^)]*\)"#, "$1", false),
    (#"(\*\*|__)(.*?)\1"#, "$2", false),
    (#"(\*|_)(.*?)\1"#, "$2", false),
    (#"~~(.*?)~~"#, "$1", false),
    (#"`([^`]+)`"#, "$1", false),
    (#"^-{3,}$"#, "", true),
]

// Patterns are constants; a failure here is a programming error.
private let markdownRules: [(regex: NSRegularExpression, template: String)] = markdownPatterns.map { rule in
    (try! NSRegularExpression(pattern: rule.pattern, options: rule.multiline ? [.anchorsMatchLines] : []), rule.template)
}

/// Same rules as the web client's stripMarkdown so excerpts read identically on every platform.
func stripMarkdown(_ markdown: String) -> String {
    markdownRules.reduce(markdown) { text, rule in
        rule.regex.stringByReplacingMatches(in: text, range: NSRange(text.startIndex..., in: text), withTemplate: rule.template)
    }
}

struct ChecklistItem: Codable, Identifiable, Equatable {
    let id: String
    var text: String
    var checked: Bool
}

struct BulletItem: Codable, Identifiable, Equatable {
    let id: String
    var text: String
}

struct NoteBlock: Codable, Identifiable, Equatable {
    let id: String
    var type: String // "text" | "checklist" | "bullet" | "code" | "photo" | "file"
    var content: String?
    var items: [ChecklistItem]?
    var bulletItems: [BulletItem]?
    var code: String?
    var language: String?
    var url: String?
    var storagePath: String?
    var caption: String?
    var filename: String?
    var mimeType: String?
    var size: Int64?

    enum CodingKeys: String, CodingKey {
        case id, type, content, items, code, language, url, storagePath, caption, filename, mimeType, size
    }

    init(
        id: String = UUID().uuidString.lowercased(),
        type: String,
        content: String? = nil,
        items: [ChecklistItem]? = nil,
        bulletItems: [BulletItem]? = nil,
        code: String? = nil,
        language: String? = nil,
        url: String? = nil,
        storagePath: String? = nil,
        caption: String? = nil,
        filename: String? = nil,
        mimeType: String? = nil,
        size: Int64? = nil
    ) {
        self.id = id
        self.type = type
        self.content = content
        self.items = items
        self.bulletItems = bulletItems
        self.code = code
        self.language = language
        self.url = url
        self.storagePath = storagePath
        self.caption = caption
        self.filename = filename
        self.mimeType = mimeType
        self.size = size
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        type = try c.decode(String.self, forKey: .type)
        content = try c.decodeIfPresent(String.self, forKey: .content)
        code = try c.decodeIfPresent(String.self, forKey: .code)
        language = try c.decodeIfPresent(String.self, forKey: .language)
        url = try c.decodeIfPresent(String.self, forKey: .url)
        storagePath = try c.decodeIfPresent(String.self, forKey: .storagePath)
        caption = try c.decodeIfPresent(String.self, forKey: .caption)
        filename = try c.decodeIfPresent(String.self, forKey: .filename)
        mimeType = try c.decodeIfPresent(String.self, forKey: .mimeType)
        size = try c.decodeIfPresent(Int64.self, forKey: .size)
        if type == "bullet" {
            bulletItems = try c.decodeIfPresent([BulletItem].self, forKey: .items)
            items = nil
        } else {
            items = try c.decodeIfPresent([ChecklistItem].self, forKey: .items)
            bulletItems = nil
        }
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(type, forKey: .type)
        switch type {
        case "text":
            try c.encode(content ?? "", forKey: .content)
        case "checklist":
            try c.encode(items ?? [], forKey: .items)
        case "bullet":
            try c.encode(bulletItems ?? [], forKey: .items)
        case "code":
            try c.encode(code ?? "", forKey: .code)
            try c.encode(language ?? "plaintext", forKey: .language)
        case "photo":
            try c.encode(url ?? "", forKey: .url)
            try c.encode(storagePath ?? "", forKey: .storagePath)
            try c.encode(caption ?? "", forKey: .caption)
        case "file":
            try c.encode(url ?? "", forKey: .url)
            try c.encode(storagePath ?? "", forKey: .storagePath)
            try c.encode(filename ?? "", forKey: .filename)
            try c.encode(mimeType ?? "application/octet-stream", forKey: .mimeType)
            try c.encode(size ?? 0, forKey: .size)
        default:
            break
        }
    }
}

struct Note: Codable, Identifiable, Equatable {
    let id: String
    let userId: String
    var title: String
    var blocks: [NoteBlock]
    var tags: [String]
    var color: String
    var isPinned: Bool
    var isLocked: Bool
    var sectionId: String?
    var shareToken: String?
    var shareCanEdit: Bool
    var deletedAt: String?
    var createdAt: String
    var updatedAt: String
    /// Last `updated` value acknowledged by the server (base for conflict detection).
    var syncedAt: String? = nil

    var updatedDate: Date? { NFDates.parse(updatedAt) }
    var createdDate: Date? { NFDates.parse(createdAt) }

    var plainTextSummary: String {
        blocks.compactMap { b -> String? in
            switch b.type {
            case "text": return b.content.map(stripMarkdown)
            case "checklist": return b.items?.map(\.text).joined(separator: " ")
            case "bullet": return b.bulletItems?.map(\.text).joined(separator: " ")
            case "code": return b.code
            case "photo": return b.caption
            case "file": return b.filename
            default: return nil
            }
        }
        .filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        .joined(separator: " ")
        .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
        .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var checklistProgress: (done: Int, total: Int) {
        var done = 0
        var total = 0
        for b in blocks where b.type == "checklist" {
            for item in b.items ?? [] {
                if !item.text.trimmingCharacters(in: .whitespaces).isEmpty || item.checked {
                    total += 1
                    if item.checked { done += 1 }
                }
            }
        }
        return (done, total)
    }

    var hasChecklists: Bool {
        blocks.contains { $0.type == "checklist" && !($0.items ?? []).isEmpty }
    }

    var hasAttachments: Bool {
        blocks.contains { ($0.type == "photo" || $0.type == "file") && !($0.url ?? "").isEmpty }
    }

    var firstPhotoUrl: String? {
        blocks.first { $0.type == "photo" && !($0.url ?? "").isEmpty }?.url
    }
}

struct NoteSection: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    let userId: String
    let createdAt: String
}

struct NoteUser: Codable, Equatable {
    let id: String
    var email: String
    var username: String
    var avatar: String?
    var notesPin: String?
    var autoRelock: Bool
    var imageCompression: String
}

struct QueuedOp: Codable, Identifiable, Equatable {
    let id: String
    let type: String // "create" | "update" | "delete"
    let collection: String // "notes" | "sections"
    let recordId: String
    let payloadJson: String
    let baseUpdatedAt: String?
    let queuedAt: String
}

enum NoteFlowTab: String, CaseIterable, Identifiable {
    case notes = "Notes"
    case folders = "Folders"
    case tags = "Tags"
    case locked = "Locked"
    case settings = "Settings"

    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .notes: return "note.text"
        case .folders: return "folder.fill"
        case .tags: return "tag.fill"
        case .locked: return "lock.fill"
        case .settings: return "gearshape.fill"
        }
    }

    var outlinedSymbol: String {
        switch self {
        case .notes: return "note.text"
        case .folders: return "folder"
        case .tags: return "tag"
        case .locked: return "lock"
        case .settings: return "gearshape"
        }
    }
}

enum QuickFilter: String, CaseIterable, Identifiable {
    case all = "All"
    case pinned = "Pinned"
    case checklists = "Checklists"
    case attachments = "Files"
    case trash = "Trash"

    var id: String { rawValue }
}

enum SortOrder: String, CaseIterable, Identifiable {
    case updatedAt, createdAt, title

    var id: String { rawValue }

    var title: String {
        switch self {
        case .updatedAt: return "Last updated"
        case .createdAt: return "Date created"
        case .title: return "Title"
        }
    }

    var symbol: String {
        switch self {
        case .updatedAt: return "clock.arrow.circlepath"
        case .createdAt: return "calendar.badge.plus"
        case .title: return "textformat"
        }
    }
}

enum NotesLayout: String, CaseIterable, Identifiable {
    case list, grid2, grid3, timeline

    var id: String { rawValue }

    var title: String {
        switch self {
        case .list: return "List"
        case .grid2: return "Grid · 2 columns"
        case .grid3: return "Grid · 3 columns"
        case .timeline: return "Timeline"
        }
    }

    var symbol: String {
        switch self {
        case .list: return "list.bullet"
        case .grid2: return "square.grid.2x2"
        case .grid3: return "square.grid.3x3"
        case .timeline: return "calendar.day.timeline.left"
        }
    }

    /// Width of the list pane when it sits next to the editor (iPad).
    var paneWidth: CGFloat {
        switch self {
        case .list, .timeline: return 360
        case .grid2: return 480
        case .grid3: return 600
        }
    }
}

enum NotesGrouping: String, CaseIterable, Identifiable {
    case none, folder, tag, month

    var id: String { rawValue }

    var title: String {
        switch self {
        case .none: return "No grouping"
        case .folder: return "Folder"
        case .tag: return "Tag"
        case .month: return "Month"
        }
    }

    var symbol: String {
        switch self {
        case .none: return "rectangle.stack"
        case .folder: return "folder"
        case .tag: return "number"
        case .month: return "calendar"
        }
    }
}

enum ServerMode: String, CaseIterable, Identifiable {
    case cloud, custom

    var id: String { rawValue }

    var title: String {
        switch self {
        case .cloud: return "NoteFlow Cloud"
        case .custom: return "Use self-hosted"
        }
    }

    var symbol: String {
        switch self {
        case .cloud: return "cloud"
        case .custom: return "server.rack"
        }
    }
}

struct ServerCheckResult: Equatable {
    let ok: Bool
    let message: String
}

enum PinHasher {
    static func sha256(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    static func createPinRecord(pin: String, userId: String) -> String {
        let hash = sha256("noteflow:\(userId):\(pin)")
        return "\(pin.count):\(hash)"
    }

    static func pinLength(record: String?) -> Int? {
        guard let record else { return nil }
        let parts = record.split(separator: ":", maxSplits: 1)
        guard parts.count == 2,
              let len = Int(parts[0]), (len == 4 || len == 6),
              parts[1].count == 64,
              parts[1].allSatisfy({ ("0"..."9").contains($0) || ("a"..."f").contains($0) })
        else { return nil }
        return len
    }

    static func verifyPin(pin: String, record: String?, userId: String) -> Bool {
        guard let len = pinLength(record: record), let record, pin.count == len else { return false }
        let parts = record.split(separator: ":", maxSplits: 1)
        guard parts.count == 2 else { return false }
        return sha256("noteflow:\(userId):\(pin)") == String(parts[1])
    }
}
