package com.tracker.realitycheck.capture

import com.google.gson.Gson
import com.tracker.realitycheck.model.ActivityLogEntry
import java.util.TimeZone

data class CleanedTextContext(
    val windowTitle: String,
    val snippet: String,
    val keywords: List<String>
)

data class HourSlice(
    val hourStartMs: Long,
    val durationMs: Long
)

object TextContextCleaner {
    private val gson = Gson()
    private const val HOUR_MS = 3_600_000L

    // Android InputType password flags (mirrors android.text.InputType without needing framework runtime in JVM tests)
    private const val TYPE_MASK_CLASS = 0x0000000f
    private const val TYPE_MASK_VARIATION = 0x00000ff0
    private const val TYPE_CLASS_TEXT = 0x00000001
    private const val TYPE_CLASS_NUMBER = 0x00000002
    private const val TYPE_TEXT_VARIATION_PASSWORD = 0x00000080
    private const val TYPE_TEXT_VARIATION_VISIBLE_PASSWORD = 0x00000090
    private const val TYPE_TEXT_VARIATION_WEB_PASSWORD = 0x000000e0
    private const val TYPE_NUMBER_VARIATION_PASSWORD = 0x00000010

    private val STOP_WORDS = setOf(
        "the", "and", "for", "that", "this", "with", "from", "your", "have", "are",
        "was", "were", "will", "not", "but", "all", "can", "you", "one", "out",
        "about", "more", "just", "what", "when", "how", "who", "why", "into",
        "has", "had", "been", "they", "their", "them", "she", "his", "her",
        "home", "search", "back", "next", "menu", "share", "edit", "save", "done",
        "cancel", "settings", "today", "yesterday", "hours", "mins", "minutes", "ago"
    )

    private val STATUS_BAR_NOISE = Regex(
        "^(100%|\\d{1,2}%|\\d{1,2}:\\d{2}(\\s?[AP]M)?|5G|4G|LTE|Wi-?Fi)$",
        RegexOption.IGNORE_CASE
    )

    fun isSensitivePasswordInput(isPasswordFlag: Boolean, inputType: Int): Boolean {
        if (isPasswordFlag) return true
        val cls = inputType and TYPE_MASK_CLASS
        val variation = inputType and TYPE_MASK_VARIATION
        if (cls == TYPE_CLASS_TEXT && (
                variation == TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == TYPE_TEXT_VARIATION_WEB_PASSWORD
                )
        ) {
            return true
        }
        return cls == TYPE_CLASS_NUMBER && variation == TYPE_NUMBER_VARIATION_PASSWORD
    }

    fun cleanWindowAndTexts(
        windowTitleRaw: String,
        textLines: List<String>,
        maxSnippetChars: Int = 220
    ): CleanedTextContext {
        val cleanTitle = windowTitleRaw.trim().replace(Regex("\\s+"), " ").take(80)

        val filtered = textLines
            .asSequence()
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { line -> line.length >= 3 && !STATUS_BAR_NOISE.matches(line) }
            .distinct()
            .take(16)
            .toList()

        val joined = filtered.joinToString(" · ")
        val snippet = if (joined.length <= maxSnippetChars) {
            joined
        } else {
            joined.take(maxSnippetChars - 1).trimEnd() + "…"
        }

        val freq = LinkedHashMap<String, Int>()
        (listOf(cleanTitle) + filtered).forEach { line ->
            Regex("[A-Za-z][A-Za-z0-9_'-]{2,}")
                .findAll(line)
                .map { it.value.lowercase() }
                .filter { token -> token.length in 3..24 && token !in STOP_WORDS }
                .forEach { token ->
                    freq[token] = (freq[token] ?: 0) + 1
                }
        }

        val topKeywords = freq.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { it.key }

        return CleanedTextContext(
            windowTitle = cleanTitle,
            snippet = snippet,
            keywords = topKeywords
        )
    }

    fun localHourBucket(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val offset = timeZone.getOffset(timestampMs)
        return Math.floorDiv(timestampMs + offset, HOUR_MS)
    }

    fun localHourStartMs(timestampMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val offset = timeZone.getOffset(timestampMs)
        val bucket = Math.floorDiv(timestampMs + offset, HOUR_MS)
        return bucket * HOUR_MS - offset
    }

    /**
     * Splits a continuous [startMs, startMs + durationMs) span cleanly across local hour boundaries
     * (including midnight rollovers and half-hour offsets like +05:30).
     */
    fun splitIntervalByLocalHours(
        startMs: Long,
        durationMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<HourSlice> {
        if (durationMs <= 0L) return emptyList()
        val result = mutableListOf<HourSlice>()
        var cursor = startMs
        val endMs = startMs + durationMs

        while (cursor < endMs) {
            val hourStart = localHourStartMs(cursor, timeZone)
            val nextHourStart = localHourStartMs(hourStart + HOUR_MS + 60_000L, timeZone)
                .let { if (it <= cursor) cursor + HOUR_MS else it }
            val sliceEnd = minOf(endMs, nextHourStart)
            val sliceDur = (sliceEnd - cursor).coerceAtLeast(1L)
            result.add(HourSlice(hourStartMs = hourStart, durationMs = sliceDur))
            cursor = sliceEnd
        }
        return result
    }

    /**
     * Deterministic 64-bit FNV-1a hash used to detect unchanged app/text states across 5s checks.
     */
    fun fnv1aHash(packageName: String, windowTitle: String, snippet: String): Long {
        val input = "$packageName|$windowTitle|$snippet"
        var hash = -3750763034362895579L
        val prime = 1099511628211L
        for (i in input.indices) {
            hash = hash xor input[i].code.toLong()
            hash *= prime
        }
        return hash
    }

    fun toJsonLines(entries: List<ActivityLogEntry>): String {
        if (entries.isEmpty()) return ""
        return entries.joinToString("\n") { entry ->
            gson.toJson(
                mapOf(
                    "t" to entry.timestampMs,
                    "durMs" to entry.intervalMs,
                    "checks" to entry.mergedCount,
                    "pkg" to entry.packageName,
                    "app" to entry.appLabel,
                    "cat" to entry.category.name,
                    "screenOn" to entry.isScreenOn,
                    "src" to entry.contextSource.name,
                    "title" to entry.windowTitle,
                    "ctx" to entry.contextSnippet,
                    "kw" to entry.contextKeywords
                )
            )
        }
    }
}
