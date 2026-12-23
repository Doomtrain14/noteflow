package com.noteflow.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.security.MessageDigest

private val markdownRules: List<Pair<Regex, String>> = listOf(
    Regex("```[\\s\\S]*?```") to " ",
    Regex("(?m)^\\s{0,3}#{1,6}\\s+") to "",
    Regex("(?m)^\\s{0,3}>\\s?") to "",
    Regex("(?m)^\\s*[-*+]\\s+\\[[ xX]\\]\\s+") to "",
    Regex("(?m)^\\s*[-*+]\\s+") to "",
    Regex("(?m)^\\s*\\d+\\.\\s+") to "",
    Regex("!\\[([^\\]]*)\\]\\([^)]*\\)") to "$1",
    Regex("\\[([^\\]]+)\\]\\([^)]*\\)") to "$1",
    Regex("(\\*\\*|__)(.*?)\\1") to "$2",
    Regex("(\\*|_)(.*?)\\1") to "$2",
    Regex("~~(.*?)~~") to "$1",
    Regex("`([^`]+)`") to "$1",
    Regex("(?m)^-{3,}$") to "",
)

/** Same rules as the web client's stripMarkdown so excerpts read identically on every platform. */
fun stripMarkdown(md: String): String = markdownRules.fold(md) { acc, (re, rep) -> re.replace(acc, rep) }

@Serializable
data class ChecklistItem(
    val id: String,
    val text: String = "",
    val checked: Boolean = false
)

@Serializable
data class BulletItem(
    val id: String,
    val text: String = ""
)

@Serializable
data class NoteBlock(
    val id: String,
    val type: String, // "text" | "checklist" | "bullet" | "code" | "photo" | "file"
    val content: String? = null,
    val items: List<ChecklistItem>? = null,
    val bulletItems: List<BulletItem>? = null,
    val code: String? = null,
    val language: String? = null,
    val url: String? = null,
    val storagePath: String? = null,
    val caption: String? = null,
    val filename: String? = null,
    val mimeType: String? = null,
    val size: Long? = null
)

@Serializable
data class Note(
    val id: String,
    val userId: String,
    val title: String = "",
    val blocks: List<NoteBlock> = emptyList(),
    val tags: List<String> = emptyList(),
    val color: String = "default",
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val sectionId: String? = null,
    val shareToken: String? = null,
    val shareCanEdit: Boolean = false,
    val deletedAt: String? = null,
    val createdAt: String = "",
    val updatedAt: String = "",
    /** Last `updated` value acknowledged by the server; the base for offline conflict detection. */
    val serverUpdatedAt: String? = null
) {
    fun plainTextSummary(): String = blocks.mapNotNull { b ->
        when (b.type) {
            "text" -> b.content?.let(::stripMarkdown)
            "checklist" -> b.items?.joinToString(" ") { it.text }
            "bullet" -> b.bulletItems?.joinToString(" ") { it.text } ?: b.items?.joinToString(" ") { it.text }
            "code" -> b.code
            "photo" -> b.caption
            "file" -> b.filename
            else -> null
        }
    }.filter { it.isNotBlank() }.joinToString(" ").replace(Regex("\\s+"), " ").trim()

    fun checklistProgress(): Pair<Int, Int> {
        var done = 0
        var total = 0
        for (b in blocks) {
            if (b.type == "checklist") {
                for (item in b.items.orEmpty()) {
                    if (item.text.isNotBlank() || item.checked) {
                        total++
                        if (item.checked) done++
                    }
                }
            }
        }
        return done to total
    }

    fun hasAttachments(): Boolean = blocks.any { (it.type == "photo" || it.type == "file") && !it.url.isNullOrBlank() }
    fun hasChecklists(): Boolean = blocks.any { it.type == "checklist" && !it.items.isNullOrEmpty() }
    fun firstPhotoUrl(): String? = blocks.firstOrNull { it.type == "photo" && !it.url.isNullOrBlank() }?.url
}

@Serializable
data class Section(
    val id: String,
    val name: String,
    val userId: String,
    val createdAt: String = ""
)

@Serializable
data class NoteUser(
    val id: String,
    val email: String = "",
    val username: String = "",
    val avatar: String? = null,
    val notesPin: String? = null,
    val autoRelock: Boolean = false,
    val imageCompression: String = "80"
)

@Serializable
data class QueuedOp(
    val id: String,
    val type: String, // "create" | "update" | "delete"
    val collection: String, // "notes" | "sections"
    val recordId: String,
    val payloadJson: String,
    val baseUpdatedAt: String? = null,
    val queuedAt: String
)

enum class NoteFlowTab(val label: String) {
    NOTES("Notes"),
    FOLDERS("Folders"),
    TAGS("Tags"),
    LOCKED("Locked"),
    SETTINGS("Settings")
}

enum class QuickFilter(val label: String) {
    ALL("All"),
    PINNED("Pinned"),
    CHECKLISTS("Checklists"),
    ATTACHMENTS("Files"),
    TRASH("Trash")
}

enum class SortOrder { UPDATED_AT, CREATED_AT, TITLE }

object PinHasher {
    private val RECORD_REGEX = Regex("^([46]):([0-9a-f]{64})$")

    fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun createPinRecord(pin: String, userId: String): String {
        val hash = sha256("noteflow:$userId:$pin")
        return "${pin.length}:$hash"
    }

    fun verifyPin(pin: String, record: String?, userId: String): Boolean {
        if (record.isNullOrBlank()) return false
        val match = RECORD_REGEX.matchEntire(record) ?: return false
        val len = match.groupValues[1].toIntOrNull() ?: return false
        if (pin.length != len) return false
        return sha256("noteflow:$userId:$pin") == match.groupValues[2]
    }

    fun pinLength(record: String?): Int? {
        if (record.isNullOrBlank()) return null
        return RECORD_REGEX.matchEntire(record)?.groupValues?.get(1)?.toIntOrNull()
    }
}

@Serializable
internal data class PbListResponse(
    val items: List<JsonElement> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1
)

@Serializable
internal data class PbAuthResponse(
    val token: String = "",
    val record: JsonElement? = null
)

@Serializable
internal data class PbErrorResponse(
    val message: String = "",
    @SerialName("code") val code: Int = 0
)
