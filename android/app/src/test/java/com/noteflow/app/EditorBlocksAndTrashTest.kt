package com.noteflow.app

import com.noteflow.app.data.BulletItem
import com.noteflow.app.data.ChecklistItem
import com.noteflow.app.data.EditorBlocks
import com.noteflow.app.data.Note
import com.noteflow.app.data.NoteBlock
import com.noteflow.app.data.PocketBaseClient
import com.noteflow.app.data.QuickFilter
import com.noteflow.app.ui.NoteFlowUiState
import com.noteflow.app.ui.mergeNoteUpdate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorBlocksAndTrashTest {
    private var nextId = 0
    private fun makeText(content: String = ""): NoteBlock =
        NoteBlock(id = "t_${++nextId}", type = "text", content = content)

    private fun checklist(id: String = "chk") =
        NoteBlock(id = id, type = "checklist", items = listOf(ChecklistItem("i1", "", false)))

    private fun code(id: String = "code1") =
        NoteBlock(id = id, type = "code", code = "", language = "kotlin")

    private fun photo(id: String = "p1") =
        NoteBlock(id = id, type = "photo", url = "/api/files/note_photos/a/b.jpg")

    private fun file(id: String = "f1") =
        NoteBlock(id = id, type = "file", url = "/api/files/note_attachments/a/doc.pdf", filename = "doc.pdf")

    // region insertBlockAtCursor

    @Test
    fun insertIntoEmptyTextBlockReplacesItAndAddsTrailingText() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = ""))
        val chk = checklist("chk1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 0, chk, ::makeText)

        assertEquals(listOf("checklist", "text"), res.blocks.map { it.type })
        assertEquals("chk1", res.blocks[0].id)
        assertEquals("", res.blocks[1].content)
        assertEquals("chk1", res.focusTarget)
    }

    @Test
    fun insertPhotoIntoEmptyTextBlockReusesFollowingTextAndFocusesIt() {
        val blocks = listOf(
            NoteBlock(id = "t0", type = "text", content = ""),
            NoteBlock(id = "t_next", type = "text", content = "Already below")
        )
        val p = photo("p1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 0, p, ::makeText)

        assertEquals(listOf("p1", "t_next"), res.blocks.map { it.id })
        assertEquals("t_next", res.focusTarget)
    }

    @Test
    fun insertAtStartOfTextInsertsBeforeAndStripsSingleLeadingNewline() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "\nHello world"))
        val c = code("c1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 0, c, ::makeText)

        assertEquals(listOf("c1", "t0"), res.blocks.map { it.id })
        assertEquals("Hello world", res.blocks[1].content)
        assertEquals("c1", res.focusTarget)
    }

    @Test
    fun insertAtEndOfTextInsertsAfterAndAppendsTrailingText() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "First paragraph\n"))
        val p = photo("p1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 16, p, ::makeText)

        assertEquals(listOf("text", "photo", "text"), res.blocks.map { it.type })
        assertEquals("First paragraph", res.blocks[0].content)
        assertEquals("p1", res.blocks[1].id)
        assertEquals("", res.blocks[2].content)
        assertEquals(res.blocks[2].id, res.focusTarget)
    }

    @Test
    fun insertInMiddleOfTextSplitsCleanlyAroundElement() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Paragraph one\n\nParagraph two"))
        val chk = checklist("chk1")
        // Cursor right between the two newlines (after "Paragraph one\n")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 14, chk, ::makeText)

        assertEquals(listOf("text", "checklist", "text"), res.blocks.map { it.type })
        assertEquals("Paragraph one", res.blocks[0].content)
        assertEquals("chk1", res.blocks[1].id)
        assertEquals("Paragraph two", res.blocks[2].content)
        assertEquals("chk1", res.focusTarget)
    }

    @Test
    fun insertPhotoInMiddleSplitsTextAndFocusesTrailingHalf() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Hello world"))
        val f = file("f1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "t0", 5, f, ::makeText)

        assertEquals(listOf("text", "file", "text"), res.blocks.map { it.type })
        assertEquals("Hello", res.blocks[0].content)
        assertEquals(" world", res.blocks[2].content)
        assertEquals(res.blocks[2].id, res.focusTarget)
    }

    @Test
    fun insertAfterNonTextBlockPlacesImmediatelyAfterAndAppendsTrailingIfLast() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Intro"), checklist("chk1"))
        val c = code("c1")
        val res = EditorBlocks.insertBlockAtCursor(blocks, "chk1", null, c, ::makeText)

        assertEquals(listOf("text", "checklist", "code", "text"), res.blocks.map { it.type })
        assertEquals("c1", res.blocks[2].id)
        assertEquals("c1", res.focusTarget)
    }

    @Test
    fun insertWithNoFocusReplacesTrailingEmptyTextOrAppends() {
        val emptyTail = listOf(photo("p1"), NoteBlock(id = "t_empty", type = "text", content = ""))
        val res1 = EditorBlocks.insertBlockAtCursor(emptyTail, null, null, checklist("chk1"), ::makeText)
        assertEquals(listOf("photo", "checklist", "text"), res1.blocks.map { it.type })

        val nonEmptyTail = listOf(NoteBlock(id = "t1", type = "text", content = "Keep me"))
        val res2 = EditorBlocks.insertBlockAtCursor(nonEmptyTail, null, null, code("c1"), ::makeText)
        assertEquals(listOf("text", "code", "text"), res2.blocks.map { it.type })
        assertEquals("Keep me", res2.blocks[0].content)
    }

    @Test
    fun insertClampsOutOfRangeCursorOffsets() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Hello"))
        val before = EditorBlocks.insertBlockAtCursor(blocks, "t0", -10, code("c1"), ::makeText)
        assertEquals(listOf("code", "text"), before.blocks.map { it.type })

        val after = EditorBlocks.insertBlockAtCursor(blocks, "t0", 999, code("c2"), ::makeText)
        assertEquals(listOf("text", "code", "text"), after.blocks.map { it.type })
    }

    // endregion

    // region ensureTextBetween

    @Test
    fun ensureTextBetweenInsertsBeforeFirstAndBetweenPhotosIdempotently() {
        val blocks = listOf(photo("p1"), photo("p2"))

        val beforeFirst = EditorBlocks.ensureTextBetween(blocks, -1) { makeText() }
        assertEquals(listOf("text", "photo", "photo"), beforeFirst.blocks.map { it.type })
        assertEquals(beforeFirst.blocks[0].id, beforeFirst.textBlockId)

        val repeatBefore = EditorBlocks.ensureTextBetween(beforeFirst.blocks, -1) { makeText() }
        assertEquals(beforeFirst.blocks, repeatBefore.blocks)
        assertEquals(beforeFirst.textBlockId, repeatBefore.textBlockId)

        val betweenPhotos = EditorBlocks.ensureTextBetween(blocks, 0) { makeText() }
        assertEquals(listOf("photo", "text", "photo"), betweenPhotos.blocks.map { it.type })
        assertEquals(betweenPhotos.blocks[1].id, betweenPhotos.textBlockId)

        val repeatBetween = EditorBlocks.ensureTextBetween(betweenPhotos.blocks, 0) { makeText() }
        assertEquals(betweenPhotos.blocks, repeatBetween.blocks)
        assertEquals(betweenPhotos.textBlockId, repeatBetween.textBlockId)

        val trailing = EditorBlocks.ensureTextBetween(blocks, 1) { makeText() }
        assertEquals(listOf("photo", "photo", "text"), trailing.blocks.map { it.type })
    }

    // endregion

    // region applyMarkdownAtCursor

    @Test
    fun applyMarkdownWrapsSelectionAndPlacesCursorAfterSuffix() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Hello world"))
        val res = EditorBlocks.applyMarkdownAtCursor(blocks, "t0", 6, 11, "**", "**", ::makeText)

        assertEquals("t0", res.targetBlockId)
        assertEquals("Hello **world**", res.blocks[0].content)
        assertEquals(15, res.newCursorOffset)
    }

    @Test
    fun applyMarkdownAtCollapsedCursorPlacesCursorInsideDelimiters() {
        val blocks = listOf(NoteBlock(id = "t0", type = "text", content = "Hello world"))
        val res = EditorBlocks.applyMarkdownAtCursor(blocks, "t0", 5, 5, "*", "*", ::makeText)

        assertEquals("Hello** world", res.blocks[0].content)
        assertEquals(6, res.newCursorOffset)
    }

    @Test
    fun applyMarkdownCreatesTextBlockWhenNoteHasNone() {
        val blocks = listOf(photo("p1"))
        val res = EditorBlocks.applyMarkdownAtCursor(blocks, null, null, null, "## ", "", ::makeText)

        assertEquals(2, res.blocks.size)
        assertEquals("## ", res.blocks[1].content)
        assertEquals(3, res.newCursorOffset)
    }

    // endregion

    // region blockNeedsRemoveConfirmation

    @Test
    fun removeConfirmationRequiredOnlyForMediaAndNonEmptyBlocks() {
        assertTrue(EditorBlocks.blockNeedsRemoveConfirmation(photo()))
        assertTrue(EditorBlocks.blockNeedsRemoveConfirmation(file()))
        assertFalse(EditorBlocks.blockNeedsRemoveConfirmation(checklist()))
        assertTrue(EditorBlocks.blockNeedsRemoveConfirmation(NoteBlock("c", "checklist", items = listOf(ChecklistItem("1", "Buy milk", false)))))
        assertFalse(EditorBlocks.blockNeedsRemoveConfirmation(NoteBlock("b", "bullet", bulletItems = listOf(BulletItem("1", "   ")))))
        assertTrue(EditorBlocks.blockNeedsRemoveConfirmation(NoteBlock("b", "bullet", bulletItems = listOf(BulletItem("1", "Point")))))
        assertFalse(EditorBlocks.blockNeedsRemoveConfirmation(code()))
        assertTrue(EditorBlocks.blockNeedsRemoveConfirmation(NoteBlock("c", "code", code = "val x = 1")))
        assertFalse(EditorBlocks.blockNeedsRemoveConfirmation(NoteBlock("t", "text", content = "Hello")))
    }

    // endregion

    // region Trash filtering & stale-update protection

    @Test
    fun trashShowsAllTrashedNotesIgnoringActiveFolderAndTagFilters() {
        val active = Note(id = "n1", userId = "u1", title = "Active", sectionId = "sec-a", tags = listOf("work"))
        val trashedOtherFolder = Note(
            id = "n2",
            userId = "u1",
            title = "Just Deleted",
            sectionId = "sec-b",
            tags = listOf("personal"),
            deletedAt = "2026-12-23T10:00:00Z"
        )
        val trashedUnfiled = Note(
            id = "n3",
            userId = "u1",
            title = "Old Trash",
            sectionId = null,
            tags = emptyList(),
            deletedAt = "2026-12-22T10:00:00Z"
        )

        val state = NoteFlowUiState(
            notes = listOf(active, trashedOtherFolder, trashedUnfiled),
            quickFilter = QuickFilter.TRASH,
            activeSectionId = "sec-a",
            activeTag = "work"
        )

        assertEquals(listOf("n1"), state.activeNotes.map { it.id })
        assertEquals(setOf("n2", "n3"), state.trashedNotes.map { it.id }.toSet())
        assertEquals(setOf("n2", "n3"), state.filteredNotes.map { it.id }.toSet())

        val searched = state.copy(searchQuery = "Just Deleted")
        assertEquals(listOf("n2"), searched.filteredNotes.map { it.id })
    }

    @Test
    fun staleUpdateAfterTrashNeverClearsDeletedAtOnlyRestoreDoes() {
        val trashed = Note(
            id = "n1",
            userId = "u1",
            title = "Draft",
            deletedAt = "2026-12-23T12:00:00Z",
            createdAt = "2026-12-20T00:00:00Z"
        )
        val staleEditorUpdate = trashed.copy(title = "Draft edited late", deletedAt = null)

        val merged = mergeNoteUpdate(
            existing = trashed,
            updated = staleEditorUpdate,
            allowClearDeletedAt = false,
            nowIso = "2026-12-23T12:00:01Z"
        )
        assertEquals("2026-12-23T12:00:00Z", merged.deletedAt)
        assertEquals("Draft edited late", merged.title)

        val restored = mergeNoteUpdate(
            existing = trashed,
            updated = trashed.copy(deletedAt = null),
            allowClearDeletedAt = true,
            nowIso = "2026-12-23T12:05:00Z"
        )
        assertNull(restored.deletedAt)
    }

    @Test
    fun noteToCreateJsonIncludesDeletedAtWhenTrashed() {
        val client = PocketBaseClient({ "http://127.0.0.1:8090" }, { null })
        val trashedNote = Note(id = "n1", userId = "u1", title = "Trashed offline", deletedAt = "2026-12-23T12:00:00Z")
        val parsedTrashed = Json.parseToJsonElement(client.noteToCreateJson(trashedNote)).jsonObject
        assertEquals("2026-12-23T12:00:00Z", parsedTrashed["deleted_at"]?.jsonPrimitive?.contentOrNull)

        val activeNote = Note(id = "n2", userId = "u1", title = "Active", deletedAt = null)
        val parsedActive = Json.parseToJsonElement(client.noteToCreateJson(activeNote)).jsonObject
        assertFalse(parsedActive.containsKey("deleted_at"))
    }

    // endregion
}
