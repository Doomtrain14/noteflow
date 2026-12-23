import Foundation

/// Timestamp parsing shared by sync, sorting and display. Accepts PocketBase's
/// `2026-12-23 07:13:34.381Z` as well as ISO-8601 with or without fractional seconds.
enum NFDates {
    private static let pattern: NSRegularExpression = {
        let raw = #"^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2})(?:[.,](\d+))?)?)?\s*(Z|z|[+-]\d{2}(?::?\d{2})?)?$"#
        return try! NSRegularExpression(pattern: raw, options: [])
    }()

    private static let output: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    static func parse(_ raw: String?) -> Date? {
        guard let raw else { return nil }
        let text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        let ns = text as NSString
        let range = NSRange(location: 0, length: ns.length)
        guard let match = pattern.firstMatch(in: text, options: [], range: range) else { return nil }

        func part(_ index: Int) -> String? {
            let r = match.range(at: index)
            if r.location == NSNotFound || r.length == 0 { return nil }
            return ns.substring(with: r)
        }

        guard let year = Int(part(1) ?? ""), let month = Int(part(2) ?? ""), let day = Int(part(3) ?? "") else { return nil }
        let hour: Int = Int(part(4) ?? "0") ?? 0
        let minute: Int = Int(part(5) ?? "0") ?? 0
        let second: Int = Int(part(6) ?? "0") ?? 0
        guard (1...12).contains(month), (1...31).contains(day), (0...23).contains(hour),
              (0...59).contains(minute), (0...60).contains(second) else { return nil }

        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(secondsFromGMT: 0) ?? TimeZone.current
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = day
        comps.hour = hour
        comps.minute = minute
        comps.second = second
        guard let base = calendar.date(from: comps) else { return nil }

        var interval: TimeInterval = base.timeIntervalSince1970
        if let fraction = part(7), let value = Double("0." + fraction) {
            interval += value
        }
        if let zone = part(8), zone != "Z", zone != "z" {
            let sign: Double = zone.hasPrefix("-") ? -1 : 1
            let digits = String(zone.dropFirst()).replacingOccurrences(of: ":", with: "")
            let hours: Double = Double(String(digits.prefix(2))) ?? 0
            let minutes: Double = digits.count >= 4 ? (Double(String(digits.suffix(2))) ?? 0) : 0
            interval -= sign * (hours * 3600 + minutes * 60)
        }
        return Date(timeIntervalSince1970: interval)
    }

    static func string(from date: Date) -> String {
        output.string(from: date)
    }

    static func nowString() -> String {
        string(from: Date())
    }
}

/// Human-readable labels for note dates (fixed English formats, same on every platform).
enum NFTime {
    private static func make(_ format: String) -> DateFormatter {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = format
        return f
    }

    private static let monthDay = make("MMM d")
    private static let monthDayYear = make("MMM d, yyyy")
    private static let clock = make("h:mm a")
    private static let weekdayMonthDay = make("EEE, MMM d")
    private static let weekdayMonthDayYear = make("EEE, MMM d, yyyy")

    /// "Just now", "5m ago", "3h ago", "2d ago", "Dec 3", "Dec 3, 2025" — or "" when unparseable.
    static func relative(_ raw: String?, now: Date = Date()) -> String {
        guard let date = NFDates.parse(raw) else { return "" }
        return relative(date: date, now: now)
    }

    static func relative(date: Date, now: Date = Date()) -> String {
        let secs = max(0, now.timeIntervalSince(date))
        if secs < 45 { return "Just now" }
        if secs < 3600 { return "\(max(1, Int(secs / 60)))m ago" }
        if secs < 86_400 { return "\(Int(secs / 3600))h ago" }
        if secs < 86_400 * 7 { return "\(Int(secs / 86_400))d ago" }
        return shortDate(date, now: now)
    }

    static func shortDate(_ date: Date, now: Date = Date()) -> String {
        let calendar = Calendar.current
        if calendar.component(.year, from: date) == calendar.component(.year, from: now) {
            return monthDay.string(from: date)
        }
        return monthDayYear.string(from: date)
    }

    /// Day separator title used by the timeline: "Today", "Yesterday", "Mon, Dec 21".
    static func dayTitle(_ date: Date, now: Date = Date()) -> String {
        let calendar = Calendar.current
        if calendar.isDate(date, inSameDayAs: now) { return "Today" }
        if let yesterday = calendar.date(byAdding: .day, value: -1, to: now), calendar.isDate(date, inSameDayAs: yesterday) {
            return "Yesterday"
        }
        if calendar.component(.year, from: date) == calendar.component(.year, from: now) {
            return weekdayMonthDay.string(from: date)
        }
        return weekdayMonthDayYear.string(from: date)
    }

    /// Timeline caption: "Today · 2:14 PM", "Yesterday · 9:03 AM", "Dec 3 · 4:20 PM".
    static func timelineCaption(_ date: Date, now: Date = Date()) -> String {
        let calendar = Calendar.current
        let day: String
        if calendar.isDate(date, inSameDayAs: now) {
            day = "Today"
        } else if let yesterday = calendar.date(byAdding: .day, value: -1, to: now), calendar.isDate(date, inSameDayAs: yesterday) {
            day = "Yesterday"
        } else {
            day = shortDate(date, now: now)
        }
        return "\(day) · \(clock.string(from: date))"
    }

    static func monthTitle(year: Int, month: Int) -> String {
        let symbols: [String] = monthDay.standaloneMonthSymbols ?? []
        let name = (month >= 1 && month <= symbols.count) ? symbols[month - 1] : "Month \(month)"
        return "\(name) \(year)"
    }
}

struct NoteGroup: Identifiable, Equatable {
    let id: String
    let title: String
    let kind: NotesGrouping
    let notes: [Note]
}

struct NoteTimelineItem: Identifiable {
    enum Kind {
        case separator(String)
        case note(Note)
    }

    let id: String
    let kind: Kind
}

/// Pure sorting / grouping used by the notes list (unit tested).
enum NoteOrganizer {
    static let unfiledTitle = "Unfiled"
    static let untaggedTitle = "Untagged"
    static let noDateTitle = "No date"

    private struct Keyed {
        let note: Note
        let date: Date
        let title: String
    }

    static func displayTitle(_ note: Note) -> String {
        let trimmed = note.title.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Untitled" : trimmed
    }

    static func sortDate(_ note: Note, order: SortOrder) -> Date? {
        switch order {
        case .createdAt: return NFDates.parse(note.createdAt)
        case .updatedAt, .title: return NFDates.parse(note.updatedAt)
        }
    }

    /// Pinned first, then Updated desc / Created desc / Title asc. Missing dates sort as oldest.
    static func sorted(_ notes: [Note], by order: SortOrder) -> [Note] {
        let keyed: [Keyed] = notes.map { note in
            Keyed(note: note, date: sortDate(note, order: order) ?? Date.distantPast, title: displayTitle(note))
        }
        let ordered = keyed.sorted { a, b in
            if a.note.isPinned != b.note.isPinned { return a.note.isPinned }
            switch order {
            case .title:
                let cmp = a.title.localizedCaseInsensitiveCompare(b.title)
                if cmp != .orderedSame { return cmp == .orderedAscending }
                if a.date != b.date { return a.date > b.date }
            case .updatedAt, .createdAt:
                if a.date != b.date { return a.date > b.date }
                let cmp = a.title.localizedCaseInsensitiveCompare(b.title)
                if cmp != .orderedSame { return cmp == .orderedAscending }
            }
            return a.note.id < b.note.id
        }
        return ordered.map { $0.note }
    }

    static func group(
        _ notes: [Note],
        by grouping: NotesGrouping,
        sort order: SortOrder,
        sections: [NoteSection],
        calendar: Calendar = .current
    ) -> [NoteGroup] {
        switch grouping {
        case .none:
            return [NoteGroup(id: "all", title: "All notes", kind: .none, notes: sorted(notes, by: order))]
        case .folder:
            return groupByFolder(notes, order: order, sections: sections)
        case .tag:
            return groupByTag(notes, order: order)
        case .month:
            return groupByMonth(notes, order: order, calendar: calendar)
        }
    }

    private static func groupByFolder(_ notes: [Note], order: SortOrder, sections: [NoteSection]) -> [NoteGroup] {
        var names: [String: String] = [:]
        for section in sections { names[section.id] = section.name }
        var buckets: [String: [Note]] = [:]
        var unfiled: [Note] = []
        for note in notes {
            if let sid = note.sectionId, names[sid] != nil {
                buckets[sid, default: []].append(note)
            } else {
                unfiled.append(note)
            }
        }
        let keys: [String] = buckets.keys.sorted { a, b in
            let cmp = (names[a] ?? "").localizedCaseInsensitiveCompare(names[b] ?? "")
            if cmp != .orderedSame { return cmp == .orderedAscending }
            return a < b
        }
        var result: [NoteGroup] = keys.map { key in
            NoteGroup(id: "folder:\(key)", title: names[key] ?? unfiledTitle, kind: .folder, notes: sorted(buckets[key] ?? [], by: order))
        }
        if !unfiled.isEmpty {
            result.append(NoteGroup(id: "folder:__unfiled", title: unfiledTitle, kind: .folder, notes: sorted(unfiled, by: order)))
        }
        return result
    }

    private static func groupByTag(_ notes: [Note], order: SortOrder) -> [NoteGroup] {
        var buckets: [String: [Note]] = [:]
        var untagged: [Note] = []
        for note in notes {
            var seen = Set<String>()
            var tags: [String] = []
            for raw in note.tags {
                let tag = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                if !tag.isEmpty && !seen.contains(tag) {
                    seen.insert(tag)
                    tags.append(tag)
                }
            }
            if tags.isEmpty {
                untagged.append(note)
            } else {
                for tag in tags { buckets[tag, default: []].append(note) }
            }
        }
        let keys: [String] = buckets.keys.sorted { a, b in
            let cmp = a.localizedCaseInsensitiveCompare(b)
            if cmp != .orderedSame { return cmp == .orderedAscending }
            return a < b
        }
        var result: [NoteGroup] = keys.map { key in
            NoteGroup(id: "tag:\(key)", title: key, kind: .tag, notes: sorted(buckets[key] ?? [], by: order))
        }
        if !untagged.isEmpty {
            result.append(NoteGroup(id: "tag:__untagged", title: untaggedTitle, kind: .tag, notes: sorted(untagged, by: order)))
        }
        return result
    }

    private static func groupByMonth(_ notes: [Note], order: SortOrder, calendar: Calendar) -> [NoteGroup] {
        var buckets: [Int: [Note]] = [:]
        var undated: [Note] = []
        for note in notes {
            guard let date = NFDates.parse(note.updatedAt) else {
                undated.append(note)
                continue
            }
            let comps = calendar.dateComponents([.year, .month], from: date)
            let key = (comps.year ?? 0) * 100 + (comps.month ?? 0)
            buckets[key, default: []].append(note)
        }
        let keys: [Int] = buckets.keys.sorted(by: >)
        var result: [NoteGroup] = keys.map { key in
            NoteGroup(
                id: "month:\(key)",
                title: NFTime.monthTitle(year: key / 100, month: key % 100),
                kind: .month,
                notes: sorted(buckets[key] ?? [], by: order)
            )
        }
        if !undated.isEmpty {
            result.append(NoteGroup(id: "month:__none", title: noDateTitle, kind: .month, notes: sorted(undated, by: order)))
        }
        return result
    }

    /// Timeline rows; with `daySeparators` a "Pinned" / "Today" / "Yesterday" / "Mon, Dec 21" row is
    /// inserted whenever the day of the active sort date changes.
    static func timelineItems(_ notes: [Note], order: SortOrder, daySeparators: Bool, now: Date = Date(), calendar: Calendar = .current) -> [NoteTimelineItem] {
        var items: [NoteTimelineItem] = []
        var lastKey: String?
        for note in notes {
            if daySeparators {
                let key: String
                let title: String
                if note.isPinned {
                    key = "pinned"
                    title = "Pinned"
                } else if let date = sortDate(note, order: order) {
                    let comps = calendar.dateComponents([.year, .month, .day], from: date)
                    key = "day:\(comps.year ?? 0)-\(comps.month ?? 0)-\(comps.day ?? 0)"
                    title = NFTime.dayTitle(date, now: now)
                } else {
                    key = "nodate"
                    title = noDateTitle
                }
                if key != lastKey {
                    items.append(NoteTimelineItem(id: "sep:\(key):\(items.count)", kind: .separator(title)))
                    lastKey = key
                }
            }
            items.append(NoteTimelineItem(id: "note:\(note.id)", kind: .note(note)))
        }
        return items
    }

    /// Greedy masonry: each item goes to the currently shortest column.
    static func masonry<T>(_ items: [T], columns: Int, estimate: (T) -> Double) -> [[T]] {
        let count = max(1, columns)
        var result: [[T]] = Array(repeating: [], count: count)
        var heights: [Double] = Array(repeating: 0, count: count)
        for item in items {
            var target = 0
            for index in 0..<count where heights[index] < heights[target] {
                target = index
            }
            result[target].append(item)
            heights[target] += estimate(item)
        }
        return result
    }
}

enum NoteSyncRules {
    /// Server clocks and client stamps may differ slightly; only a clearly newer remote edit is a conflict.
    static let conflictTolerance: TimeInterval = 2

    static func isConflict(remoteUpdated: String?, baseUpdatedAt: String?) -> Bool {
        guard let remote = NFDates.parse(remoteUpdated), let base = NFDates.parse(baseUpdatedAt) else { return false }
        return remote.timeIntervalSince(base) > conflictTolerance
    }
}
