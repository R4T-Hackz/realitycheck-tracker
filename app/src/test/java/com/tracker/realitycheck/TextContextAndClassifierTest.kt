package com.tracker.realitycheck

import android.content.pm.ApplicationInfo
import com.tracker.realitycheck.capture.AppCategoryClassifier
import com.tracker.realitycheck.capture.TextContextCleaner
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ContextSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class TextContextAndClassifierTest {

    @Test
    fun textContextCleaner_filtersNoiseAndComputesDeterministicHash() {
        val cleaned = TextContextCleaner.cleanWindowAndTexts(
            windowTitleRaw = "  Android Studio — MainActivity.kt  ",
            textLines = listOf(
                "10:15",
                "100%",
                "5G",
                "Compose Activity Logger",
                "Compose Activity Logger",
                "UsageStatsManager queryEvents"
            )
        )

        assertEquals("Android Studio — MainActivity.kt", cleaned.windowTitle)
        assertTrue(cleaned.snippet.contains("Compose Activity Logger"))
        assertFalse(cleaned.snippet.contains("10:15"))
        assertFalse(cleaned.snippet.contains("100%"))
        assertTrue(cleaned.keywords.contains("compose"))

        val h1 = TextContextCleaner.fnv1aHash("com.pkg", cleaned.windowTitle, cleaned.snippet)
        val h2 = TextContextCleaner.fnv1aHash("com.pkg", cleaned.windowTitle, cleaned.snippet)
        val h3 = TextContextCleaner.fnv1aHash("com.pkg", cleaned.windowTitle, "Different screen text")
        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }

    @Test
    fun isSensitivePasswordInput_catchesPasswordFlagAndInputTypes() {
        // Password flag alone
        assertTrue(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = true, inputType = 0))
        // TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_PASSWORD (0x1 | 0x80)
        assertTrue(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = false, inputType = 0x81))
        // TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_WEB_PASSWORD (0x1 | 0xe0)
        assertTrue(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = false, inputType = 0xe1))
        // TYPE_CLASS_TEXT | TYPE_TEXT_VARIATION_VISIBLE_PASSWORD (0x1 | 0x90)
        assertTrue(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = false, inputType = 0x91))
        // TYPE_CLASS_NUMBER | TYPE_NUMBER_VARIATION_PASSWORD (0x2 | 0x10)
        assertTrue(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = false, inputType = 0x12))
        // Regular text input (TYPE_CLASS_TEXT = 0x1)
        assertFalse(TextContextCleaner.isSensitivePasswordInput(isPasswordFlag = false, inputType = 0x1))
    }

    @Test
    fun splitIntervalByLocalHours_handlesHalfHourTimezoneAndMidnightRollover() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata") // UTC+05:30
        val cal = Calendar.getInstance(ist).apply {
            set(2026, Calendar.DECEMBER, 17, 23, 50, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val durationMs = 20L * 60_000L // 23:50 to 00:10 next day

        val slices = TextContextCleaner.splitIntervalByLocalHours(startMs, durationMs, ist)
        assertEquals(2, slices.size)
        assertEquals(10L * 60_000L, slices[0].durationMs)
        assertEquals(10L * 60_000L, slices[1].durationMs)

        // Verify localHourBucket flips cleanly at 00:00 IST, not 00:30 IST
        assertNotEquals(
            TextContextCleaner.localHourBucket(startMs, ist),
            TextContextCleaner.localHourBucket(startMs + 11L * 60_000L, ist)
        )
    }

    @Test
    fun toJsonLines_serializesLightweightEntries() {
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 1L,
                timestampMs = 1_765_960_000_000L,
                intervalMs = 15_000L,
                mergedCount = 3,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true,
                windowTitle = "vim build.gradle.kts",
                contextSnippet = "dependencies compose",
                contextKeywords = listOf("dependencies", "compose"),
                contextSource = ContextSource.ACCESSIBILITY_CONTEXT
            )
        )
        val jsonl = TextContextCleaner.toJsonLines(entries)
        assertTrue(jsonl.contains("\"pkg\":\"com.termux\""))
        assertTrue(jsonl.contains("\"checks\":3"))
        assertFalse(jsonl.contains("\n"))
    }

    @Test
    fun appCategoryClassifier_respectsOverridesAndHeuristics() {
        assertEquals(
            ActivityCategory.VIDEO_ENTERTAINMENT,
            AppCategoryClassifier.classifyPackage(
                "com.google.android.youtube",
                "YouTube",
                ApplicationInfo.CATEGORY_UNDEFINED
            )
        )
        assertEquals(
            ActivityCategory.SOCIAL_MEDIA,
            AppCategoryClassifier.classifyPackage(
                "com.instagram.android",
                "Instagram",
                ApplicationInfo.CATEGORY_UNDEFINED
            )
        )
        assertEquals(
            ActivityCategory.WORK_PRODUCTIVITY,
            AppCategoryClassifier.classifyPackage(
                "com.termux",
                "Termux",
                ApplicationInfo.CATEGORY_UNDEFINED
            )
        )
        assertEquals(
            ActivityCategory.WORK_PRODUCTIVITY,
            AppCategoryClassifier.classifyPackage(
                "com.google.android.youtube",
                "YouTube",
                ApplicationInfo.CATEGORY_VIDEO,
                overrides = mapOf("com.google.android.youtube" to ActivityCategory.WORK_PRODUCTIVITY)
            )
        )
    }
}
