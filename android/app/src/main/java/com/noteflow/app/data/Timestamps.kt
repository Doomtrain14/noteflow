package com.noteflow.app.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Timestamp helpers shared by sync, sorting and the "last updated" labels. Never compare the raw strings. */
object PbTime {
    private val shortDate = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
    private val shortDateYear = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
    private val dayHeader = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)
    private val dayHeaderYear = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.ENGLISH)
    private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

    val CONFLICT_TOLERANCE: Duration = Duration.ofSeconds(2)

    /**
     * Parses PocketBase timestamps (`2026-12-23 07:13:34.381Z`, space separator) and ISO-8601
     * (`2026-12-23T07:13:34.381Z`, with or without fractional seconds or an offset).
     * Values without an offset are treated as UTC. Returns null when missing or malformed.
     */
    fun parse(raw: String?): Instant? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        val iso = if (s.length > 10 && s[10] == ' ') s.substring(0, 10) + "T" + s.substring(11).trim() else s
        try {
            return OffsetDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
        } catch (_: Exception) {
        }
        try {
            return LocalDateTime.parse(iso, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toInstant(ZoneOffset.UTC)
        } catch (_: Exception) {
        }
        try {
            return LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant()
        } catch (_: Exception) {
        }
        return null
    }

    /** True when the server copy changed after [base] by more than [tolerance]; unknown dates never conflict. */
    fun isRemoteNewer(remote: String?, base: String?, tolerance: Duration = CONFLICT_TOLERANCE): Boolean {
        val r = parse(remote) ?: return false
        val b = parse(base) ?: return false
        return r.isAfter(b.plus(tolerance))
    }

    /** `Just now`, `5m ago`, `3h ago`, `2d ago`, then `Dec 3` / `Dec 3, 2025`. Null hides the label. */
    fun relativeLabel(raw: String?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val t = parse(raw) ?: return null
        val secs = Duration.between(t, now).seconds.coerceAtLeast(0)
        return when {
            secs < 45 -> "Just now"
            secs < 3_600 -> "${(secs / 60).coerceAtLeast(1)}m ago"
            secs < 86_400 -> "${secs / 3_600}h ago"
            secs < 7 * 86_400 -> "${secs / 86_400}d ago"
            else -> {
                val date = t.atZone(zone).toLocalDate()
                val sameYear = date.year == now.atZone(zone).year
                (if (sameYear) shortDate else shortDateYear).format(date)
            }
        }
    }

    /** Timeline caption such as `Today · 2:14 PM`, `Yesterday · 9:03 AM` or `Dec 3 · 4:20 PM`. */
    fun timelineCaption(raw: String?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String? {
        val t = parse(raw) ?: return null
        val local = t.atZone(zone)
        val today = now.atZone(zone).toLocalDate()
        val date = local.toLocalDate()
        val day = when (date) {
            today -> "Today"
            today.minusDays(1) -> "Yesterday"
            else -> (if (date.year == today.year) shortDate else shortDateYear).format(date)
        }
        return "$day · ${clock.format(local)}"
    }

    /** Day separator title: `Today`, `Yesterday`, `Mon, Dec 21` (year appended when not the current one). */
    fun dayTitle(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> (if (date.year == today.year) dayHeader else dayHeaderYear).format(date)
    }

    fun monthTitle(year: Int, month: Int): String = monthTitle.format(LocalDate.of(year, month, 1))
}
