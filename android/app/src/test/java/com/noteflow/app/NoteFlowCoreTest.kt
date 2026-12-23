package com.noteflow.app

import com.noteflow.app.data.ApiException
import com.noteflow.app.data.ChecklistItem
import com.noteflow.app.data.FailureKind
import com.noteflow.app.data.KeyedDebouncer
import com.noteflow.app.data.LocalStore
import com.noteflow.app.data.Note
import com.noteflow.app.data.NoteBlock
import com.noteflow.app.data.NoteGrouping
import com.noteflow.app.data.NoteOrganizer
import com.noteflow.app.data.PbTime
import com.noteflow.app.data.PinHasher
import com.noteflow.app.data.Section
import com.noteflow.app.data.ServerConfig
import com.noteflow.app.data.ServerMode
import com.noteflow.app.data.SortOrder
import com.noteflow.app.data.SyncFailures
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException

@OptIn(ExperimentalCoroutinesApi::class)
class NoteFlowCoreTest {
    @Test
    fun cloudServerUrlIsBakedIntoTheBuild() {
        val url = BuildConfig.NOTEFLOW_SERVER_URL
        assertTrue("NoteFlow Cloud URL must be an absolute https URL, was '$url'", url.startsWith("https://") && url.length > "https://".length)
    }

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

    // region Timestamps

    @Test
    fun parsesPocketBaseAndIsoTimestamps() {
        val expected = Instant.parse("2026-12-23T07:13:34.381Z")
        assertEquals(expected, PbTime.parse("2026-12-23 07:13:34.381Z"))
        assertEquals(expected, PbTime.parse("2026-12-23T07:13:34.381Z"))
        assertEquals(expected, PbTime.parse("2026-12-23T15:13:34.381+08:00"))
        assertEquals(Instant.parse("2026-12-23T07:13:34Z"), PbTime.parse("2026-12-23 07:13:34Z"))
        assertEquals(Instant.parse("2026-12-23T07:13:34Z"), PbTime.parse("2026-12-23T07:13:34"))
        assertEquals(Instant.parse("2026-12-23T07:13:34.123456Z"), PbTime.parse("2026-12-23T07:13:34.123456Z"))
        assertNull(PbTime.parse(""))
        assertNull(PbTime.parse(null))
        assertNull(PbTime.parse("yesterday"))
    }

    @Test
    fun timestampsCompareAsDatesNotStrings() {
        // As strings, "2026-12-23 09:00:00.000Z" < "2026-12-23T08:00:00Z" because ' ' < 'T'.
        assertTrue(PbTime.isRemoteNewer("2026-12-23 09:00:00.000Z", "2026-12-23T08:00:00Z"))
        assertFalse(PbTime.isRemoteNewer("2026-12-23T08:00:00Z", "2026-12-23 09:00:00.000Z"))
    }

    @Test
    fun conflictDetectionAllowsTwoSecondsOfTolerance() {
        val base = "2026-12-23 07:00:00.000Z"
        assertFalse(PbTime.isRemoteNewer("2026-12-23 07:00:01.500Z", base))
        assertFalse(PbTime.isRemoteNewer("2026-12-23 07:00:02.000Z", base))
        assertTrue(PbTime.isRemoteNewer("2026-12-23 07:00:02.001Z", base))
        assertFalse(PbTime.isRemoteNewer("2026-12-23 07:00:30.000Z", null))
        assertFalse(PbTime.isRemoteNewer(null, base))
    }

    @Test
    fun relativeLabelsMatchTheSpec() {
        val now = Instant.parse("2026-12-23T12:00:00Z")
        val utc = ZoneOffset.UTC
        assertEquals("Just now", PbTime.relativeLabel("2026-12-23 11:59:20.000Z", now, utc))
        assertEquals("1m ago", PbTime.relativeLabel("2026-12-23 11:59:10.000Z", now, utc))
        assertEquals("5m ago", PbTime.relativeLabel("2026-12-23 11:55:00.000Z", now, utc))
        assertEquals("3h ago", PbTime.relativeLabel("2026-12-23 09:00:00.000Z", now, utc))
        assertEquals("2d ago", PbTime.relativeLabel("2026-12-21 12:00:00.000Z", now, utc))
        assertEquals("Dec 3", PbTime.relativeLabel("2026-12-03 16:20:00.000Z", now, utc))
        assertEquals("Dec 3, 2025", PbTime.relativeLabel("2025-12-03 16:20:00.000Z", now, utc))
        assertNull(PbTime.relativeLabel("", now, utc))
        assertNull(PbTime.relativeLabel("not a date", now, utc))
    }

    @Test
    fun timelineCaptionsUseTodayYesterdayAndDates() {
        val now = Instant.parse("2026-12-23T20:00:00Z")
        val utc = ZoneOffset.UTC
        assertEquals("Today · 2:14 PM", PbTime.timelineCaption("2026-12-23 14:14:00.000Z", now, utc))
        assertEquals("Yesterday · 9:03 AM", PbTime.timelineCaption("2026-12-22 09:03:00.000Z", now, utc))
        assertEquals("Dec 3 · 4:20 PM", PbTime.timelineCaption("2026-12-03 16:20:00.000Z", now, utc))
        assertEquals("Dec 3, 2025 · 4:20 PM", PbTime.timelineCaption("2025-12-03 16:20:00.000Z", now, utc))
    }

    // endregion

    // region Sorting & grouping

    private fun note(
        id: String,
        title: String = id,
        updated: String = "",
        created: String = "",
        tags: List<String> = emptyList(),
        section: String? = null,
        pinned: Boolean = false
    ) = Note(id = id, userId = "u1", title = title, tags = tags, sectionId = section, isPinned = pinned, createdAt = created, updatedAt = updated)

    @Test
    fun sortingPutsPinnedFirstAndMissingDatesLast() {
        val notes = listOf(
            note("a", updated = "2026-12-01 10:00:00.000Z"),
            note("b", updated = ""),
            note("c", updated = "2026-12-20T10:00:00Z"),
            note("d", updated = "2026-11-01 10:00:00.000Z", pinned = true)
        )
        assertEquals(listOf("d", "c", "a", "b"), NoteOrganizer.sortNotes(notes, SortOrder.UPDATED_AT).map { it.id })
        val byTitle = listOf(note("1", title = "beta"), note("2", title = "Alpha"), note("3", title = ""))
        assertEquals(listOf("2", "1", "3"), NoteOrganizer.sortNotes(byTitle, SortOrder.TITLE).map { it.id })
    }

    @Test
    fun groupsByFolderAlphabeticallyWithUnfiledLast() {
        val sections = listOf(Section("s-work", "work", "u1"), Section("s-home", "Home", "u1"))
        val notes = listOf(
            note("n1", section = "s-work", updated = "2026-12-01 10:00:00.000Z"),
            note("n2", section = null),
            note("n3", section = "s-home"),
            note("n4", section = "s-gone"),
            note("n5", section = "s-work", updated = "2026-12-05 10:00:00.000Z")
        )
        val groups = NoteOrganizer.group(notes, NoteGrouping.FOLDER, SortOrder.UPDATED_AT, sections)
        assertEquals(listOf("Home", "work", NoteOrganizer.UNFILED), groups.map { it.title })
        assertEquals(listOf("n5", "n1"), groups[1].notes.map { it.id })
        assertEquals(setOf("n2", "n4"), groups[2].notes.map { it.id }.toSet())
    }

    @Test
    fun groupsByTagWithNotesUnderEveryTagAndUntaggedLast() {
        val notes = listOf(
            note("n1", tags = listOf("work", "Design")),
            note("n2", tags = listOf("design")),
            note("n3"),
            note("n4", tags = listOf("Work"), pinned = true)
        )
        val groups = NoteOrganizer.group(notes, NoteGrouping.TAG, SortOrder.TITLE, emptyList())
        assertEquals(listOf("design", "Design", "work", "Work", NoteOrganizer.UNTAGGED).map { it.lowercase() }, groups.map { it.title.lowercase() })
        assertEquals(NoteOrganizer.UNTAGGED, groups.last().title)
        assertEquals(2, groups.count { g -> g.notes.any { it.id == "n1" } })
    }

    @Test
    fun groupsByMonthNewestFirstWithNoDateLast() {
        val notes = listOf(
            note("oct", updated = "2026-10-15 10:00:00.000Z"),
            note("dec1", updated = "2026-12-01 10:00:00.000Z"),
            note("none", updated = ""),
            note("dec2", updated = "2026-12-20T10:00:00Z")
        )
        val groups = NoteOrganizer.group(notes, NoteGrouping.MONTH, SortOrder.UPDATED_AT, emptyList(), ZoneOffset.UTC)
        assertEquals(listOf("December 2026", "October 2026", NoteOrganizer.NO_DATE), groups.map { it.title })
        assertEquals(listOf("dec2", "dec1"), groups[0].notes.map { it.id })
    }

    @Test
    fun noGroupingReturnsOneSortedGroupAndNothingForEmptyLists() {
        val groups = NoteOrganizer.group(listOf(note("x", updated = "2026-12-01T00:00:00Z")), NoteGrouping.NONE, SortOrder.UPDATED_AT, emptyList())
        assertEquals(1, groups.size)
        assertEquals("", groups[0].title)
        assertTrue(NoteOrganizer.group(emptyList(), NoteGrouping.TAG, SortOrder.UPDATED_AT, emptyList()).isEmpty())
    }

    @Test
    fun timelineInsertsPinnedAndDaySeparators() {
        val now = Instant.parse("2026-12-23T20:00:00Z")
        val notes = listOf(
            note("today1", updated = "2026-12-23 14:00:00.000Z"),
            note("today2", updated = "2026-12-23 09:00:00.000Z"),
            note("yday", updated = "2026-12-22 09:00:00.000Z"),
            note("old", updated = "2026-12-21 09:00:00.000Z"),
            note("pin", updated = "2026-11-01 09:00:00.000Z", pinned = true),
            note("nodate")
        )
        val days = NoteOrganizer.timelineDays(notes, SortOrder.UPDATED_AT, now, ZoneOffset.UTC)
        assertEquals(listOf("Pinned", "Today", "Yesterday", "Mon, Dec 21", NoteOrganizer.NO_DATE), days.map { it.title })
        assertEquals(listOf("today1", "today2"), days[1].notes.map { it.id })
    }

    // endregion

    // region Server selection

    @Test
    fun migratesLegacyServerUrlToCloudOrCustomMode() {
        val cloud = "https://notes.doomtrain.org"
        assertEquals(ServerMode.CLOUD to "", ServerConfig.migrate(null, cloud))
        assertEquals(ServerMode.CLOUD to "", ServerConfig.migrate("", cloud))
        assertEquals(ServerMode.CLOUD to "", ServerConfig.migrate("/", cloud))
        assertEquals(ServerMode.CLOUD to "", ServerConfig.migrate("https://notes.doomtrain.org/", cloud))
        assertEquals(ServerMode.CLOUD to "", ServerConfig.migrate("https://noteflow.doomtrain.org", cloud))
        assertEquals(ServerMode.CUSTOM to "https://noteflow.example.com", ServerConfig.migrate("noteflow.example.com/", cloud))
        assertEquals(ServerMode.CUSTOM to "http://127.0.0.1:8090", ServerConfig.migrate("http://127.0.0.1:8090", cloud))
    }

    @Test
    fun serverLabelNeverRevealsTheCloudAddress() {
        assertEquals("NoteFlow Cloud", ServerConfig.displayName(ServerMode.CLOUD, ""))
        assertEquals("NoteFlow Cloud", ServerConfig.displayName(ServerMode.CLOUD, "https://other.example.com"))
        assertEquals("noteflow.example.com", ServerConfig.displayName(ServerMode.CUSTOM, "https://noteflow.example.com/"))
        assertEquals("127.0.0.1:8090", ServerConfig.displayName(ServerMode.CUSTOM, "http://127.0.0.1:8090"))
        assertEquals("https://notes.doomtrain.org", ServerConfig.effectiveUrl(ServerMode.CUSTOM, "", "https://notes.doomtrain.org/"))
    }

    // endregion

    // region Sync failures

    @Test
    fun cancellationIsNeverTreatedAsOffline() {
        assertEquals(FailureKind.CANCELLED, SyncFailures.classify(CancellationException("debounced")))
        assertEquals(FailureKind.CANCELLED, SyncFailures.classify(IOException("Canceled")))
        assertEquals(FailureKind.OFFLINE, SyncFailures.classify(UnknownHostException("notes.example.com")))
        assertEquals(FailureKind.OFFLINE, SyncFailures.classify(ConnectException("refused")))
        assertEquals(FailureKind.OFFLINE, SyncFailures.classify(SocketTimeoutException("timeout")))
        assertEquals(FailureKind.OFFLINE, SyncFailures.classify(IOException("wrapped", SocketException("Connection reset"))))
        assertEquals(FailureKind.SERVER, SyncFailures.classify(ApiException(500, "boom")))
        assertEquals(FailureKind.OTHER, SyncFailures.classify(IllegalStateException("bad json")))
    }

    @Test
    fun offlineMessagesNameTheServerWithoutItsAddress() {
        val msg = SyncFailures.userMessage(UnknownHostException("Unable to resolve host \"notes.doomtrain.org\""), "NoteFlow Cloud")
        assertFalse(msg.contains("doomtrain"))
        assertTrue(msg.contains("NoteFlow Cloud"))
        assertEquals("Failed to authenticate.", SyncFailures.userMessage(ApiException(400, "Failed to authenticate."), "NoteFlow Cloud"))
    }

    @Test
    fun retryBackoffDoublesUpToOneMinute() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), (0..5).map { SyncFailures.retryDelayMillis(it) })
    }

    @Test
    fun debounceCancelsOnlyThePendingDelayNeverTheRequest() = runTest {
        val debouncer = KeyedDebouncer(this)
        val started = mutableListOf<String>()
        val finished = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()

        debouncer.submit("note", 320) {
            started += "first"
            gate.await()
            finished += "first"
        }
        advanceTimeBy(400)
        runCurrent()
        assertEquals(listOf("first"), started)

        // A new edit while the first request is in flight must not cancel it.
        debouncer.submit("note", 320) {
            started += "second"
            finished += "second"
        }
        // An edit superseded before its delay elapsed never starts.
        debouncer.submit("note", 320) {
            started += "third"
            finished += "third"
        }
        advanceTimeBy(400)
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("first", "third"), started)
        assertEquals(setOf("first", "third"), finished.toSet())
    }

    // endregion
}
