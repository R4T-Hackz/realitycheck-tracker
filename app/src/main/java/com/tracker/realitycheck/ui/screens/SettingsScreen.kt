package com.tracker.realitycheck.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tracker.realitycheck.model.CleanupSummary
import com.tracker.realitycheck.model.ContrastLevel
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.ThemeMode
import com.tracker.realitycheck.model.TrackerSettings
import com.tracker.realitycheck.ui.theme.calmHairlineBorder
import com.tracker.realitycheck.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: TrackerSettings,
    storageBytes: Long,
    lastCleanup: CleanupSummary?,
    nextCleanupAtMs: Long,
    onUpdateSettings: ((TrackerSettings) -> TrackerSettings) -> Unit,
    onDeduplicateAndSync: () -> Unit,
    onRunAutoCleanupNow: () -> Unit,
    onBack: () -> Unit,
    hasNotificationListenerAccess: Boolean = false,
    onOpenNotificationListenerSettings: () -> Unit = {}
) {
    var excludedPkgInput by remember { mutableStateOf("") }
    var geminiApiKey by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var geminiModel by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var revealKey by remember { mutableStateOf(false) }
    var showCleanupConfirmSheet by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Appearance & Calm Contrast
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = calmHairlineBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Appearance & Contrast",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            "Theme Polarity",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                    label = { Text(mode.label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }

                        Text(
                            "Contrast Level",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ContrastLevel.entries.forEach { level ->
                                FilterChip(
                                    selected = settings.contrastLevel == level,
                                    onClick = { onUpdateSettings { it.copy(contrastLevel = level) } },
                                    label = { Text(level.label) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Gemini API Configuration
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(16.dp),
                    border = calmHairlineBorder()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Gemini API Key & Report Analysis",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            "Your 24-hour text summary is sent to Gemini only when a key is provided, producing a daily improvement report.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = geminiApiKey,
                            onValueChange = {
                                geminiApiKey = it
                                onUpdateSettings { s -> s.copy(geminiApiKey = it) }
                            },
                            label = { Text("Gemini API Key") },
                            placeholder = { Text("AIza...") },
                            visualTransformation = if (revealKey) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                TextButton(
                                    onClick = { revealKey = !revealKey },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Text(if (revealKey) "Hide" else "Show")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            "Gemini Model",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash").forEach { m ->
                                FilterChip(
                                    selected = settings.geminiModel == m,
                                    onClick = {
                                        geminiModel = m
                                        onUpdateSettings { it.copy(geminiModel = m) }
                                    },
                                    label = { Text(m) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = geminiModel,
                            onValueChange = {
                                geminiModel = it
                                onUpdateSettings { s -> s.copy(geminiModel = it) }
                            },
                            label = { Text("Custom Model ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Logging & Deduplication
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Logging & Deduplication",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        ToggleSettingRow(
                            title = "Auto-Merge Unchanged Checks",
                            subtitle = "Only record app or context changes; unchanged 5s checks extend duration",
                            checked = settings.deduplicateUnchangedLogs,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(deduplicateUnchangedLogs = v) } }
                        )
                        ToggleSettingRow(
                            title = "Capture Accessibility Text Context",
                            subtitle = "Include visible window titles & non-password screen topics when enabled",
                            checked = settings.captureAccessibilityContext,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(captureAccessibilityContext = v) } }
                        )
                        ToggleSettingRow(
                            title = "Sync to Documents/RealityCheck",
                            subtitle = "Save reports and active logs in your shared Documents folder",
                            checked = settings.syncToSharedDocumentsFolder,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(syncToSharedDocumentsFolder = v) } }
                        )
                        ToggleSettingRow(
                            title = "Blind Estimate Check-In",
                            subtitle = "Prompt for your self-estimate before revealing actual numbers",
                            checked = settings.blindEstimateMode,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(blindEstimateMode = v) } }
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    "Notification Counter (Optional)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (hasNotificationListenerAccess) {
                                        "Enabled — counts daily notifications per app only (no message text ever read)"
                                    } else {
                                        "Optional — counts daily notification volume per app without reading message text"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenNotificationListenerSettings,
                                modifier = Modifier.defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
                            ) {
                                Text(if (hasNotificationListenerAccess) "Manage" else "Allow")
                            }
                        }

                        Text(
                            "Check Interval",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(3, 5, 10, 15, 30).forEach { sec ->
                                FilterChip(
                                    selected = settings.intervalSeconds == sec,
                                    onClick = { onUpdateSettings { it.copy(intervalSeconds = sec) } },
                                    label = { Text("${sec}s", style = MaterialTheme.typography.labelLarge.tabular()) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Privacy Excluded Apps
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Privacy Excluded Apps",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            "Accessibility text context is redacted whenever an excluded package is active.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = excludedPkgInput,
                                onValueChange = { excludedPkgInput = it },
                                label = { Text("Package name (e.g. com.android.bank)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val clean = excludedPkgInput.trim()
                                    if (clean.isNotEmpty()) {
                                        onUpdateSettings { it.copy(excludedPackages = it.excludedPackages + clean) }
                                        excludedPkgInput = ""
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add package")
                            }
                        }

                        settings.excludedPackages.forEach { pkg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pkg, style = MaterialTheme.typography.bodySmall)
                                IconButton(
                                    onClick = {
                                        onUpdateSettings { it.copy(excludedPackages = it.excludedPackages - pkg) }
                                    },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove $pkg")
                                }
                            }
                        }
                    }
                }
            }

            // 24h Auto-Cleanup Timer & Storage
            item {
                val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "24h Auto-Cleanup Timer & Storage",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            "Database & log footprint: ${Formatters.formatBytes(storageBytes)} (0 images stored)",
                            style = MaterialTheme.typography.bodyMedium.tabular()
                        )

                        ToggleSettingRow(
                            title = "Auto-Clean Immediately After 24h Report",
                            subtitle = "Delete raw SQLite logs, temporary files, and raw log files once saved",
                            checked = settings.autoCleanupAfterReport,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoCleanupAfterReport = v) } }
                        )
                        ToggleSettingRow(
                            title = "24-Hour Periodic Background Sweep",
                            subtitle = "Persisted JobScheduler timer purges stale raw logs & cache every 24h",
                            checked = settings.autoCleanupTimerEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoCleanupTimerEnabled = v) } }
                        )

                        if (lastCleanup != null && lastCleanup.executedAtMs > 0L) {
                            Text(
                                "Last cleanup (${fmt.format(Date(lastCleanup.executedAtMs))}): ${lastCleanup.deletedLogRows} rows & ${lastCleanup.deletedFilesCount} files deleted · ${Formatters.formatBytes(lastCleanup.bytesFreed)} freed",
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (settings.autoCleanupTimerEnabled && nextCleanupAtMs > 0L) {
                            Text(
                                "Next 24h sweep: ${fmt.format(Date(nextCleanupAtMs))}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }

                        OutlinedButton(
                            onClick = onDeduplicateAndSync,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Text("  Compact & Sync Documents/RealityCheck")
                        }
                        OutlinedButton(
                            onClick = { showCleanupConfirmSheet = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null)
                            Text("  Run Auto-Cleanup Now")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }

    if (showCleanupConfirmSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCleanupConfirmSheet = false },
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
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Purge Raw Logs & Temporary Files?",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Deletes raw activity logs for completed/interrupted sessions, cache files, and intermediate raw exports while keeping your saved 24-hour reports intact.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showCleanupConfirmSheet = false },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            showCleanupConfirmSheet = false
                            onRunAutoCleanupNow()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Clean Up")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
