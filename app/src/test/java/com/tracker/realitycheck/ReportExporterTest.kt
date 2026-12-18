package com.tracker.realitycheck

import com.google.gson.Gson
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.ReportExporter
import com.tracker.realitycheck.report.ReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportExporterTest {

    @Test
    fun markdownAndHtmlExports_includeComparisonAndEscapeHtml() {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(id = 7L, startedAtMs = baseTs, targetDurationMs = 86_400_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 7L,
                timestampMs = baseTs,
                intervalMs = 5_000L,
                packageName = "com.android.chrome",
                appLabel = "Chrome",
                category = ActivityCategory.BROWSING_UTILITIES,
                isScreenOn = true,
                windowTitle = "<script>alert('xss')</script>",
                contextSnippet = "Android documentation",
                contextKeywords = listOf("<script>", "docs"),
                contextSource = ContextSource.ACCESSIBILITY_CONTEXT
            )
        )
        val estimate = UserEstimate(
            sessionId = 7L,
            categoryMinutes = mapOf(ActivityCategory.BROWSING_UTILITIES to 15),
            dailyIntentNote = "Checked <docs> & notes"
        )

        val report = ReportGenerator.generate(session, entries, estimate, nowMs = baseTs + 5_000L)
        val md = ReportExporter.toMarkdown(report)
        val html = ReportExporter.toHtml(report)
        val json = ReportExporter.toJson(report)

        assertTrue(md.contains("# RealityCheck 24-Hour Activity & Productivity Report"))
        assertTrue(md.contains("What I Did vs. My Estimate"))
        assertTrue(md.contains("Chrome"))

        assertFalse(html.contains("<script>alert('xss')</script>"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("Checked &lt;docs&gt; &amp; notes"))

        val parsed = Gson().fromJson(json, ActivityReport::class.java)
        assertEquals(7L, parsed.sessionId)
    }
}
