package com.tracker.realitycheck

import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.AppEstimate
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.ReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReportGeneratorTest {

    @Test
    fun generate_computesActualVsEstimateMetricsCorrectly() {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(
            id = 1L,
            startedAtMs = baseTs,
            targetDurationMs = 24L * 3600_000L,
            endedAtMs = baseTs + 3600_000L
        )

        val entries = mutableListOf<ActivityLogEntry>()
        var ts = baseTs
        // 30 minutes of Work represented as 60 deduplicated change entries (6 checks merged each = 30s)
        repeat(60) { i ->
            entries.add(
                ActivityLogEntry(
                    id = i.toLong() + 1,
                    sessionId = 1L,
                    timestampMs = ts,
                    intervalMs = 30_000L,
                    mergedCount = 6,
                    packageName = "com.termux",
                    appLabel = "Termux",
                    category = ActivityCategory.WORK_PRODUCTIVITY,
                    isScreenOn = true,
                    windowTitle = "Termux session",
                    contextSnippet = "gradle build kotlin tests",
                    contextKeywords = listOf("gradle", "kotlin", "tests"),
                    contextSource = ContextSource.ACCESSIBILITY_CONTEXT
                )
            )
            ts += 30_000L
        }
        // 20 minutes of YouTube
        repeat(240) { i ->
            entries.add(
                ActivityLogEntry(
                    id = 1000L + i,
                    sessionId = 1L,
                    timestampMs = ts,
                    intervalMs = 5_000L,
                    mergedCount = 1,
                    packageName = "com.google.android.youtube",
                    appLabel = "YouTube",
                    category = ActivityCategory.VIDEO_ENTERTAINMENT,
                    isScreenOn = true,
                    windowTitle = "YouTube",
                    contextSnippet = "system design lecture",
                    contextKeywords = listOf("system", "design"),
                    contextSource = ContextSource.ACCESSIBILITY_CONTEXT
                )
            )
            ts += 5_000L
        }
        // 10 minutes Screen Off (merged single state)
        entries.add(
            ActivityLogEntry(
                id = 2000L,
                sessionId = 1L,
                timestampMs = ts,
                intervalMs = 600_000L,
                mergedCount = 120,
                packageName = "_screen_off",
                appLabel = "Screen Off",
                category = ActivityCategory.OTHER,
                isScreenOn = false,
                contextSource = ContextSource.SCREEN_OFF
            )
        )
        ts += 600_000L

        val estimate = UserEstimate(
            sessionId = 1L,
            categoryMinutes = mapOf(
                ActivityCategory.WORK_PRODUCTIVITY to 60,
                ActivityCategory.VIDEO_ENTERTAINMENT to 5
            ),
            appEstimates = listOf(AppEstimate("YouTube", 5)),
            dailyIntentNote = "Thought I coded for 1h and glanced at YouTube for 5m"
        )

        val report = ReportGenerator.generate(
            session = session,
            entries = entries,
            estimate = estimate,
            rawJsonLogBytes = 48_000L,
            compressedLogBytes = 4_200L,
            nowMs = ts
        )

        assertEquals(50.0, report.totalActiveScreenMinutes, 0.01)
        assertEquals(10.0, report.totalScreenOffMinutes, 0.01)
        assertEquals(65.0, report.totalEstimatedScreenMinutes, 0.01)
        assertEquals(-15.0, report.netEstimateDeltaMinutes, 0.01)
        assertEquals(1, report.contextSwitches)
        assertEquals(30.0, report.longestFocusMinutes, 0.01)
        assertEquals("Termux", report.longestFocusApp)
        assertEquals(419, report.deduplicatedChecksSkipped)
        assertEquals(720, report.totalChecksPerformed)
        assertEquals(301, report.recordedChangeEvents)
        assertEquals(4_200L, report.compressedLogBytes)

        assertNotNull(report.biggestUnderestimate)
        assertEquals(ActivityCategory.VIDEO_ENTERTAINMENT, report.biggestUnderestimate?.category)
        assertEquals(15.0, report.biggestUnderestimate?.deltaMinutes ?: 0.0, 0.01)

        assertNotNull(report.biggestOverestimate)
        assertEquals(ActivityCategory.WORK_PRODUCTIVITY, report.biggestOverestimate?.category)
        assertEquals(-30.0, report.biggestOverestimate?.deltaMinutes ?: 0.0, 0.01)

        val ytBreakdown = report.appBreakdowns.first { it.appLabel == "YouTube" }
        assertEquals(20.0, ytBreakdown.actualMinutes, 0.01)
        assertEquals(5.0, ytBreakdown.estimatedMinutes ?: 0.0, 0.01)
        assertTrue(report.hourlySummaries.isNotEmpty())
        assertTrue(report.estimateAccuracyScore in 40..60)
    }

    @Test
    fun generate_exactMatchScores100Percent() {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(id = 2L, startedAtMs = baseTs, targetDurationMs = 3600_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 2L,
                timestampMs = baseTs,
                intervalMs = 600_000L,
                mergedCount = 120,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true
            )
        )
        val estimate = UserEstimate(
            sessionId = 2L,
            categoryMinutes = mapOf(ActivityCategory.WORK_PRODUCTIVITY to 10)
        )

        val report = ReportGenerator.generate(session, entries, estimate, nowMs = baseTs + 600_000L)
        assertEquals(100, report.estimateAccuracyScore)
        assertEquals(0.0, report.netEstimateDeltaMinutes, 0.01)
        assertEquals(10.0, report.longestFocusMinutes, 0.01)
    }

    @Test
    fun generate_handlesEmptyDayEdgeCaseSafely() {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(id = 99L, startedAtMs = baseTs, targetDurationMs = 86_400_000L)
        val estimate = UserEstimate(sessionId = 99L)

        val report = ReportGenerator.generate(session, emptyList(), estimate, nowMs = baseTs)

        assertEquals(0.0, report.totalActiveScreenMinutes, 0.01)
        assertEquals(0.0, report.totalScreenOffMinutes, 0.01)
        assertEquals(0.0, report.totalEstimatedScreenMinutes, 0.01)
        assertEquals(100, report.estimateAccuracyScore)
        assertEquals(0, report.contextSwitches)
        assertEquals("None", report.longestFocusApp)
        assertTrue(report.hourlySummaries.isEmpty())
        assertTrue(report.appBreakdowns.isEmpty())
        assertNull(report.biggestUnderestimate)
        assertNull(report.biggestOverestimate)
    }

    @Test
    fun generate_splitsCrossMidnightEntryAcrossTwoLocalHourBuckets() {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            set(2026, Calendar.DECEMBER, 17, 23, 50, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val session = TrackingSession(id = 100L, startedAtMs = startMs, targetDurationMs = 86_400_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 100L,
                timestampMs = startMs,
                intervalMs = 20L * 60_000L, // 23:50 -> 00:10
                mergedCount = 240,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true
            )
        )

        val report = ReportGenerator.generate(session, entries, UserEstimate(100L), nowMs = startMs + 20L * 60_000L)
        assertEquals(2, report.hourlySummaries.size)
        assertEquals(10.0, report.hourlySummaries[0].activeMinutes, 0.01)
        assertEquals(10.0, report.hourlySummaries[1].activeMinutes, 0.01)
        assertEquals(20.0, report.totalActiveScreenMinutes, 0.01)
    }
}
