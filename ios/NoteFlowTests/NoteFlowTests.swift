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

    // MARK: Photo viewer

    func testViewerPhotosKeepBlockOrderAndSkipBlankUrls() {
        let client = PocketBaseClient(baseURL: "http://127.0.0.1:8090/", token: nil)
        let blocks: [NoteBlock] = [
            NoteBlock(id: "t", type: "text", content: "intro"),
            NoteBlock(id: "p1", type: "photo", url: "/api/files/note_photos/r1/a.png", storagePath: "r1", caption: " Harbour "),
            NoteBlock(id: "p2", type: "photo", url: "   ", caption: "missing"),
            NoteBlock(id: "f", type: "file", url: "/api/files/note_attachments/f1/doc.pdf"),
            NoteBlock(id: "p3", type: "photo", url: "https://cdn.example.com/b.jpg"),
            NoteBlock(id: "p4", type: "photo", url: nil),
        ]
        let photos = NFPhotoViewerModel.photos(in: blocks, resolve: client.resolveFileURL)
        XCTAssertEqual(photos.map(\.id), ["p1", "p3"])
        XCTAssertEqual(photos[0].url.absoluteString, "http://127.0.0.1:8090/api/files/note_photos/r1/a.png")
        XCTAssertEqual(photos[0].caption, "Harbour")
        XCTAssertEqual(photos[1].url.absoluteString, "https://cdn.example.com/b.jpg")
        XCTAssertEqual(photos[1].caption, "")
        XCTAssertEqual(NFPhotoViewerModel.index(of: "p3", in: photos), 1)
        XCTAssertEqual(NFPhotoViewerModel.index(of: "gone", in: photos), 0)
        XCTAssertEqual(NFPhotoViewerModel.counterText(index: 1, count: 4), "2 / 4")
        XCTAssertNil(NFPhotoViewerModel.counterText(index: 0, count: 1))
        XCTAssertEqual(NFPhotoViewerModel.neighbours(of: 0, count: 3), [1])
        XCTAssertEqual(NFPhotoViewerModel.neighbours(of: 1, count: 3), [0, 2])
    }

    func testZoomClampingKeepsImageEdgesOnScreen() {
        XCTAssertEqual(NFZoomMath.clampScale(0.5), 1)
        XCTAssertEqual(NFZoomMath.clampScale(2.2), 2.2, accuracy: 0.0001)
        XCTAssertEqual(NFZoomMath.clampScale(9), 4)

        let container = CGSize(width: 400, height: 800)
        let fitted = NFZoomMath.fittedSize(image: CGSize(width: 1200, height: 800), in: container)
        XCTAssertEqual(fitted.width, 400, accuracy: 0.001)
        XCTAssertEqual(fitted.height, 266.667, accuracy: 0.001)

        // At 2× the landscape photo is still shorter than the screen: horizontal travel only.
        let twice = NFZoomMath.clampOffset(CGSize(width: 900, height: -300), scale: 2, container: container, content: fitted)
        XCTAssertEqual(twice.width, 200, accuracy: 0.001)
        XCTAssertEqual(twice.height, 0, accuracy: 0.001)
        let atRest = NFZoomMath.clampOffset(CGSize(width: 50, height: 50), scale: 1, container: container, content: fitted)
        XCTAssertEqual(atRest.width, 0, accuracy: 0.001)
        XCTAssertEqual(atRest.height, 0, accuracy: 0.001)
        let deep = NFZoomMath.clampOffset(CGSize(width: -2000, height: 2000), scale: 4, container: container, content: fitted)
        XCTAssertEqual(deep.width, -600, accuracy: 0.001)
        XCTAssertEqual(deep.height, 133.333, accuracy: 0.001)

        // Double-tap 100 pt right of centre keeps that point under the finger.
        let tap = NFZoomMath.doubleTapOffset(tap: CGPoint(x: 300, y: 400), container: container, content: fitted)
        XCTAssertEqual(tap.width, -150, accuracy: 0.001)
        XCTAssertEqual(tap.height, 0, accuracy: 0.001)
        let edgeTap = NFZoomMath.doubleTapOffset(tap: CGPoint(x: 0, y: 400), container: container, content: fitted)
        XCTAssertEqual(edgeTap.width, 300, accuracy: 0.001)

        // Pinch anchor stays fixed: q·s + o is unchanged for the pinched point.
        let anchor = CGPoint(x: 50, y: -20)
        let base = CGSize(width: 10, height: 5)
        let next = NFZoomMath.anchoredOffset(anchor: anchor, base: base, from: 2, to: 3)
        let q = CGPoint(x: (anchor.x - base.width) / 2, y: (anchor.y - base.height) / 2)
        XCTAssertEqual(q.x * 3 + next.width, anchor.x, accuracy: 0.001)
        XCTAssertEqual(q.y * 3 + next.height, anchor.y, accuracy: 0.001)
    }

    func testSwipeDownDismissCurve() {
        let rest = NFZoomMath.dismissMetrics(offsetY: 0)
        XCTAssertEqual(rest.backdropAlpha, 1, accuracy: 0.0001)
        XCTAssertEqual(rest.contentScale, 1, accuracy: 0.0001)
        XCTAssertEqual(rest.chromeAlpha, 1, accuracy: 0.0001)
        let half = NFZoomMath.dismissMetrics(offsetY: 224)
        XCTAssertEqual(half.backdropAlpha, 0.61, accuracy: 0.0001)
        XCTAssertEqual(half.contentScale, 0.93, accuracy: 0.0001)
        XCTAssertEqual(half.chromeAlpha, 0, accuracy: 0.0001)
        let far = NFZoomMath.dismissMetrics(offsetY: 5000)
        XCTAssertEqual(far.backdropAlpha, 0.22, accuracy: 0.0001)
        XCTAssertEqual(far.contentScale, 0.86, accuracy: 0.0001)
        XCTAssertEqual(NFZoomMath.dismissMetrics(offsetY: -40).fraction, 0)
        XCTAssertTrue(NFZoomMath.shouldDismiss(offsetY: 121, velocityY: 0))
        XCTAssertFalse(NFZoomMath.shouldDismiss(offsetY: 80, velocityY: 100))
        XCTAssertTrue(NFZoomMath.shouldDismiss(offsetY: 40, velocityY: 1500))
        XCTAssertFalse(NFZoomMath.shouldDismiss(offsetY: 10, velocityY: 3000))
    }

    // MARK: Motion

    func testRevealStaggerMatchesPiks() {
        XCTAssertEqual(NFReveal.staggerIndex(forPosition: 0), 0)
        XCTAssertEqual(NFReveal.staggerIndex(forPosition: 7), 7)
        XCTAssertEqual(NFReveal.staggerIndex(forPosition: 14), 14)
        XCTAssertEqual(NFReveal.staggerIndex(forPosition: 15), 0)
        XCTAssertEqual(NFReveal.staggerIndex(forPosition: Int.max), 0)
        XCTAssertEqual(NFReveal.staggerDelay(0), 0)
        XCTAssertEqual(NFReveal.staggerDelay(1), 0.024, accuracy: 1e-9)
        XCTAssertEqual(NFReveal.staggerDelay(14), 0.336, accuracy: 1e-9)
        XCTAssertEqual(NFReveal.staggerDelay(15), 0)

        // Flat positions run across groups; collapsed groups contribute nothing.
        let positions = NFReveal.flatPositions([
            (id: "pinned", items: ["a", "b"]),
            (id: "collapsed", items: []),
            (id: "rest", items: ["c", "a"]),
        ])
        XCTAssertEqual(positions.count, 4)
        XCTAssertEqual(positions[NFReveal.positionKey(group: "pinned", item: "b")], 1)
        XCTAssertEqual(positions[NFReveal.positionKey(group: "rest", item: "c")], 2)
        XCTAssertEqual(positions[NFReveal.positionKey(group: "rest", item: "a")], 3)
    }

    func testRevealUsesFastVariantWhileScrollingOrForLateItems() {
        let activity = NFScrollActivity()
        let start = Date()
        XCTAssertFalse(activity.isFast(revealKey: "k1", now: start))
        XCTAssertFalse(activity.isFast(revealKey: "k1", now: start.addingTimeInterval(0.5)))
        XCTAssertTrue(activity.isFast(revealKey: "k1", now: start.addingTimeInterval(1.2)))
        // A new key (tab switch, layout change…) restarts the normal reveal.
        XCTAssertFalse(activity.isFast(revealKey: "k2", now: start.addingTimeInterval(1.3)))
        activity.isScrolling = true
        XCTAssertTrue(activity.isFast(revealKey: "k2", now: start.addingTimeInterval(1.3)))
    }

    func testTabContentSlidesInFromTappedSide() {
        XCTAssertEqual(NFMotion.tabSlideOffset(from: .notes, to: .settings), 24)
        XCTAssertEqual(NFMotion.tabSlideOffset(from: .tags, to: .folders), -24)
        XCTAssertEqual(NFMotion.tabSlideOffset(from: .locked, to: .locked), 0)
    }

    // MARK: EditorBlocks

    private func makeSeqTextBlock() -> (String) -> NoteBlock {
        var n = 0
        return { content in
            n += 1
            return NoteBlock(id: "new-text-\(n)", type: "text", content: content)
        }
    }

    func testInsertBlockAtCursorEmptyTextBlock() {
        let makeText = makeSeqTextBlock()
        let checklist = NoteBlock(id: "chk-1", type: "checklist", items: [ChecklistItem(id: "i1", text: "", checked: false)])
        let res = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "")],
            activeBlockId: "t1",
            cursorOffset: 0,
            newBlock: checklist,
            makeTextBlock: makeText
        )
        XCTAssertEqual(res.blocks.map(\.id), ["chk-1", "new-text-1"])
        XCTAssertEqual(res.blocks[1].type, "text")
        XCTAssertEqual(res.blocks[1].content, "")
        XCTAssertEqual(res.focusBlockId, "chk-1")

        // When followed by an existing text block, reuse it without duplicating.
        let photo = NoteBlock(id: "p1", type: "photo", url: "/a.jpg")
        let res2 = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: ""), NoteBlock(id: "t2", type: "text", content: "below")],
            activeBlockId: "t1",
            cursorOffset: 0,
            newBlock: photo,
            makeTextBlock: makeText
        )
        XCTAssertEqual(res2.blocks.map(\.id), ["p1", "t2"])
        XCTAssertEqual(res2.focusBlockId, "t2")
    }

    func testInsertBlockAtCursorStartMiddleEnd() {
        let makeText = makeSeqTextBlock()
        let bullet = NoteBlock(id: "bul-1", type: "bullet", bulletItems: [BulletItem(id: "b1", text: "")])

        // Start of text block -> insert before.
        let startRes = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "Hello world")],
            activeBlockId: "t1",
            cursorOffset: 0,
            newBlock: bullet,
            makeTextBlock: makeText
        )
        XCTAssertEqual(startRes.blocks.map(\.id), ["bul-1", "t1"])
        XCTAssertEqual(startRes.blocks[1].content, "Hello world")
        XCTAssertEqual(startRes.focusBlockId, "bul-1")

        // Middle of text block -> split text around newBlock and trim one newline on each side.
        let midText = "First paragraph\n\nSecond paragraph"
        let splitOffset = ("First paragraph\n" as NSString).length
        let code = NoteBlock(id: "code-1", type: "code", code: "", language: "swift")
        let midRes = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: midText)],
            activeBlockId: "t1",
            cursorOffset: splitOffset,
            newBlock: code,
            makeTextBlock: makeText
        )
        XCTAssertEqual(midRes.blocks.map(\.id), ["t1", "code-1", "new-text-1"])
        XCTAssertEqual(midRes.blocks[0].content, "First paragraph")
        XCTAssertEqual(midRes.blocks[2].content, "Second paragraph")
        XCTAssertEqual(midRes.focusBlockId, "code-1")

        // End of text block -> keep text, insert block after, append trailing text.
        let photo = NoteBlock(id: "photo-1", type: "photo", url: "/p.png")
        let endRes = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "Caption above")],
            activeBlockId: "t1",
            cursorOffset: 999,
            newBlock: photo,
            makeTextBlock: makeText
        )
        XCTAssertEqual(endRes.blocks.map(\.id), ["t1", "photo-1", "new-text-2"])
        XCTAssertEqual(endRes.blocks[0].content, "Caption above")
        XCTAssertEqual(endRes.focusBlockId, "new-text-2")
    }

    func testInsertBlockAfterNonTextAndWithNoFocus() {
        let makeText = makeSeqTextBlock()
        let code = NoteBlock(id: "c1", type: "code", code: "x", language: "swift")
        let bullet = NoteBlock(id: "b1", type: "bullet", bulletItems: [BulletItem(id: "bi1", text: "")])

        // Non-text block at end -> inserts after + trailing empty text.
        let afterEnd = EditorBlocks.insertBlockAtCursor(
            blocks: [code],
            activeBlockId: "c1",
            cursorOffset: 0,
            newBlock: bullet,
            makeTextBlock: makeText
        )
        XCTAssertEqual(afterEnd.blocks.map(\.id), ["c1", "b1", "new-text-1"])
        XCTAssertEqual(afterEnd.focusBlockId, "b1")

        // Non-text block followed by another block -> inserts directly after without extra text.
        let photo = NoteBlock(id: "p1", type: "photo", url: "/1.png")
        let afterMid = EditorBlocks.insertBlockAtCursor(
            blocks: [code, photo],
            activeBlockId: "c1",
            cursorOffset: 0,
            newBlock: bullet,
            makeTextBlock: makeText
        )
        XCTAssertEqual(afterMid.blocks.map(\.id), ["c1", "b1", "p1"])

        // No focus with empty trailing text block -> replaces empty text with [newBlock, emptyText].
        let file = NoteBlock(id: "f1", type: "file", url: "/a.pdf", filename: "a.pdf", size: 1024)
        let noFocus = EditorBlocks.insertBlockAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "Intro"), NoteBlock(id: "t2", type: "text", content: "  ")],
            activeBlockId: nil,
            cursorOffset: 0,
            newBlock: file,
            makeTextBlock: makeText
        )
        XCTAssertEqual(noFocus.blocks.map(\.id), ["t1", "f1", "new-text-2"])
        XCTAssertEqual(noFocus.focusBlockId, "new-text-2")
    }

    func testEnsureTextBetween() {
        let makeText = makeSeqTextBlock()
        let p1 = NoteBlock(id: "p1", type: "photo", url: "/1.png")
        let p2 = NoteBlock(id: "p2", type: "photo", url: "/2.png")

        // Insert before first block (afterIndex == -1).
        let beforeFirst = EditorBlocks.ensureTextBetween(blocks: [p1, p2], afterIndex: -1, makeTextBlock: makeText)
        XCTAssertEqual(beforeFirst.blocks.map(\.id), ["new-text-1", "p1", "p2"])
        XCTAssertEqual(beforeFirst.textBlockId, "new-text-1")

        // Idempotent when a text block is already at index 0.
        let beforeFirstAgain = EditorBlocks.ensureTextBetween(blocks: beforeFirst.blocks, afterIndex: -1, makeTextBlock: makeText)
        XCTAssertEqual(beforeFirstAgain.blocks, beforeFirst.blocks)
        XCTAssertEqual(beforeFirstAgain.textBlockId, "new-text-1")

        // Insert between two adjacent photos.
        let between = EditorBlocks.ensureTextBetween(blocks: [p1, p2], afterIndex: 0, makeTextBlock: makeText)
        XCTAssertEqual(between.blocks.map(\.id), ["p1", "new-text-2", "p2"])
        XCTAssertEqual(between.textBlockId, "new-text-2")

        // Idempotent when text already exists between them.
        let betweenAgain = EditorBlocks.ensureTextBetween(blocks: between.blocks, afterIndex: 0, makeTextBlock: makeText)
        XCTAssertEqual(betweenAgain.blocks, between.blocks)
        XCTAssertEqual(betweenAgain.textBlockId, "new-text-2")
    }

    func testApplyMarkdownAtCursor() {
        let makeText = makeSeqTextBlock()
        let block = NoteBlock(id: "t1", type: "text", content: "Hello world")

        // Wrap selected word with bold.
        let wrapped = EditorBlocks.applyMarkdownAtCursor(
            blocks: [block],
            activeBlockId: "t1",
            selectionStart: 6,
            selectionEnd: 11,
            prefix: "**",
            suffix: "**",
            makeTextBlock: makeText
        )
        XCTAssertEqual(wrapped.blocks[0].content, "Hello **world**")
        XCTAssertEqual(wrapped.targetBlockId, "t1")
        XCTAssertEqual(wrapped.newCursorOffset, 15)

        // Empty selection places cursor inside delimiters.
        let atCursor = EditorBlocks.applyMarkdownAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "Hi ")],
            activeBlockId: "t1",
            selectionStart: 3,
            selectionEnd: 3,
            prefix: "_",
            suffix: "_",
            makeTextBlock: makeText
        )
        XCTAssertEqual(atCursor.blocks[0].content, "Hi __")
        XCTAssertEqual(atCursor.newCursorOffset, 4)

        // Line prefix mid-line auto-prepends newline; at start of empty block does not.
        let headingMid = EditorBlocks.applyMarkdownAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "Intro")],
            activeBlockId: "t1",
            selectionStart: 5,
            selectionEnd: 5,
            prefix: "## ",
            makeTextBlock: makeText
        )
        XCTAssertEqual(headingMid.blocks[0].content, "Intro\n## ")
        XCTAssertEqual(headingMid.newCursorOffset, 9)

        let quoteEmpty = EditorBlocks.applyMarkdownAtCursor(
            blocks: [NoteBlock(id: "t1", type: "text", content: "")],
            activeBlockId: "t1",
            selectionStart: 0,
            selectionEnd: 0,
            prefix: "> ",
            makeTextBlock: makeText
        )
        XCTAssertEqual(quoteEmpty.blocks[0].content, "> ")
        XCTAssertEqual(quoteEmpty.newCursorOffset, 2)
    }

    func testExitListBlockAndRemovalConfirmationRules() {
        let makeText = makeSeqTextBlock()
        let checklist = NoteBlock(id: "chk", type: "checklist", items: [
            ChecklistItem(id: "i1", text: "Buy milk", checked: false),
            ChecklistItem(id: "i2", text: "   ", checked: false),
        ])
        let exited = EditorBlocks.exitListBlock(blocks: [checklist], blockId: "chk", emptyItemId: "i2", makeTextBlock: makeText)
        XCTAssertEqual(exited?.blocks.map(\.id), ["chk", "new-text-1"])
        XCTAssertEqual(exited?.blocks[0].items?.map(\.id), ["i1"])
        XCTAssertEqual(exited?.focusBlockId, "new-text-1")

        let emptyBullet = NoteBlock(id: "bul", type: "bullet", bulletItems: [BulletItem(id: "b1", text: "")])
        let exitedSingle = EditorBlocks.exitListBlock(blocks: [emptyBullet], blockId: "bul", emptyItemId: "b1", makeTextBlock: makeText)
        XCTAssertEqual(exitedSingle?.blocks.map(\.id), ["new-text-2"])
        XCTAssertEqual(exitedSingle?.focusBlockId, "new-text-2")

        XCTAssertTrue(EditorBlocks.blockNeedsRemovalConfirmation(NoteBlock(id: "p", type: "photo", url: "/x.jpg")))
        XCTAssertTrue(EditorBlocks.blockNeedsRemovalConfirmation(NoteBlock(id: "f", type: "file", filename: "spec.pdf")))
        XCTAssertTrue(EditorBlocks.blockNeedsRemovalConfirmation(checklist))
        XCTAssertFalse(EditorBlocks.blockNeedsRemovalConfirmation(emptyBullet))
        XCTAssertFalse(EditorBlocks.blockNeedsRemovalConfirmation(NoteBlock(id: "c", type: "code", code: "   \n")))
        XCTAssertTrue(EditorBlocks.blockNeedsRemovalConfirmation(NoteBlock(id: "c2", type: "code", code: "let a = 1")))
    }

    // MARK: Trash filtering & stale-update protection

    @MainActor
    func testTrashMovesNoteImmediatelyAndIgnoresFolderAndTagScopes() {
        let vm = NoteFlowViewModel()
        vm.api.setBaseURL("http://127.0.0.1:1")
        defer { vm.logout() }

        let workNote = makeNote("w1", title: "Work Plan", section: "sec-work", tags: ["work"], updated: "2026-12-23T10:00:00Z")
        let homeNote = makeNote("h1", title: "Grocery List", section: "sec-home", tags: ["errands"], updated: "2026-12-23T09:00:00Z")
        vm.notes = [workNote, homeNote]
        vm.activeSectionId = "sec-work"
        vm.activeTag = "work"

        // Trash the home note while scoped to Work/#work.
        vm.trashNote("h1")

        XCTAssertEqual(vm.activeNotes.map(\.id), ["w1"])
        XCTAssertEqual(vm.trashedNotes.map(\.id), ["h1"])

        vm.quickFilter = .trash
        XCTAssertEqual(vm.filteredNotes.map(\.id), ["h1"])

        // Search still filters inside Trash.
        vm.searchQuery = "grocery"
        XCTAssertEqual(vm.filteredNotes.map(\.id), ["h1"])
        vm.searchQuery = "nonexistent"
        XCTAssertTrue(vm.filteredNotes.isEmpty)
    }

    @MainActor
    func testStaleUpdateAfterTrashPreservesDeletedAtUntilRestore() {
        let vm = NoteFlowViewModel()
        vm.api.setBaseURL("http://127.0.0.1:1")
        defer { vm.logout() }

        let original = makeNote("n-stale", title: "Draft", updated: "2026-12-23T10:00:00Z")
        vm.notes = [original]

        vm.trashNote("n-stale")
        let deletedStamp = vm.notes.first(where: { $0.id == "n-stale" })?.deletedAt
        XCTAssertNotNil(deletedStamp)

        // Simulate a stale autosave with deletedAt == nil arriving after trashNote.
        var stale = original
        stale.title = "Draft edited late"
        stale.deletedAt = nil
        vm.updateNote(stale, debounce: false)

        let afterStale = vm.notes.first(where: { $0.id == "n-stale" })
        XCTAssertEqual(afterStale?.deletedAt, deletedStamp)
        XCTAssertEqual(vm.trashedNotes.map(\.id), ["n-stale"])
        XCTAssertTrue(vm.activeNotes.isEmpty)

        // Only restoreNote clears deletedAt.
        vm.restoreNote("n-stale")
        XCTAssertNil(vm.notes.first(where: { $0.id == "n-stale" })?.deletedAt)
        XCTAssertEqual(vm.activeNotes.map(\.id), ["n-stale"])
        XCTAssertTrue(vm.trashedNotes.isEmpty)
    }

    @MainActor
    func testEmptyTrashRemovesOnlyTrashedNotes() {
        let vm = NoteFlowViewModel()
        vm.api.setBaseURL("http://127.0.0.1:1")
        defer { vm.logout() }

        vm.notes = [
            makeNote("keep", title: "Keep", updated: "2026-12-23T10:00:00Z"),
            makeNote("del1", title: "Old 1", updated: "2026-12-23T09:00:00Z"),
            makeNote("del2", title: "Old 2", updated: "2026-12-23T08:00:00Z"),
        ]
        vm.trashNote("del1")
        vm.trashNote("del2")
        XCTAssertEqual(vm.trashedNotes.count, 2)

        vm.emptyTrash()
        XCTAssertTrue(vm.trashedNotes.isEmpty)
        XCTAssertEqual(vm.activeNotes.map(\.id), ["keep"])
    }

    func testNoteToCreateJSONIncludesDeletedAtOnlyWhenPresent() throws {
        let client = PocketBaseClient(baseURL: "http://127.0.0.1:8090", token: nil)
        var note = makeNote("c1", title: "Quick", updated: "2026-12-23T10:00:00Z")
        let activeJSON = client.noteToCreateJSON(note)
        let activeDict = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(activeJSON.utf8)) as? [String: Any])
        XCTAssertNil(activeDict["deleted_at"])

        note.deletedAt = "2026-12-23T10:05:00.000Z"
        let trashedJSON = client.noteToCreateJSON(note)
        let trashedDict = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(trashedJSON.utf8)) as? [String: Any])
        XCTAssertEqual(trashedDict["deleted_at"] as? String, "2026-12-23T10:05:00.000Z")
    }
}
