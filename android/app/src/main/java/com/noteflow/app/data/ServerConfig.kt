package com.noteflow.app.data

import java.net.URI

enum class ServerMode { CLOUD, CUSTOM }

/**
 * NoteFlow Cloud vs self-hosted. The cloud address is a build-time constant that is never shown
 * in the UI: every label goes through [displayName].
 */
object ServerConfig {
    const val CLOUD_LABEL = "NoteFlow Cloud"
    const val SELF_HOSTED_LABEL = "Use self-hosted"
    const val PLACEHOLDER = "https://noteflow.example.com"

    private val LEGACY_CLOUD_URLS = listOf("https://notes.doomtrain.org", "https://noteflow.doomtrain.org")

    /** Adds `https://` when no scheme is given and drops trailing slashes; blank stays blank. */
    fun normalize(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return ""
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return withScheme.trimEnd('/')
    }

    fun isCloudUrl(url: String, cloudUrl: String): Boolean {
        val clean = normalize(url)
        if (clean.isEmpty()) return true
        return clean.equals(normalize(cloudUrl), ignoreCase = true) || LEGACY_CLOUD_URLS.any { it.equals(clean, ignoreCase = true) }
    }

    /** Maps a legacy single `server_url` preference onto (mode, customUrl). */
    fun migrate(stored: String?, cloudUrl: String): Pair<ServerMode, String> {
        val clean = normalize(stored.orEmpty())
        if (clean.isEmpty() || isCloudUrl(clean, cloudUrl)) return ServerMode.CLOUD to ""
        return ServerMode.CUSTOM to clean
    }

    fun effectiveUrl(mode: ServerMode, customUrl: String, cloudUrl: String): String {
        val custom = normalize(customUrl)
        return if (mode == ServerMode.CUSTOM && custom.isNotEmpty()) custom else normalize(cloudUrl)
    }

    /** `NoteFlow Cloud`, or the self-hosted host (plus a non-default port), e.g. `noteflow.example.com`. */
    fun displayName(mode: ServerMode, customUrl: String): String {
        if (mode == ServerMode.CLOUD) return CLOUD_LABEL
        return hostLabel(customUrl) ?: "Self-hosted server"
    }

    fun hostLabel(url: String): String? {
        val clean = normalize(url)
        if (clean.isEmpty()) return null
        return try {
            val uri = URI(clean)
            val host = uri.host ?: return clean.substringAfter("://").substringBefore('/')
            if (uri.port > 0) "$host:${uri.port}" else host
        } catch (_: Exception) {
            clean.substringAfter("://").substringBefore('/')
        }
    }
}
