package com.noteflow.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class NotesLayout(val label: String) {
    LIST("List"),
    GRID2("Grid · 2 columns"),
    GRID3("Grid · 3 columns"),
    TIMELINE("Timeline")
}

enum class NoteGrouping(val label: String) {
    NONE("No grouping"),
    FOLDER("Folder"),
    TAG("Tag"),
    MONTH("Month")
}

enum class GroupKind { ALL, FOLDER, TAG, MONTH, PINNED, DAY, UNDATED }

data class NoteGroup(
    val key: String,
    val title: String,
    val kind: GroupKind,
    val notes: List<Note>
)

/** Pure sorting/grouping used by every notes layout (and the trash). */
object NoteOrganizer {
    const val UNFILED = "Unfiled"
    const val UNTAGGED = "Untagged"
    const val NO_DATE = "No date"

    fun sortDate(note: Note, order: SortOrder): Instant? = when (order) {
        SortOrder.CREATED_AT -> PbTime.parse(note.createdAt)
        else -> PbTime.parse(note.updatedAt)
    }

    /** Pinned first, then Updated desc / Created desc / Title asc. Missing dates sort as oldest. */
    fun sortNotes(notes: List<Note>, order: SortOrder): List<Note> {
        if (notes.size < 2) return notes
        val dates = HashMap<String, Instant>(notes.size)
        if (order != SortOrder.TITLE) {
            for (n in notes) dates[n.id] = sortDate(n, order) ?: Instant.MIN
        }
        val byOrder: Comparator<Note> = when (order) {
            SortOrder.TITLE -> Comparator { a, b ->
                String.CASE_INSENSITIVE_ORDER.compare(a.title.ifBlank { "Untitled" }, b.title.ifBlank { "Untitled" })
            }
            else -> Comparator { a, b -> dates.getValue(b.id).compareTo(dates.getValue(a.id)) }
        }
        return notes.sortedWith(
            compareByDescending<Note> { it.isPinned }
                .then(byOrder)
                .thenBy { it.id }
        )
    }

    fun group(
        notes: List<Note>,
        grouping: NoteGrouping,
        order: SortOrder,
        sections: List<Section>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<NoteGroup> {
        if (notes.isEmpty()) return emptyList()
        return when (grouping) {
            NoteGrouping.NONE -> listOf(NoteGroup("all", "", GroupKind.ALL, sortNotes(notes, order)))
            NoteGrouping.FOLDER -> groupByFolder(notes, order, sections)
            NoteGrouping.TAG -> groupByTag(notes, order)
            NoteGrouping.MONTH -> groupByMonth(notes, order, zone)
        }
    }

    private fun groupByFolder(notes: List<Note>, order: SortOrder, sections: List<Section>): List<NoteGroup> {
        val names = sections.associate { it.id to it.name }
        val buckets = linkedMapOf<String?, MutableList<Note>>()
        for (n in notes) {
            val sectionId = n.sectionId?.takeIf { it in names }
            buckets.getOrPut(sectionId) { mutableListOf() } += n
        }
        val named = buckets.keys.filterNotNull()
            .sortedWith(compareBy<String, String>(String.CASE_INSENSITIVE_ORDER) { names.getValue(it) }.thenBy { it })
            .map { id -> NoteGroup("folder:$id", names.getValue(id), GroupKind.FOLDER, sortNotes(buckets.getValue(id), order)) }
        val unfiled = buckets[null]?.let { listOf(NoteGroup("folder:none", UNFILED, GroupKind.FOLDER, sortNotes(it, order))) }.orEmpty()
        return named + unfiled
    }

    private fun groupByTag(notes: List<Note>, order: SortOrder): List<NoteGroup> {
        val buckets = linkedMapOf<String, MutableList<Note>>()
        val untagged = mutableListOf<Note>()
        for (n in notes) {
            val tags = n.tags.filter { it.isNotBlank() }.distinct()
            if (tags.isEmpty()) untagged += n
            for (t in tags) buckets.getOrPut(t) { mutableListOf() } += n
        }
        val tagged = buckets.keys
            .sortedWith(compareBy<String, String>(String.CASE_INSENSITIVE_ORDER) { it }.thenBy { it })
            .map { tag -> NoteGroup("tag:$tag", tag, GroupKind.TAG, sortNotes(buckets.getValue(tag), order)) }
        val rest = if (untagged.isEmpty()) emptyList() else listOf(NoteGroup("tag:none", UNTAGGED, GroupKind.TAG, sortNotes(untagged, order)))
        return tagged + rest
    }

    private fun groupByMonth(notes: List<Note>, order: SortOrder, zone: ZoneId): List<NoteGroup> {
        val buckets = HashMap<YearMonth, MutableList<Note>>()
        val undated = mutableListOf<Note>()
        for (n in notes) {
            val t = PbTime.parse(n.updatedAt)
            if (t == null) {
                undated += n
            } else {
                buckets.getOrPut(YearMonth.from(t.atZone(zone))) { mutableListOf() } += n
            }
        }
        val dated = buckets.keys.sortedDescending().map { ym ->
            NoteGroup("month:$ym", PbTime.monthTitle(ym.year, ym.monthValue), GroupKind.MONTH, sortNotes(buckets.getValue(ym), order))
        }
        val rest = if (undated.isEmpty()) emptyList() else listOf(NoteGroup("month:none", NO_DATE, GroupKind.MONTH, sortNotes(undated, order)))
        return dated + rest
    }

    /**
     * Timeline without grouping: pinned notes first, then runs of notes per calendar day of the
     * active sort date ("Today", "Yesterday", "Mon, Dec 21"). Title sort has no meaningful days.
     */
    fun timelineDays(
        notes: List<Note>,
        order: SortOrder,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<NoteGroup> {
        if (notes.isEmpty()) return emptyList()
        val sorted = sortNotes(notes, order)
        if (order == SortOrder.TITLE) return listOf(NoteGroup("all", "", GroupKind.ALL, sorted))
        val today = now.atZone(zone).toLocalDate()
        val result = mutableListOf<NoteGroup>()
        val pinned = sorted.filter { it.isPinned }
        if (pinned.isNotEmpty()) result += NoteGroup("pinned", "Pinned", GroupKind.PINNED, pinned)
        var currentDay: LocalDate? = null
        var currentUndated = false
        var bucket = mutableListOf<Note>()
        fun flush() {
            if (bucket.isEmpty()) return
            result += if (currentUndated) {
                NoteGroup("day:none", NO_DATE, GroupKind.UNDATED, bucket)
            } else {
                val day = currentDay!!
                NoteGroup("day:$day", PbTime.dayTitle(day, today), GroupKind.DAY, bucket)
            }
            bucket = mutableListOf()
        }
        for (n in sorted) {
            if (n.isPinned) continue
            val day = sortDate(n, order)?.atZone(zone)?.toLocalDate()
            val undated = day == null
            if (bucket.isNotEmpty() && (undated != currentUndated || day != currentDay)) flush()
            currentDay = day
            currentUndated = undated
            bucket += n
        }
        flush()
        return result
    }
}
