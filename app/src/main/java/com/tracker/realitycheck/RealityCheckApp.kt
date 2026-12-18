package com.tracker.realitycheck

import android.app.Application
import com.tracker.realitycheck.data.AutoCleanupScheduler
import com.tracker.realitycheck.data.PreferencesStore
import com.tracker.realitycheck.data.TrackerDatabaseHelper
import com.tracker.realitycheck.data.TrackerRepository

class RealityCheckApp : Application() {
    lateinit var preferencesStore: PreferencesStore
        private set

    lateinit var databaseHelper: TrackerDatabaseHelper
        private set

    lateinit var repository: TrackerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesStore = PreferencesStore(this)
        databaseHelper = TrackerDatabaseHelper(this)
        repository = TrackerRepository(
            context = this,
            db = databaseHelper,
            preferences = preferencesStore
        )
        AutoCleanupScheduler.syncSchedule(
            context = this,
            enabled = preferencesStore.current().autoCleanupTimerEnabled,
            preferencesStore = preferencesStore
        )
    }
}
