package com.noteflow.app.data

import android.content.Context
import com.noteflow.app.BuildConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("noteflow_prefs", Context.MODE_PRIVATE)
    private val cacheDir = File(context.filesDir, "noteflow_cache").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    init {
        migrateServerPrefs()
    }

    /** Older builds stored a single `server_url`; split it into mode + custom URL once. */
    private fun migrateServerPrefs() {
        if (prefs.contains("server_mode")) return
        val (mode, custom) = ServerConfig.migrate(prefs.getString("server_url", null), BuildConfig.NOTEFLOW_SERVER_URL)
        prefs.edit()
            .putString("server_mode", mode.name)
            .putString("custom_server_url", custom)
            .remove("server_url")
            .apply()
    }

    var serverMode: ServerMode
        get() = runCatching { ServerMode.valueOf(prefs.getString("server_mode", null) ?: "CLOUD") }.getOrDefault(ServerMode.CLOUD)
        set(value) = prefs.edit().putString("server_mode", value.name).apply()

    var customServerUrl: String
        get() = prefs.getString("custom_server_url", null).orEmpty()
        set(value) = prefs.edit().putString("custom_server_url", ServerConfig.normalize(value)).apply()

    /** The URL requests go to. Never display it; use [ServerConfig.displayName]. */
    val serverUrl: String
        get() = ServerConfig.effectiveUrl(serverMode, customServerUrl, BuildConfig.NOTEFLOW_SERVER_URL)

    var notesLayout: NotesLayout
        get() = runCatching { NotesLayout.valueOf(prefs.getString("notes_layout", null) ?: "LIST") }.getOrDefault(NotesLayout.LIST)
        set(value) = prefs.edit().putString("notes_layout", value.name).apply()

    var notesGrouping: NoteGrouping
        get() = runCatching { NoteGrouping.valueOf(prefs.getString("notes_grouping", null) ?: "NONE") }.getOrDefault(NoteGrouping.NONE)
        set(value) = prefs.edit().putString("notes_grouping", value.name).apply()

    var sortOrder: SortOrder
        get() = runCatching { SortOrder.valueOf(prefs.getString("notes_sort", null) ?: "UPDATED_AT") }.getOrDefault(SortOrder.UPDATED_AT)
        set(value) = prefs.edit().putString("notes_sort", value.name).apply()

    var authToken: String?
        get() = prefs.getString("auth_token", null)
        set(value) = prefs.edit().putString("auth_token", value).apply()

    var cachedUser: NoteUser?
        get() = prefs.getString("cached_user", null)?.let { runCatching { json.decodeFromString<NoteUser>(it) }.getOrNull() }
        set(value) = prefs.edit().putString("cached_user", value?.let { json.encodeToString(it) }).apply()

    var themeMode: String
        get() = prefs.getString("theme_mode", "LIGHT") ?: "LIGHT"
        set(value) = prefs.edit().putString("theme_mode", value).apply()

    var accentHex: String
        get() = prefs.getString("accent_hex", "#448AFF") ?: "#448AFF"
        set(value) = prefs.edit().putString("accent_hex", value).apply()

    var biometricEnabled: Boolean
        get() = prefs.getBoolean("biometric_enabled", false)
        set(value) = prefs.edit().putBoolean("biometric_enabled", value).apply()

    fun loadNotes(): List<Note> {
        val file = File(cacheDir, "notes.json")
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<Note>>(file.readText()) }.getOrDefault(emptyList())
    }

    fun saveNotes(notes: List<Note>) {
        runCatching { File(cacheDir, "notes.json").writeText(json.encodeToString(notes)) }
    }

    fun loadSections(): List<Section> {
        val file = File(cacheDir, "sections.json")
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<Section>>(file.readText()) }.getOrDefault(emptyList())
    }

    fun saveSections(sections: List<Section>) {
        runCatching { File(cacheDir, "sections.json").writeText(json.encodeToString(sections)) }
    }

    fun loadQueue(): List<QueuedOp> {
        val file = File(cacheDir, "queue.json")
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<QueuedOp>>(file.readText()) }.getOrDefault(emptyList())
    }

    fun saveQueue(ops: List<QueuedOp>) {
        runCatching { File(cacheDir, "queue.json").writeText(json.encodeToString(ops)) }
    }

    fun clearSession() {
        authToken = null
        cachedUser = null
        File(cacheDir, "notes.json").delete()
        File(cacheDir, "sections.json").delete()
        File(cacheDir, "queue.json").delete()
    }

    companion object {
        fun normalizeServerUrl(raw: String): String =
            ServerConfig.normalize(raw).ifEmpty { ServerConfig.normalize(BuildConfig.NOTEFLOW_SERVER_URL) }
    }
}
