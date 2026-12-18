package com.tracker.realitycheck

import com.tracker.realitycheck.capture.DeviceUsageEvent
import com.tracker.realitycheck.capture.DeviceUsageEventAggregator
import com.tracker.realitycheck.capture.DeviceUsageEventType
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.GeminiReportAnalyzer
import com.tracker.realitycheck.report.ReportExporter
import com.tracker.realitycheck.report.ReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceWellbeingAggregatorTest {

    @Test
    fun aggregate_computesScreenTimePerAppLaunchesUnlocksAndScreenCycles() {
        val start = 1_765_960_000_000L
        val end = start + 3_600_000L
        val events = listOf(
            DeviceUsageEvent("", start + 10_000L, DeviceUsageEventType.SCREEN_INTERACTIVE),
            DeviceUsageEvent("", start + 12_000L, DeviceUsageEventType.KEYGUARD_HIDDEN),
            DeviceUsageEvent("com.termux", start + 15_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.termux", start + 615_000L, DeviceUsageEventType.BACKGROUND), // 10m
            DeviceUsageEvent("com.google.android.youtube", start + 616_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.google.android.youtube", start + 916_000L, DeviceUsageEventType.BACKGROUND), // 5m
            DeviceUsageEvent("", start + 917_000L, DeviceUsageEventType.SCREEN_NON_INTERACTIVE),
            DeviceUsageEvent("", start + 1_500_000L, DeviceUsageEventType.SCREEN_INTERACTIVE),
            DeviceUsageEvent("", start + 1_502_000L, DeviceUsageEventType.KEYGUARD_HIDDEN),
            DeviceUsageEvent("com.termux", start + 1_503_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.termux", start + 1_803_000L, DeviceUsageEventType.BACKGROUND), // 5m
            DeviceUsageEvent("com.whatsapp", start + 1_804_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.whatsapp", start + 1_924_000L, DeviceUsageEventType.BACKGROUND) // 2m
        )

        val summary = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = end,
            hasUsagePermission = true,
            labelResolver = { pkg ->
                when (pkg) {
                    "com.termux" -> "Termux"
                    "com.google.android.youtube" -> "YouTube"
                    "com.whatsapp" -> "WhatsApp"
                    else -> pkg
                }
            }
        )

        assertTrue(summary.hasUsagePermission)
        assertEquals(22L * 60_000L, summary.totalScreenTimeMs)
        assertEquals(4, summary.totalAppLaunches)
        assertEquals(2, summary.phoneUnlocks)
        assertEquals(2, summary.screenOnCount)
        assertEquals(1, summary.screenOffCount)
        assertEquals(3, summary.appUsages.size)

        assertEquals("com.termux", summary.appUsages[0].packageName)
        assertEquals(15L * 60_000L, summary.appUsages[0].foregroundTimeMs)
        assertEquals(2, summary.appUsages[0].launchCount)

        assertEquals("com.google.android.youtube", summary.appUsages[1].packageName)
        assertEquals(5L * 60_000L, summary.appUsages[1].foregroundTimeMs)
        assertEquals(1, summary.appUsages[1].launchCount)

        assertEquals("com.whatsapp", summary.appUsages[2].packageName)
        assertEquals(2L * 60_000L, summary.appUsages[2].foregroundTimeMs)
        assertEquals(1, summary.appUsages[2].launchCount)
    }

    @Test
    fun aggregate_mergesIntraAppActivityHopsWithoutDoubleCountingLaunches() {
        val start = 1_765_960_000_000L
        val end = start + 600_000L
        val events = listOf(
            DeviceUsageEvent("com.example.app", start + 1_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.example.app", start + 61_000L, DeviceUsageEventType.BACKGROUND),
            // Intra-app Activity transition 80ms later should count as the same launch
            DeviceUsageEvent("com.example.app", start + 61_080L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.example.app", start + 121_080L, DeviceUsageEventType.BACKGROUND),
            // Distinct re-open after sitting idle for 10s
            DeviceUsageEvent("com.example.app", start + 131_080L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.example.app", start + 191_080L, DeviceUsageEventType.BACKGROUND)
        )

        val summary = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = end,
            hasUsagePermission = true
        )

        assertEquals(180_000L, summary.totalScreenTimeMs)
        assertEquals(2, summary.totalAppLaunches)
        assertEquals(1, summary.appUsages.size)
        assertEquals(2, summary.appUsages.first().launchCount)
    }

    @Test
    fun aggregate_closesActiveForegroundAppAtScreenOffAndWindowEnd() {
        val start = 1_765_960_000_000L
        val end = start + 500_000L
        val events = listOf(
            DeviceUsageEvent("com.termux", start + 10_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("", start + 110_000L, DeviceUsageEventType.SCREEN_NON_INTERACTIVE),
            DeviceUsageEvent("com.Slack", start + 400_000L, DeviceUsageEventType.FOREGROUND)
        )

        val summary = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = end,
            hasUsagePermission = true
        )

        assertEquals(200_000L, summary.totalScreenTimeMs)
        assertEquals(1, summary.screenOffCount)
        assertEquals(2, summary.totalAppLaunches)
        assertEquals(100_000L, summary.appUsages.first { it.packageName == "com.termux" }.foregroundTimeMs)
        assertEquals(100_000L, summary.appUsages.first { it.packageName == "com.Slack" }.foregroundTimeMs)
    }

    @Test
    fun aggregate_handlesRevokedPermissionAndEmptyWindowGracefully() {
        val start = 1_765_960_000_000L
        val events = listOf(
            DeviceUsageEvent("com.termux", start + 1_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("", start + 2_000L, DeviceUsageEventType.KEYGUARD_HIDDEN)
        )

        val revoked = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = start + 100_000L,
            hasUsagePermission = false
        )
        assertFalse(revoked.hasUsagePermission)
        assertEquals(0L, revoked.totalScreenTimeMs)
        assertEquals(0, revoked.phoneUnlocks)
        assertEquals(0, revoked.totalAppLaunches)
        assertTrue(revoked.appUsages.isEmpty())

        val emptyWindow = DeviceUsageEventAggregator.aggregate(
            events = emptyList(),
            windowStartMs = start,
            windowEndMs = start + 60_000L,
            hasUsagePermission = true
        )
        assertTrue(emptyWindow.hasUsagePermission)
        assertEquals(0L, emptyWindow.totalScreenTimeMs)
        assertEquals(0, emptyWindow.phoneUnlocks)
        assertTrue(emptyWindow.appUsages.isEmpty())
    }

    @Test
    fun aggregate_handlesOptionalNotificationCountsWithoutAffectingUsageMetrics() {
        val start = 1_765_960_000_000L
        val end = start + 300_000L
        val events = listOf(
            DeviceUsageEvent("", start + 5_000L, DeviceUsageEventType.KEYGUARD_HIDDEN),
            DeviceUsageEvent("com.termux", start + 10_000L, DeviceUsageEventType.FOREGROUND),
            DeviceUsageEvent("com.termux", start + 70_000L, DeviceUsageEventType.BACKGROUND)
        )
        val notifCounts = mapOf("com.termux" to 3, "com.whatsapp" to 9)

        val withoutAccess = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = end,
            hasUsagePermission = true,
            notificationCounts = notifCounts,
            notificationAccessGranted = false
        )
        assertEquals(60_000L, withoutAccess.totalScreenTimeMs)
        assertEquals(1, withoutAccess.phoneUnlocks)
        assertEquals(1, withoutAccess.totalAppLaunches)
        assertEquals(0, withoutAccess.totalNotifications)
        assertFalse(withoutAccess.notificationAccessGranted)

        val withAccess = DeviceUsageEventAggregator.aggregate(
            events = events,
            windowStartMs = start,
            windowEndMs = end,
            hasUsagePermission = true,
            notificationCounts = notifCounts,
            notificationAccessGranted = true
        )
        assertEquals(12, withAccess.totalNotifications)
        assertTrue(withAccess.notificationAccessGranted)
        assertEquals(9, withAccess.appUsages.first { it.packageName == "com.whatsapp" }.notificationCount)
    }

    @Test
    fun reportAndGeminiPrompt_includeDeviceWellbeingWhenPresent() {
        val start = 1_765_960_000_000L
        val wellbeing = DeviceUsageEventAggregator.aggregate(
            events = listOf(
                DeviceUsageEvent("", start + 1_000L, DeviceUsageEventType.SCREEN_INTERACTIVE),
                DeviceUsageEvent("", start + 2_000L, DeviceUsageEventType.KEYGUARD_HIDDEN),
                DeviceUsageEvent("com.termux", start + 5_000L, DeviceUsageEventType.FOREGROUND),
                DeviceUsageEvent("com.termux", start + 605_000L, DeviceUsageEventType.BACKGROUND)
            ),
            windowStartMs = start,
            windowEndMs = start + 1_000_000L,
            hasUsagePermission = true,
            notificationCounts = mapOf("com.termux" to 4),
            notificationAccessGranted = true
        )

        val session = TrackingSession(id = 7L, startedAtMs = start, targetDurationMs = 86_400_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 7L,
                timestampMs = start + 5_000L,
                intervalMs = 600_000L,
                mergedCount = 120,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true
            )
        )
        val estimate = UserEstimate(
            sessionId = 7L,
            categoryMinutes = mapOf(ActivityCategory.WORK_PRODUCTIVITY to 10)
        )

        val report = ReportGenerator.generate(
            session = session,
            entries = entries,
            estimate = estimate,
            nowMs = start + 1_000_000L,
            deviceWellbeing = wellbeing
        )
        assertNotNull(report.deviceWellbeing)
        assertEquals(1, report.deviceWellbeing?.phoneUnlocks)

        val reapplied = ReportGenerator.reapplyEstimate(report, estimate, nowMs = start + 1_100_000L)
        assertEquals(wellbeing, reapplied.deviceWellbeing)

        val prompt = GeminiReportAnalyzer.buildImprovementPrompt(report)
        assertTrue(prompt.contains("DEVICE WELLBEING TELEMETRY"))
        assertTrue(prompt.contains("Phone Unlocks: 1"))
        assertTrue(prompt.contains("Notifications Received (count only): 4"))

        val md = ReportExporter.toMarkdown(report)
        assertTrue(md.contains("Device Wellbeing (OS Events)"))
        assertTrue(md.contains("1 unlocks"))

        val html = ReportExporter.toHtml(report)
        assertTrue(html.contains("Phone Unlocks"))
    }
}
