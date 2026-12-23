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
