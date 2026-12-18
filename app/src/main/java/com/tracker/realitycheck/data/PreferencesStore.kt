package com.tracker.realitycheck.data

import android.content.Context
import com.google.gson.Gson
import com.tracker.realitycheck.model.CleanupSummary
import com.tracker.realitycheck.model.TrackerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PreferencesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<TrackerSettings> = _settings.asStateFlow()

    private val _lastCleanup = MutableStateFlow(loadCleanupSummary())
    val lastCleanup: StateFlow<CleanupSummary?> = _lastCleanup.asStateFlow()

    private val _nextCleanupAtMs = MutableStateFlow(prefs.getLong(KEY_NEXT_CLEANUP_AT, 0L))
    val nextCleanupAtMs: StateFlow<Long> = _nextCleanupAtMs.asStateFlow()

    fun current(): TrackerSettings = _settings.value

    fun update(transform: (TrackerSettings) -> TrackerSettings) {
        val updated = transform(_settings.value).let { raw ->
            raw.copy(
                intervalSeconds = raw.intervalSeconds.coerceIn(2, 60),
                targetHours = raw.targetHours.coerceIn(1, 72),
                geminiModel = raw.geminiModel.trim().ifBlank { "gemini-2.5-flash" },
                geminiApiKey = raw.geminiApiKey.trim()
            )
        }
        prefs.edit().putString(KEY_SETTINGS_JSON, gson.toJson(updated)).apply()
        _settings.value = updated
    }

    fun recordCleanup(summary: CleanupSummary, nextScheduledAtMs: Long) {
        prefs.edit()
            .putString(KEY_LAST_CLEANUP_JSON, gson.toJson(summary))
            .putLong(KEY_NEXT_CLEANUP_AT, nextScheduledAtMs)
            .apply()
        _lastCleanup.value = summary
        _nextCleanupAtMs.value = nextScheduledAtMs
    }

    fun setNextCleanupAtMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_NEXT_CLEANUP_AT, timestampMs).apply()
        _nextCleanupAtMs.value = timestampMs
    }

    private fun loadSettings(): TrackerSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null) ?: return TrackerSettings()
        return runCatching {
            gson.fromJson(raw, TrackerSettings::class.java) ?: TrackerSettings()
        }.getOrDefault(TrackerSettings())
    }

    private fun loadCleanupSummary(): CleanupSummary? {
        val raw = prefs.getString(KEY_LAST_CLEANUP_JSON, null) ?: return null
        return runCatching {
            gson.fromJson(raw, CleanupSummary::class.java)
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "realitycheck_prefs"
        private const val KEY_SETTINGS_JSON = "tracker_settings_v2"
        private const val KEY_LAST_CLEANUP_JSON = "last_cleanup_summary_v1"
        private const val KEY_NEXT_CLEANUP_AT = "next_cleanup_at_ms"
    }
}
