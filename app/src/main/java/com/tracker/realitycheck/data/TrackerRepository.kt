package com.tracker.realitycheck.data

import android.content.Context
import com.tracker.realitycheck.capture.ActivityNotificationListenerService
import com.tracker.realitycheck.capture.NotificationCounterStore
import com.tracker.realitycheck.capture.TextContextCleaner
import com.tracker.realitycheck.capture.UsageStatsTracker
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.CleanupSummary
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import com.tracker.realitycheck.model.LiveTrackerState
import com.tracker.realitycheck.model.SessionAggregateStats
import com.tracker.realitycheck.model.SessionStatus
import com.tracker.realitycheck.model.StoredReportRecord
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.GeminiReportAnalyzer
import com.tracker.realitycheck.report.ReportExporter
import com.tracker.realitycheck.report.ReportGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

object TrackerRuntimeState {
    private val _liveState = MutableStateFlow(LiveTrackerState())
    val liveState: StateFlow<LiveTrackerState> = _liveState.asStateFlow()

    private val _dataVersion = MutableStateFlow(0L)
    val dataVersion: StateFlow<Long> = _dataVersion.asStateFlow()

    fun updateLive(transform: (LiveTrackerState) -> LiveTrackerState) {
        _liveState.value = transform(_liveState.value)
    }

    fun notifyDataChanged() {
        _dataVersion.value = _dataVersion.value + 1L
    }
}

object CleanupFileUtils {
    /**
     * Deletes raw log files, temp cache files, and old intermediate archives while preserving
     * saved final report files for the active/target session.
     */
    fun purgeTemporaryAndRawFiles(
        logsDir: File,
        cacheDir: File,
        reportsDir: File,
        inactiveSessionIds: Set<Long>,
        keepReportSessionId: Long?
    ): Pair<Int, Long> {
        var deletedFiles = 0
        var freedBytes = 0L

        // 1. Delete raw internal logs for inactive/completed sessions (or all if session ID unknown)
        if (logsDir.exists()) {
            logsDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val belongsToInactive = inactiveSessionIds.any { sid ->
                        file.name.startsWith("session_${sid}_")
                    } || inactiveSessionIds.isEmpty()
                    if (belongsToInactive) {
                        val size = file.length()
                        if (file.delete()) {
                            deletedFiles++
                            freedBytes += size
                        }
                    }
                }
            }
        }

        // 2. Delete temporary cache files
        if (cacheDir.exists()) {
            cacheDir.listFiles()?.forEach { child ->
                val size = computeDirBytes(child)
                val count = countFiles(child)
                if (child.deleteRecursively()) {
                    deletedFiles += count
                    freedBytes += size
                }
            }
        }

        // 3. Delete old temp zip bundles & superseded intermediate report files
        if (reportsDir.exists()) {
            reportsDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    val isZip = file.name.endsWith(".zip", ignoreCase = true)
                    val isKeptReport = keepReportSessionId != null &&
                        file.name.startsWith("realitycheck_session_${keepReportSessionId}.")
                    if (isZip || (keepReportSessionId != null && !isKeptReport)) {
                        val size = file.length()
                        if (file.delete()) {
                            deletedFiles++
                            freedBytes += size
                        }
                    }
                }
            }
        }

        return deletedFiles to freedBytes
    }

    fun computeDirBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { computeDirBytes(it) } ?: 0L
    }

    private fun countFiles(file: File): Int {
        if (!file.exists()) return 0
        if (file.isFile) return 1
        return file.listFiles()?.sumOf { countFiles(it) } ?: 0
    }
}

class TrackerRepository(
    private val context: Context,
    private val db: TrackerDatabaseHelper,
    val preferences: PreferencesStore
) {
    private val reportCleanupMutex = Mutex()
    private val usageStatsTracker by lazy { UsageStatsTracker(context) }
    private val notificationCounterStore by lazy { NotificationCounterStore(context) }

    fun internalLogsDir(): File =
        File(context.filesDir, "logs").apply { mkdirs() }

    fun reportsDir(): File =
        File(context.filesDir, "reports").apply { mkdirs() }

    suspend fun createSession(targetDurationMs: Long): TrackingSession? = withContext(Dispatchers.IO) {
        val session = db.createSession(System.currentTimeMillis(), targetDurationMs)
        if (session != null) {
            TrackerRuntimeState.notifyDataChanged()
        }
        session
    }

    suspend fun getSession(sessionId: Long): TrackingSession? = withContext(Dispatchers.IO) {
        db.getSession(sessionId)
    }

    suspend fun getAllSessions(): List<TrackingSession> = withContext(Dispatchers.IO) {
        db.getAllSessions()
    }

    suspend fun updateSessionStatus(
        sessionId: Long,
        status: SessionStatus,
        endedAtMs: Long? = null,
        stopReason: String? = null
    ) = withContext(Dispatchers.IO) {
        db.updateSessionStatus(sessionId, status, endedAtMs, stopReason)
        TrackerRuntimeState.notifyDataChanged()
    }

    suspend fun insertLogEntry(entry: ActivityLogEntry): Long = withContext(Dispatchers.IO) {
        db.insertLogEntry(entry)
    }

    suspend fun extendLogDuration(entryId: Long, addIntervalMs: Long, addMergedCount: Int = 1) =
        withContext(Dispatchers.IO) {
            db.extendLogDuration(entryId, addIntervalMs, addMergedCount)
        }

    suspend fun getLogsForSession(sessionId: Long): List<ActivityLogEntry> = withContext(Dispatchers.IO) {
        db.getLogsForSession(sessionId)
    }

    suspend fun getRecentLogsForSession(sessionId: Long, limit: Int = 400): List<ActivityLogEntry> =
        withContext(Dispatchers.IO) {
            db.getRecentLogsForSession(sessionId, limit = limit)
        }

    suspend fun getSessionStats(sessionId: Long): SessionAggregateStats = withContext(Dispatchers.IO) {
        db.getSessionAggregateStats(sessionId)
    }

    suspend fun getTodayDeviceWellbeing(nowMs: Long = System.currentTimeMillis()): DeviceWellbeingSummary =
        withContext(Dispatchers.IO) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            queryDeviceWellbeingInternal(cal.timeInMillis, nowMs)
        }

    suspend fun getWindowDeviceWellbeing(windowStartMs: Long, windowEndMs: Long): DeviceWellbeingSummary =
        withContext(Dispatchers.IO) {
            queryDeviceWellbeingInternal(windowStartMs, windowEndMs)
        }

    private fun queryDeviceWellbeingInternal(
        windowStartMs: Long,
        windowEndMs: Long
    ): DeviceWellbeingSummary {
        val notifGranted = ActivityNotificationListenerService.hasPermission(context)
        val notifCounts = if (notifGranted) {
            notificationCounterStore.getTodayCounts(windowEndMs)
        } else {
            emptyMap()
        }
        return usageStatsTracker.queryDeviceWellbeingSummary(
            startMillis = windowStartMs,
            endMillis = windowEndMs,
            notificationCounts = notifCounts,
            notificationAccessGranted = notifGranted
        )
    }

    suspend fun saveEstimate(estimate: UserEstimate) = withContext(Dispatchers.IO) {
        db.saveEstimate(estimate)
        TrackerRuntimeState.notifyDataChanged()
    }

    suspend fun getEstimate(sessionId: Long): UserEstimate? = withContext(Dispatchers.IO) {
        db.getEstimate(sessionId)
    }

    suspend fun getOrCreateDefaultEstimate(sessionId: Long): UserEstimate = withContext(Dispatchers.IO) {
        db.getEstimate(sessionId) ?: UserEstimate(
            sessionId = sessionId,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun getStoredReport(sessionId: Long): StoredReportRecord? = withContext(Dispatchers.IO) {
        db.getReport(sessionId)
    }

    suspend fun syncSessionLogsToStorage(sessionId: Long): Pair<File?, String?> = withContext(Dispatchers.IO) {
        val entries = db.getLogsForSession(sessionId)
        val jsonlText = TextContextCleaner.toJsonLines(entries)
        val gzBytes = StorageCompressor.gzipString(jsonlText)

        val internalJsonl = File(internalLogsDir(), "session_${sessionId}_logs.jsonl")
        val wroteJsonl = writeBytesAtomically(internalJsonl, jsonlText.toByteArray(Charsets.UTF_8))
        val internalGz = File(internalLogsDir(), "session_${sessionId}_logs.json.gz")
        writeBytesAtomically(internalGz, gzBytes)

        val sharedPath = if (preferences.current().syncToSharedDocumentsFolder) {
            SharedFolderExporter.writeOrUpdateFile(
                context = context,
                fileName = "realitycheck_session_${sessionId}_logs.jsonl",
                mimeType = "application/x-ndjson",
                bytes = jsonlText.toByteArray(Charsets.UTF_8)
            )
            SharedFolderExporter.writeOrUpdateFile(
                context = context,
                fileName = "realitycheck_session_${sessionId}_logs.json.gz",
                mimeType = "application/gzip",
                bytes = gzBytes
            ).path
        } else {
            null
        }
        (if (wroteJsonl) internalJsonl else null) to sharedPath
    }

    private fun writeBytesAtomically(target: File, bytes: ByteArray): Boolean {
        return runCatching {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target.exists()
        }.getOrDefault(false)
    }

    suspend fun deduplicateAllLogs(): Int = withContext(Dispatchers.IO) {
        var totalMerged = 0
        db.getAllSessions().forEach { s ->
            totalMerged += deduplicateSessionLogsInternal(s.id)
        }
        TrackerRuntimeState.notifyDataChanged()
        totalMerged
    }

    private fun deduplicateSessionLogsInternal(sessionId: Long): Int {
        val entries = db.getLogsForSession(sessionId)
        if (entries.isEmpty()) return 0

        var mergedRows = 0
        val deleteIds = mutableListOf<Long>()
        var anchor: ActivityLogEntry? = null
        var anchorIntervalMs = 0L
        var anchorMergedCount = 1

        fun flushAnchor() {
            val a = anchor ?: return
            if (anchorIntervalMs != a.intervalMs || anchorMergedCount != a.mergedCount) {
                db.updateLogEntryAfterCompaction(a.id, anchorIntervalMs, anchorMergedCount)
            }
        }

        for (entry in entries) {
            val prev = anchor
            val canMerge = prev != null &&
                entry.isScreenOn == prev.isScreenOn &&
                entry.packageName == prev.packageName &&
                entry.contextHash == prev.contextHash &&
                TextContextCleaner.localHourBucket(entry.timestampMs) ==
                TextContextCleaner.localHourBucket(prev.timestampMs)

            if (canMerge) {
                anchorIntervalMs += entry.intervalMs
                anchorMergedCount += entry.mergedCount
                deleteIds.add(entry.id)
                mergedRows++
            } else {
                flushAnchor()
                anchor = entry
                anchorIntervalMs = entry.intervalMs
                anchorMergedCount = entry.mergedCount
            }
        }
        flushAnchor()
        db.deleteLogEntriesByIds(deleteIds)
        return mergedRows
    }

    suspend fun generateAndSaveReport(
        sessionId: Long,
        markCompleted: Boolean
    ): StoredReportRecord? = withContext(Dispatchers.IO) {
        reportCleanupMutex.withLock {
            val session = db.getSession(sessionId) ?: return@withContext null
            val now = System.currentTimeMillis()
            if (markCompleted && session.status != SessionStatus.COMPLETED) {
                db.updateSessionStatus(
                    sessionId = sessionId,
                    status = SessionStatus.COMPLETED,
                    endedAtMs = session.endedAtMs ?: now,
                    stopReason = session.stopReason ?: "Report generated"
                )
            }

            val settings = preferences.current()
            if (settings.deduplicateUnchangedLogs) {
                deduplicateSessionLogsInternal(sessionId)
            }

            val refreshedSession = db.getSession(sessionId) ?: session
            val entries = db.getLogsForSession(sessionId)
            val existingStoredReport = db.getReport(sessionId)
            val estimate = db.getEstimate(sessionId) ?: UserEstimate(sessionId = sessionId)

            var report: ActivityReport = if (entries.isEmpty() && existingStoredReport != null) {
                ReportGenerator.reapplyEstimate(existingStoredReport.report, estimate, nowMs = now)
            } else {
                val jsonlText = TextContextCleaner.toJsonLines(entries)
                val rawLogBytes = jsonlText.toByteArray(Charsets.UTF_8).size.toLong()
                val compressedLogBytes = StorageCompressor.gzipString(jsonlText).size.toLong()
                val wellbeingStart = entries.firstOrNull()?.timestampMs ?: refreshedSession.startedAtMs
                val wellbeingEnd = refreshedSession.endedAtMs
                    ?: entries.lastOrNull()?.let { it.timestampMs + it.intervalMs }
                    ?: now
                val wellbeingSummary = queryDeviceWellbeingInternal(wellbeingStart, wellbeingEnd)
                ReportGenerator.generate(
                    session = refreshedSession,
                    entries = entries,
                    estimate = estimate,
                    rawJsonLogBytes = rawLogBytes,
                    compressedLogBytes = compressedLogBytes,
                    sharedFolderLabel = if (settings.syncToSharedDocumentsFolder) {
                        "Documents/RealityCheck"
                    } else {
                        "Internal App Storage"
                    },
                    nowMs = now,
                    deviceWellbeing = wellbeingSummary
                )
            }

            if (settings.geminiApiKey.isNotBlank()) {
                val geminiResult = GeminiReportAnalyzer.analyzeSessionWithGemini(
                    report = report,
                    apiKey = settings.geminiApiKey,
                    model = settings.geminiModel
                )
                report = report.copy(
                    aiNarrative = geminiResult.reportText ?: report.aiNarrative,
                    aiError = geminiResult.errorMessage
                )
            }

            val shouldAutoCleanup = markCompleted && settings.autoCleanupAfterReport

            val mdText = ReportExporter.toMarkdown(report)
            val htmlText = ReportExporter.toHtml(report)
            val jsonText = ReportExporter.toJson(report)

            val dir = reportsDir()
            val mdFile = File(dir, "realitycheck_session_$sessionId.md")
            val htmlFile = File(dir, "realitycheck_session_$sessionId.html")
            val mdWritten = writeBytesAtomically(mdFile, mdText.toByteArray(Charsets.UTF_8)) && mdFile.length() > 0L
            val htmlWritten = writeBytesAtomically(htmlFile, htmlText.toByteArray(Charsets.UTF_8)) && htmlFile.length() > 0L
            var internalLogPath: String? = null

            if (!shouldAutoCleanup && entries.isNotEmpty()) {
                val (internalLogFile, _) = syncSessionLogsToStorage(sessionId)
                internalLogPath = internalLogFile?.absolutePath
            }

            if (settings.syncToSharedDocumentsFolder) {
                SharedFolderExporter.writeOrUpdateFile(
                    context = context,
                    fileName = "realitycheck_session_${sessionId}_report.md",
                    mimeType = "text/markdown",
                    bytes = mdText.toByteArray(Charsets.UTF_8)
                )
                SharedFolderExporter.writeOrUpdateFile(
                    context = context,
                    fileName = "realitycheck_session_${sessionId}_report.html",
                    mimeType = "text/html",
                    bytes = htmlText.toByteArray(Charsets.UTF_8)
                )
                SharedFolderExporter.writeOrUpdateFile(
                    context = context,
                    fileName = "realitycheck_session_${sessionId}_report.json",
                    mimeType = "application/json",
                    bytes = jsonText.toByteArray(Charsets.UTF_8)
                )
            }

            var record = StoredReportRecord(
                sessionId = sessionId,
                generatedAtMs = now,
                report = report,
                markdownPath = if (mdWritten) mdFile.absolutePath else null,
                htmlPath = if (htmlWritten) htmlFile.absolutePath else null,
                jsonLogPath = internalLogPath
            )
            val dbSaved = db.saveReport(record)
            val reportVerified = dbSaved && mdWritten && htmlWritten && db.getReport(sessionId) != null

            if (shouldAutoCleanup && reportVerified) {
                performAutoCleanupInternal(completedSessionId = sessionId)
                db.getReport(sessionId)?.let { updated -> record = updated }
            }

            TrackerRuntimeState.notifyDataChanged()
            record
        }
    }

    suspend fun performAutoCleanup(completedSessionId: Long? = null): CleanupSummary =
        withContext(Dispatchers.IO) {
            reportCleanupMutex.withLock {
                val summary = performAutoCleanupInternal(completedSessionId)
                TrackerRuntimeState.notifyDataChanged()
                summary
            }
        }

    private fun performAutoCleanupInternal(completedSessionId: Long? = null): CleanupSummary {
        val dbFile = context.getDatabasePath("realitycheck_logs.db")
        val dbBytesBefore = if (dbFile.exists()) dbFile.length() else 0L

        val inactiveIds = db.getInactiveSessionIds().toMutableSet()
        if (completedSessionId != null) {
            inactiveIds.add(completedSessionId)
        }

        val deletedRows = db.purgeRawLogsForInactiveSessions(completedSessionId)
        val dbBytesAfter = if (dbFile.exists()) dbFile.length() else 0L
        val dbFreed = (dbBytesBefore - dbBytesAfter).coerceAtLeast(0L)

        val (localFilesDeleted, localBytesFreed) = CleanupFileUtils.purgeTemporaryAndRawFiles(
            logsDir = internalLogsDir(),
            cacheDir = context.cacheDir,
            reportsDir = reportsDir(),
            inactiveSessionIds = inactiveIds,
            keepReportSessionId = completedSessionId
        )

        val (sharedLogsDeleted, sharedBytesFreed) = SharedFolderExporter.deleteFilesMatching(context) { name ->
            inactiveIds.any { sid ->
                name == "realitycheck_session_${sid}_logs.jsonl" ||
                    name == "realitycheck_session_${sid}_logs.json.gz"
            }
        }

        // Also mark existing saved reports for purged sessions as cleaned if needed
        if (completedSessionId != null) {
            db.getReport(completedSessionId)?.let { rec ->
                if (!rec.report.rawLogsAutoCleaned) {
                    db.saveReport(rec.copy(report = rec.report.copy(rawLogsAutoCleaned = true)))
                }
            }
        }

        val now = System.currentTimeMillis()
        notificationCounterStore.pruneStaleDays(now)
        val totalFreed = dbFreed + localBytesFreed + sharedBytesFreed
        val summary = CleanupSummary(
            deletedLogRows = deletedRows,
            deletedFilesCount = localFilesDeleted + sharedLogsDeleted,
            bytesFreed = totalFreed,
            executedAtMs = now
        )
        val timerEnabled = preferences.current().autoCleanupTimerEnabled
        val nextAt = if (timerEnabled) now + AutoCleanupScheduler.CLEANUP_INTERVAL_MS else 0L
        preferences.recordCleanup(summary, nextAt)
        return summary
    }

    suspend fun createSessionZipArchive(sessionId: Long): File? = withContext(Dispatchers.IO) {
        val record = db.getReport(sessionId) ?: generateAndSaveReport(sessionId, markCompleted = false)
            ?: return@withContext null
        val report = record.report
        val entries = db.getLogsForSession(sessionId)

        val textMap = linkedMapOf(
            "report.md" to ReportExporter.toMarkdown(report),
            "report.html" to ReportExporter.toHtml(report),
            "report.json" to ReportExporter.toJson(report)
        )
        if (entries.isNotEmpty()) {
            textMap["activity_logs.jsonl"] = TextContextCleaner.toJsonLines(entries)
        }

        val destZip = File(reportsDir(), "realitycheck_session_${sessionId}_bundle.zip")
        StorageCompressor.createCompressedArchive(
            destZip = destZip,
            textEntries = textMap
        )
        destZip
    }

    suspend fun getLocalStorageBytes(): Long = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath("realitycheck_logs.db")
        val logsBytes = CleanupFileUtils.computeDirBytes(internalLogsDir())
        val reportsBytes = CleanupFileUtils.computeDirBytes(reportsDir())
        val cacheBytes = CleanupFileUtils.computeDirBytes(context.cacheDir)
        (if (dbFile.exists()) dbFile.length() else 0L) + logsBytes + reportsBytes + cacheBytes
    }
}
