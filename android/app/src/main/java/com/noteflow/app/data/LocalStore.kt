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

    var serverUrl: String
        get() = prefs.getString("server_url", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.NOTEFLOW_SERVER_URL
        set(value) = prefs.edit().putString("server_url", normalizeServerUrl(value)).apply()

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
        fun normalizeServerUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return BuildConfig.NOTEFLOW_SERVER_URL
            val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return withScheme.trimEnd('/')
        }
    }
}
