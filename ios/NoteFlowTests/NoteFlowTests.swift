import XCTest
@testable import NoteFlow

final class NoteFlowTests: XCTestCase {
    func testPinHasherMatchesPocketBaseFormat() {
        let record = PinHasher.createPinRecord(pin: "2580", userId: "usr_123")
        XCTAssertTrue(record.hasPrefix("4:"))
        XCTAssertEqual(record.count, 66)
        XCTAssertEqual(PinHasher.pinLength(record: record), 4)
        XCTAssertTrue(PinHasher.verifyPin(pin: "2580", record: record, userId: "usr_123"))
        XCTAssertFalse(PinHasher.verifyPin(pin: "0000", record: record, userId: "usr_123"))
        XCTAssertFalse(PinHasher.verifyPin(pin: "2580", record: record, userId: "other"))
    }

    func testNoteBlocksCodableRoundTrip() throws {
        let blocks: [NoteBlock] = [
            NoteBlock(id: "1", type: "text", content: "# Hello"),
            NoteBlock(id: "2", type: "checklist", items: [ChecklistItem(id: "c1", text: "Ship iOS", checked: true)]),
            NoteBlock(id: "3", type: "bullet", bulletItems: [BulletItem(id: "b1", text: "Glass tabs")]),
            NoteBlock(id: "4", type: "code", code: "let x = 1", language: "swift"),
            NoteBlock(id: "5", type: "photo", url: "/api/files/note_photos/p1/a.jpg", storagePath: "p1", caption: "Desk"),
            NoteBlock(id: "6", type: "file", url: "/api/files/note_attachments/f1/doc.pdf", storagePath: "f1", filename: "doc.pdf", mimeType: "application/pdf", size: 2048),
        ]
        let data = try JSONEncoder().encode(blocks)
        let decoded = try JSONDecoder().decode([NoteBlock].self, from: data)
        XCTAssertEqual(decoded, blocks)
    }

    func testNoteSummaryAndChecklistProgress() {
        let note = Note(
            id: "n1",
            userId: "u1",
            title: "Plan",
            blocks: [
                NoteBlock(id: "1", type: "text", content: "Cross-platform parity"),
                NoteBlock(id: "2", type: "checklist", items: [
                    ChecklistItem(id: "a", text: "iOS", checked: true),
                    ChecklistItem(id: "b", text: "Android", checked: false),
                ]),
            ],
            tags: ["work"],
            color: "blue",
            isPinned: true,
            isLocked: false,
            sectionId: nil,
            shareToken: nil,
            shareCanEdit: false,
            deletedAt: nil,
            createdAt: "",
            updatedAt: ""
        )
        XCTAssertEqual(note.checklistProgress.done, 1)
        XCTAssertEqual(note.checklistProgress.total, 2)
        XCTAssertTrue(note.plainTextSummary.contains("Cross-platform parity"))
    }

    func testServerURLNormalization() {
        XCTAssertEqual(LocalStore.normalizeServerURL("notes.example.com/"), "https://notes.example.com")
        XCTAssertEqual(LocalStore.normalizeServerURL("http://192.168.1.5:8090///"), "http://192.168.1.5:8090")
    }

    // MARK: Timestamps

    func testParsesPocketBaseAndISOTimestamps() throws {
        let pocketBase = try XCTUnwrap(NFDates.parse("2026-12-23 07:13:34.381Z"))
        let iso = try XCTUnwrap(NFDates.parse("2026-12-23T07:13:34.381Z"))
        let noFraction = try XCTUnwrap(NFDates.parse("2026-12-23T07:13:34Z"))
        XCTAssertEqual(noFraction.timeIntervalSince1970, 1_798_010_014, accuracy: 0.0001)
        XCTAssertEqual(pocketBase.timeIntervalSince1970, iso.timeIntervalSince1970, accuracy: 0.0001)
        XCTAssertEqual(pocketBase.timeIntervalSince(noFraction), 0.381, accuracy: 0.0005)
        let offset = try XCTUnwrap(NFDates.parse("2026-12-23T15:13:34+08:00"))
        XCTAssertEqual(offset.timeIntervalSince1970, noFraction.timeIntervalSince1970, accuracy: 0.0001)
        XCTAssertNotNil(NFDates.parse("2026-12-23 07:13:34.381123Z"))
        XCTAssertNil(NFDates.parse(""))
        XCTAssertNil(NFDates.parse(nil))
        XCTAssertNil(NFDates.parse("yesterday"))
        XCTAssertNil(NFDates.parse("2026-13-01 00:00:00Z"))
        // As strings the space-separated value sorts before the "T" one; as dates it is later.
        let later = try XCTUnwrap(NFDates.parse("2026-12-23 07:13:35.000Z"))
        let earlier = try XCTUnwrap(NFDates.parse("2026-12-23T07:13:34.999Z"))
        XCTAssertGreaterThan(later, earlier)
    }

    func testRelativeLabels() throws {
        let calendar = Calendar.current
        let now = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 12, day: 23, hour: 12)))
        XCTAssertEqual(NFTime.relative(date: now.addingTimeInterval(-10), now: now), "Just now")
        XCTAssertEqual(NFTime.relative(date: now.addingTimeInterval(-50), now: now), "1m ago")
        XCTAssertEqual(NFTime.relative(date: now.addingTimeInterval(-5 * 60), now: now), "5m ago")
        XCTAssertEqual(NFTime.relative(date: now.addingTimeInterval(-3 * 3600), now: now), "3h ago")
        XCTAssertEqual(NFTime.relative(date: now.addingTimeInterval(-2 * 86_400), now: now), "2d ago")
        let sameYear = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 12, day: 3, hour: 16, minute: 20)))
        XCTAssertEqual(NFTime.relative(date: sameYear, now: now), "Dec 3")
        let lastYear = try XCTUnwrap(calendar.date(from: DateComponents(year: 2025, month: 12, day: 3, hour: 9)))
        XCTAssertEqual(NFTime.relative(date: lastYear, now: now), "Dec 3, 2025")
        XCTAssertEqual(NFTime.relative("", now: now), "")
        XCTAssertEqual(NFTime.relative("not a date", now: now), "")
        XCTAssertEqual(NFTime.timelineCaption(sameYear, now: now), "Dec 3 · 4:20 PM")
        XCTAssertEqual(NFTime.timelineCaption(now.addingTimeInterval(-3600), now: now), "Today · 11:00 AM")
        XCTAssertEqual(NFTime.dayTitle(now.addingTimeInterval(-86_400), now: now), "Yesterday")
        XCTAssertEqual(NFTime.monthTitle(year: 2026, month: 12), "December 2026")
    }

    func testConflictNeedsRemoteClearlyNewerThanBase() {
        XCTAssertFalse(NoteSyncRules.isConflict(remoteUpdated: "2026-12-23 07:13:35.500Z", baseUpdatedAt: "2026-12-23T07:13:34.000Z"))
        XCTAssertTrue(NoteSyncRules.isConflict(remoteUpdated: "2026-12-23 07:13:36.500Z", baseUpdatedAt: "2026-12-23T07:13:34.000Z"))
        XCTAssertFalse(NoteSyncRules.isConflict(remoteUpdated: "2026-12-23 07:13:40Z", baseUpdatedAt: nil))
        XCTAssertFalse(NoteSyncRules.isConflict(remoteUpdated: "", baseUpdatedAt: "2026-12-23T07:13:34Z"))
    }

    func testParsedNoteKeepsServerTimestamps() {
        let client = PocketBaseClient(baseURL: "http://127.0.0.1:8090", token: nil)
        let note = client.parseNote([
            "id": "n1",
            "user": "u1",
            "title": "Hello",
            "blocks": [] as [Any],
            "tags": ["a"],
            "created": "2026-12-20 01:00:00.000Z",
            "updated": "2026-12-23 07:13:34.381Z",
        ])
        XCTAssertEqual(note.updatedAt, "2026-12-23 07:13:34.381Z")
        XCTAssertEqual(note.syncedAt, "2026-12-23 07:13:34.381Z")
        XCTAssertNotNil(note.updatedDate)
        let stamp = PocketBaseClient.parseStamp(Data(#"{"id":"n1","created":"2026-12-20 01:00:00.000Z","updated":"2026-12-23 08:00:00.000Z"}"#.utf8))
        XCTAssertEqual(stamp, RecordStamp(id: "n1", created: "2026-12-20 01:00:00.000Z", updated: "2026-12-23 08:00:00.000Z"))
    }

    // MARK: Grouping & sorting

    private func makeNote(
        _ id: String,
        title: String,
        section: String? = nil,
        tags: [String] = [],
        updated: String,
        created: String = "2026-01-01T00:00:00Z",
        pinned: Bool = false
    ) -> Note {
        Note(
            id: id,
            userId: "u1",
            title: title,
            blocks: [],
            tags: tags,
            color: "default",
            isPinned: pinned,
            isLocked: false,
            sectionId: section,
            shareToken: nil,
            shareCanEdit: false,
            deletedAt: nil,
            createdAt: created,
            updatedAt: updated
        )
    }

    private var sampleSections: [NoteSection] {
        [
            NoteSection(id: "s-work", name: "work", userId: "u1", createdAt: ""),
            NoteSection(id: "s-home", name: "Home", userId: "u1", createdAt: ""),
        ]
    }

    private var sampleNotes: [Note] {
        [
            makeNote("a", title: "Alpha", section: "s-work", tags: ["release", "Mobile"], updated: "2026-12-20 10:00:00.000Z"),
            makeNote("b", title: "Bravo", section: "s-home", tags: ["errands"], updated: "2026-12-22T09:00:00Z"),
            makeNote("c", title: "Charlie", section: nil, tags: [], updated: "2026-11-02 08:00:00Z"),
            makeNote("d", title: "Delta", section: "s-work", tags: ["mobile"], updated: "2026-12-23T07:13:34.381Z", pinned: false),
            makeNote("e", title: "Echo", section: "gone", tags: ["release"], updated: "", pinned: true),
            makeNote("f", title: "foxtrot", section: "s-home", tags: [], updated: "2026-09-15 12:00:00Z"),
        ]
    }

    func testSortingUsesParsedDatesAndPinsFirst() {
        let byUpdated = NoteOrganizer.sorted(sampleNotes, by: .updatedAt).map(\.id)
        // Pinned first even without a date, then newest parsed date; missing dates are oldest.
        XCTAssertEqual(byUpdated, ["e", "d", "b", "a", "c", "f"])
        let byTitle = NoteOrganizer.sorted(sampleNotes, by: .title).map(\.id)
        XCTAssertEqual(byTitle, ["e", "a", "b", "c", "d", "f"])
    }

    func testGroupingByFolderIsAlphabeticalWithUnfiledLast() {
        let groups = NoteOrganizer.group(sampleNotes, by: .folder, sort: .updatedAt, sections: sampleSections)
        XCTAssertEqual(groups.map(\.title), ["Home", "work", "Unfiled"])
        XCTAssertEqual(groups[0].notes.map(\.id), ["b", "f"])
        XCTAssertEqual(groups[1].notes.map(\.id), ["d", "a"])
        // Notes without a folder or pointing at a deleted one are unfiled; pinned stays on top.
        XCTAssertEqual(groups[2].notes.map(\.id), ["e", "c"])
    }

    func testGroupingByTagListsNoteUnderEveryTag() {
        let groups = NoteOrganizer.group(sampleNotes, by: .tag, sort: .updatedAt, sections: sampleSections)
        XCTAssertEqual(groups.map(\.title), ["errands", "Mobile", "mobile", "release", "Untagged"])
        XCTAssertEqual(groups.first { $0.title == "release" }?.notes.map(\.id), ["e", "a"])
        XCTAssertEqual(groups.last?.notes.map(\.id), ["c", "f"])
        XCTAssertEqual(groups.reduce(0) { $0 + $1.notes.count }, 7)
    }

    func testGroupingByMonthNewestFirstWithNoDateLast() {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0) ?? .current
        let groups = NoteOrganizer.group(sampleNotes, by: .month, sort: .updatedAt, sections: sampleSections, calendar: utc)
        XCTAssertEqual(groups.map(\.title), ["December 2026", "November 2026", "September 2026", "No date"])
        XCTAssertEqual(groups[0].notes.map(\.id), ["d", "b", "a"])
        XCTAssertEqual(groups[3].notes.map(\.id), ["e"])
    }

    func testNoGroupingAndTimelineSeparators() throws {
        let groups = NoteOrganizer.group(sampleNotes, by: .none, sort: .updatedAt, sections: sampleSections)
        XCTAssertEqual(groups.count, 1)
        XCTAssertEqual(groups[0].notes.count, sampleNotes.count)

        let now = try XCTUnwrap(NFDates.parse("2026-12-23T12:00:00Z"))
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0) ?? .current
        let items = NoteOrganizer.timelineItems(groups[0].notes, order: .updatedAt, daySeparators: true, now: now, calendar: utc)
        let separators: [String] = items.compactMap { item in
            if case .separator(let title) = item.kind { return title }
            return nil
        }
        XCTAssertEqual(separators.first, "Pinned")
        XCTAssertEqual(separators.count, 6)
        XCTAssertEqual(items.count, sampleNotes.count + separators.count)
    }

    func testMasonryBalancesColumns() {
        let columns = NoteOrganizer.masonry([100.0, 40, 40, 40, 100], columns: 2) { $0 }
        XCTAssertEqual(columns.count, 2)
        XCTAssertEqual(columns[0], [100.0, 100])
        XCTAssertEqual(columns[1], [40.0, 40, 40])
    }

    // MARK: Server mode

    func testLegacyServerURLMigration() {
        XCTAssertEqual(LocalStore.migrateLegacyServer(nil).mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer("").mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer("/").mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer("https://notes.doomtrain.org").mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer("https://notes.doomtrain.org/").mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer("https://noteflow.doomtrain.org").mode, .cloud)
        XCTAssertEqual(LocalStore.migrateLegacyServer(" HTTPS://Noteflow.Doomtrain.org ").mode, .cloud)

        let custom = LocalStore.migrateLegacyServer("http://127.0.0.1:8090/")
        XCTAssertEqual(custom.mode, .custom)
        XCTAssertEqual(custom.customURL, "http://127.0.0.1:8090")
        let bare = LocalStore.migrateLegacyServer("notes.example.com")
        XCTAssertEqual(bare.mode, .custom)
        XCTAssertEqual(bare.customURL, "https://notes.example.com")
    }

    func testServerDisplayNameNeverShowsCloudURL() {
        XCTAssertEqual(LocalStore.serverDisplayName(mode: .cloud, customURL: ""), "NoteFlow Cloud")
        XCTAssertEqual(LocalStore.serverDisplayName(mode: .custom, customURL: "https://notes.doomtrain.org"), "NoteFlow Cloud")
        XCTAssertEqual(LocalStore.serverDisplayName(mode: .custom, customURL: "https://noteflow.example.com/"), "noteflow.example.com")
        XCTAssertEqual(LocalStore.serverDisplayName(mode: .custom, customURL: "http://127.0.0.1:8090"), "127.0.0.1:8090")
        XCTAssertEqual(LocalStore.effectiveServerURL(mode: .custom, customURL: ""), LocalStore.defaultServerURL)
        XCTAssertEqual(LocalStore.effectiveServerURL(mode: .custom, customURL: "noteflow.example.com"), "https://noteflow.example.com")
    }

    func testOnlyConnectivityErrorsCountAsOffline() {
        XCTAssertTrue(NetworkFailure.isCancellation(URLError(.cancelled)))
        XCTAssertTrue(NetworkFailure.isCancellation(CancellationError()))
        XCTAssertFalse(NetworkFailure.isConnectivity(URLError(.cancelled)))
        XCTAssertTrue(NetworkFailure.isConnectivity(URLError(.notConnectedToInternet)))
        XCTAssertTrue(NetworkFailure.isConnectivity(URLError(.timedOut)))
        XCTAssertTrue(NetworkFailure.isConnectivity(URLError(.cannotConnectToHost)))
        XCTAssertFalse(NetworkFailure.isConnectivity(APIError(statusCode: 500, message: "boom")))
        XCTAssertFalse(NetworkFailure.isConnectivity(URLError(.badServerResponse)))
    }

    func testSummaryStripsMarkdownLikeTheWebClient() {
        let note = Note(
            id: "n2",
            userId: "u1",
            title: "Release",
            blocks: [NoteBlock(id: "1", type: "text", content: "## Ship it\n> Polish **iOS** and [docs](https://x.y) with `code`\n- [x] done")],
            tags: [],
            color: "default",
            isPinned: false,
            isLocked: false,
            sectionId: nil,
            shareToken: nil,
            shareCanEdit: false,
            deletedAt: nil,
            createdAt: "",
            updatedAt: ""
        )
        XCTAssertEqual(note.plainTextSummary, "Ship it Polish iOS and docs with code done")
    }
}
