package com.tracker.realitycheck

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tracker.realitycheck.capture.TextContextCleaner
import com.tracker.realitycheck.data.PreferencesStore
import com.tracker.realitycheck.data.TrackerDatabaseHelper
import com.tracker.realitycheck.data.TrackerRepository
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.UserEstimate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DatabaseAndCleanupInstrumentationTest {

    private lateinit var appContext: Context
    private lateinit var db: TrackerDatabaseHelper
    private lateinit var prefs: PreferencesStore
    private lateinit var repository: TrackerRepository

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        appContext.deleteDatabase("realitycheck_logs.db")
        db = TrackerDatabaseHelper(appContext)
        prefs = PreferencesStore(appContext)
        prefs.update {
            it.copy(
                autoCleanupAfterReport = true,
                syncToSharedDocumentsFolder = false, // keep isolated in instrumentation sandbox
                geminiApiKey = ""
            )
        }
        repository = TrackerRepository(appContext, db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
        appContext.deleteDatabase("realitycheck_logs.db")
    }

    @Test
    fun deduplicationAnd24hAutoCleanup_purgesRawLogsWhilePreservingSavedReport() = runBlocking {
        val created = repository.createSession(targetDurationMs = 86_400_000L)
        assertNotNull(created)
        val session = created!!
        val baseTs = session.startedAtMs
        val hash = TextContextCleaner.fnv1aHash("com.termux", "Termux", "coding")

        val rowId = repository.insertLogEntry(
            ActivityLogEntry(
                sessionId = session.id,
                timestampMs = baseTs,
                intervalMs = 5_000L,
                mergedCount = 1,
                packageName = "com.termux",
                appLabel = "Termux",
                category = ActivityCategory.WORK_PRODUCTIVITY,
                isScreenOn = true,
                windowTitle = "Termux",
                contextSnippet = "coding",
                contextKeywords = listOf("coding"),
                contextSource = ContextSource.ACCESSIBILITY_CONTEXT,
                contextHash = hash
            )
        )

        // Simulate 11 unchanged 5-second checks -> merged into the single row
        repeat(11) {
            repository.extendLogDuration(rowId, 5_000L, addMergedCount = 1)
        }

        val logsBefore = repository.getLogsForSession(session.id)
        assertEquals(1, logsBefore.size)
        assertEquals(60_000L, logsBefore.first().intervalMs)
        assertEquals(12, logsBefore.first().mergedCount)

        // Create temp log & cache files to ensure auto-cleanup removes them
        val tempLog = File(repository.internalLogsDir(), "session_${session.id}_logs.jsonl").apply {
            writeText("temp log")
        }
        val tempCache = File(appContext.cacheDir, "qa_temp_file.tmp").apply {
            writeText("cache garbage")
        }
        assertTrue(tempLog.exists())
        assertTrue(tempCache.exists())

        repository.saveEstimate(
            UserEstimate(
                sessionId = session.id,
                categoryMinutes = mapOf(ActivityCategory.WORK_PRODUCTIVITY to 1)
            )
        )

        // Complete 24-hour cycle -> generates report + triggers immediate auto-cleanup
        val storedRecord = repository.generateAndSaveReport(session.id, markCompleted = true)
        assertNotNull(storedRecord)
        assertTrue(storedRecord!!.report.rawLogsAutoCleaned)
        assertEquals(1.0, storedRecord.report.totalActiveScreenMinutes, 0.01)

        // Raw SQLite logs, raw internal files, and temp cache must all be deleted
        assertEquals(0, repository.getLogsForSession(session.id).size)
        assertFalse(tempLog.exists())
        assertFalse(tempCache.exists())

        // Saved GZIP report in SQLite remains intact and readable
        val reloaded = repository.getStoredReport(session.id)
        assertNotNull(reloaded)
        assertEquals(100, reloaded!!.report.estimateAccuracyScore)
    }
}
