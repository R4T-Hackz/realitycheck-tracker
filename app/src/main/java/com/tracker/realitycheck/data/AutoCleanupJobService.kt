package com.tracker.realitycheck.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.tracker.realitycheck.RealityCheckApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

object AutoCleanupScheduler {
    private const val CLEANUP_JOB_ID = 4201
    const val CLEANUP_INTERVAL_MS = 24L * 60L * 60L * 1000L

    fun syncSchedule(context: Context, enabled: Boolean, preferencesStore: PreferencesStore) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (!enabled) {
            runCatching { scheduler.cancel(CLEANUP_JOB_ID) }
            preferencesStore.setNextCleanupAtMs(0L)
            return
        }

        val alreadyPending = runCatching {
            scheduler.allPendingJobs.any { it.id == CLEANUP_JOB_ID }
        }.getOrDefault(false)

        if (!alreadyPending) {
            runCatching {
                val component = ComponentName(context, AutoCleanupJobService::class.java)
                val jobInfo = JobInfo.Builder(CLEANUP_JOB_ID, component)
                    .setPeriodic(CLEANUP_INTERVAL_MS)
                    .setPersisted(true)
                    .setRequiresBatteryNotLow(false)
                    .build()
                scheduler.schedule(jobInfo)
            }
        }

        if (preferencesStore.nextCleanupAtMs.value <= System.currentTimeMillis()) {
            preferencesStore.setNextCleanupAtMs(System.currentTimeMillis() + CLEANUP_INTERVAL_MS)
        }
    }
}

class AutoCleanupJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var cleanupJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = application as? RealityCheckApp ?: return false
        cleanupJob?.cancel()
        cleanupJob = serviceScope.launch {
            runCatching {
                app.repository.performAutoCleanup()
            }
            if (params != null) {
                runCatching { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        cleanupJob?.cancel()
        return true
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
