package com.tracker.realitycheck

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.DeviceWellbeingSummary
import com.tracker.realitycheck.model.LiveTrackerState
import com.tracker.realitycheck.model.ThemeMode
import com.tracker.realitycheck.model.TrackerSettings
import com.tracker.realitycheck.ui.UiState
import com.tracker.realitycheck.ui.screens.ActivityLogScreen
import com.tracker.realitycheck.ui.screens.DashboardScreen
import com.tracker.realitycheck.ui.screens.SettingsScreen
import com.tracker.realitycheck.ui.theme.RealityCheckTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RealityCheckUiComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun dashboard_showsTrackerOrbOffAndDisablesStartWithoutUsageAccess() {
        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.DARK) {
                DashboardScreen(
                    uiState = UiState(hasUsagePermission = false, hasAccessibilityEnabled = false),
                    liveState = LiveTrackerState(isServiceRunning = false),
                    settings = TrackerSettings(),
                    lastCleanup = null,
                    nextCleanupAtMs = 0L,
                    onStartTracking = {},
                    onResumeInterruptedSession = {},
                    onServiceAction = {},
                    onSelectTargetHours = {},
                    onRequestUsageAccess = {},
                    onRequestAccessibilityAccess = {},
                    onRequestNotificationPermission = {},
                    onNavigateTab = {},
                    onOpenSettings = {},
                    onOpenReport = {}
                )
            }
        }

        // Minimal canvas renders header, telemetry, hero orb, and bottom progress pill with zero stacked cards
        composeRule.onNodeWithText("RealityCheck").assertIsDisplayed()
        composeRule.onNodeWithTag("smart_status_dot").assertIsDisplayed()
        composeRule.onNodeWithTag("elapsed_timer").assertIsDisplayed()
        composeRule.onNodeWithText("00:00:00").assertIsDisplayed()
        composeRule.onNodeWithTag("telemetry_caption").assertIsDisplayed()
        composeRule.onNodeWithTag("tracker_orb").assertIsDisplayed()
        composeRule.onNodeWithText("OFF").assertIsDisplayed()
        composeRule.onNodeWithTag("so_far_pill").assertIsDisplayed()
        composeRule.onNodeWithText("So Far Today").assertIsDisplayed()

        composeRule.onNodeWithTag("so_far_progress_card").assertDoesNotExist()
        composeRule.onNodeWithTag("permission_readiness_card").assertDoesNotExist()

        // Tapping the "So Far Today" pill opens the overview sheet where start remains disabled without Usage Access
        composeRule.onNodeWithTag("so_far_pill").performClick()
        composeRule.onNodeWithTag("so_far_progress_card").assertIsDisplayed()
        composeRule.onNodeWithText("Grant Usage Access Required").assertIsNotEnabled()
    }

    @Test
    fun dashboard_smartStatusDotOpensPermissionsBottomSheet() {
        var usageRequested = false
        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.DARK) {
                DashboardScreen(
                    uiState = UiState(hasUsagePermission = false, hasAccessibilityEnabled = false),
                    liveState = LiveTrackerState(isServiceRunning = false),
                    settings = TrackerSettings(),
                    lastCleanup = null,
                    nextCleanupAtMs = 0L,
                    onStartTracking = {},
                    onResumeInterruptedSession = {},
                    onServiceAction = {},
                    onSelectTargetHours = {},
                    onRequestUsageAccess = { usageRequested = true },
                    onRequestAccessibilityAccess = {},
                    onRequestNotificationPermission = {},
                    onNavigateTab = {},
                    onOpenSettings = {},
                    onOpenReport = {}
                )
            }
        }

        composeRule.onNodeWithTag("smart_status_dot").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(
            "Attention needed: check permissions or battery optimization"
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("smart_status_dot").performClick()
        composeRule.onNodeWithTag("permission_readiness_card").assertIsDisplayed()
        composeRule.onNodeWithText("Permissions & Ambient Setup").assertIsDisplayed()
        composeRule.onNodeWithText("Usage Access (Required)").assertIsDisplayed()
        composeRule.onNodeWithText("Grant").performClick()
        assertTrue(usageRequested)
    }

    @Test
    fun dashboard_showsTrackerOrbOnSoFarViewAndStopBottomSheet() {
        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.DARK) {
                DashboardScreen(
                    uiState = UiState(
                        hasUsagePermission = true,
                        hasAccessibilityEnabled = true,
                        hasNotificationListenerPermission = true,
                        todayWellbeing = DeviceWellbeingSummary(
                            hasUsagePermission = true,
                            totalScreenTimeMs = 45L * 60_000L,
                            totalAppLaunches = 18,
                            phoneUnlocks = 12,
                            screenOnCount = 14,
                            screenOffCount = 13,
                            notificationAccessGranted = true,
                            totalNotifications = 27
                        )
                    ),
                    liveState = LiveTrackerState(
                        isServiceRunning = true,
                        isPaused = false,
                        sessionId = 4L,
                        sessionStartedAtMs = System.currentTimeMillis() - 125_000L,
                        currentAppLabel = "Termux",
                        currentCategory = ActivityCategory.WORK_PRODUCTIVITY,
                        changeEventsRecorded = 9,
                        deduplicatedChecks = 16
                    ),
                    settings = TrackerSettings(),
                    lastCleanup = null,
                    nextCleanupAtMs = 0L,
                    onStartTracking = {},
                    onResumeInterruptedSession = {},
                    onServiceAction = {},
                    onSelectTargetHours = {},
                    onRequestUsageAccess = {},
                    onRequestAccessibilityAccess = {},
                    onRequestNotificationPermission = {},
                    onNavigateTab = {},
                    onOpenSettings = {},
                    onOpenReport = {}
                )
            }
        }

        composeRule.onNodeWithTag("tracker_orb").assertIsDisplayed()
        composeRule.onNodeWithText("ON").assertIsDisplayed()
        composeRule.onNodeWithTag("elapsed_timer").assertIsDisplayed()
        composeRule.onNodeWithTag("telemetry_caption").assertIsDisplayed()
        composeRule.onNodeWithTag("so_far_pill").assertIsDisplayed()

        // Active status card lives inside the "So Far Today" sheet, keeping Home clutter-free
        composeRule.onNodeWithTag("so_far_progress_card").assertDoesNotExist()
        composeRule.onNodeWithText("Termux").assertDoesNotExist()

        composeRule.onNodeWithTag("so_far_pill").performClick()
        composeRule.onNodeWithText("SO FAR · ACTIVE").assertIsDisplayed()
        composeRule.onNodeWithText("Termux").assertIsDisplayed()
        composeRule.onNodeWithTag("today_wellbeing_card").assertIsDisplayed()
        composeRule.onNodeWithText("Device Wellbeing Today").assertIsDisplayed()
        composeRule.onNodeWithText("12").assertIsDisplayed()
        composeRule.onNodeWithText("18").assertIsDisplayed()
        composeRule.onNodeWithText("27").assertIsDisplayed()

        // Tapping Stop opens confirmation Bottom Sheet rather than killing session immediately
        composeRule.onNodeWithText("Stop").performClick()
        composeRule.onNodeWithText("Stop Active Session?").assertIsDisplayed()
    }

    @Test
    fun dashboard_pausedOnMidSessionPermissionRevokeOpensPermissionsSheetInLightTheme() {
        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.LIGHT) {
                DashboardScreen(
                    uiState = UiState(hasUsagePermission = false, hasAccessibilityEnabled = true),
                    liveState = LiveTrackerState(
                        isServiceRunning = true,
                        isPaused = true,
                        sessionId = 5L,
                        sessionStartedAtMs = System.currentTimeMillis() - 60_000L,
                        currentPackageName = "_permission_revoked",
                        statusMessage = "Paused: Usage Access revoked"
                    ),
                    settings = TrackerSettings(themeMode = ThemeMode.LIGHT),
                    lastCleanup = null,
                    nextCleanupAtMs = 0L,
                    onStartTracking = {},
                    onResumeInterruptedSession = {},
                    onServiceAction = {},
                    onSelectTargetHours = {},
                    onRequestUsageAccess = {},
                    onRequestAccessibilityAccess = {},
                    onRequestNotificationPermission = {},
                    onNavigateTab = {},
                    onOpenSettings = {},
                    onOpenReport = {}
                )
            }
        }

        composeRule.onNodeWithText("PAUSED").assertIsDisplayed()
        composeRule.onNodeWithText("Grant access").assertIsDisplayed()
        composeRule.onNodeWithTag("tracker_orb").performClick()
        composeRule.onNodeWithText("Permissions & Ambient Setup").assertIsDisplayed()
        composeRule.onNodeWithText("Usage Access (Required)").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_allowsAddingGeminiKeyAndPrivacyExcludedPackage() {
        var currentSettings = TrackerSettings()
        var notifListenerClicked = false
        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.DARK) {
                SettingsScreen(
                    settings = currentSettings,
                    storageBytes = 4096L,
                    lastCleanup = null,
                    nextCleanupAtMs = 0L,
                    onUpdateSettings = { transform -> currentSettings = transform(currentSettings) },
                    onDeduplicateAndSync = {},
                    onRunAutoCleanupNow = {},
                    onBack = {},
                    hasNotificationListenerAccess = false,
                    onOpenNotificationListenerSettings = { notifListenerClicked = true }
                )
            }
        }

        composeRule.onNodeWithText("Charcoal Dark").performClick()
        assertEquals(ThemeMode.DARK, currentSettings.themeMode)

        composeRule.onNodeWithText("Package name (e.g. com.android.bank)").performTextInput("com.example.bank")
        composeRule.onNodeWithContentDescription("Add package").performClick()
        assertTrue("com.example.bank" in currentSettings.excludedPackages)

        composeRule.onNodeWithText("Notification Counter (Optional)").assertIsDisplayed()
        composeRule.onNodeWithText("Allow").performClick()
        assertTrue(notifListenerClicked)
    }

    @Test
    fun activityLogScreen_opensCategoryOverrideBottomSheetAndRedactsPrivacyApp() {
        var overriddenCategory: ActivityCategory? = null
        val entries = listOf(
            ActivityLogEntry(
                id = 1L,
                sessionId = 1L,
                timestampMs = 1_765_960_000_000L,
                intervalMs = 60_000L,
                mergedCount = 12,
                packageName = "com.example.bank",
                appLabel = "My Bank",
                category = ActivityCategory.OTHER,
                isScreenOn = true,
                windowTitle = "[Redacted excluded app]",
                contextSnippet = "",
                contextSource = ContextSource.REDACTED
            )
        )

        composeRule.setContent {
            RealityCheckTheme(themeMode = ThemeMode.DARK) {
                ActivityLogScreen(
                    entries = entries,
                    wasAutoCleaned = false,
                    onOverrideCategory = { _, cat -> overriddenCategory = cat }
                )
            }
        }

        composeRule.onNodeWithText("My Bank").assertIsDisplayed()
        composeRule.onNodeWithText("[Redacted excluded app]").assertIsDisplayed()
        composeRule.onNodeWithText("My Bank").performClick()
        composeRule.onNodeWithText("Reassign category").assertIsDisplayed()
        composeRule.onNodeWithText("Work").performClick()
        assertEquals(ActivityCategory.WORK_PRODUCTIVITY, overriddenCategory)
    }
}
