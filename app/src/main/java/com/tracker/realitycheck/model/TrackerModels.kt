package com.tracker.realitycheck.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ActivityCategory(
    val displayName: String,
    val shortLabel: String,
    val colorHex: Long
) {
    WORK_PRODUCTIVITY("Work & Productivity", "Work", 0xFF2563EB),
    LEARNING_READING("Learning & Reading", "Learning", 0xFF0D9488),
    COMMUNICATION("Communication & Messaging", "Messaging", 0xFF7C3AED),
    SOCIAL_MEDIA("Social Media", "Social", 0xFFDB2777),
    VIDEO_ENTERTAINMENT("Video & Entertainment", "Video", 0xFFEA580C),
    GAMING("Gaming", "Gaming", 0xFFDC2626),
    BROWSING_UTILITIES("Browsing & Utilities", "Utilities", 0xFF4F46E5),
    OTHER("Other", "Other", 0xFF64748B);

    companion object {
        fun fromNameOrDefault(name: String?): ActivityCategory {
            if (name.isNullOrBlank()) return OTHER
            return entries.firstOrNull { it.name == name } ?: OTHER
        }
    }
}

enum class SessionStatus {
    ACTIVE,
    PAUSED,
    INTERRUPTED,
    COMPLETED;

    companion object {
        fun fromNameOrDefault(name: String?): SessionStatus =
            entries.firstOrNull { it.name == name } ?: INTERRUPTED
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Charcoal Dark"),
    LIGHT("Light")
}

enum class ContrastLevel(val label: String) {
    STANDARD("Standard"),
    MEDIUM("Medium"),
    HIGH("High")
}

enum class ContextSource(val label: String) {
    USAGE_STATS("UsageStats"),
    ACCESSIBILITY_CONTEXT("Accessibility + UsageStats"),
    SCREEN_OFF("Screen Off"),
    REDACTED("Privacy Redacted");

    companion object {
        fun fromNameOrDefault(name: String?): ContextSource =
            entries.firstOrNull { it.name == name } ?: USAGE_STATS
    }
}

data class TrackingSession(
    val id: Long,
    val startedAtMs: Long,
    val targetDurationMs: Long,
    val endedAtMs: Long? = null,
    val status: SessionStatus = SessionStatus.ACTIVE,
    val stopReason: String? = null,
    val blindEstimateLocked: Boolean = false
)

data class ActivityLogEntry(
    val id: Long = 0L,
    val sessionId: Long,
    val timestampMs: Long,
    val intervalMs: Long,
    val mergedCount: Int = 1,
    val packageName: String,
    val appLabel: String,
    val category: ActivityCategory,
    val isScreenOn: Boolean,
    val windowTitle: String = "",
    val contextSnippet: String = "",
    val contextKeywords: List<String> = emptyList(),
    val contextSource: ContextSource = ContextSource.USAGE_STATS,
    val contextHash: Long = 0L
)

data class AppEstimate(
    val appNameOrPackage: String,
    val estimatedMinutes: Int,
    val note: String = ""
)

data class UserEstimate(
    val sessionId: Long,
    val categoryMinutes: Map<ActivityCategory, Int> = emptyMap(),
    val appEstimates: List<AppEstimate> = emptyList(),
    val dailyIntentNote: String = "",
    val updatedAtMs: Long = 0L,
    val lockedBeforeReport: Boolean = false
) {
    fun totalEstimatedMinutes(): Int = categoryMinutes.values.sum()
}

data class CategoryComparison(
    val category: ActivityCategory,
    val estimatedMinutes: Double,
    val actualMinutes: Double,
    val deltaMinutes: Double,
    val percentOfActual: Double
)

data class AppBreakdown(
    val packageName: String,
    val appLabel: String,
    val category: ActivityCategory,
    val actualMinutes: Double,
    val estimatedMinutes: Double?,
    val checkCount: Int,
    val changeEvents: Int,
    val switchCount: Int,
    val topKeywords: List<String>,
    val sampleContexts: List<String>
)

data class AppWellbeingUsage(
    val packageName: String,
    val appLabel: String,
    val foregroundTimeMs: Long,
    val launchCount: Int,
    val notificationCount: Int = 0
)

data class DeviceWellbeingSummary(
    val windowStartMs: Long = 0L,
    val windowEndMs: Long = 0L,
    val totalScreenTimeMs: Long = 0L,
    val totalAppLaunches: Int = 0,
    val phoneUnlocks: Int = 0,
    val screenOnCount: Int = 0,
    val screenOffCount: Int = 0,
    val notificationAccessGranted: Boolean = false,
    val totalNotifications: Int = 0,
    val notificationsByPackage: Map<String, Int> = emptyMap(),
    val appUsages: List<AppWellbeingUsage> = emptyList(),
    val hasUsagePermission: Boolean = false
)

data class HourlySummary(
    val hourStartMs: Long,
    val hourLabel: String,
    val activeMinutes: Double,
    val topApps: List<Pair<String, Double>>,
    val dominantCategory: ActivityCategory,
    val contextHighlights: List<String>,
    val narrative: String
)

data class ActivityReport(
    val sessionId: Long,
    val generatedAtMs: Long,
    val windowStartMs: Long,
    val windowEndMs: Long,
    val totalTrackedWallMs: Long,
    val totalActiveScreenMinutes: Double,
    val totalScreenOffMinutes: Double,
    val totalEstimatedScreenMinutes: Double,
    val netEstimateDeltaMinutes: Double,
    val estimateAccuracyScore: Int,
    val totalChecksPerformed: Int,
    val recordedChangeEvents: Int,
    val deduplicatedChecksSkipped: Int,
    val rawJsonLogBytes: Long,
    val compressedLogBytes: Long,
    val sharedFolderLabel: String,
    val contextSwitches: Int,
    val longestFocusMinutes: Double,
    val longestFocusApp: String,
    val dailyIntentNote: String,
    val biggestUnderestimate: CategoryComparison?,
    val biggestOverestimate: CategoryComparison?,
    val categoryComparisons: List<CategoryComparison>,
    val appBreakdowns: List<AppBreakdown>,
    val hourlySummaries: List<HourlySummary>,
    val headlineVerdict: String,
    val actionableInsights: List<String>,
    val aiNarrative: String? = null,
    val aiError: String? = null,
    val rawLogsAutoCleaned: Boolean = false,
    val deviceWellbeing: DeviceWellbeingSummary? = null
)

data class CleanupSummary(
    val deletedLogRows: Int = 0,
    val deletedFilesCount: Int = 0,
    val bytesFreed: Long = 0L,
    val executedAtMs: Long = 0L
)

data class StoredReportRecord(
    val sessionId: Long,
    val generatedAtMs: Long,
    val report: ActivityReport,
    val markdownPath: String?,
    val htmlPath: String?,
    val jsonLogPath: String?
)

data class SessionAggregateStats(
    val totalChecks: Int = 0,
    val activeScreenChecks: Int = 0,
    val changeEvents: Int = 0,
    val deduplicatedChecks: Int = 0,
    val lastEntry: ActivityLogEntry? = null
)

data class TrackerSettings(
    val intervalSeconds: Int = 5,
    val targetHours: Int = 24,
    val deduplicateUnchangedLogs: Boolean = true,
    val captureAccessibilityContext: Boolean = true,
    val compressLogsAndReports: Boolean = true,
    val syncToSharedDocumentsFolder: Boolean = true,
    val blindEstimateMode: Boolean = true,
    val autoCleanupAfterReport: Boolean = true,
    val autoCleanupTimerEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val contrastLevel: ContrastLevel = ContrastLevel.STANDARD,
    val excludedPackages: Set<String> = emptySet(),
    val categoryOverrides: Map<String, ActivityCategory> = emptyMap(),
    val geminiApiKey: String = "",
    val geminiModel: String = "gemini-2.5-flash"
)

data class LiveTrackerState(
    val isServiceRunning: Boolean = false,
    val isPaused: Boolean = false,
    val sessionId: Long? = null,
    val sessionStartedAtMs: Long = 0L,
    val targetDurationMs: Long = 24L * 60L * 60L * 1000L,
    val totalChecks: Int = 0,
    val activeChecks: Int = 0,
    val changeEventsRecorded: Int = 0,
    val deduplicatedChecks: Int = 0,
    val currentAppLabel: String = "Waiting for tracking...",
    val currentPackageName: String = "",
    val currentCategory: ActivityCategory = ActivityCategory.OTHER,
    val latestContextSnippet: String = "",
    val contextSource: ContextSource = ContextSource.USAGE_STATS,
    val lastCheckAtMs: Long = 0L,
    val sharedFolderStatus: String = "Documents/RealityCheck",
    val statusMessage: String = "Ready to track"
)

object Formatters {
    fun formatDurationMinutes(minutes: Double): String {
        val totalMinutes = minutes.roundToInt().coerceAtLeast(0)
        val hours = totalMinutes / 60
        val mins = totalMinutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h 0m"
            totalMinutes == 0 && minutes > 0.05 -> "<1m"
            else -> "${mins}m"
        }
    }

    fun formatSignedMinutes(deltaMinutes: Double): String {
        val rounded = deltaMinutes.roundToInt()
        if (rounded == 0) return "0m"
        val sign = if (rounded > 0) "+" else "-"
        return "$sign${formatDurationMinutes(abs(rounded).toDouble())}"
    }

    fun formatElapsedClock(millis: Long): String {
        val totalSec = (millis / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}
