package com.tracker.realitycheck

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tracker.realitycheck.model.ThemeMode
import com.tracker.realitycheck.ui.AppTab
import com.tracker.realitycheck.ui.TrackerViewModel
import com.tracker.realitycheck.ui.screens.ActivityLogScreen
import com.tracker.realitycheck.ui.screens.DashboardScreen
import com.tracker.realitycheck.ui.screens.EstimateScreen
import com.tracker.realitycheck.ui.screens.ReportScreen
import com.tracker.realitycheck.ui.screens.SettingsScreen
import com.tracker.realitycheck.ui.theme.RealityCheckTheme

class MainActivity : ComponentActivity() {
    private val viewModel: TrackerViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val liveState by viewModel.liveTrackerState.collectAsState()
            val settings by viewModel.settings.collectAsState()
            val lastCleanup by viewModel.lastCleanup.collectAsState()
            val nextCleanupAtMs by viewModel.nextCleanupAtMs.collectAsState()

            RealityCheckTheme(
                themeMode = settings.themeMode,
                contrastLevel = settings.contrastLevel
            ) {
                val snackbarHostState = remember { SnackbarHostState() }

                val notifPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) {
                    viewModel.refreshPermissions(hasNotificationPermission())
                }

                LaunchedEffect(uiState.bannerMessage) {
                    val msg = uiState.bannerMessage
                    if (!msg.isNullOrBlank()) {
                        snackbarHostState.showSnackbar(msg)
                        viewModel.clearBanner()
                    }
                }

                val openNotificationListenerSettings: () -> Unit = {
                    val opened = runCatching {
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }.isSuccess
                    if (!opened) {
                        runCatching {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null)
                                )
                            )
                        }
                    }
                }

                if (uiState.showSettings) {
                    SettingsScreen(
                        settings = settings,
                        storageBytes = uiState.localStorageBytes,
                        lastCleanup = lastCleanup,
                        nextCleanupAtMs = nextCleanupAtMs,
                        onUpdateSettings = viewModel::updateSettings,
                        onDeduplicateAndSync = viewModel::deduplicateAndSyncLogs,
                        onRunAutoCleanupNow = viewModel::runAutoCleanupNow,
                        onBack = { viewModel.setShowSettings(false) },
                        hasNotificationListenerAccess = uiState.hasNotificationListenerPermission,
                        onOpenNotificationListenerSettings = openNotificationListenerSettings
                    )
                } else {
                    Scaffold(
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            if (uiState.selectedTab != AppTab.TRACK) {
                                TopAppBar(
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = MaterialTheme.colorScheme.background
                                    ),
                                    title = {
                                        Text(
                                            "RealityCheck",
                                            style = MaterialTheme.typography.titleLarge
                                        )
                                    },
                                    actions = {
                                        val nextTheme = when (settings.themeMode) {
                                            ThemeMode.SYSTEM -> ThemeMode.DARK
                                            ThemeMode.DARK -> ThemeMode.LIGHT
                                            ThemeMode.LIGHT -> ThemeMode.SYSTEM
                                        }
                                        TextButton(
                                            onClick = {
                                                viewModel.updateSettings { it.copy(themeMode = nextTheme) }
                                            },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Text(
                                                when (settings.themeMode) {
                                                    ThemeMode.SYSTEM -> "Auto"
                                                    ThemeMode.DARK -> "Dark"
                                                    ThemeMode.LIGHT -> "Light"
                                                }
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.setShowSettings(true) },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(Icons.Default.Settings, contentDescription = "Open settings")
                                        }
                                    }
                                )
                            }
                        },
                        bottomBar = {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                AppTab.entries.forEach { tab ->
                                    val icon = when (tab) {
                                        AppTab.TRACK -> Icons.Default.Home
                                        AppTab.ESTIMATE -> Icons.Default.Edit
                                        AppTab.REPORT -> Icons.Default.DateRange
                                        AppTab.LOG -> Icons.AutoMirrored.Filled.List
                                    }
                                    NavigationBarItem(
                                        selected = uiState.selectedTab == tab,
                                        onClick = { viewModel.selectTab(tab) },
                                        icon = { Icon(icon, contentDescription = tab.title) },
                                        label = { Text(tab.title) }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (uiState.selectedTab) {
                                AppTab.TRACK -> DashboardScreen(
                                    uiState = uiState,
                                    liveState = liveState,
                                    settings = settings,
                                    lastCleanup = lastCleanup,
                                    nextCleanupAtMs = nextCleanupAtMs,
                                    onStartTracking = {
                                        viewModel.startNewTrackingSession(this@MainActivity)
                                    },
                                    onResumeInterruptedSession = { sid ->
                                        viewModel.resumeInterruptedSession(this@MainActivity, sid)
                                    },
                                    onServiceAction = { action ->
                                        viewModel.sendServiceAction(this@MainActivity, action)
                                    },
                                    onSelectTargetHours = { hours ->
                                        viewModel.updateSettings { it.copy(targetHours = hours) }
                                    },
                                    onRequestUsageAccess = {
                                        startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                    },
                                    onRequestAccessibilityAccess = {
                                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                    },
                                    onRequestNotificationPermission = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    onRequestNotificationListenerAccess = openNotificationListenerSettings,
                                    onRefreshWellbeing = viewModel::refreshTodayWellbeing,
                                    onNavigateTab = viewModel::selectTab,
                                    onOpenSettings = { viewModel.setShowSettings(true) },
                                    onOpenReport = viewModel::openReportForSession
                                )

                                AppTab.ESTIMATE -> EstimateScreen(
                                    estimate = uiState.currentEstimate,
                                    selectedSessionId = uiState.selectedSessionId,
                                    onSaveEstimate = viewModel::saveEstimate
                                )

                                AppTab.REPORT -> ReportScreen(
                                    uiState = uiState,
                                    settings = settings,
                                    onSelectSession = viewModel::selectSession,
                                    onGenerateReport = { sid ->
                                        viewModel.generateReportForSession(sid, markCompleted = false)
                                    },
                                    onBypassBlindGate = viewModel::bypassBlindGate,
                                    onGoToEstimate = { viewModel.selectTab(AppTab.ESTIMATE) },
                                    onSaveGeminiKeyAndAnalyze = { key, sid ->
                                        viewModel.updateSettings { it.copy(geminiApiKey = key) }
                                        viewModel.generateReportForSession(sid, markCompleted = false)
                                    },
                                    onShareReport = { fmt -> viewModel.shareReport(this@MainActivity, fmt) }
                                )

                                AppTab.LOG -> ActivityLogScreen(
                                    entries = uiState.recentLogEntries,
                                    wasAutoCleaned = uiState.currentReport?.report?.rawLogsAutoCleaned == true,
                                    onOverrideCategory = viewModel::overridePackageCategory
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions(hasNotificationPermission())
        viewModel.refreshAll()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val sid = intent?.getLongExtra(EXTRA_OPEN_REPORT_SESSION_ID, -1L) ?: -1L
        if (sid > 0L) {
            viewModel.openReportForSession(sid)
        }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val EXTRA_OPEN_REPORT_SESSION_ID = "extra_open_report_session_id"
    }
}
