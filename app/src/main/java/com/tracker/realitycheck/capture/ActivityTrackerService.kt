package com.tracker.realitycheck.capture

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.tracker.realitycheck.MainActivity
import com.tracker.realitycheck.R
import com.tracker.realitycheck.RealityCheckApp
import com.tracker.realitycheck.data.TrackerRepository
import com.tracker.realitycheck.data.TrackerRuntimeState
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.SessionStatus
import com.tracker.realitycheck.model.TrackerSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ActivityTrackerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var repository: TrackerRepository
    private lateinit var usageTracker: UsageStatsTracker
    private lateinit var notificationManager: NotificationManager
    private lateinit var powerManager: PowerManager
    private lateinit var alarmManager: AlarmManager

    private var currentSessionId: Long = -1L
    private var sessionStartedAtMs: Long = 0L
    private var targetDurationMs: Long = DEFAULT_TARGET_DURATION_MS

    @Volatile
    private var isPaused: Boolean = false

    @Volatile
    private var isFinishing: Boolean = false

    @Volatile
    private var screenOffStartedAtMs: Long = 0L

    @Volatile
    private var lastActiveCheckAtMs: Long = 0L

    private var tickerJob: Job? = null

    private var lastEntryId: Long = -1L
    private var lastEntryPackage: String = ""
    private var lastEntryScreenOn: Boolean = false
    private var lastEntryHourBucket: Long = -1L
    private var lastContextHash: Long = 0L

    private var totalChecks: Int = 0
    private var activeChecks: Int = 0
    private var changeEventsRecorded: Int = 0
    private var deduplicatedChecks: Int = 0

    private var lastNotificationPackage: String = ""
    private var lastNotificationPaused: Boolean = false
    private var lastNotificationUpdateAtMs: Long = 0L
    private var receiverRegistered: Boolean = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            if (currentSessionId <= 0L || isFinishing) return
            val now = System.currentTimeMillis()
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (screenOffStartedAtMs == 0L) {
                        screenOffStartedAtMs = now
                    }
                    TrackerRuntimeState.updateLive {
                        it.copy(
                            currentAppLabel = "Screen Off",
                            currentPackageName = "_screen_off",
                            currentCategory = ActivityCategory.OTHER,
                            contextSource = ContextSource.SCREEN_OFF,
                            latestContextSnippet = "",
                            statusMessage = if (isPaused) "Paused" else "Screen off (Doze-safe idle)"
                        )
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    serviceScope.launch {
                        flushPendingScreenOffDuration(now, repository.preferences.current())
                        if (now - sessionStartedAtMs >= targetDurationMs) {
                            finishAndGenerateReport("24-hour tracking window completed")
                        } else if (!isPaused) {
                            runCatching { performSingleLogCheck(now, repository.preferences.current()) }
                        }
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as RealityCheckApp
        repository = app.repository
        usageTracker = UsageStatsTracker(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        ensureNotificationChannels()
        registerScreenReceiverSafely()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_PAUSE -> {
                isPaused = true
                if (currentSessionId > 0L) {
                    serviceScope.launch {
                        repository.updateSessionStatus(currentSessionId, SessionStatus.PAUSED)
                    }
                }
                TrackerRuntimeState.updateLive {
                    it.copy(isPaused = true, statusMessage = "Logging paused")
                }
                refreshNotification()
            }
            ACTION_RESUME -> {
                isPaused = false
                if (currentSessionId > 0L) {
                    serviceScope.launch {
                        repository.updateSessionStatus(currentSessionId, SessionStatus.ACTIVE)
                    }
                }
                TrackerRuntimeState.updateLive {
                    it.copy(isPaused = false, statusMessage = "Logging active")
                }
                refreshNotification()
            }
            ACTION_STOP -> {
                stopTracking(SessionStatus.INTERRUPTED, "Stopped by user")
            }
            ACTION_FINISH_AND_REPORT -> {
                finishAndGenerateReport("24-hour window completed")
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        cancelCompletionAlarm()
        unregisterScreenReceiverSafely()
        tickerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun registerScreenReceiverSafely() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun unregisterScreenReceiverSafely() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        receiverRegistered = false
    }

    private fun handleStart(intent: Intent) {
        val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, -1L)
        val durationMs = intent.getLongExtra(EXTRA_TARGET_DURATION_MS, DEFAULT_TARGET_DURATION_MS)
        if (sessionId <= 0L) {
            stopSelf()
            return
        }
        if (currentSessionId == sessionId && tickerJob?.isActive == true && !isFinishing) {
            return
        }

        val initialNotification = buildTrackingNotification(
            contentText = "Logging active apps & context every ${repository.preferences.current().intervalSeconds}s (text/JSON only)"
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                TRACKING_NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(TRACKING_NOTIFICATION_ID, initialNotification)
        }

        tickerJob?.cancel()
        currentSessionId = sessionId
        targetDurationMs = durationMs
        isPaused = false
        isFinishing = false
        screenOffStartedAtMs = if (powerManager.isInteractive) 0L else System.currentTimeMillis()
        lastActiveCheckAtMs = 0L
        lastEntryId = -1L
        lastEntryPackage = ""
        lastEntryScreenOn = false
        lastEntryHourBucket = -1L
        lastContextHash = 0L

        serviceScope.launch {
            val session = repository.getSession(sessionId)
            sessionStartedAtMs = session?.startedAtMs ?: System.currentTimeMillis()
            scheduleCompletionAlarm(sessionStartedAtMs + targetDurationMs)

            val stats = repository.getSessionStats(sessionId)
            totalChecks = stats.totalChecks
            activeChecks = stats.activeScreenChecks
            changeEventsRecorded = stats.changeEvents
            deduplicatedChecks = stats.deduplicatedChecks

            stats.lastEntry?.let { prev ->
                lastEntryId = prev.id
                lastEntryPackage = prev.packageName
                lastEntryScreenOn = prev.isScreenOn
                lastEntryHourBucket = TextContextCleaner.localHourBucket(prev.timestampMs)
                lastContextHash = prev.contextHash
            }

            TrackerRuntimeState.updateLive {
                it.copy(
                    isServiceRunning = true,
                    isPaused = false,
                    sessionId = sessionId,
                    sessionStartedAtMs = sessionStartedAtMs,
                    targetDurationMs = targetDurationMs,
                    totalChecks = totalChecks,
                    activeChecks = activeChecks,
                    changeEventsRecorded = changeEventsRecorded,
                    deduplicatedChecks = deduplicatedChecks,
                    statusMessage = "Logging lightweight JSON every ${repository.preferences.current().intervalSeconds}s"
                )
            }
            repository.updateSessionStatus(sessionId, SessionStatus.ACTIVE)
            startTickerLoop()
        }
    }

    private fun startTickerLoop() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive && !isFinishing) {
                val settings = repository.preferences.current()
                val now = System.currentTimeMillis()
                val elapsed = now - sessionStartedAtMs

                if (elapsed >= targetDurationMs) {
                    finishAndGenerateReport("24-hour tracking window completed")
                    break
                }

                if (!isPaused) {
                    if (!powerManager.isInteractive) {
                        // Doze/battery-friendly idle: do not insert/poll 5s ticks while screen is off
                        if (screenOffStartedAtMs == 0L) {
                            screenOffStartedAtMs = now
                        }
                    } else {
                        runCatching {
                            flushPendingScreenOffDuration(now, settings)
                            performSingleLogCheck(now, settings)
                        }
                    }
                }

                val sleepMs = if (!powerManager.isInteractive) {
                    SCREEN_OFF_IDLE_CHECK_MS
                } else {
                    settings.intervalSeconds * 1000L
                }
                delay(sleepMs)
            }
        }
    }

    private suspend fun flushPendingScreenOffDuration(now: Long, settings: TrackerSettings) {
        val offStart = screenOffStartedAtMs
        if (offStart <= 0L) return
        screenOffStartedAtMs = 0L

        val elapsedOffMs = (now - offStart).coerceAtLeast(0L)
        if (elapsedOffMs < 1_000L) return

        val unitMs = settings.intervalSeconds * 1000L
        val hash = TextContextCleaner.fnv1aHash("_screen_off", "", "")
        val slices = TextContextCleaner.splitIntervalByLocalHours(offStart, elapsedOffMs)

        for (slice in slices) {
            val bucket = TextContextCleaner.localHourBucket(slice.hourStartMs)
            val mergedUnits = (slice.durationMs / unitMs).toInt().coerceAtLeast(1)
            if (settings.deduplicateUnchangedLogs &&
                lastEntryId > 0L &&
                !lastEntryScreenOn &&
                bucket == lastEntryHourBucket
            ) {
                repository.extendLogDuration(lastEntryId, slice.durationMs, addMergedCount = mergedUnits)
                deduplicatedChecks += mergedUnits
            } else {
                val entry = ActivityLogEntry(
                    sessionId = currentSessionId,
                    timestampMs = slice.hourStartMs.coerceAtLeast(offStart),
                    intervalMs = slice.durationMs,
                    mergedCount = mergedUnits,
                    packageName = "_screen_off",
                    appLabel = "Screen Off",
                    category = ActivityCategory.OTHER,
                    isScreenOn = false,
                    contextSource = ContextSource.SCREEN_OFF,
                    contextHash = hash
                )
                lastEntryId = repository.insertLogEntry(entry)
                lastEntryPackage = "_screen_off"
                lastEntryScreenOn = false
                lastEntryHourBucket = bucket
                lastContextHash = hash
                changeEventsRecorded++
                deduplicatedChecks += (mergedUnits - 1).coerceAtLeast(0)
            }
            totalChecks += mergedUnits
        }
    }

    private suspend fun performSingleLogCheck(now: Long, settings: TrackerSettings) {
        val configuredIntervalMs = settings.intervalSeconds * 1000L
        val actualElapsedMs = if (lastActiveCheckAtMs > 0L) {
            (now - lastActiveCheckAtMs).coerceIn(configuredIntervalMs, MAX_SINGLE_TICK_GAP_MS)
        } else {
            configuredIntervalMs
        }
        lastActiveCheckAtMs = now

        val hourBucket = TextContextCleaner.localHourBucket(now)
        val screenOn = powerManager.isInteractive
        if (!screenOn) {
            if (screenOffStartedAtMs == 0L) {
                screenOffStartedAtMs = now
            }
            return
        }

        val resolution = usageTracker.resolveCurrentForegroundApp(
            nowMs = now,
            overrides = settings.categoryOverrides
        )

        if (!resolution.hasUsagePermission) {
            isPaused = true
            if (currentSessionId > 0L) {
                repository.updateSessionStatus(
                    sessionId = currentSessionId,
                    status = SessionStatus.PAUSED,
                    stopReason = "Paused: Usage Access revoked"
                )
            }
            TrackerRuntimeState.updateLive {
                it.copy(
                    isPaused = true,
                    currentAppLabel = "Usage Access Revoked",
                    currentPackageName = "_permission_revoked",
                    latestContextSnippet = "Grant Usage Access to resume tracking",
                    lastCheckAtMs = now,
                    statusMessage = "Paused: Usage Access revoked"
                )
            }
            refreshNotification()
            return
        }

        val appMeta = resolution.meta
        val appCategory = resolution.category
        val isExcluded = appMeta.packageName in settings.excludedPackages

        val accSnap = if (!isExcluded && settings.captureAccessibilityContext) {
            AccessibilityContextHolder.getRecentForPackage(appMeta.packageName, now)
        } else {
            null
        }

        val windowTitle = when {
            isExcluded -> "[Redacted excluded app]"
            accSnap != null -> accSnap.windowTitle
            else -> ""
        }
        val snippet = when {
            isExcluded -> ""
            accSnap != null -> accSnap.snippet
            else -> ""
        }
        val keywords = if (!isExcluded && accSnap != null) accSnap.keywords else emptyList()
        val source = when {
            isExcluded -> ContextSource.REDACTED
            accSnap != null -> ContextSource.ACCESSIBILITY_CONTEXT
            else -> ContextSource.USAGE_STATS
        }

        val contextHash = TextContextCleaner.fnv1aHash(appMeta.packageName, windowTitle, snippet)
        val unchanged = settings.deduplicateUnchangedLogs &&
            lastEntryId > 0L &&
            lastEntryScreenOn &&
            appMeta.packageName == lastEntryPackage &&
            hourBucket == lastEntryHourBucket &&
            contextHash == lastContextHash

        if (unchanged) {
            repository.extendLogDuration(lastEntryId, actualElapsedMs, addMergedCount = 1)
            totalChecks++
            activeChecks++
            deduplicatedChecks++
        } else {
            val entry = ActivityLogEntry(
                sessionId = currentSessionId,
                timestampMs = now,
                intervalMs = actualElapsedMs,
                mergedCount = 1,
                packageName = appMeta.packageName,
                appLabel = appMeta.appLabel,
                category = appCategory,
                isScreenOn = true,
                windowTitle = windowTitle,
                contextSnippet = snippet,
                contextKeywords = keywords,
                contextSource = source,
                contextHash = contextHash
            )
            lastEntryId = repository.insertLogEntry(entry)
            lastEntryPackage = appMeta.packageName
            lastEntryScreenOn = true
            lastEntryHourBucket = hourBucket
            lastContextHash = contextHash
            totalChecks++
            activeChecks++
            changeEventsRecorded++
        }

        updateLiveState(
            appLabel = appMeta.appLabel,
            packageName = appMeta.packageName,
            category = appCategory,
            snippet = snippet.ifBlank { windowTitle },
            source = source,
            now = now
        )

        if (totalChecks % 12 == 0) {
            val (_, sharedPath) = repository.syncSessionLogsToStorage(currentSessionId)
            if (sharedPath != null) {
                TrackerRuntimeState.updateLive { it.copy(sharedFolderStatus = "Documents/RealityCheck (Synced)") }
            }
        }
    }

    private fun updateLiveState(
        appLabel: String,
        packageName: String,
        category: ActivityCategory,
        snippet: String,
        source: ContextSource,
        now: Long
    ) {
        TrackerRuntimeState.updateLive {
            it.copy(
                isServiceRunning = true,
                isPaused = isPaused,
                sessionId = currentSessionId,
                sessionStartedAtMs = sessionStartedAtMs,
                targetDurationMs = targetDurationMs,
                totalChecks = totalChecks,
                activeChecks = activeChecks,
                changeEventsRecorded = changeEventsRecorded,
                deduplicatedChecks = deduplicatedChecks,
                currentAppLabel = appLabel,
                currentPackageName = packageName,
                currentCategory = category,
                latestContextSnippet = snippet,
                contextSource = source,
                lastCheckAtMs = now,
                statusMessage = if (isPaused) "Paused" else "Active · $appLabel"
            )
        }
        val appChanged = packageName != lastNotificationPackage
        if (appChanged || isPaused != lastNotificationPaused || now - lastNotificationUpdateAtMs >= 60_000L) {
            lastNotificationPackage = packageName
            lastNotificationPaused = isPaused
            lastNotificationUpdateAtMs = now
            refreshNotification()
        }
    }

    private fun scheduleCompletionAlarm(triggerAtMs: Long) {
        val pending = PendingIntent.getService(
            this,
            COMPLETION_ALARM_REQ_CODE,
            Intent(this, ActivityTrackerService::class.java).setAction(ACTION_FINISH_AND_REPORT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
        }
    }

    private fun cancelCompletionAlarm() {
        val pending = PendingIntent.getService(
            this,
            COMPLETION_ALARM_REQ_CODE,
            Intent(this, ActivityTrackerService::class.java).setAction(ACTION_FINISH_AND_REPORT),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        runCatching { alarmManager.cancel(pending) }
    }

    private fun stopTracking(status: SessionStatus, reason: String) {
        if (isFinishing) return
        isFinishing = true
        val sid = currentSessionId
        cancelCompletionAlarm()
        tickerJob?.cancel()

        serviceScope.launch {
            if (sid > 0L) {
                runCatching { flushPendingScreenOffDuration(System.currentTimeMillis(), repository.preferences.current()) }
                repository.updateSessionStatus(
                    sessionId = sid,
                    status = status,
                    endedAtMs = System.currentTimeMillis(),
                    stopReason = reason
                )
                repository.syncSessionLogsToStorage(sid)
            }
            TrackerRuntimeState.updateLive {
                it.copy(isServiceRunning = false, isPaused = false, statusMessage = reason)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun finishAndGenerateReport(reason: String) {
        if (isFinishing) return
        isFinishing = true
        val sid = currentSessionId
        cancelCompletionAlarm()
        tickerJob?.cancel()
        TrackerRuntimeState.updateLive {
            it.copy(isServiceRunning = false, isPaused = false, statusMessage = "Generating 24h report…")
        }
        serviceScope.launch {
            if (sid > 0L) {
                runCatching { flushPendingScreenOffDuration(System.currentTimeMillis(), repository.preferences.current()) }
                repository.updateSessionStatus(
                    sessionId = sid,
                    status = SessionStatus.COMPLETED,
                    endedAtMs = System.currentTimeMillis(),
                    stopReason = reason
                )
                val record = repository.generateAndSaveReport(sid, markCompleted = true)
                if (record != null) {
                    val cleanupNote = if (record.report.rawLogsAutoCleaned) {
                        " (raw logs auto-cleaned)"
                    } else {
                        ""
                    }
                    postReportReadyNotification(sid, "${record.report.headlineVerdict}$cleanupNote")
                }
            }
            TrackerRuntimeState.updateLive {
                it.copy(statusMessage = "24h Report ready")
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun refreshNotification() {
        val stateLabel = if (isPaused) "Paused" else "Active"
        val appLabel = TrackerRuntimeState.liveState.value.currentAppLabel
        val text = "$stateLabel · $appLabel · $changeEventsRecorded changes ($deduplicatedChecks dup merged)"
        notificationManager.notify(TRACKING_NOTIFICATION_ID, buildTrackingNotification(text))
    }

    private fun buildTrackingNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleAction = if (isPaused) ACTION_RESUME else ACTION_PAUSE
        val toggleTitle = if (isPaused) "Resume" else "Pause"
        val togglePending = PendingIntent.getService(
            this,
            1,
            Intent(this, ActivityTrackerService::class.java).setAction(toggleAction),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val finishPending = PendingIntent.getService(
            this,
            2,
            Intent(this, ActivityTrackerService::class.java).setAction(ACTION_FINISH_AND_REPORT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val startedAt = if (sessionStartedAtMs > 0L) sessionStartedAtMs else System.currentTimeMillis()
        return NotificationCompat.Builder(this, CHANNEL_TRACKING)
            .setSmallIcon(R.drawable.ic_tracker_notif)
            .setContentTitle("RealityCheck Activity Logger")
            .setContentText(contentText)
            .setWhen(startedAt)
            .setUsesChronometer(!isPaused)
            .setShowWhen(true)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, toggleTitle, togglePending)
            .addAction(0, "Finish & Report", finishPending)
            .build()
    }

    private fun postReportReadyNotification(sessionId: Long, verdict: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_REPORT_SESSION_ID, sessionId)
        }
        val pending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_REPORTS)
            .setSmallIcon(R.drawable.ic_tracker_notif)
            .setContentTitle("Your 24h RealityCheck Report is Ready")
            .setContentText(verdict)
            .setStyle(NotificationCompat.BigTextStyle().bigText(verdict))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        notificationManager.notify(REPORT_NOTIFICATION_ID, notification)
    }

    private fun ensureNotificationChannels() {
        val trackingChannel = NotificationChannel(
            CHANNEL_TRACKING,
            "Active App Logger",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Logs active apps every 5 seconds in lightweight text/JSON format"
        }
        val reportsChannel = NotificationChannel(
            CHANNEL_REPORTS,
            "Activity Reports",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifies you when your 24-hour comparison & Gemini report is ready"
        }
        notificationManager.createNotificationChannel(trackingChannel)
        notificationManager.createNotificationChannel(reportsChannel)
    }

    companion object {
        const val ACTION_START = "com.tracker.realitycheck.ACTION_START"
        const val ACTION_PAUSE = "com.tracker.realitycheck.ACTION_PAUSE"
        const val ACTION_RESUME = "com.tracker.realitycheck.ACTION_RESUME"
        const val ACTION_STOP = "com.tracker.realitycheck.ACTION_STOP"
        const val ACTION_FINISH_AND_REPORT = "com.tracker.realitycheck.ACTION_FINISH_AND_REPORT"

        const val EXTRA_SESSION_ID = "extra_session_id"
        const val EXTRA_TARGET_DURATION_MS = "extra_target_duration_ms"

        const val DEFAULT_TARGET_DURATION_MS = 24L * 60L * 60L * 1000L
        private const val SCREEN_OFF_IDLE_CHECK_MS = 60_000L
        private const val MAX_SINGLE_TICK_GAP_MS = 120_000L
        private const val COMPLETION_ALARM_REQ_CODE = 4199
        private const val TRACKING_NOTIFICATION_ID = 4101
        private const val REPORT_NOTIFICATION_ID = 4102
        private const val CHANNEL_TRACKING = "tracking_channel"
        private const val CHANNEL_REPORTS = "reports_channel"

        fun buildStartIntent(
            context: Context,
            sessionId: Long,
            targetDurationMs: Long
        ): Intent = Intent(context, ActivityTrackerService::class.java).apply {
            action = ACTION_START
            putExtra(EXTRA_SESSION_ID, sessionId)
            putExtra(EXTRA_TARGET_DURATION_MS, targetDurationMs)
        }
    }
}
