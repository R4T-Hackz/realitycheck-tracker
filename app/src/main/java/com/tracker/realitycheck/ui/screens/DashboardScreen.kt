package com.tracker.realitycheck.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tracker.realitycheck.capture.ActivityTrackerService
import com.tracker.realitycheck.model.CleanupSummary
import com.tracker.realitycheck.model.ContrastLevel
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import com.tracker.realitycheck.model.Formatters
import com.tracker.realitycheck.model.LiveTrackerState
import com.tracker.realitycheck.model.SessionStatus
import com.tracker.realitycheck.model.TrackerSettings
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.ui.AppTab
import com.tracker.realitycheck.ui.UiState
import com.tracker.realitycheck.ui.theme.CalmAmberDark
import com.tracker.realitycheck.ui.theme.CalmAmberLight
import com.tracker.realitycheck.ui.theme.CalmEmeraldDark
import com.tracker.realitycheck.ui.theme.CalmEmeraldLight
import com.tracker.realitycheck.ui.theme.LocalContrastLevel
import com.tracker.realitycheck.ui.theme.LocalIsDarkTheme
import com.tracker.realitycheck.ui.theme.calmHairlineBorder
import com.tracker.realitycheck.ui.theme.tabular
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    uiState: UiState,
    liveState: LiveTrackerState,
    settings: TrackerSettings,
    lastCleanup: CleanupSummary?,
    nextCleanupAtMs: Long,
    onStartTracking: () -> Unit,
    onResumeInterruptedSession: (Long) -> Unit,
    onServiceAction: (String) -> Unit,
    onSelectTargetHours: (Int) -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestAccessibilityAccess: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestNotificationListenerAccess: () -> Unit = {},
    onRefreshWellbeing: () -> Unit = {},
    onNavigateTab: (AppTab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReport: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = LocalIsDarkTheme.current
    val contrastLevel = LocalContrastLevel.current

    var clockNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resumeTick by remember { mutableIntStateOf(0) }
    var showPermissionsSheet by remember { mutableStateOf(false) }
    var showSoFarSheet by remember { mutableStateOf(false) }
    var showStopConfirmSheet by remember { mutableStateOf(false) }

    LaunchedEffect(liveState.isServiceRunning) {
        clockNowMs = System.currentTimeMillis()
        while (liveState.isServiceRunning) {
            clockNowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val powerManager = remember {
        runCatching { context.getSystemService(PowerManager::class.java) }.getOrNull()
    }
    val isBatteryIgnored = remember(
        uiState.selectedSessionId,
        liveState.isServiceRunning,
        showPermissionsSheet,
        resumeTick
    ) {
        runCatching {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
        }.getOrDefault(true)
    }

    val hasPermissionRevokedInSession = liveState.isServiceRunning &&
        liveState.isPaused &&
        liveState.currentPackageName == "_permission_revoked"
    val effectiveHasUsagePermission = uiState.hasUsagePermission && !hasPermissionRevokedInSession
    val allReadinessPass = effectiveHasUsagePermission &&
        uiState.hasAccessibilityEnabled &&
        uiState.hasNotificationPermission &&
        isBatteryIgnored

    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val amber = if (isDark) CalmAmberDark else CalmAmberLight

    val isRunning = liveState.isServiceRunning
    val isPaused = isRunning && liveState.isPaused
    val isActive = isRunning && !liveState.isPaused
    val elapsedMs = if (isRunning) (clockNowMs - liveState.sessionStartedAtMs).coerceAtLeast(0L) else 0L

    // Progress aura visualizes position across the active target cycle (default 24h)
    val cycleDurationMs = if (isRunning && liveState.targetDurationMs > 0L) {
        liveState.targetDurationMs
    } else {
        settings.targetHours.coerceAtLeast(1) * 3_600_000L
    }
    val cycleHours = (cycleDurationMs / 3_600_000L).coerceAtLeast(1L)
    val rawCycleProgress = if (isRunning) {
        (elapsedMs.toFloat() / cycleDurationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percentLabel = when {
        !isRunning -> "0%"
        elapsedMs > 0L && rawCycleProgress < 0.01f -> "<1%"
        else -> "${(rawCycleProgress * 100f).toInt().coerceIn(0, 100)}%"
    }

    val openBatterySettings: () -> Unit = {
        val openedBatteryList = runCatching {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }.isSuccess
        if (!openedBatteryList) {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                )
            }
        }
    }

    val handleOrbTap: () -> Unit = {
        when {
            isActive -> onServiceAction(ActivityTrackerService.ACTION_PAUSE)
            isPaused && !effectiveHasUsagePermission -> showPermissionsSheet = true
            isPaused -> onServiceAction(ActivityTrackerService.ACTION_RESUME)
            effectiveHasUsagePermission -> onStartTracking()
            else -> showPermissionsSheet = true
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val availableHeight = maxHeight
        val isCompactHeight = availableHeight < 490.dp
        val orbDiameter = if (isCompactHeight) 144.dp else 176.dp
        val ringDiameter = if (isCompactHeight) 182.dp else 216.dp

        val canvasContent: @Composable ColumnScope.() -> Unit = {
            // Minimal Top Header: subtle title on left, single Smart Status Dot on right
            MinimalTopHeader(
                allReady = allReadinessPass,
                emerald = emerald,
                amber = amber,
                onStatusClick = { showPermissionsSheet = true }
            )

            if (!isCompactHeight) {
                // Generous calm breathing room pushing telemetry + hero into the lower-center thumb zone
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Clean Telemetry in negative space
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val idleTimerAlpha = if (contrastLevel == ContrastLevel.HIGH) 0.88f else 0.72f
                Text(
                    text = Formatters.formatElapsedClock(elapsedMs),
                    style = TextStyle(
                        fontSize = if (isCompactHeight) 34.sp else 42.sp,
                        lineHeight = if (isCompactHeight) 40.sp else 48.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = 0.5.sp
                    ).tabular(),
                    color = when {
                        isActive -> MaterialTheme.colorScheme.onBackground
                        isPaused -> amber
                        else -> MaterialTheme.colorScheme.onBackground.copy(alpha = idleTimerAlpha)
                    },
                    modifier = Modifier
                        .testTag("elapsed_timer")
                        .semantics {
                            contentDescription = "Elapsed time ${Formatters.formatElapsedClock(elapsedMs)}"
                        }
                )
                Spacer(modifier = Modifier.height(6.dp))
                val captionText = when {
                    hasPermissionRevokedInSession -> "Usage access revoked · Paused ($percentLabel of ${cycleHours}h cycle)"
                    isPaused -> "Paused · $percentLabel of ${cycleHours}h cycle"
                    isActive -> "$percentLabel of ${cycleHours}h cycle"
                    !effectiveHasUsagePermission -> "Usage access needed · ${cycleHours}h cycle"
                    else -> "0% of ${cycleHours}h cycle"
                }
                Text(
                    text = captionText,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = when {
                        isPaused || !effectiveHasUsagePermission -> amber
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("telemetry_caption")
                )
            }

            Spacer(modifier = Modifier.height(if (isCompactHeight) 16.dp else 28.dp))

            // Hero Centerpiece in lower-center thumb zone
            TrackerOrbHero(
                isRunning = isRunning,
                isPaused = isPaused,
                elapsedMs = elapsedMs,
                cycleProgress = rawCycleProgress,
                cycleHours = cycleHours,
                hasUsagePermission = effectiveHasUsagePermission,
                hasPermissionRevoked = hasPermissionRevokedInSession,
                orbDiameter = orbDiameter,
                ringDiameter = ringDiameter,
                onOrbTap = handleOrbTap
            )

            Spacer(modifier = Modifier.height(if (isCompactHeight) 16.dp else 24.dp))

            // Compact translucent progress pill beneath the orb
            SoFarTodayPill(
                isRunning = isRunning,
                isPaused = isPaused,
                emerald = emerald,
                amber = amber,
                onClick = {
                    onRefreshWellbeing()
                    showSoFarSheet = true
                }
            )

            if (!isCompactHeight) {
                Spacer(modifier = Modifier.weight(0.26f))
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        if (isCompactHeight) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                canvasContent()
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                canvasContent()
            }
        }
    }

    // Secondary Flow 1: Permissions & Ambient Readiness ModalBottomSheet
    if (showPermissionsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPermissionsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { CalmSheetDragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PermissionReadinessCard(
                    hasUsagePermission = effectiveHasUsagePermission,
                    hasAccessibilityEnabled = uiState.hasAccessibilityEnabled,
                    hasNotificationPermission = uiState.hasNotificationPermission,
                    isBatteryIgnored = isBatteryIgnored,
                    hasNotificationListenerAccess = uiState.hasNotificationListenerPermission,
                    onRequestUsageAccess = onRequestUsageAccess,
                    onRequestAccessibilityAccess = onRequestAccessibilityAccess,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onRequestBatteryExemption = openBatterySettings,
                    onRequestNotificationListenerAccess = onRequestNotificationListenerAccess
                )
                OutlinedButton(
                    onClick = {
                        showPermissionsSheet = false
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open App Settings & Gemini Key")
                }
            }
        }
    }

    // Secondary Flow 2: "So Far Today" Progress & Session Controls ModalBottomSheet
    if (showSoFarSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSoFarSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { CalmSheetDragHandle() },
            modifier = Modifier.testTag("so_far_sheet")
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    if (isRunning) {
                        ActiveTrackingStatusCard(
                            liveState = liveState,
                            clockNowMs = clockNowMs,
                            settings = settings
                        )
                    } else {
                        CalmOverviewCard(
                            settings = settings,
                            hasAccessibilityEnabled = uiState.hasAccessibilityEnabled,
                            storageBytes = uiState.localStorageBytes,
                            lastCleanup = lastCleanup,
                            nextCleanupAtMs = nextCleanupAtMs
                        )
                    }
                }

                // Primary session actions inside sheet (keeps Home canvas free of buttons)
                item {
                    if (isRunning) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (isPaused && !effectiveHasUsagePermission) {
                                        showSoFarSheet = false
                                        showPermissionsSheet = true
                                    } else {
                                        onServiceAction(
                                            if (isPaused) {
                                                ActivityTrackerService.ACTION_RESUME
                                            } else {
                                                ActivityTrackerService.ACTION_PAUSE
                                            }
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(if (isPaused) "Resume" else "Pause")
                            }
                            OutlinedButton(
                                onClick = {
                                    showSoFarSheet = false
                                    showStopConfirmSheet = true
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier.defaultMinSize(minWidth = 84.dp, minHeight = 48.dp)
                            ) {
                                Text("Stop")
                            }
                            Button(
                                onClick = {
                                    showSoFarSheet = false
                                    onServiceAction(ActivityTrackerService.ACTION_FINISH_AND_REPORT)
                                },
                                modifier = Modifier
                                    .weight(1.35f)
                                    .defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Finish & Report")
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(1, 8, 24).forEach { hours ->
                                    FilterChip(
                                        selected = settings.targetHours == hours,
                                        onClick = { onSelectTargetHours(hours) },
                                        label = { Text("${hours}h", style = MaterialTheme.typography.labelLarge.tabular()) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                            }
                            Button(
                                onClick = {
                                    showSoFarSheet = false
                                    onStartTracking()
                                },
                                enabled = effectiveHasUsagePermission,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (effectiveHasUsagePermission) {
                                        "Start ${settings.targetHours}h Calm Logging"
                                    } else {
                                        "Grant Usage Access Required"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                // Digital Wellbeing device telemetry inside "So Far Today" sheet
                item {
                    TodayWellbeingCard(
                        wellbeing = uiState.todayWellbeing,
                        hasUsagePermission = effectiveHasUsagePermission,
                        hasNotificationListenerAccess = uiState.hasNotificationListenerPermission,
                        onEnableNotificationListener = onRequestNotificationListenerAccess
                    )
                }

                // Quiet navigation & setup rows inside sheet
                item {
                    val hasGeminiKey = settings.geminiApiKey.isNotBlank()
                    CalmActionRowCard(
                        leadingIcon = if (hasGeminiKey) Icons.Default.Check else Icons.Default.Settings,
                        iconIsPositive = hasGeminiKey,
                        title = if (hasGeminiKey) {
                            "Gemini AI Connected (${settings.geminiModel})"
                        } else {
                            "Add Gemini API Key"
                        },
                        subtitle = if (hasGeminiKey) {
                            "24h text summaries generate an actionable improvement plan."
                        } else {
                            "Optional: add your key in Settings for AI improvement reports."
                        },
                        actionLabel = if (hasGeminiKey) "Edit" else "Add Key",
                        onClick = {
                            showSoFarSheet = false
                            onOpenSettings()
                        }
                    )
                }

                item {
                    val est = uiState.currentEstimate
                    val hasEstimate = est.totalEstimatedMinutes() > 0 || est.dailyIntentNote.isNotBlank()
                    CalmActionRowCard(
                        leadingIcon = if (hasEstimate) Icons.Default.Check else Icons.Default.Lock,
                        iconIsPositive = hasEstimate,
                        title = if (hasEstimate) {
                            "Self-Estimate Recorded (${Formatters.formatDurationMinutes(est.totalEstimatedMinutes().toDouble())})"
                        } else {
                            "Log Your Day Estimate"
                        },
                        subtitle = if (hasEstimate) {
                            "Will be compared side-by-side with your tracked day."
                        } else {
                            "Takes 10 seconds — compare perception vs. reality."
                        },
                        actionLabel = if (hasEstimate) "Edit" else "Estimate",
                        onClick = {
                            showSoFarSheet = false
                            onNavigateTab(AppTab.ESTIMATE)
                        }
                    )
                }

                if (uiState.sessions.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent Sessions",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .semantics { heading() }
                        )
                    }

                    items(uiState.sessions.take(10), key = { it.id }) { session ->
                        SessionHistoryCard(
                            session = session,
                            isCurrentlyRunning = liveState.isServiceRunning && liveState.sessionId == session.id,
                            onResumeInterrupted = {
                                showSoFarSheet = false
                                onResumeInterruptedSession(session.id)
                            },
                            onOpenReport = {
                                showSoFarSheet = false
                                onOpenReport(session.id)
                            }
                        )
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // Confirmation Bottom Sheet when stopping an active session
    if (showStopConfirmSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStopConfirmSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = { CalmSheetDragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Stop Active Session?",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    "Your captured change logs remain saved and can still generate a report later, or tap Finish & Report instead to wrap up cleanly now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showStopConfirmSheet = false },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Keep Logging")
                    }
                    Button(
                        onClick = {
                            showStopConfirmSheet = false
                            onServiceAction(ActivityTrackerService.ACTION_STOP)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Stop Now")
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MinimalTopHeader(
    allReady: Boolean,
    emerald: Color,
    amber: Color,
    onStatusClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "RealityCheck",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.86f),
            modifier = Modifier.semantics { heading() }
        )

        val dotPulse = if (!allReady) {
            val transition = rememberInfiniteTransition(label = "statusDotPulse")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dotBreath"
            ).value
        } else {
            0f
        }

        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .size(48.dp)
                .clip(CircleShape)
                .testTag("smart_status_dot")
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Review permissions and battery readiness",
                    onClick = onStatusClick
                )
                .semantics {
                    contentDescription = if (allReady) {
                        "System ready: all permissions and battery checks pass"
                    } else {
                        "Attention needed: check permissions or battery optimization"
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(28.dp)) {
                val rCenter = center
                if (allReady) {
                    drawCircle(
                        color = emerald.copy(alpha = 0.16f),
                        radius = 10.dp.toPx(),
                        center = rCenter
                    )
                    drawCircle(
                        color = emerald,
                        radius = 5.dp.toPx(),
                        center = rCenter
                    )
                } else {
                    val auraRadius = (8.5f + 4.5f * dotPulse).dp.toPx()
                    val auraAlpha = 0.36f - (0.24f * dotPulse)
                    drawCircle(
                        color = amber.copy(alpha = auraAlpha),
                        radius = auraRadius,
                        center = rCenter
                    )
                    drawCircle(
                        color = amber.copy(alpha = 0.55f),
                        radius = 7.5.dp.toPx(),
                        center = rCenter,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = amber,
                        radius = 4.5.dp.toPx(),
                        center = rCenter
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackerOrbHero(
    isRunning: Boolean,
    isPaused: Boolean,
    elapsedMs: Long,
    cycleProgress: Float,
    cycleHours: Long,
    hasUsagePermission: Boolean,
    hasPermissionRevoked: Boolean,
    orbDiameter: Dp,
    ringDiameter: Dp,
    onOrbTap: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val contrastLevel = LocalContrastLevel.current
    val isActive = isRunning && !isPaused

    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val amber = if (isDark) CalmAmberDark else CalmAmberLight

    // Run continuous fluid & breathing transitions only while active/paused to save battery in OFF state
    val breathFraction: Float
    val auroraPhaseRad: Float
    if (isRunning) {
        val orbTransition = rememberInfiniteTransition(label = "orbFluid")
        breathFraction = orbTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isActive) 2800 else 3400,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orbBreath"
        ).value
        auroraPhaseRad = orbTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 10_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "auroraDrift"
        ).value
    } else {
        breathFraction = 0f
        auroraPhaseRad = 0f
    }

    val scale = when {
        isActive -> 1.0f + (0.036f * breathFraction)
        isPaused -> 1.0f + (0.02f * breathFraction)
        else -> 1.0f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = when {
            !isRunning -> 0f
            elapsedMs > 0L -> cycleProgress.coerceAtLeast(0.012f)
            else -> cycleProgress
        },
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "cycleAuraProgress"
    )

    val orbPrimaryLabel = when {
        isActive -> "ON"
        isPaused -> "PAUSED"
        else -> "OFF"
    }
    val orbSecondaryLabel = when {
        isActive -> "Tap to pause"
        hasPermissionRevoked -> "Grant access"
        isPaused -> "Tap to resume"
        hasUsagePermission -> "Tap to start"
        else -> "Setup needed"
    }

    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.onSurface
    val trackColor = surfaceColor.copy(alpha = if (isDark) 0.10f else 0.09f)

    val percentForTalkBack = when {
        !isRunning -> "0 percent"
        elapsedMs > 0L && cycleProgress < 0.01f -> "less than 1 percent"
        else -> "${(cycleProgress * 100f).toInt().coerceIn(0, 100)} percent"
    }

    Box(
        modifier = Modifier.size(ringDiameter + 18.dp),
        contentAlignment = Alignment.Center
    ) {
        // Layer 1 & 2: Subtle outer bloom + Razor-thin 24-hour progress aura ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val c = center

            if (isRunning) {
                val glowColor = if (isActive) {
                    if (isDark) Color(0xFF2AA198) else CalmEmeraldLight
                } else {
                    amber
                }
                val glowAlpha = if (isActive) {
                    (if (isDark) 0.18f else 0.11f) + 0.09f * breathFraction
                } else {
                    (if (isDark) 0.14f else 0.09f) + 0.06f * breathFraction
                }
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to glowColor.copy(alpha = glowAlpha),
                        0.68f to glowColor.copy(alpha = glowAlpha * 0.45f),
                        1.0f to Color.Transparent,
                        center = c,
                        radius = size.minDimension * 0.50f
                    ),
                    radius = size.minDimension * 0.50f,
                    center = c
                )
            }

            // Razor-thin concentric 24h cycle ring
            val ringRadius = ringDiameter.toPx() / 2f
            val ringTopLeft = Offset(c.x - ringRadius, c.y - ringRadius)
            val ringArcSize = Size(ringRadius * 2f, ringRadius * 2f)
            val trackStrokePx = 1.5.dp.toPx()
            val activeStrokePx = 2.dp.toPx()

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = ringTopLeft,
                size = ringArcSize,
                style = Stroke(width = trackStrokePx)
            )

            if (animatedProgress > 0f) {
                val sweepDegrees = (360f * animatedProgress).coerceIn(0f, 360f)
                val ringBrush = if (isActive) {
                    Brush.sweepGradient(
                        colors = if (isDark) {
                            listOf(
                                Color(0xFF47B5BE),
                                CalmEmeraldDark,
                                Color(0xFF2D9C91),
                                Color(0xFF47B5BE)
                            )
                        } else {
                            listOf(
                                Color(0xFF0E9AA7),
                                CalmEmeraldLight,
                                Color(0xFF14B8A6),
                                Color(0xFF0E9AA7)
                            )
                        },
                        center = c
                    )
                } else {
                    Brush.sweepGradient(
                        colors = listOf(amber, amber.copy(alpha = 0.85f), amber),
                        center = c
                    )
                }

                drawArc(
                    brush = ringBrush,
                    startAngle = -90f,
                    sweepAngle = sweepDegrees,
                    useCenter = false,
                    topLeft = ringTopLeft,
                    size = ringArcSize,
                    style = Stroke(width = activeStrokePx, cap = StrokeCap.Round)
                )

                // Soft leading dot on the razor-thin progress aura tip
                val endRad = (-90f + sweepDegrees) * (PI / 180.0)
                val tipX = c.x + (ringRadius * cos(endRad)).toFloat()
                val tipY = c.y + (ringRadius * sin(endRad)).toFloat()
                val tipColor = if (isActive) emerald else amber
                drawCircle(
                    color = tipColor.copy(alpha = 0.30f),
                    radius = 5.dp.toPx(),
                    center = Offset(tipX, tipY)
                )
                drawCircle(
                    color = tipColor,
                    radius = 2.2.dp.toPx(),
                    center = Offset(tipX, tipY)
                )
            }
            // Keep explicit read of w, h to ensure clarity of size usage
            if (w <= 0f || h <= 0f) return@Canvas
        }

        // Layer 3: Dynamic Glowing Fluid Orb
        Box(
            modifier = Modifier
                .size(orbDiameter)
                .scale(scale)
                .clip(CircleShape)
                .testTag("tracker_orb")
                .clickable(
                    role = Role.Button,
                    onClickLabel = when {
                        isActive -> "Pause tracking"
                        hasPermissionRevoked -> "Review usage access permission"
                        isPaused -> "Resume tracking"
                        hasUsagePermission -> "Start ${cycleHours}h tracking session"
                        else -> "Review required permissions"
                    },
                    onClick = onOrbTap
                )
                .semantics {
                    contentDescription = when {
                        isActive -> "Tracker ON, elapsed ${Formatters.formatElapsedClock(elapsedMs)}, $percentForTalkBack of ${cycleHours}h cycle"
                        hasPermissionRevoked -> "Tracker PAUSED, usage access revoked, elapsed ${Formatters.formatElapsedClock(elapsedMs)}"
                        isPaused -> "Tracker PAUSED, elapsed ${Formatters.formatElapsedClock(elapsedMs)}, $percentForTalkBack of ${cycleHours}h cycle"
                        hasUsagePermission -> "Tracker OFF, tap to start ${cycleHours}h session"
                        else -> "Tracker OFF, usage access setup needed"
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val w = size.width
                val h = size.height

                when {
                    isActive -> {
                        val baseColor = if (isDark) Color(0xFF0E1B1C) else Color(0xFFDDF1EE)
                        drawCircle(color = baseColor, radius = r, center = center)

                        val c1 = Offset(
                            x = w * (0.36f + 0.17f * cos(auroraPhaseRad)),
                            y = h * (0.34f + 0.15f * sin(auroraPhaseRad))
                        )
                        val c2 = Offset(
                            x = w * (0.64f + 0.16f * sin(auroraPhaseRad)),
                            y = h * (0.64f + 0.17f * cos(auroraPhaseRad))
                        )
                        val c3 = Offset(
                            x = w * (0.50f + 0.14f * cos(auroraPhaseRad * 2f)),
                            y = h * (0.48f - 0.14f * sin(auroraPhaseRad))
                        )

                        val cyanBlob = if (isDark) Color(0xFF3FAEC2).copy(alpha = 0.44f) else Color(0xFF56BFD0).copy(alpha = 0.36f)
                        val emeraldBlob = if (isDark) Color(0xFF6BBF9B).copy(alpha = 0.42f) else Color(0xFF4BB899).copy(alpha = 0.34f)
                        val tealBlob = if (isDark) Color(0xFF157F76).copy(alpha = 0.46f) else Color(0xFF1F8E84).copy(alpha = 0.22f)

                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to cyanBlob,
                                1f to Color.Transparent,
                                center = c1,
                                radius = r * 1.05f
                            ),
                            radius = r,
                            center = center
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to emeraldBlob,
                                1f to Color.Transparent,
                                center = c2,
                                radius = r * 1.05f
                            ),
                            radius = r,
                            center = center
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to tealBlob,
                                1f to Color.Transparent,
                                center = c3,
                                radius = r * 0.95f
                            ),
                            radius = r,
                            center = center
                        )

                        // Soft glass specular gleam
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to (if (isDark) Color(0xFFE6F4F2).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.42f)),
                                0.7f to Color.Transparent,
                                center = Offset(w * 0.32f, h * 0.28f),
                                radius = r * 0.9f
                            ),
                            radius = r,
                            center = center
                        )

                        val rimStroke = if (contrastLevel == ContrastLevel.HIGH) 1.5.dp.toPx() else 1.dp.toPx()
                        drawCircle(
                            color = emerald.copy(alpha = if (isDark) 0.56f else 0.44f),
                            radius = r - rimStroke / 2f,
                            center = center,
                            style = Stroke(width = rimStroke)
                        )
                    }

                    isPaused -> {
                        val baseColor = if (isDark) Color(0xFF1F1912) else Color(0xFFFAF0E1)
                        drawCircle(color = baseColor, radius = r, center = center)

                        val p1 = Offset(
                            x = w * (0.42f + 0.14f * cos(auroraPhaseRad)),
                            y = h * (0.40f + 0.12f * sin(auroraPhaseRad))
                        )
                        val p2 = Offset(
                            x = w * (0.58f - 0.12f * sin(auroraPhaseRad)),
                            y = h * (0.60f + 0.14f * cos(auroraPhaseRad))
                        )
                        val amberAlpha = 0.28f + 0.10f * breathFraction
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to amber.copy(alpha = amberAlpha),
                                1f to Color.Transparent,
                                center = p1,
                                radius = r * 1.05f
                            ),
                            radius = r,
                            center = center
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to (if (isDark) Color(0xFFB3863F) else Color(0xFFE6AD5C)).copy(alpha = amberAlpha * 0.85f),
                                1f to Color.Transparent,
                                center = p2,
                                radius = r
                            ),
                            radius = r,
                            center = center
                        )
                        val rimStroke = if (contrastLevel == ContrastLevel.HIGH) 1.5.dp.toPx() else 1.1.dp.toPx()
                        drawCircle(
                            color = amber.copy(alpha = 0.58f),
                            radius = r - rimStroke / 2f,
                            center = center,
                            style = Stroke(width = rimStroke)
                        )
                    }

                    else -> {
                        // Calm muted charcoal/glass orb
                        val coreStops = if (isDark) {
                            listOf(
                                Color(0xFF23252A),
                                Color(0xFF191A1E),
                                Color(0xFF141518)
                            )
                        } else {
                            listOf(
                                Color(0xFFFFFFFF),
                                Color(0xFFF0F2F5),
                                Color(0xFFE6E9EE)
                            )
                        }
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = coreStops,
                                center = Offset(w * 0.38f, h * 0.34f),
                                radius = r * 1.35f
                            ),
                            radius = r,
                            center = center
                        )
                        val rimStroke = if (contrastLevel == ContrastLevel.HIGH) 1.5.dp.toPx() else 1.dp.toPx()
                        val rimAlpha = when {
                            contrastLevel == ContrastLevel.HIGH -> 0.95f
                            isDark -> 0.72f
                            else -> 0.85f
                        }
                        drawCircle(
                            color = outlineColor.copy(alpha = rimAlpha),
                            radius = r - rimStroke / 2f,
                            center = center,
                            style = Stroke(width = rimStroke)
                        )
                    }
                }
            }

            val labelColor = when {
                isActive && isDark -> Color(0xFFE6F2EF)
                isActive && !isDark -> Color(0xFF0C2E2A)
                isPaused && isDark -> CalmAmberDark
                isPaused && !isDark -> Color(0xFF6B3204)
                else -> MaterialTheme.colorScheme.onSurface.copy(
                    alpha = if (contrastLevel == ContrastLevel.HIGH) 0.96f else 0.86f
                )
            }
            val subLabelColor = when {
                isActive -> labelColor.copy(alpha = 0.78f)
                isPaused -> labelColor.copy(alpha = 0.84f)
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Text(
                    text = orbPrimaryLabel,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = if (isPaused) 19.sp else 22.sp,
                        fontWeight = if (isActive || isPaused) FontWeight.SemiBold else FontWeight.Medium,
                        letterSpacing = 2.sp
                    ),
                    color = labelColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = orbSecondaryLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = subLabelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SoFarTodayPill(
    isRunning: Boolean,
    isPaused: Boolean,
    emerald: Color,
    amber: Color,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val contrastLevel = LocalContrastLevel.current

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
            alpha = if (isDark) 0.56f else 0.78f
        ),
        shape = RoundedCornerShape(50),
        border = BorderStroke(
            width = 1.dp,
            color = if (contrastLevel == ContrastLevel.HIGH) {
                MaterialTheme.colorScheme.outline
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.80f else 0.92f)
            }
        ),
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(50))
            .testTag("so_far_pill")
            .clickable(
                role = Role.Button,
                onClickLabel = "Open So Far Today progress sheet",
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isPaused) amber else emerald)
                )
            }
            Text(
                text = "So Far Today",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TodayWellbeingCard(
    wellbeing: DeviceWellbeingSummary,
    hasUsagePermission: Boolean,
    hasNotificationListenerAccess: Boolean,
    onEnableNotificationListener: () -> Unit
) {
    val usageReady = hasUsagePermission && wellbeing.hasUsagePermission
    val notifEnabled = hasNotificationListenerAccess || wellbeing.notificationAccessGranted

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = calmHairlineBorder(),
        modifier = Modifier.testTag("today_wellbeing_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Device Wellbeing Today",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = if (notifEnabled) "UsageStats · Alerts" else "UsageStats",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WellbeingStatTile(
                    label = "Screen",
                    value = if (usageReady) {
                        Formatters.formatDurationMinutes(wellbeing.totalScreenTimeMs / 60_000.0)
                    } else {
                        "—"
                    },
                    modifier = Modifier.weight(1f)
                )
                WellbeingStatTile(
                    label = "Unlocks",
                    value = if (usageReady) "${wellbeing.phoneUnlocks}" else "—",
                    modifier = Modifier.weight(1f)
                )
                WellbeingStatTile(
                    label = "Launches",
                    value = if (usageReady) "${wellbeing.totalAppLaunches}" else "—",
                    modifier = Modifier.weight(1f)
                )
                WellbeingStatTile(
                    label = "Alerts",
                    value = if (notifEnabled) "${wellbeing.totalNotifications}" else "Off",
                    modifier = Modifier.weight(1f)
                )
            }

            if (usageReady && (wellbeing.screenOnCount > 0 || wellbeing.screenOffCount > 0)) {
                Text(
                    text = "Screen wake/sleep cycles: ${wellbeing.screenOnCount} on · ${wellbeing.screenOffCount} off",
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (usageReady && wellbeing.appUsages.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                wellbeing.appUsages.take(3).forEach { app ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = app.appLabel,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        val notifPart = if (app.notificationCount > 0) " · ${app.notificationCount} alerts" else ""
                        Text(
                            text = "${Formatters.formatDurationMinutes(app.foregroundTimeMs / 60_000.0)} · ${app.launchCount}x$notifPart",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (!usageReady) {
                Text(
                    text = "Grant Usage Access to display daily screen time, unlocks, and app launches.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!notifEnabled) {
                OutlinedButton(
                    onClick = onEnableNotificationListener,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Optional: Enable Notification Counter")
                }
            }
        }
    }
}

@Composable
private fun WellbeingStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.tabular(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CalmOverviewCard(
    settings: TrackerSettings,
    hasAccessibilityEnabled: Boolean,
    storageBytes: Long,
    lastCleanup: CleanupSummary?,
    nextCleanupAtMs: Long
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = calmHairlineBorder(),
        modifier = Modifier.testTag("so_far_progress_card")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "So Far Today",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Quietly logs active apps every ${settings.intervalSeconds}s as deduplicated text/JSON logs (no screenshots), syncs to Documents/RealityCheck, and auto-cleans raw data once your 24h report is saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Context: ${if (hasAccessibilityEnabled) "Accessibility + UsageStats" else "UsageStats only"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Local: ${Formatters.formatBytes(storageBytes)}",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = buildString {
                    append("24h Auto-Cleanup: ")
                    append(if (settings.autoCleanupAfterReport) "Active" else "Off")
                    if (settings.autoCleanupTimerEnabled && nextCleanupAtMs > System.currentTimeMillis()) {
                        append(" · Next sweep ")
                        append(Formatters.formatElapsedClock(nextCleanupAtMs - System.currentTimeMillis()))
                    }
                    if (lastCleanup != null && lastCleanup.executedAtMs > 0L) {
                        append(" · Last freed ${Formatters.formatBytes(lastCleanup.bytesFreed)}")
                    }
                },
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActiveTrackingStatusCard(
    liveState: LiveTrackerState,
    clockNowMs: Long,
    settings: TrackerSettings
) {
    val isDark = LocalIsDarkTheme.current
    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val amber = if (isDark) CalmAmberDark else CalmAmberLight

    val elapsed = (clockNowMs - liveState.sessionStartedAtMs).coerceAtLeast(0L)
    val progress = (elapsed.toFloat() / liveState.targetDurationMs.coerceAtLeast(1L).toFloat())
        .coerceIn(0f, 1f)
    val remaining = (liveState.targetDurationMs - elapsed).coerceAtLeast(0L)
    val activeMinutes = (liveState.activeChecks * settings.intervalSeconds) / 60.0

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        border = calmHairlineBorder(),
        modifier = Modifier.testTag("so_far_progress_card")
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (liveState.isPaused) amber else emerald)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (liveState.isPaused) "SO FAR · PAUSED" else "SO FAR · ACTIVE",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (liveState.isPaused) amber else emerald
                    )
                }
                Text(
                    text = "Session #${liveState.sessionId ?: "-"} · ${settings.intervalSeconds}s",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Tabular numeral live clock
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = "ELAPSED",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Formatters.formatElapsedClock(elapsed),
                        style = MaterialTheme.typography.headlineSmall.tabular()
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "REMAINING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = Formatters.formatElapsedClock(remaining),
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .semantics {
                        contentDescription = "${(progress * 100).toInt()} percent of session completed"
                    }
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = liveState.currentAppLabel,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${liveState.currentCategory.displayName} · Active ${Formatters.formatDurationMinutes(activeMinutes)} · ${liveState.contextSource.label}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${liveState.changeEventsRecorded} changes · ${liveState.deduplicatedChecks} duplicates merged · ${liveState.sharedFolderStatus}",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (liveState.latestContextSnippet.isNotBlank()) {
                        Text(
                            text = liveState.latestContextSnippet,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalmActionRowCard(
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
    iconIsPositive: Boolean,
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val positiveTint = if (isDark) CalmEmeraldDark else CalmEmeraldLight

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(onClickLabel = actionLabel, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (iconIsPositive) positiveTint else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = onClick,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun PermissionReadinessCard(
    hasUsagePermission: Boolean,
    hasAccessibilityEnabled: Boolean,
    hasNotificationPermission: Boolean,
    isBatteryIgnored: Boolean,
    hasNotificationListenerAccess: Boolean,
    onRequestUsageAccess: () -> Unit,
    onRequestAccessibilityAccess: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onRequestNotificationListenerAccess: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val amber = if (isDark) CalmAmberDark else CalmAmberLight
    val emerald = if (isDark) CalmEmeraldDark else CalmEmeraldLight
    val allReady = hasUsagePermission && hasAccessibilityEnabled && hasNotificationPermission && isBatteryIgnored

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp),
        border = calmHairlineBorder(),
        modifier = Modifier.testTag("permission_readiness_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (allReady) Icons.Default.Check else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (allReady) emerald else amber
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Permissions & Ambient Setup",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() }
                )
            }

            if (allReady) {
                Text(
                    "All permissions and unrestricted battery checks pass cleanly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ReadinessItemRow(
                granted = hasUsagePermission,
                missingTitle = "Usage Access (Required)",
                missingSubtitle = "Logs active foreground apps every 5 seconds via UsageStatsManager",
                buttonLabel = "Grant",
                readyTitle = "Usage Access",
                readySubtitle = "Granted — logs active foreground apps every 5s",
                emerald = emerald,
                onRequest = onRequestUsageAccess
            )

            ReadinessItemRow(
                granted = hasAccessibilityEnabled,
                missingTitle = "Accessibility Context (Optional)",
                missingSubtitle = "Reads visible window titles & non-password screen topics locally",
                buttonLabel = "Enable",
                readyTitle = "Accessibility Context",
                readySubtitle = "Enabled — local non-password window context active",
                emerald = emerald,
                onRequest = onRequestAccessibilityAccess
            )

            ReadinessItemRow(
                granted = hasNotificationPermission,
                missingTitle = "Notifications (Android 13+)",
                missingSubtitle = "Shows persistent chronometer & 24h report completion alert",
                buttonLabel = "Allow",
                readyTitle = "Notifications",
                readySubtitle = "Allowed — persistent session chronometer enabled",
                emerald = emerald,
                onRequest = onRequestNotificationPermission
            )

            ReadinessItemRow(
                granted = isBatteryIgnored,
                missingTitle = "Unrestricted Battery (Recommended)",
                missingSubtitle = "Prevents OS suspension during 24-hour background logging",
                buttonLabel = "Allow",
                readyTitle = "Unrestricted Battery",
                readySubtitle = "Active — protected from background Doze suspension",
                emerald = emerald,
                onRequest = onRequestBatteryExemption
            )

            ReadinessItemRow(
                granted = hasNotificationListenerAccess,
                missingTitle = "Notification Counter (Optional)",
                missingSubtitle = "Counts daily notifications per package only; message text is never read",
                buttonLabel = "Allow",
                readyTitle = "Notification Counter",
                readySubtitle = "Enabled — counting daily notification volume per app",
                emerald = emerald,
                onRequest = onRequestNotificationListenerAccess
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalmSheetDragHandle() {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = "Drag handle" },
        contentAlignment = Alignment.Center
    ) {
        BottomSheetDefaults.DragHandle()
    }
}

@Composable
private fun ReadinessItemRow(
    granted: Boolean,
    missingTitle: String,
    missingSubtitle: String,
    buttonLabel: String,
    readyTitle: String,
    readySubtitle: String,
    emerald: Color,
    onRequest: () -> Unit
) {
    if (!granted) {
        PermissionRow(
            title = missingTitle,
            subtitle = missingSubtitle,
            buttonLabel = buttonLabel,
            onClick = onRequest
        )
    } else {
        ReadyPermissionRow(
            title = readyTitle,
            subtitle = readySubtitle,
            emerald = emerald
        )
    }
}

@Composable
private fun ReadyPermissionRow(
    title: String,
    subtitle: String,
    emerald: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = "Ready",
            tint = emerald,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    buttonLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.defaultMinSize(minWidth = 72.dp, minHeight = 48.dp)
        ) {
            Text(buttonLabel)
        }
    }
}

@Composable
private fun SessionHistoryCard(
    session: TrackingSession,
    isCurrentlyRunning: Boolean,
    onResumeInterrupted: () -> Unit,
    onOpenReport: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val statusColor = when (session.status) {
        SessionStatus.ACTIVE -> if (isDark) CalmEmeraldDark else CalmEmeraldLight
        SessionStatus.COMPLETED -> MaterialTheme.colorScheme.secondary
        SessionStatus.PAUSED -> if (isDark) CalmAmberDark else CalmAmberLight
        SessionStatus.INTERRUPTED -> MaterialTheme.colorScheme.error
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(onClickLabel = "Open 24h report for session ${session.id}", onClick = onOpenReport)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Open 24h report") {
                        onOpenReport()
                        true
                    }
                )
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Session #${session.id}",
                        style = MaterialTheme.typography.titleSmall.tabular()
                    )
                    Surface(
                        color = statusColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = session.status.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "Started ${fmt.format(Date(session.startedAtMs))} · Target ${session.targetDurationMs / 3_600_000L}h",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!session.stopReason.isNullOrBlank()) {
                    Text(
                        text = session.stopReason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!isCurrentlyRunning && session.status == SessionStatus.INTERRUPTED) {
                    OutlinedButton(
                        onClick = onResumeInterrupted,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Resume")
                    }
                }
                TextButton(
                    onClick = onOpenReport,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Text("Report")
                }
            }
        }
    }
}
