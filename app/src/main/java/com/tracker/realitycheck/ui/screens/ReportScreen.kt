package com.tracker.realitycheck.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.AppBreakdown
import com.tracker.realitycheck.model.CategoryComparison
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.HourlySummary
import com.tracker.realitycheck.model.TrackerSettings
import com.tracker.realitycheck.ui.ExportFormat
import com.tracker.realitycheck.ui.UiState
import com.tracker.realitycheck.ui.theme.CalmEmeraldDark
import com.tracker.realitycheck.ui.theme.CalmEmeraldLight
import com.tracker.realitycheck.ui.theme.CalmRoseDark
import com.tracker.realitycheck.ui.theme.CalmRoseLight
import com.tracker.realitycheck.ui.theme.LocalIsDarkTheme
import com.tracker.realitycheck.ui.theme.calmHairlineBorder
import com.tracker.realitycheck.ui.theme.categoryDisplayColor
import com.tracker.realitycheck.ui.theme.tabular
import java.util.Calendar
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReportScreen(
    uiState: UiState,
    settings: TrackerSettings,
    onSelectSession: (Long) -> Unit,
    onGenerateReport: (Long) -> Unit,
    onBypassBlindGate: (Long) -> Unit,
    onGoToEstimate: () -> Unit,
    onSaveGeminiKeyAndAnalyze: (apiKey: String, sessionId: Long) -> Unit,
    onShareReport: (ExportFormat) -> Unit
) {
    val selectedSessionId = uiState.selectedSessionId
    var showExportSheet by remember { mutableStateOf(false) }

    if (uiState.sessions.isEmpty() || selectedSessionId == null) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "No tracking sessions yet. Start a quiet logging session on the Track tab first.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val hasAnyEstimate = uiState.currentEstimate.totalEstimatedMinutes() > 0 ||
        uiState.currentEstimate.lockedBeforeReport
    val isGated = settings.blindEstimateMode &&
        !hasAnyEstimate &&
        selectedSessionId !in uiState.blindGateBypassedSessionIds

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.sessions, key = { it.id }) { session ->
                        FilterChip(
                            selected = session.id == selectedSessionId,
                            onClick = { onSelectSession(session.id) },
                            label = { Text("Session #${session.id}", style = MaterialTheme.typography.labelLarge.tabular()) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }
                }
            }

            if (isGated) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        border = calmHairlineBorder()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Blind Estimate Check-In",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.semantics { heading() }
                                )
                            }
                            Text(
                                "Enter your self-reported estimate before viewing your actual numbers for an unbiased comparison.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onGoToEstimate,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Enter Estimate")
                                }
                                TextButton(
                                    onClick = { onBypassBlindGate(selectedSessionId) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Reveal Anyway")
                                }
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            if (uiState.isGeneratingReport) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text(
                                if (settings.geminiApiKey.isNotBlank()) {
                                    "Sending 24h text summary to Gemini…"
                                } else {
                                    "Compiling 24h JSON logs & comparison…"
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                return@LazyColumn
            }

            val record = uiState.currentReport
            if (record == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(18.dp),
                        border = calmHairlineBorder()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Ready to Compile Report",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.semantics { heading() }
                            )
                            Text(
                                "Session #$selectedSessionId has ${uiState.selectedSessionStats.totalChecks} checks (${uiState.selectedSessionStats.changeEvents} change logs, ${uiState.selectedSessionStats.deduplicatedChecks} duplicates merged).",
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = { onGenerateReport(selectedSessionId) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Generate 24h Report")
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            val report = record.report

            item {
                HeroReportCard(
                    report = report,
                    onRefreshReport = { onGenerateReport(selectedSessionId) }
                )
            }

            // Tufte-inspired 24-hour intensity strip (minimalist, high-signal, zero gridlines)
            if (report.hourlySummaries.isNotEmpty()) {
                item {
                    HourlyIntensityStrip(hourlySummaries = report.hourlySummaries)
                }
            }

            item {
                GeminiImprovementCard(
                    report = report,
                    currentKey = settings.geminiApiKey,
                    modelName = settings.geminiModel,
                    onSaveKeyAndAnalyze = { key ->
                        onSaveGeminiKeyAndAnalyze(key, selectedSessionId)
                    },
                    onReanalyze = { onGenerateReport(selectedSessionId) }
                )
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Perception vs. Reality Highlights",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        report.actionableInsights.forEach { insight ->
                            Text("• $insight", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (report.dailyIntentNote.isNotBlank()) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Text(
                                "Your Note: \"${report.dailyIntentNote}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                CategoryComparisonCard(comparisons = report.categoryComparisons)
            }

            if (report.appBreakdowns.isNotEmpty()) {
                item {
                    Text(
                        "Top Apps & Context",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() }
                    )
                }
                items(report.appBreakdowns.take(15), key = { it.packageName }) { app ->
                    AppBreakdownCard(app = app)
                }
            }

            if (report.hourlySummaries.isNotEmpty()) {
                item {
                    Text(
                        "Hourly Timeline",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .semantics { heading() }
                    )
                }
                items(report.hourlySummaries, key = { it.hourStartMs }) { hour ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "${hour.hourLabel} · ${hour.dominantCategory.shortLabel}",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(hour.narrative, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }

        // Thumb-zone Export / Share trigger if report exists
        val activeReport = uiState.currentReport
        if (!isGated && !uiState.isGeneratingReport && activeReport != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showExportSheet = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Export or Share 24h Report")
                    }
                }
            }
        }
    }

    if (showExportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "Drag handle" },
                    contentAlignment = Alignment.Center
                ) {
                    BottomSheetDefaults.DragHandle()
                }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Export Report",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Reports are also synced automatically to Documents/RealityCheck/.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ExportFormat.entries.forEach { fmt ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .clickable(onClickLabel = "Export as ${fmt.label}") {
                                showExportSheet = false
                                onShareReport(fmt)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(fmt.label, style = MaterialTheme.typography.titleSmall)
                            Text(".${fmt.extension}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun HourlyIntensityStrip(hourlySummaries: List<HourlySummary>) {
    val cal = remember { Calendar.getInstance() }
    val minutesByHour = remember(hourlySummaries) {
        val map = mutableMapOf<Int, Double>()
        hourlySummaries.forEach { summary ->
            cal.timeInMillis = summary.hourStartMs
            val h = cal.get(Calendar.HOUR_OF_DAY)
            map[h] = (map[h] ?: 0.0) + summary.activeMinutes
        }
        map
    }
    val maxMins = minutesByHour.values.maxOrNull()?.coerceAtLeast(10.0) ?: 60.0

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "24-Hour Screen Activity Rhythm",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "00h → 23h",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .semantics {
                        contentDescription = "24 hour activity intensity strip showing peak activity hours"
                    },
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                for (hour in 0..23) {
                    val mins = minutesByHour[hour] ?: 0.0
                    val ratio = (mins / maxMins).toFloat().coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (mins > 0.0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(ratio.coerceAtLeast(0.12f))
                                    .background(MaterialTheme.colorScheme.secondary)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiImprovementCard(
    report: ActivityReport,
    currentKey: String,
    modelName: String,
    onSaveKeyAndAnalyze: (String) -> Unit,
    onReanalyze: () -> Unit
) {
    var inlineKey by remember(currentKey) { mutableStateOf(currentKey) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = calmHairlineBorder()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gemini 24h Improvement Plan",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() }
                )
                if (currentKey.isNotBlank()) {
                    TextButton(
                        onClick = onReanalyze,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Text("Re-Analyze")
                    }
                }
            }

            if (!report.aiNarrative.isNullOrBlank()) {
                Text(
                    text = report.aiNarrative,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                if (!report.aiError.isNullOrBlank()) {
                    Text(
                        text = "Last attempt: ${report.aiError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (currentKey.isBlank()) {
                    Text(
                        text = "Paste your Gemini API key below so Gemini can analyze your 24-hour text summary and suggest what you could have done instead ($modelName).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = inlineKey,
                        onValueChange = { inlineKey = it },
                        label = { Text("Gemini API Key (AIza...)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSaveKeyAndAnalyze(inlineKey) },
                        enabled = inlineKey.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Save Key & Generate Report")
                    }
                } else {
                    Text(
                        text = "Gemini key configured ($modelName). Tap below to generate your improvement plan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onReanalyze,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Generate Gemini Improvement Plan")
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroReportCard(
    report: ActivityReport,
    onRefreshReport: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val rose = if (isDark) CalmRoseDark else CalmRoseLight

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = calmHairlineBorder()
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Session #${report.sessionId} Summary",
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        report.headlineVerdict,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "${report.estimateAccuracyScore}%",
                            style = MaterialTheme.typography.titleLarge.tabular(),
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text("Match", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiBox(
                    label = "Actual",
                    value = Formatters.formatDurationMinutes(report.totalActiveScreenMinutes),
                    modifier = Modifier.weight(1f)
                )
                KpiBox(
                    label = "Estimate",
                    value = Formatters.formatDurationMinutes(report.totalEstimatedScreenMinutes),
                    modifier = Modifier.weight(1f)
                )
                val gapPrefix = when {
                    report.netEstimateDeltaMinutes > 1.0 -> "↑ "
                    report.netEstimateDeltaMinutes < -1.0 -> "↓ "
                    else -> ""
                }
                KpiBox(
                    label = "Gap",
                    value = "$gapPrefix${Formatters.formatSignedMinutes(report.netEstimateDeltaMinutes)}",
                    modifier = Modifier.weight(1f),
                    accent = if (report.netEstimateDeltaMinutes > 15.0) rose else emerald
                )
            }

            report.deviceWellbeing?.takeIf { it.hasUsagePermission }?.let { wb ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KpiBox(
                        label = "OS Screen",
                        value = Formatters.formatDurationMinutes(wb.totalScreenTimeMs / 60_000.0),
                        modifier = Modifier.weight(1f)
                    )
                    KpiBox(
                        label = "Unlocks",
                        value = "${wb.phoneUnlocks}",
                        modifier = Modifier.weight(1f)
                    )
                    KpiBox(
                        label = "Launches",
                        value = "${wb.totalAppLaunches}",
                        modifier = Modifier.weight(1f)
                    )
                    if (wb.notificationAccessGranted) {
                        KpiBox(
                            label = "Alerts",
                            value = "${wb.totalNotifications}",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${report.recordedChangeEvents} logs (${report.deduplicatedChecksSkipped} dup merged) · ${Formatters.formatBytes(report.compressedLogBytes)} GZIP",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onRefreshReport,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Refresh")
                }
            }
        }
    }
}

@Composable
private fun KpiBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleSmall.tabular(), color = accent)
        }
    }
}

@Composable
private fun CategoryComparisonCard(comparisons: List<CategoryComparison>) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val rose = if (isDark) CalmRoseDark else CalmRoseLight
    val maxVal = comparisons.maxOfOrNull { max(it.actualMinutes, it.estimatedMinutes) }?.coerceAtLeast(1.0) ?: 1.0

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Estimated vs. Actual",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Top = Est · Bottom = Actual",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (comparisons.isEmpty()) {
                Text("No activity or estimate data yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                comparisons.forEach { c ->
                    val estRatio = (c.estimatedMinutes / maxVal).toFloat().coerceIn(0f, 1f)
                    val actRatio = (c.actualMinutes / maxVal).toFloat().coerceIn(0f, 1f)
                    val deltaColor = when {
                        c.deltaMinutes > 10.0 -> rose
                        c.deltaMinutes < -10.0 -> emerald
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val arrow = when {
                        c.deltaMinutes > 10.0 -> "↑ "
                        c.deltaMinutes < -10.0 -> "↓ "
                        else -> ""
                    }
                    val barColor = categoryDisplayColor(c.category)

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                c.category.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "Est ${Formatters.formatDurationMinutes(c.estimatedMinutes)} · Act ${Formatters.formatDurationMinutes(c.actualMinutes)} ($arrow${Formatters.formatSignedMinutes(c.deltaMinutes)})",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = deltaColor
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(estRatio.coerceAtLeast(0.01f))
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(MaterialTheme.colorScheme.outline)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(actRatio.coerceAtLeast(0.01f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(barColor)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppBreakdownCard(app: AppBreakdown) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(app.appLabel, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${app.category.shortLabel} · ${app.switchCount} switches · ${app.changeEvents} logs",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Formatters.formatDurationMinutes(app.actualMinutes),
                        style = MaterialTheme.typography.titleSmall.tabular(),
                        color = MaterialTheme.colorScheme.secondary
                    )
                    app.estimatedMinutes?.let { est ->
                        Text(
                            "Est: ${Formatters.formatDurationMinutes(est)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (app.topKeywords.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    app.topKeywords.forEach { kw ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = kw,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
