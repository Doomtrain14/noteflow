package com.noteflow.app

import com.noteflow.app.data.ChecklistItem
import com.noteflow.app.data.LocalStore
import com.noteflow.app.data.Note
import com.noteflow.app.data.NoteBlock
import com.noteflow.app.data.PinHasher
import org.junit.Assert.*
import org.junit.Test

class NoteFlowCoreTest {
    @Test
    fun pinHasherMatchesPocketBaseSaltedFormat() {
        val record = PinHasher.createPinRecord("2580", "usr_123")
        assertTrue(record.matches(Regex("^4:[0-9a-f]{64}$")))
        assertEquals(4, PinHasher.pinLength(record))
        assertTrue(PinHasher.verifyPin("2580", record, "usr_123"))
        assertFalse(PinHasher.verifyPin("0000", record, "usr_123"))
        assertFalse(PinHasher.verifyPin("2580", record, "usr_other"))
    }

    @Test
    fun noteSummaryAndChecklistProgressWorkAcrossBlocks() {
        val note = Note(
            id = "n1",
            userId = "u1",
            title = "Roadmap",
            blocks = listOf(
                NoteBlock(id = "b1", type = "text", content = "Glass tabs on all platforms"),
                NoteBlock(
                    id = "b2",
                    type = "checklist",
                    items = listOf(
                        ChecklistItem("c1", "Web", true),
                        ChecklistItem("c2", "Android", true),
                        ChecklistItem("c3", "iOS", false)
                    )
                )
            )
        )
        assertEquals(2 to 3, note.checklistProgress())
        assertTrue(note.plainTextSummary().contains("Glass tabs"))
        assertTrue(note.hasChecklists())
        assertFalse(note.hasAttachments())
    }

    @Test
    fun summaryStripsMarkdownLikeTheWebClient() {
        val note = Note(
            id = "n2",
            userId = "u1",
            title = "Release",
            blocks = listOf(NoteBlock(id = "b1", type = "text", content = "## Ship it\n> Polish **iOS** and [docs](https://x.y) with `code`\n- [x] done"))
        )
        assertEquals("Ship it Polish iOS and docs with code done", note.plainTextSummary())
    }

    @Test
    fun serverUrlNormalizationAddsSchemeAndStripsTrailingSlash() {
        assertEquals("https://notes.example.com", LocalStore.normalizeServerUrl("notes.example.com/"))
        assertEquals("http://10.0.0.2:8090", LocalStore.normalizeServerUrl("http://10.0.0.2:8090///"))
    }
}
