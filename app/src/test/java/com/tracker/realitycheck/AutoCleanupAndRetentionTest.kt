package com.tracker.realitycheck

import com.tracker.realitycheck.data.CleanupFileUtils
import com.tracker.realitycheck.data.SharedFolderExporter
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.AppEstimate
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.ReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AutoCleanupAndRetentionTest {

    @Test
    fun purgeTemporaryAndRawFiles_deletesRawLogsAndTempButPreservesSavedReport() {
        val root = createTempDirectory("rc_cleanup_test").toFile()
        try {
            val logsDir = File(root, "logs").apply { mkdirs() }
            val cacheDir = File(root, "cache").apply { mkdirs() }
            val reportsDir = File(root, "reports").apply { mkdirs() }

            val completedRawJsonl = File(logsDir, "session_1_logs.jsonl").apply { writeText("raw-data-1") }
            val completedRawGz = File(logsDir, "session_1_logs.json.gz").apply { writeBytes(ByteArray(256)) }
            val activeRawJsonl = File(logsDir, "session_2_logs.jsonl").apply { writeText("active-session") }
            val tempCacheFile = File(cacheDir, "http_tmp_123.tmp").apply { writeText("cached-temp") }
            val oldZipBundle = File(reportsDir, "realitycheck_session_1_bundle.zip").apply { writeBytes(ByteArray(512)) }
            val oldReportFile = File(reportsDir, "realitycheck_session_0.md").apply { writeText("old-md") }
            val savedFinalMd = File(reportsDir, "realitycheck_session_1.md").apply { writeText("# Final 24h Report") }
            val savedFinalHtml = File(reportsDir, "realitycheck_session_1.html").apply { writeText("<html>Report</html>") }

            val (deletedCount, bytesFreed) = CleanupFileUtils.purgeTemporaryAndRawFiles(
                logsDir = logsDir,
                cacheDir = cacheDir,
                reportsDir = reportsDir,
                inactiveSessionIds = setOf(1L),
                keepReportSessionId = 1L
            )

            assertFalse(completedRawJsonl.exists())
            assertFalse(completedRawGz.exists())
            assertFalse(tempCacheFile.exists())
            assertFalse(oldZipBundle.exists())
            assertFalse(oldReportFile.exists())

            assertTrue(activeRawJsonl.exists())
            assertTrue(savedFinalMd.exists())
            assertTrue(savedFinalHtml.exists())
            assertEquals(5, deletedCount)
            assertTrue(bytesFreed > 768L)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun sharedDirectoryHelpers_recreateDeletedFolderAndRemoveRawLogsSafely() {
        val root = createTempDirectory("rc_shared_dir_test").toFile()
        try {
            val sharedDir = File(root, "Documents/RealityCheck")
            val res1 = SharedFolderExporter.writeToDirectory(sharedDir, "realitycheck_session_1_logs.jsonl", "{}".toByteArray())
            assertNotNull(res1.path)
            assertNull(res1.errorMessage)
            assertTrue(File(sharedDir, "realitycheck_session_1_logs.jsonl").exists())

            // Simulate user manually deleting the folder
            sharedDir.deleteRecursively()
            assertFalse(sharedDir.exists())

            // Recreate cleanly on next write without crashing
            val res2 = SharedFolderExporter.writeToDirectory(sharedDir, "realitycheck_session_1_report.md", "# Report".toByteArray())
            assertNotNull(res2.path)
            assertTrue(File(sharedDir, "realitycheck_session_1_report.md").exists())

            // Write raw log & delete only raw logs while preserving report
            SharedFolderExporter.writeToDirectory(sharedDir, "realitycheck_session_1_logs.json.gz", ByteArray(64))
            val (delCount, delBytes) = SharedFolderExporter.deleteFromDirectory(sharedDir) { name ->
                name.endsWith("_logs.json.gz")
            }
            assertEquals(1, delCount)
            assertEquals(64L, delBytes)
            assertTrue(File(sharedDir, "realitycheck_session_1_report.md").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun reapplyEstimate_preservesActualDataAfterRawLogsPurged() {
        val baseTs = 1_765_960_000_000L
        val session = TrackingSession(id = 5L, startedAtMs = baseTs, targetDurationMs = 86_400_000L)
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 5L,
                timestampMs = baseTs,
                intervalMs = 1_800_000L, // 30m
                mergedCount = 360,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true
            )
        )
        val initialEstimate = UserEstimate(
            sessionId = 5L,
            categoryMinutes = mapOf(ActivityCategory.WORK_PRODUCTIVITY to 60)
        )
        val savedReport = ReportGenerator.generate(session, entries, initialEstimate, nowMs = baseTs + 1_800_000L)
        assertEquals(50, savedReport.estimateAccuracyScore)

        val updatedEstimate = UserEstimate(
            sessionId = 5L,
            categoryMinutes = mapOf(ActivityCategory.WORK_PRODUCTIVITY to 30),
            appEstimates = listOf(AppEstimate("Termux", 30)),
            dailyIntentNote = "Actually coded for 30m"
        )
        val updatedReport = ReportGenerator.reapplyEstimate(savedReport, updatedEstimate, nowMs = baseTs + 2_000_000L)

        assertEquals(30.0, updatedReport.totalActiveScreenMinutes, 0.01)
        assertEquals(30.0, updatedReport.totalEstimatedScreenMinutes, 0.01)
        assertEquals(0.0, updatedReport.netEstimateDeltaMinutes, 0.01)
        assertEquals(100, updatedReport.estimateAccuracyScore)
        assertEquals(30.0, updatedReport.appBreakdowns.first().estimatedMinutes ?: 0.0, 0.01)
    }
}
