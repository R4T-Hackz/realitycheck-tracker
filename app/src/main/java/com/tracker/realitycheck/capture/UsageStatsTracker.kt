package com.tracker.realitycheck.capture

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.AppWellbeingUsage
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import java.util.concurrent.ConcurrentHashMap

object AppCategoryClassifier {

    fun classifyPackage(
        packageName: String,
        appLabel: String,
        androidCategory: Int,
        overrides: Map<String, ActivityCategory> = emptyMap()
    ): ActivityCategory {
        overrides[packageName]?.let { return it }

        val pkg = packageName.lowercase()
        val label = appLabel.lowercase()

        if (VIDEO_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.VIDEO_ENTERTAINMENT
        }
        if (SOCIAL_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.SOCIAL_MEDIA
        }
        if (COMMUNICATION_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.COMMUNICATION
        }
        if (WORK_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.WORK_PRODUCTIVITY
        }
        if (LEARNING_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.LEARNING_READING
        }
        if (BROWSER_UTILITY_TOKENS.any { pkg.contains(it) || label.contains(it) }) {
            return ActivityCategory.BROWSING_UTILITIES
        }

        return when (androidCategory) {
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> ActivityCategory.WORK_PRODUCTIVITY
            ApplicationInfo.CATEGORY_SOCIAL -> ActivityCategory.SOCIAL_MEDIA
            ApplicationInfo.CATEGORY_VIDEO -> ActivityCategory.VIDEO_ENTERTAINMENT
            ApplicationInfo.CATEGORY_GAME -> ActivityCategory.GAMING
            ApplicationInfo.CATEGORY_NEWS -> ActivityCategory.LEARNING_READING
            ApplicationInfo.CATEGORY_AUDIO -> ActivityCategory.VIDEO_ENTERTAINMENT
            ApplicationInfo.CATEGORY_MAPS -> ActivityCategory.BROWSING_UTILITIES
            ApplicationInfo.CATEGORY_IMAGE -> ActivityCategory.BROWSING_UTILITIES
            else -> ActivityCategory.OTHER
        }
    }

    private val VIDEO_TOKENS = listOf(
        "youtube", "netflix", "twitch", "tiktok", "musically", "primevideo",
        "disney", "hulu", "vimeo", "spotify", "vlc", "mxtech", "hotstar"
    )

    private val SOCIAL_TOKENS = listOf(
        "instagram", "facebook", "katana", "twitter", "x.android", "reddit",
        "snapchat", "pinterest", "linkedin", "threads", "mastodon", "bluesky"
    )

    private val COMMUNICATION_TOKENS = listOf(
        "whatsapp", "telegram", "discord", "slack", "signal", "messaging",
        "mms", "dialer", "contacts", "gmail", "outlook", "k9", "teams", "zoom", "meet"
    )

    private val WORK_TOKENS = listOf(
        "docs", "sheets", "slides", "notion", "obsidian", "github", "gitlab",
        "termux", "vscode", "code", "calendar", "keep", "todoist", "asana",
        "trello", "jira", "linear", "office", "word", "excel", "antigem", "realitycheck"
    )

    private val LEARNING_TOKENS = listOf(
        "kindle", "duolingo", "coursera", "udemy", "khan", "medium",
        "wikipedia", "anki", "pocket", "audible", "epub", "readwise"
    )

    private val BROWSER_UTILITY_TOKENS = listOf(
        "chrome", "firefox", "fenix", "brave", "opera", "duckduckgo", "edge",
        "browser", "settings", "launcher", "calculator", "clock", "files", "gallery"
    )
}

data class ResolvedAppMeta(
    val packageName: String,
    val appLabel: String,
    val androidCategory: Int
)

data class ForegroundResolutionResult(
    val meta: ResolvedAppMeta,
    val category: ActivityCategory,
    val hasUsagePermission: Boolean
)

enum class DeviceUsageEventType {
    FOREGROUND,
    BACKGROUND,
    KEYGUARD_HIDDEN,
    SCREEN_INTERACTIVE,
    SCREEN_NON_INTERACTIVE
}

data class DeviceUsageEvent(
    val packageName: String,
    val timestampMs: Long,
    val type: DeviceUsageEventType
)

/**
 * Pure JVM-testable aggregator converting Android UsageEvents into daily Digital Wellbeing metrics.
 */
object DeviceUsageEventAggregator {
    private const val SAME_APP_HOP_MERGE_GAP_MS = 1_500L

    fun aggregate(
        events: List<DeviceUsageEvent>,
        windowStartMs: Long,
        windowEndMs: Long,
        hasUsagePermission: Boolean,
        notificationCounts: Map<String, Int> = emptyMap(),
        notificationAccessGranted: Boolean = false,
        labelResolver: (String) -> String = { it }
    ): DeviceWellbeingSummary {
        val safeNotifs = if (notificationAccessGranted) notificationCounts else emptyMap()
        if (!hasUsagePermission || windowEndMs <= windowStartMs) {
            return DeviceWellbeingSummary(
                windowStartMs = windowStartMs,
                windowEndMs = windowEndMs,
                notificationAccessGranted = notificationAccessGranted,
                totalNotifications = safeNotifs.values.sum(),
                notificationsByPackage = safeNotifs,
                hasUsagePermission = hasUsagePermission
            )
        }

        val sorted = events
            .asSequence()
            .filter { it.timestampMs in windowStartMs..windowEndMs }
            .sortedBy { it.timestampMs }
            .toList()

        val foregroundMsByPkg = linkedMapOf<String, Long>()
        val launchesByPkg = linkedMapOf<String, Int>()
        var phoneUnlocks = 0
        var screenOnCount = 0
        var screenOffCount = 0

        var activePkg: String? = null
        var activeStartMs = -1L
        var lastClosedPkg: String? = null
        var lastClosedAtMs = -1L
        var seenAnyForegroundOrScreenEvent = false

        fun closeActive(endTs: Long) {
            val pkg = activePkg ?: return
            val dur = (endTs - activeStartMs).coerceAtLeast(0L)
            if (dur > 0L) {
                foregroundMsByPkg[pkg] = (foregroundMsByPkg[pkg] ?: 0L) + dur
            }
            lastClosedPkg = pkg
            lastClosedAtMs = endTs
            activePkg = null
            activeStartMs = -1L
        }

        for (ev in sorted) {
            val ts = ev.timestampMs
            when (ev.type) {
                DeviceUsageEventType.FOREGROUND -> {
                    seenAnyForegroundOrScreenEvent = true
                    val pkg = ev.packageName.trim()
                    if (pkg.isEmpty()) continue
                    if (activePkg == pkg) continue
                    if (activePkg != null) {
                        closeActive(ts)
                    }
                    val isIntraAppHop = lastClosedPkg == pkg &&
                        lastClosedAtMs >= 0L &&
                        (ts - lastClosedAtMs) <= SAME_APP_HOP_MERGE_GAP_MS
                    if (!isIntraAppHop) {
                        launchesByPkg[pkg] = (launchesByPkg[pkg] ?: 0) + 1
                    }
                    activePkg = pkg
                    activeStartMs = ts
                }

                DeviceUsageEventType.BACKGROUND -> {
                    val pkg = ev.packageName.trim()
                    if (pkg.isEmpty()) continue
                    if (activePkg == pkg) {
                        closeActive(ts)
                    } else if (activePkg == null && !seenAnyForegroundOrScreenEvent) {
                        val dur = (ts - windowStartMs).coerceAtLeast(0L)
                        if (dur > 0L) {
                            foregroundMsByPkg[pkg] = (foregroundMsByPkg[pkg] ?: 0L) + dur
                        }
                        lastClosedPkg = pkg
                        lastClosedAtMs = ts
                    }
                    seenAnyForegroundOrScreenEvent = true
                }

                DeviceUsageEventType.KEYGUARD_HIDDEN -> {
                    phoneUnlocks++
                    lastClosedPkg = null
                }

                DeviceUsageEventType.SCREEN_INTERACTIVE -> {
                    seenAnyForegroundOrScreenEvent = true
                    screenOnCount++
                    lastClosedPkg = null
                }

                DeviceUsageEventType.SCREEN_NON_INTERACTIVE -> {
                    seenAnyForegroundOrScreenEvent = true
                    closeActive(ts)
                    screenOffCount++
                    lastClosedPkg = null
                }
            }
        }

        if (activePkg != null) {
            closeActive(windowEndMs)
        }

        val allPackages = (foregroundMsByPkg.keys + launchesByPkg.keys + safeNotifs.keys).distinct()
        val appUsages = allPackages.mapNotNull { pkg ->
            val fgMs = foregroundMsByPkg[pkg] ?: 0L
            val launches = launchesByPkg[pkg] ?: 0
            val notifs = safeNotifs[pkg] ?: 0
            if (fgMs <= 0L && launches <= 0 && notifs <= 0) {
                null
            } else {
                AppWellbeingUsage(
                    packageName = pkg,
                    appLabel = labelResolver(pkg),
                    foregroundTimeMs = fgMs,
                    launchCount = launches,
                    notificationCount = notifs
                )
            }
        }.sortedWith(
            compareByDescending<AppWellbeingUsage> { it.foregroundTimeMs }
                .thenByDescending { it.launchCount }
                .thenByDescending { it.notificationCount }
        )

        val maxWindowMs = (windowEndMs - windowStartMs).coerceAtLeast(0L)
        return DeviceWellbeingSummary(
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            totalScreenTimeMs = foregroundMsByPkg.values.sum().coerceIn(0L, maxWindowMs),
            totalAppLaunches = launchesByPkg.values.sum(),
            phoneUnlocks = phoneUnlocks,
            screenOnCount = screenOnCount,
            screenOffCount = screenOffCount,
            notificationAccessGranted = notificationAccessGranted,
            totalNotifications = safeNotifs.values.sum(),
            notificationsByPackage = safeNotifs,
            appUsages = appUsages,
            hasUsagePermission = true
        )
    }
}

class UsageStatsTracker(private val context: Context) {
    private val appMetaCache = ConcurrentHashMap<String, ResolvedAppMeta>()
    @Volatile
    private var lastKnownForegroundPackage: String = ""

    fun hasUsageStatsPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
        }.getOrDefault(AppOpsManager.MODE_ERRORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun resolveCurrentForegroundApp(
        nowMs: Long,
        overrides: Map<String, ActivityCategory>
    ): ForegroundResolutionResult {
        val permitted = hasUsageStatsPermission()
        if (!permitted) {
            return ForegroundResolutionResult(
                meta = ResolvedAppMeta("_permission_revoked", "Usage Access Required", ApplicationInfo.CATEGORY_UNDEFINED),
                category = ActivityCategory.OTHER,
                hasUsagePermission = false
            )
        }

        val pkg = queryLatestForegroundPackage(nowMs)
            .ifBlank { lastKnownForegroundPackage }
            .ifBlank { context.packageName }

        lastKnownForegroundPackage = pkg
        val meta = resolveAppMeta(pkg)
        val category = AppCategoryClassifier.classifyPackage(
            packageName = meta.packageName,
            appLabel = meta.appLabel,
            androidCategory = meta.androidCategory,
            overrides = overrides
        )
        return ForegroundResolutionResult(meta, category, hasUsagePermission = true)
    }

    private fun queryLatestForegroundPackage(nowMs: Long): String {
        val usageStatsManager =
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return ""

        val lookbackMs = if (lastKnownForegroundPackage.isBlank()) {
            2L * 60L * 60L * 1000L
        } else {
            60_000L
        }
        val start = (nowMs - lookbackMs).coerceAtLeast(0L)
        val events = runCatching {
            usageStatsManager.queryEvents(start, nowMs)
        }.getOrNull() ?: return ""

        val event = UsageEvents.Event()
        var latestResumedPkg = ""
        var latestResumedTs = -1L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (isForegroundEventType(event.eventType) &&
                event.timeStamp >= latestResumedTs &&
                !event.packageName.isNullOrBlank()
            ) {
                latestResumedTs = event.timeStamp
                latestResumedPkg = event.packageName
            }
        }
        return latestResumedPkg
    }

    /**
     * Computes Digital Wellbeing–style device telemetry over [startMillis, endMillis] from UsageStatsManager.
     * Gracefully returns empty defaults with hasUsagePermission=false if permission is missing or revoked.
     */
    fun queryDeviceWellbeingSummary(
        startMillis: Long,
        endMillis: Long,
        notificationCounts: Map<String, Int> = emptyMap(),
        notificationAccessGranted: Boolean = false
    ): DeviceWellbeingSummary {
        val permitted = hasUsageStatsPermission()
        if (!permitted || endMillis <= startMillis) {
            return emptyWellbeingSummary(startMillis, endMillis, notificationCounts, notificationAccessGranted, permitted)
        }

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyWellbeingSummary(startMillis, endMillis, notificationCounts, notificationAccessGranted, false)

        val collectedEvents = mutableListOf<DeviceUsageEvent>()
        val querySucceeded = runCatching {
            val usageEvents = usageStatsManager.queryEvents(startMillis, endMillis) ?: return@runCatching false
            val event = UsageEvents.Event()
            while (usageEvents.hasNextEvent()) {
                usageEvents.getNextEvent(event)
                toDeviceUsageEvent(event)?.let { collectedEvents.add(it) }
            }
            true
        }.getOrDefault(false)

        if (!querySucceeded) {
            return emptyWellbeingSummary(startMillis, endMillis, notificationCounts, notificationAccessGranted, false)
        }

        return DeviceUsageEventAggregator.aggregate(
            events = collectedEvents,
            windowStartMs = startMillis,
            windowEndMs = endMillis,
            hasUsagePermission = true,
            notificationCounts = notificationCounts,
            notificationAccessGranted = notificationAccessGranted,
            labelResolver = { pkg -> resolveAppMeta(pkg).appLabel }
        )
    }

    private fun emptyWellbeingSummary(
        startMillis: Long,
        endMillis: Long,
        notificationCounts: Map<String, Int>,
        notificationAccessGranted: Boolean,
        hasUsagePermission: Boolean
    ): DeviceWellbeingSummary {
        val safeNotifs = if (notificationAccessGranted) notificationCounts else emptyMap()
        return DeviceWellbeingSummary(
            windowStartMs = startMillis,
            windowEndMs = endMillis,
            notificationAccessGranted = notificationAccessGranted,
            totalNotifications = safeNotifs.values.sum(),
            notificationsByPackage = safeNotifs,
            hasUsagePermission = hasUsagePermission
        )
    }

    private fun toDeviceUsageEvent(event: UsageEvents.Event): DeviceUsageEvent? {
        val type = event.eventType
        val pkg = event.packageName?.trim().orEmpty()
        val mapped = when {
            isForegroundEventType(type) -> DeviceUsageEventType.FOREGROUND
            isBackgroundEventType(type) -> DeviceUsageEventType.BACKGROUND
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                type == UsageEvents.Event.KEYGUARD_HIDDEN -> DeviceUsageEventType.KEYGUARD_HIDDEN
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                type == UsageEvents.Event.SCREEN_INTERACTIVE -> DeviceUsageEventType.SCREEN_INTERACTIVE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                type == UsageEvents.Event.SCREEN_NON_INTERACTIVE -> DeviceUsageEventType.SCREEN_NON_INTERACTIVE
            else -> return null
        }
        return DeviceUsageEvent(packageName = pkg, timestampMs = event.timeStamp, type = mapped)
    }

    private fun isForegroundEventType(type: Int): Boolean {
        @Suppress("DEPRECATION")
        val legacyMoveToForeground = UsageEvents.Event.MOVE_TO_FOREGROUND
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            type == UsageEvents.Event.ACTIVITY_RESUMED) ||
            type == legacyMoveToForeground
    }

    private fun isBackgroundEventType(type: Int): Boolean {
        @Suppress("DEPRECATION")
        val legacyMoveToBackground = UsageEvents.Event.MOVE_TO_BACKGROUND
        return (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            type == UsageEvents.Event.ACTIVITY_PAUSED) ||
            type == legacyMoveToBackground
    }

    fun resolveAppMeta(packageName: String): ResolvedAppMeta {
        appMetaCache[packageName]?.let { return it }

        val pm = context.packageManager
        val meta = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            val label = pm.getApplicationLabel(info)?.toString()?.trim().orEmpty()
                .ifBlank { prettifyPackageName(packageName) }
            ResolvedAppMeta(
                packageName = packageName,
                appLabel = label,
                androidCategory = info.category
            )
        }.getOrElse {
            ResolvedAppMeta(
                packageName = packageName,
                appLabel = prettifyPackageName(packageName),
                androidCategory = ApplicationInfo.CATEGORY_UNDEFINED
            )
        }
        if (appMetaCache.size > MAX_META_CACHE_SIZE) {
            appMetaCache.clear()
        }
        appMetaCache[packageName] = meta
        return meta
    }

    private fun prettifyPackageName(pkg: String): String {
        val tail = pkg.substringAfterLast('.').ifBlank { pkg }
        return tail.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    companion object {
        private const val MAX_META_CACHE_SIZE = 400
    }
}
