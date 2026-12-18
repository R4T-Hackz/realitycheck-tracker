package com.tracker.realitycheck.report

import com.tracker.realitycheck.capture.TextContextCleaner
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.AppBreakdown
import com.tracker.realitycheck.model.AppEstimate
import com.tracker.realitycheck.model.CategoryComparison
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.HourlySummary
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object ReportGenerator {

    fun generate(
        session: TrackingSession,
        entries: List<ActivityLogEntry>,
        estimate: UserEstimate,
        rawJsonLogBytes: Long = 0L,
        compressedLogBytes: Long = 0L,
        sharedFolderLabel: String = "Documents/RealityCheck",
        nowMs: Long = System.currentTimeMillis(),
        deviceWellbeing: DeviceWellbeingSummary? = null
    ): ActivityReport {
        val sorted = entries.sortedBy { it.timestampMs }
        val windowStart = sorted.firstOrNull()?.timestampMs ?: session.startedAtMs
        val lastEnd = sorted.lastOrNull()?.let { it.timestampMs + it.intervalMs }
        val windowEnd = session.endedAtMs ?: lastEnd ?: nowMs
        val wallMs = max(0L, windowEnd - windowStart)

        val activeEntries = sorted.filter { it.isScreenOn }
        val screenOffEntries = sorted.filter { !it.isScreenOn }

        val totalActiveMinutes = activeEntries.sumOf { it.intervalMs } / 60_000.0
        val totalScreenOffMinutes = screenOffEntries.sumOf { it.intervalMs } / 60_000.0

        val totalChecksPerformed = sorted.sumOf { it.mergedCount.coerceAtLeast(1) }
        val recordedChangeEvents = sorted.size
        val deduplicatedChecksSkipped = sorted.sumOf { (it.mergedCount - 1).coerceAtLeast(0) }

        val actualByCategory = mutableMapOf<ActivityCategory, Double>()
        ActivityCategory.entries.forEach { actualByCategory[it] = 0.0 }
        activeEntries.forEach { entry ->
            actualByCategory[entry.category] =
                (actualByCategory[entry.category] ?: 0.0) + entry.intervalMs / 60_000.0
        }

        val categoryComparisons = ActivityCategory.entries.map { cat ->
            val actual = actualByCategory[cat] ?: 0.0
            val est = (estimate.categoryMinutes[cat] ?: 0).toDouble()
            val pct = if (totalActiveMinutes > 0.0) (actual / totalActiveMinutes) * 100.0 else 0.0
            CategoryComparison(
                category = cat,
                estimatedMinutes = est,
                actualMinutes = actual,
                deltaMinutes = actual - est,
                percentOfActual = pct
            )
        }.filter { it.actualMinutes > 0.0 || it.estimatedMinutes > 0.0 }
            .sortedByDescending { max(it.actualMinutes, it.estimatedMinutes) }

        val totalEstimatedMinutes = estimate.categoryMinutes.values.sum().toDouble()
        val netDelta = totalActiveMinutes - totalEstimatedMinutes
        val accuracyScore = computeAccuracyScore(categoryComparisons)

        val biggestUnderestimate = categoryComparisons
            .filter { it.deltaMinutes > 1.0 }
            .maxByOrNull { it.deltaMinutes }

        val biggestOverestimate = categoryComparisons
            .filter { it.deltaMinutes < -1.0 }
            .minByOrNull { it.deltaMinutes }

        val (switches, longestFocusMin, longestFocusApp, switchCountByPackage) =
            analyzeFocusAndSwitches(activeEntries)

        val appBreakdowns = buildAppBreakdowns(
            activeEntries = activeEntries,
            appEstimates = estimate.appEstimates,
            switchCountByPackage = switchCountByPackage
        )

        val hourlySummaries = buildHourlySummaries(activeEntries)

        val headlineVerdict = buildHeadlineVerdict(
            actualMinutes = totalActiveMinutes,
            estimatedMinutes = totalEstimatedMinutes,
            accuracyScore = accuracyScore
        )

        val insights = buildActionableInsights(
            actualMinutes = totalActiveMinutes,
            estimatedMinutes = totalEstimatedMinutes,
            biggestUnderestimate = biggestUnderestimate,
            biggestOverestimate = biggestOverestimate,
            switches = switches,
            longestFocusMin = longestFocusMin,
            longestFocusApp = longestFocusApp,
            appBreakdowns = appBreakdowns,
            deviceWellbeing = deviceWellbeing
        )

        return ActivityReport(
            sessionId = session.id,
            generatedAtMs = nowMs,
            windowStartMs = windowStart,
            windowEndMs = windowEnd,
            totalTrackedWallMs = wallMs,
            totalActiveScreenMinutes = totalActiveMinutes,
            totalScreenOffMinutes = totalScreenOffMinutes,
            totalEstimatedScreenMinutes = totalEstimatedMinutes,
            netEstimateDeltaMinutes = netDelta,
            estimateAccuracyScore = accuracyScore,
            totalChecksPerformed = totalChecksPerformed,
            recordedChangeEvents = recordedChangeEvents,
            deduplicatedChecksSkipped = deduplicatedChecksSkipped,
            rawJsonLogBytes = rawJsonLogBytes,
            compressedLogBytes = compressedLogBytes,
            sharedFolderLabel = sharedFolderLabel,
            contextSwitches = switches,
            longestFocusMinutes = longestFocusMin,
            longestFocusApp = longestFocusApp,
            dailyIntentNote = estimate.dailyIntentNote,
            biggestUnderestimate = biggestUnderestimate,
            biggestOverestimate = biggestOverestimate,
            categoryComparisons = categoryComparisons,
            appBreakdowns = appBreakdowns,
            hourlySummaries = hourlySummaries,
            headlineVerdict = headlineVerdict,
            actionableInsights = insights,
            deviceWellbeing = deviceWellbeing
        )
    }

    /**
     * Re-applies a newly updated self-reported estimate onto an already compiled ActivityReport
     * (used when raw logs have already been auto-cleaned after the 24-hour report was saved).
     */
    fun reapplyEstimate(
        existing: ActivityReport,
        estimate: UserEstimate,
        nowMs: Long = System.currentTimeMillis()
    ): ActivityReport {
        val actualByCategory = existing.categoryComparisons.associate { it.category to it.actualMinutes }
        val totalActiveMinutes = existing.totalActiveScreenMinutes

        val updatedComparisons = ActivityCategory.entries.map { cat ->
            val actual = actualByCategory[cat] ?: 0.0
            val est = (estimate.categoryMinutes[cat] ?: 0).toDouble()
            val pct = if (totalActiveMinutes > 0.0) (actual / totalActiveMinutes) * 100.0 else 0.0
            CategoryComparison(
                category = cat,
                estimatedMinutes = est,
                actualMinutes = actual,
                deltaMinutes = actual - est,
                percentOfActual = pct
            )
        }.filter { it.actualMinutes > 0.0 || it.estimatedMinutes > 0.0 }
            .sortedByDescending { max(it.actualMinutes, it.estimatedMinutes) }

        val totalEstimatedMinutes = estimate.categoryMinutes.values.sum().toDouble()
        val netDelta = totalActiveMinutes - totalEstimatedMinutes
        val accuracyScore = computeAccuracyScore(updatedComparisons)
        val biggestUnder = updatedComparisons.filter { it.deltaMinutes > 1.0 }.maxByOrNull { it.deltaMinutes }
        val biggestOver = updatedComparisons.filter { it.deltaMinutes < -1.0 }.minByOrNull { it.deltaMinutes }

        val updatedAppBreakdowns = existing.appBreakdowns.map { app ->
            val matched = estimate.appEstimates.firstOrNull { est ->
                val target = est.appNameOrPackage.trim().lowercase()
                target.isNotEmpty() && (
                    app.packageName.lowercase() == target ||
                        app.appLabel.lowercase() == target ||
                        app.appLabel.lowercase().contains(target) ||
                        app.packageName.lowercase().contains(target)
                    )
            }?.estimatedMinutes?.toDouble()
            app.copy(estimatedMinutes = matched)
        }

        val verdict = buildHeadlineVerdict(totalActiveMinutes, totalEstimatedMinutes, accuracyScore)
        val insights = buildActionableInsights(
            actualMinutes = totalActiveMinutes,
            estimatedMinutes = totalEstimatedMinutes,
            biggestUnderestimate = biggestUnder,
            biggestOverestimate = biggestOver,
            switches = existing.contextSwitches,
            longestFocusMin = existing.longestFocusMinutes,
            longestFocusApp = existing.longestFocusApp,
            appBreakdowns = updatedAppBreakdowns,
            deviceWellbeing = existing.deviceWellbeing
        )

        return existing.copy(
            generatedAtMs = nowMs,
            totalEstimatedScreenMinutes = totalEstimatedMinutes,
            netEstimateDeltaMinutes = netDelta,
            estimateAccuracyScore = accuracyScore,
            dailyIntentNote = estimate.dailyIntentNote,
            biggestUnderestimate = biggestUnder,
            biggestOverestimate = biggestOver,
            categoryComparisons = updatedComparisons,
            appBreakdowns = updatedAppBreakdowns,
            headlineVerdict = verdict,
            actionableInsights = insights
        )
    }

    internal fun computeAccuracyScore(comparisons: List<CategoryComparison>): Int {
        if (comparisons.isEmpty()) return 100
        var overlap = 0.0
        var union = 0.0
        comparisons.forEach { c ->
            overlap += min(c.actualMinutes, c.estimatedMinutes)
            union += max(c.actualMinutes, c.estimatedMinutes)
        }
        if (union <= 0.001) return 100
        return ((overlap / union) * 100.0).roundToInt().coerceIn(0, 100)
    }

    private data class FocusMetrics(
        val totalSwitches: Int,
        val longestFocusMinutes: Double,
        val longestFocusApp: String,
        val switchesPerPackage: Map<String, Int>
    )

    private fun analyzeFocusAndSwitches(activeEntries: List<ActivityLogEntry>): FocusMetrics {
        if (activeEntries.isEmpty()) return FocusMetrics(0, 0.0, "None", emptyMap())

        var totalSwitches = 0
        val switchesPerPkg = mutableMapOf<String, Int>()
        var currentPkg = activeEntries.first().packageName
        var currentLabel = activeEntries.first().appLabel
        var currentStreakMs = 0L
        var bestStreakMs = 0L
        var bestStreakApp = currentLabel
        var previousEndMs = activeEntries.first().timestampMs

        switchesPerPkg[currentPkg] = 1

        for (entry in activeEntries) {
            val unitInterval = (entry.intervalMs / entry.mergedCount.coerceAtLeast(1)).coerceAtLeast(5_000L)
            val gapMs = entry.timestampMs - previousEndMs
            val isContinuous = entry.packageName == currentPkg && gapMs <= unitInterval * 3L
            if (isContinuous) {
                currentStreakMs += entry.intervalMs
            } else {
                if (entry.packageName != currentPkg) {
                    totalSwitches++
                    switchesPerPkg[entry.packageName] = (switchesPerPkg[entry.packageName] ?: 0) + 1
                }
                currentPkg = entry.packageName
                currentLabel = entry.appLabel
                currentStreakMs = entry.intervalMs
            }
            if (currentStreakMs > bestStreakMs) {
                bestStreakMs = currentStreakMs
                bestStreakApp = currentLabel
            }
            previousEndMs = entry.timestampMs + entry.intervalMs
        }

        return FocusMetrics(
            totalSwitches = totalSwitches,
            longestFocusMinutes = bestStreakMs / 60_000.0,
            longestFocusApp = bestStreakApp,
            switchesPerPackage = switchesPerPkg
        )
    }

    private fun buildAppBreakdowns(
        activeEntries: List<ActivityLogEntry>,
        appEstimates: List<AppEstimate>,
        switchCountByPackage: Map<String, Int>
    ): List<AppBreakdown> {
        val grouped = activeEntries.groupBy { it.packageName }
        return grouped.map { (pkg, pkgEntries) ->
            val label = pkgEntries.last().appLabel
            val category = pkgEntries.last().category
            val actualMinutes = pkgEntries.sumOf { it.intervalMs } / 60_000.0
            val totalChecks = pkgEntries.sumOf { it.mergedCount.coerceAtLeast(1) }

            val keywordFreq = LinkedHashMap<String, Int>()
            pkgEntries.forEach { e ->
                e.contextKeywords.forEach { kw ->
                    keywordFreq[kw] = (keywordFreq[kw] ?: 0) + 1
                }
            }
            val topKeywords = keywordFreq.entries
                .sortedByDescending { it.value }
                .take(6)
                .map { it.key }

            val sampleContexts = pkgEntries
                .asSequence()
                .map { entry ->
                    listOf(entry.windowTitle, entry.contextSnippet)
                        .filter { it.isNotBlank() }
                        .joinToString(" — ")
                }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)
                .toList()

            val matchedEstimate = appEstimates.firstOrNull { est ->
                val target = est.appNameOrPackage.trim().lowercase()
                target.isNotEmpty() && (
                    pkg.lowercase() == target ||
                        label.lowercase() == target ||
                        label.lowercase().contains(target) ||
                        pkg.lowercase().contains(target)
                    )
            }?.estimatedMinutes?.toDouble()

            AppBreakdown(
                packageName = pkg,
                appLabel = label,
                category = category,
                actualMinutes = actualMinutes,
                estimatedMinutes = matchedEstimate,
                checkCount = totalChecks,
                changeEvents = pkgEntries.size,
                switchCount = switchCountByPackage[pkg] ?: 1,
                topKeywords = topKeywords,
                sampleContexts = sampleContexts
            )
        }.sortedByDescending { it.actualMinutes }
    }

    private data class SlicedEntry(
        val hourStartMs: Long,
        val sliceDurationMs: Long,
        val entry: ActivityLogEntry
    )

    private fun buildHourlySummaries(
        activeEntries: List<ActivityLogEntry>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<HourlySummary> {
        if (activeEntries.isEmpty()) return emptyList()
        val hourFmt = SimpleDateFormat("HH:00", Locale.getDefault()).apply {
            this.timeZone = timeZone
        }

        val allSlices = activeEntries.flatMap { entry ->
            TextContextCleaner.splitIntervalByLocalHours(
                startMs = entry.timestampMs,
                durationMs = entry.intervalMs,
                timeZone = timeZone
            ).map { slice ->
                SlicedEntry(slice.hourStartMs, slice.durationMs, entry)
            }
        }

        val byHour = allSlices.groupBy { it.hourStartMs }.toSortedMap()

        return byHour.map { (hourStartMs, hourSlices) ->
            val endHourMs = hourStartMs + 3_600_000L
            val label = "${hourFmt.format(Date(hourStartMs))}–${hourFmt.format(Date(endHourMs))}"
            val activeMin = hourSlices.sumOf { it.sliceDurationMs } / 60_000.0

            val appDurations = hourSlices
                .groupBy { it.entry.appLabel }
                .map { (app, list) -> app to (list.sumOf { it.sliceDurationMs } / 60_000.0) }
                .sortedByDescending { it.second }
                .take(3)

            val dominantCat = hourSlices
                .groupBy { it.entry.category }
                .maxByOrNull { (_, list) -> list.sumOf { it.sliceDurationMs } }
                ?.key ?: ActivityCategory.OTHER

            val keywordFreq = LinkedHashMap<String, Int>()
            hourSlices.asSequence().map { it.entry }.distinctBy { it.id }.forEach { e ->
                e.contextKeywords.forEach { kw ->
                    keywordFreq[kw] = (keywordFreq[kw] ?: 0) + 1
                }
            }
            val topKeywords = keywordFreq.entries
                .sortedByDescending { it.value }
                .take(5)
                .map { it.key }

            val appsSummary = appDurations.joinToString(", ") { (app, mins) ->
                "$app (${Formatters.formatDurationMinutes(mins)})"
            }
            val topicSuffix = if (topKeywords.isNotEmpty()) {
                " · Context: ${topKeywords.joinToString(", ")}"
            } else {
                ""
            }
            val narrative = "${Formatters.formatDurationMinutes(activeMin)} active — $appsSummary$topicSuffix"

            HourlySummary(
                hourStartMs = hourStartMs,
                hourLabel = label,
                activeMinutes = activeMin,
                topApps = appDurations,
                dominantCategory = dominantCat,
                contextHighlights = topKeywords,
                narrative = narrative
            )
        }
    }

    private fun buildHeadlineVerdict(
        actualMinutes: Double,
        estimatedMinutes: Double,
        accuracyScore: Int
    ): String {
        val actualText = Formatters.formatDurationMinutes(actualMinutes)
        if (estimatedMinutes <= 0.0) {
            return "Tracked $actualText of active screen time. Add a self-estimate to see your accuracy score."
        }
        val estText = Formatters.formatDurationMinutes(estimatedMinutes)
        val deltaText = Formatters.formatSignedMinutes(actualMinutes - estimatedMinutes)
        return "Actual $actualText vs. Estimated $estText ($deltaText) · $accuracyScore% alignment"
    }

    private fun buildActionableInsights(
        actualMinutes: Double,
        estimatedMinutes: Double,
        biggestUnderestimate: CategoryComparison?,
        biggestOverestimate: CategoryComparison?,
        switches: Int,
        longestFocusMin: Double,
        longestFocusApp: String,
        appBreakdowns: List<AppBreakdown>,
        deviceWellbeing: DeviceWellbeingSummary? = null
    ): List<String> {
        val list = mutableListOf<String>()
        if (estimatedMinutes > 0.0) {
            val diff = actualMinutes - estimatedMinutes
            when {
                abs(diff) <= 15.0 ->
                    list.add("Your total screen-time intuition was remarkably sharp (within 15 minutes of reality).")
                diff > 15.0 ->
                    list.add("You spent ${Formatters.formatDurationMinutes(diff)} more on screen than you estimated.")
                else ->
                    list.add("You spent ${Formatters.formatDurationMinutes(abs(diff))} less on screen than you thought.")
            }
        } else {
            list.add("No category estimates were entered for this session yet — fill out 'My Estimate' to compare.")
        }

        biggestUnderestimate?.let {
            list.add(
                "Biggest blind spot: ${it.category.displayName} took ${Formatters.formatDurationMinutes(it.actualMinutes)} vs. your ${Formatters.formatDurationMinutes(it.estimatedMinutes)} estimate (${Formatters.formatSignedMinutes(it.deltaMinutes)})."
            )
        }
        biggestOverestimate?.let {
            list.add(
                "Biggest overestimate: ${it.category.displayName} was ${Formatters.formatDurationMinutes(it.actualMinutes)} vs. your ${Formatters.formatDurationMinutes(it.estimatedMinutes)} estimate (${Formatters.formatSignedMinutes(it.deltaMinutes)})."
            )
        }
        if (actualMinutes > 1.0) {
            list.add(
                "Focus rhythm: $switches app switches · longest uninterrupted focus was ${Formatters.formatDurationMinutes(longestFocusMin)} in $longestFocusApp."
            )
        }
        appBreakdowns
            .filter { it.estimatedMinutes != null && abs(it.actualMinutes - it.estimatedMinutes) >= 5.0 }
            .take(2)
            .forEach { app ->
                val est = app.estimatedMinutes ?: 0.0
                val delta = app.actualMinutes - est
                list.add(
                    "App check — ${app.appLabel}: actual ${Formatters.formatDurationMinutes(app.actualMinutes)} vs. estimated ${Formatters.formatDurationMinutes(est)} (${Formatters.formatSignedMinutes(delta)})."
                )
            }
        if (deviceWellbeing != null && deviceWellbeing.hasUsagePermission &&
            (deviceWellbeing.phoneUnlocks > 0 || deviceWellbeing.totalScreenTimeMs > 0L)
        ) {
            val osMin = deviceWellbeing.totalScreenTimeMs / 60_000.0
            val notifSuffix = if (deviceWellbeing.notificationAccessGranted) {
                " · ${deviceWellbeing.totalNotifications} notifications"
            } else {
                ""
            }
            list.add(
                "OS wellbeing: ${Formatters.formatDurationMinutes(osMin)} screen time, ${deviceWellbeing.phoneUnlocks} phone unlocks, ${deviceWellbeing.totalAppLaunches} app launches$notifSuffix."
            )
        }
        return list
    }
}
