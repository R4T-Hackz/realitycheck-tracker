package com.tracker.realitycheck.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tracker.realitycheck.RealityCheckApp
import com.tracker.realitycheck.capture.AccessibilityContextHolder
import com.tracker.realitycheck.capture.ActivityNotificationListenerService
import com.tracker.realitycheck.capture.ActivityTrackerService
import com.tracker.realitycheck.capture.TextContextCleaner
import com.tracker.realitycheck.capture.UsageStatsTracker
import com.tracker.realitycheck.data.AutoCleanupScheduler
import com.tracker.realitycheck.data.TrackerRuntimeState
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.CleanupSummary
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.LiveTrackerState
import com.tracker.realitycheck.model.SessionAggregateStats
import com.tracker.realitycheck.model.StoredReportRecord
import com.tracker.realitycheck.model.TrackerSettings
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import com.tracker.realitycheck.report.ReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

enum class AppTab(val title: String) {
    TRACK("Track"),
    ESTIMATE("My Estimate"),
    REPORT("24h Report"),
    LOG("Activity Log")
}

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    MARKDOWN("md", "text/markdown", "Markdown"),
    HTML("html", "text/html", "HTML Dashboard"),
    JSONL("jsonl", "application/x-ndjson", "JSONL Logs"),
    ZIP_ARCHIVE("zip", "application/zip", "Compressed ZIP")
}

data class UiState(
    val selectedTab: AppTab = AppTab.TRACK,
    val showSettings: Boolean = false,
    val hasUsagePermission: Boolean = false,
    val hasAccessibilityEnabled: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val hasNotificationListenerPermission: Boolean = false,
    val sessions: List<TrackingSession> = emptyList(),
    val selectedSessionId: Long? = null,
    val selectedSessionStats: SessionAggregateStats = SessionAggregateStats(),
    val currentEstimate: UserEstimate = UserEstimate(sessionId = 0L),
    val currentReport: StoredReportRecord? = null,
    val recentLogEntries: List<ActivityLogEntry> = emptyList(),
    val todayWellbeing: DeviceWellbeingSummary = DeviceWellbeingSummary(),
    val localStorageBytes: Long = 0L,
    val isGeneratingReport: Boolean = false,
    val blindGateBypassedSessionIds: Set<Long> = emptySet(),
    val bannerMessage: String? = null
)

class TrackerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as RealityCheckApp
    private val repository = app.repository
    private val usageTracker = UsageStatsTracker(application)

    val liveTrackerState: StateFlow<LiveTrackerState> = TrackerRuntimeState.liveState
    val settings: StateFlow<TrackerSettings> = repository.preferences.settings
    val lastCleanup: StateFlow<CleanupSummary?> = repository.preferences.lastCleanup
    val nextCleanupAtMs: StateFlow<Long> = repository.preferences.nextCleanupAtMs

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val sessionTransitionInFlight = AtomicBoolean(false)
    private val serviceActionDebounceMs = 500L
    @Volatile
    private var lastServiceActionAtMs = 0L

    init {
        viewModelScope.launch {
            TrackerRuntimeState.dataVersion.collect {
                refreshAll()
            }
        }
    }

    fun refreshPermissions(hasNotifPerm: Boolean) {
        val hasUsage = usageTracker.hasUsageStatsPermission()
        val hasNotifListener = ActivityNotificationListenerService.hasPermission(app)
        _uiState.value = _uiState.value.copy(
            hasUsagePermission = hasUsage,
            hasAccessibilityEnabled = AccessibilityContextHolder.isServiceConnected,
            hasNotificationPermission = hasNotifPerm,
            hasNotificationListenerPermission = hasNotifListener
        )
    }

    fun refreshTodayWellbeing() {
        viewModelScope.launch {
            val wellbeing = repository.getTodayDeviceWellbeing()
            _uiState.value = _uiState.value.copy(
                todayWellbeing = wellbeing,
                hasNotificationListenerPermission = ActivityNotificationListenerService.hasPermission(app)
            )
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.value = _uiState.value.copy(selectedTab = tab)
    }

    fun setShowSettings(show: Boolean) {
        _uiState.value = _uiState.value.copy(showSettings = show)
    }

    fun selectSession(sessionId: Long) {
        _uiState.value = _uiState.value.copy(selectedSessionId = sessionId)
        viewModelScope.launch {
            loadSessionDetails(sessionId)
        }
    }

    fun clearBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null)
    }

    fun bypassBlindGate(sessionId: Long) {
        val next = _uiState.value.blindGateBypassedSessionIds + sessionId
        _uiState.value = _uiState.value.copy(blindGateBypassedSessionIds = next)
    }

    fun refreshAll() {
        viewModelScope.launch {
            val sessions = repository.getAllSessions()
            val liveSid = TrackerRuntimeState.liveState.value.sessionId
            val targetSid = _uiState.value.selectedSessionId
                ?.takeIf { sid -> sessions.any { it.id == sid } }
                ?: liveSid?.takeIf { sid -> sessions.any { it.id == sid } }
                ?: sessions.firstOrNull()?.id

            val bytes = repository.getLocalStorageBytes()
            val wellbeing = repository.getTodayDeviceWellbeing()
            _uiState.value = _uiState.value.copy(
                sessions = sessions,
                selectedSessionId = targetSid,
                todayWellbeing = wellbeing,
                localStorageBytes = bytes,
                hasAccessibilityEnabled = AccessibilityContextHolder.isServiceConnected,
                hasNotificationListenerPermission = ActivityNotificationListenerService.hasPermission(app)
            )
            if (targetSid != null) {
                loadSessionDetails(targetSid)
            } else {
                val draft = repository.getOrCreateDefaultEstimate(0L)
                _uiState.value = _uiState.value.copy(
                    currentEstimate = draft,
                    currentReport = null,
                    recentLogEntries = emptyList(),
                    selectedSessionStats = SessionAggregateStats()
                )
            }
        }
    }

    private suspend fun loadSessionDetails(sessionId: Long) {
        val stats = repository.getSessionStats(sessionId)
        val estimate = repository.getOrCreateDefaultEstimate(sessionId)
        val report = repository.getStoredReport(sessionId)
        val logs = repository.getRecentLogsForSession(sessionId, limit = 400)
        _uiState.value = _uiState.value.copy(
            selectedSessionStats = stats,
            currentEstimate = estimate,
            currentReport = report,
            recentLogEntries = logs
        )
    }

    fun startNewTrackingSession(context: Context) {
        if (TrackerRuntimeState.liveState.value.isServiceRunning) return
        if (!sessionTransitionInFlight.compareAndSet(false, true)) return

        viewModelScope.launch {
            try {
                val targetHours = settings.value.targetHours
                val targetDurationMs = targetHours.toLong() * 60L * 60L * 1000L
                val session = repository.createSession(targetDurationMs)
                if (session == null) {
                    _uiState.value = _uiState.value.copy(
                        bannerMessage = "Could not initialize local tracking database"
                    )
                    return@launch
                }

                val draft = repository.getEstimate(0L)
                if (draft != null && (draft.totalEstimatedMinutes() > 0 || draft.dailyIntentNote.isNotBlank() || draft.appEstimates.isNotEmpty())) {
                    repository.saveEstimate(
                        draft.copy(
                            sessionId = session.id,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                    repository.saveEstimate(UserEstimate(sessionId = 0L, updatedAtMs = System.currentTimeMillis()))
                }

                _uiState.value = _uiState.value.copy(
                    selectedSessionId = session.id,
                    bannerMessage = "Started ${targetHours}h JSON/text activity logger (5s interval)"
                )

                val serviceIntent = ActivityTrackerService.buildStartIntent(
                    context = context,
                    sessionId = session.id,
                    targetDurationMs = targetDurationMs
                )
                ContextCompat.startForegroundService(context, serviceIntent)
                refreshAll()
            } finally {
                sessionTransitionInFlight.set(false)
            }
        }
    }

    fun resumeInterruptedSession(context: Context, sessionId: Long) {
        if (TrackerRuntimeState.liveState.value.isServiceRunning) return
        if (!sessionTransitionInFlight.compareAndSet(false, true)) return

        viewModelScope.launch {
            try {
                val session = repository.getSession(sessionId) ?: return@launch
                val serviceIntent = ActivityTrackerService.buildStartIntent(
                    context = context,
                    sessionId = session.id,
                    targetDurationMs = session.targetDurationMs
                )
                ContextCompat.startForegroundService(context, serviceIntent)
            } finally {
                sessionTransitionInFlight.set(false)
            }
        }
    }

    fun sendServiceAction(context: Context, action: String) {
        val now = System.currentTimeMillis()
        if (now - lastServiceActionAtMs < serviceActionDebounceMs) return
        lastServiceActionAtMs = now
        val intent = Intent(context, ActivityTrackerService::class.java).setAction(action)
        runCatching {
            context.startService(intent)
        }.onFailure {
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Tracker service is not currently active"
            )
        }
    }

    fun saveEstimate(estimate: UserEstimate, lockAndOpenReport: Boolean = false) {
        viewModelScope.launch {
            val targetSid = _uiState.value.selectedSessionId ?: 0L
            val saved = estimate.copy(
                sessionId = targetSid,
                updatedAtMs = System.currentTimeMillis(),
                lockedBeforeReport = estimate.lockedBeforeReport || lockAndOpenReport
            )
            repository.saveEstimate(saved)
            _uiState.value = _uiState.value.copy(
                currentEstimate = saved,
                bannerMessage = if (lockAndOpenReport) {
                    "Estimate locked! Generating comparison…"
                } else {
                    "Self-reported estimate saved"
                }
            )
            if (lockAndOpenReport && targetSid > 0L) {
                generateReportForSession(targetSid, markCompleted = false)
                _uiState.value = _uiState.value.copy(selectedTab = AppTab.REPORT)
            }
        }
    }

    fun generateReportForSession(sessionId: Long, markCompleted: Boolean) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isGeneratingReport = true)
            val record = repository.generateAndSaveReport(sessionId, markCompleted = markCompleted)
            val err = record?.report?.aiError
            _uiState.value = _uiState.value.copy(
                isGeneratingReport = false,
                currentReport = record,
                bannerMessage = when {
                    record == null -> "Could not generate report"
                    !err.isNullOrBlank() -> "Report saved (Gemini note: $err)"
                    record.report.rawLogsAutoCleaned -> "24h report saved & old raw logs auto-cleaned!"
                    !record.report.aiNarrative.isNullOrBlank() -> "24h Gemini Improvement Report ready!"
                    else -> "Report synced to Documents/RealityCheck"
                }
            )
            loadSessionDetails(sessionId)
        }
    }

    fun openReportForSession(sessionId: Long) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                selectedSessionId = sessionId,
                selectedTab = AppTab.REPORT
            )
            val existing = repository.getStoredReport(sessionId)
            if (existing == null) {
                generateReportForSession(sessionId, markCompleted = false)
            } else {
                loadSessionDetails(sessionId)
            }
        }
    }

    fun updateSettings(transform: (TrackerSettings) -> TrackerSettings) {
        val beforeTimer = settings.value.autoCleanupTimerEnabled
        repository.preferences.update(transform)
        val afterTimer = settings.value.autoCleanupTimerEnabled
        if (beforeTimer != afterTimer) {
            AutoCleanupScheduler.syncSchedule(
                context = app,
                enabled = afterTimer,
                preferencesStore = repository.preferences
            )
        }
    }

    fun runAutoCleanupNow() {
        viewModelScope.launch {
            val summary = repository.performAutoCleanup()
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Auto-cleanup finished: ${summary.deletedLogRows} log rows & ${summary.deletedFilesCount} files deleted (${Formatters.formatBytes(summary.bytesFreed)} freed)"
            )
            refreshAll()
        }
    }

    fun overridePackageCategory(packageName: String, category: ActivityCategory) {
        repository.preferences.update { s ->
            s.copy(categoryOverrides = s.categoryOverrides + (packageName to category))
        }
        _uiState.value = _uiState.value.copy(
            bannerMessage = "Updated category for $packageName → ${category.shortLabel}"
        )
    }

    fun deduplicateAndSyncLogs() {
        viewModelScope.launch {
            val merged = repository.deduplicateAllLogs()
            val sid = _uiState.value.selectedSessionId
            if (sid != null) {
                repository.syncSessionLogsToStorage(sid)
            }
            _uiState.value = _uiState.value.copy(
                bannerMessage = "Merged $merged duplicate entries & synced to Documents/RealityCheck"
            )
            refreshAll()
        }
    }

    fun shareReport(context: Context, format: ExportFormat) {
        val record = _uiState.value.currentReport ?: return
        viewModelScope.launch {
            val file = when (format) {
                ExportFormat.ZIP_ARCHIVE -> repository.createSessionZipArchive(record.sessionId)
                ExportFormat.JSONL -> withContext(Dispatchers.IO) {
                    runCatching {
                        val entries = repository.getLogsForSession(record.sessionId)
                        File(repository.internalLogsDir(), "session_${record.sessionId}_logs.jsonl").apply {
                            writeText(TextContextCleaner.toJsonLines(entries))
                        }
                    }.getOrNull()
                }
                else -> withContext(Dispatchers.IO) {
                    runCatching {
                        val outDir = repository.reportsDir()
                        val outFile = File(outDir, "realitycheck_session_${record.sessionId}.${format.extension}")
                        val content = when (format) {
                            ExportFormat.MARKDOWN -> ReportExporter.toMarkdown(record.report)
                            ExportFormat.HTML -> ReportExporter.toHtml(record.report)
                            ExportFormat.JSONL, ExportFormat.ZIP_ARCHIVE -> ""
                        }
                        outFile.writeText(content)
                        outFile
                    }.getOrNull()
                }
            } ?: run {
                _uiState.value = _uiState.value.copy(bannerMessage = "Could not prepare export file")
                return@launch
            }

            runCatching {
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = format.mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "RealityCheck 24h Activity Report")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share ${format.label}"))
            }.onFailure {
                _uiState.value = _uiState.value.copy(bannerMessage = "No compatible share app available")
            }
        }
    }
}
