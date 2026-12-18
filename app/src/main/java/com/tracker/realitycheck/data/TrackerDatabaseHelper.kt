package com.tracker.realitycheck.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tracker.realitycheck.model.ActivityCategory
import com.tracker.realitycheck.model.ActivityLogEntry
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.AppEstimate
import com.tracker.realitycheck.model.ContextSource
import com.tracker.realitycheck.model.SessionAggregateStats
import com.tracker.realitycheck.model.SessionStatus
import com.tracker.realitycheck.model.StoredReportRecord
import com.tracker.realitycheck.model.TrackingSession
import com.tracker.realitycheck.model.UserEstimate

class TrackerDatabaseHelper(context: Context) : SQLiteOpenHelper(
    context,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {
    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type
    private val categoryMapType = object : TypeToken<Map<String, Int>>() {}.type
    private val appEstimateListType = object : TypeToken<List<AppEstimate>>() {}.type

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE sessions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                started_at_ms INTEGER NOT NULL,
                target_duration_ms INTEGER NOT NULL,
                ended_at_ms INTEGER,
                status TEXT NOT NULL,
                stop_reason TEXT,
                blind_estimate_locked INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE activity_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id INTEGER NOT NULL,
                timestamp_ms INTEGER NOT NULL,
                interval_ms INTEGER NOT NULL,
                merged_count INTEGER NOT NULL DEFAULT 1,
                package_name TEXT NOT NULL,
                app_label TEXT NOT NULL,
                category TEXT NOT NULL,
                is_screen_on INTEGER NOT NULL,
                window_title TEXT NOT NULL,
                context_snippet TEXT NOT NULL,
                context_keywords TEXT NOT NULL,
                context_source TEXT NOT NULL,
                context_hash INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX idx_logs_session_time ON activity_logs(session_id, timestamp_ms)"
        )
        db.execSQL(
            """
            CREATE TABLE user_estimates (
                session_id INTEGER PRIMARY KEY,
                category_minutes_json TEXT NOT NULL,
                app_estimates_json TEXT NOT NULL,
                daily_intent_note TEXT NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                locked_before_report INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE reports (
                session_id INTEGER PRIMARY KEY,
                generated_at_ms INTEGER NOT NULL,
                report_gzip BLOB NOT NULL,
                markdown_path TEXT,
                html_path TEXT,
                json_log_path TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS capture_ticks")
        db.execSQL("DROP TABLE IF EXISTS activity_logs")
        db.execSQL("DROP TABLE IF EXISTS reports")
        db.execSQL("DROP TABLE IF EXISTS user_estimates")
        db.execSQL("DROP TABLE IF EXISTS sessions")
        onCreate(db)
    }

    fun createSession(startedAtMs: Long, targetDurationMs: Long): TrackingSession? {
        return runCatching {
            val values = ContentValues().apply {
                put("started_at_ms", startedAtMs)
                put("target_duration_ms", targetDurationMs)
                put("status", SessionStatus.ACTIVE.name)
                put("blind_estimate_locked", 0)
            }
            val id = writableDatabase.insertOrThrow("sessions", null, values)
            TrackingSession(
                id = id,
                startedAtMs = startedAtMs,
                targetDurationMs = targetDurationMs,
                status = SessionStatus.ACTIVE
            )
        }.getOrNull()
    }

    fun getSession(sessionId: Long): TrackingSession? {
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM sessions WHERE id = ? LIMIT 1",
                arrayOf(sessionId.toString())
            ).use { cursor ->
                if (cursor.moveToFirst()) readSession(cursor) else null
            }
        }.getOrNull()
    }

    fun getAllSessions(): List<TrackingSession> {
        return runCatching {
            val result = mutableListOf<TrackingSession>()
            readableDatabase.rawQuery(
                "SELECT * FROM sessions ORDER BY started_at_ms DESC",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result.add(readSession(cursor))
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    fun updateSessionStatus(
        sessionId: Long,
        status: SessionStatus,
        endedAtMs: Long? = null,
        stopReason: String? = null
    ) {
        runCatching {
            val values = ContentValues().apply {
                put("status", status.name)
                if (endedAtMs != null) put("ended_at_ms", endedAtMs)
                if (stopReason != null) put("stop_reason", stopReason)
            }
            writableDatabase.update("sessions", values, "id = ?", arrayOf(sessionId.toString()))
        }
    }

    fun markBlindEstimateLocked(sessionId: Long, locked: Boolean) {
        runCatching {
            val values = ContentValues().apply {
                put("blind_estimate_locked", if (locked) 1 else 0)
            }
            writableDatabase.update("sessions", values, "id = ?", arrayOf(sessionId.toString()))
        }
    }

    fun insertLogEntry(entry: ActivityLogEntry): Long {
        return runCatching {
            val values = ContentValues().apply {
                put("session_id", entry.sessionId)
                put("timestamp_ms", entry.timestampMs)
                put("interval_ms", entry.intervalMs)
                put("merged_count", entry.mergedCount)
                put("package_name", entry.packageName)
                put("app_label", entry.appLabel)
                put("category", entry.category.name)
                put("is_screen_on", if (entry.isScreenOn) 1 else 0)
                put("window_title", entry.windowTitle)
                put("context_snippet", entry.contextSnippet)
                put("context_keywords", gson.toJson(entry.contextKeywords))
                put("context_source", entry.contextSource.name)
                put("context_hash", entry.contextHash)
            }
            writableDatabase.insertOrThrow("activity_logs", null, values)
        }.getOrDefault(-1L)
    }

    fun extendLogDuration(entryId: Long, addIntervalMs: Long, addMergedCount: Int = 1) {
        if (entryId <= 0L) return
        runCatching {
            writableDatabase.execSQL(
                "UPDATE activity_logs SET interval_ms = interval_ms + ?, merged_count = merged_count + ? WHERE id = ?",
                arrayOf(addIntervalMs, addMergedCount, entryId)
            )
        }
    }

    fun updateLogEntryAfterCompaction(entryId: Long, intervalMs: Long, mergedCount: Int) {
        if (entryId <= 0L) return
        runCatching {
            val values = ContentValues().apply {
                put("interval_ms", intervalMs)
                put("merged_count", mergedCount)
            }
            writableDatabase.update("activity_logs", values, "id = ?", arrayOf(entryId.toString()))
        }
    }

    fun deleteLogEntriesByIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        runCatching {
            val db = writableDatabase
            db.beginTransaction()
            try {
                ids.chunked(400).forEach { batch ->
                    val placeholders = batch.joinToString(",") { "?" }
                    val args = batch.map { it.toString() }.toTypedArray()
                    db.delete("activity_logs", "id IN ($placeholders)", args)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun purgeRawLogsForInactiveSessions(targetCompletedSessionId: Long? = null): Int {
        return runCatching {
            val db = writableDatabase
            var deletedRows = 0
            db.beginTransaction()
            try {
                if (targetCompletedSessionId != null) {
                    deletedRows += db.delete(
                        "activity_logs",
                        "session_id = ?",
                        arrayOf(targetCompletedSessionId.toString())
                    )
                }
                deletedRows += db.delete(
                    "activity_logs",
                    "session_id IN (SELECT id FROM sessions WHERE status IN (?, ?))",
                    arrayOf(SessionStatus.COMPLETED.name, SessionStatus.INTERRUPTED.name)
                )
                db.delete(
                    "user_estimates",
                    "session_id != 0 AND session_id IN (SELECT id FROM sessions WHERE status IN (?, ?))",
                    arrayOf(SessionStatus.COMPLETED.name, SessionStatus.INTERRUPTED.name)
                )
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }

            if (deletedRows > 0) {
                runCatching { db.execSQL("VACUUM") }
            }
            deletedRows
        }.getOrDefault(0)
    }

    fun getInactiveSessionIds(): List<Long> {
        return runCatching {
            val ids = mutableListOf<Long>()
            readableDatabase.rawQuery(
                "SELECT id FROM sessions WHERE status IN (?, ?)",
                arrayOf(SessionStatus.COMPLETED.name, SessionStatus.INTERRUPTED.name)
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    ids.add(cursor.getLong(0))
                }
            }
            ids
        }.getOrDefault(emptyList())
    }

    fun getLogsForSession(sessionId: Long): List<ActivityLogEntry> {
        return runCatching {
            val list = mutableListOf<ActivityLogEntry>()
            readableDatabase.rawQuery(
                "SELECT * FROM activity_logs WHERE session_id = ? ORDER BY timestamp_ms ASC",
                arrayOf(sessionId.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(readLogEntry(cursor))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun getRecentLogsForSession(sessionId: Long, limit: Int = 400): List<ActivityLogEntry> {
        return runCatching {
            val list = mutableListOf<ActivityLogEntry>()
            readableDatabase.rawQuery(
                "SELECT * FROM activity_logs WHERE session_id = ? ORDER BY timestamp_ms DESC LIMIT ?",
                arrayOf(sessionId.toString(), limit.toString())
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(readLogEntry(cursor))
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun getSessionAggregateStats(sessionId: Long): SessionAggregateStats {
        return runCatching {
            var totalChecks = 0
            var activeChecks = 0
            var changeEvents = 0
            var dedupChecks = 0

            readableDatabase.rawQuery(
                """
                SELECT
                    COALESCE(SUM(merged_count), 0) AS total_obs,
                    COALESCE(SUM(CASE WHEN is_screen_on = 1 THEN merged_count ELSE 0 END), 0) AS active_obs,
                    COUNT(*) AS change_cnt,
                    COALESCE(SUM(CASE WHEN merged_count > 1 THEN (merged_count - 1) ELSE 0 END), 0) AS dedup_cnt
                FROM activity_logs
                WHERE session_id = ?
                """.trimIndent(),
                arrayOf(sessionId.toString())
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    totalChecks = cursor.getInt(0)
                    activeChecks = cursor.getInt(1)
                    changeEvents = cursor.getInt(2)
                    dedupChecks = cursor.getInt(3)
                }
            }

            val lastEntry = readableDatabase.rawQuery(
                "SELECT * FROM activity_logs WHERE session_id = ? ORDER BY timestamp_ms DESC LIMIT 1",
                arrayOf(sessionId.toString())
            ).use { cursor ->
                if (cursor.moveToFirst()) readLogEntry(cursor) else null
            }

            SessionAggregateStats(
                totalChecks = totalChecks,
                activeScreenChecks = activeChecks,
                changeEvents = changeEvents,
                deduplicatedChecks = dedupChecks,
                lastEntry = lastEntry
            )
        }.getOrDefault(SessionAggregateStats())
    }

    fun saveEstimate(estimate: UserEstimate) {
        runCatching {
            val stringKeyMap = estimate.categoryMinutes.mapKeys { it.key.name }
            val values = ContentValues().apply {
                put("session_id", estimate.sessionId)
                put("category_minutes_json", gson.toJson(stringKeyMap))
                put("app_estimates_json", gson.toJson(estimate.appEstimates))
                put("daily_intent_note", estimate.dailyIntentNote)
                put("updated_at_ms", estimate.updatedAtMs)
                put("locked_before_report", if (estimate.lockedBeforeReport) 1 else 0)
            }
            writableDatabase.insertWithOnConflict(
                "user_estimates",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            if (estimate.lockedBeforeReport) {
                markBlindEstimateLocked(estimate.sessionId, true)
            }
        }
    }

    fun getEstimate(sessionId: Long): UserEstimate? {
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM user_estimates WHERE session_id = ? LIMIT 1",
                arrayOf(sessionId.toString())
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val categoryJson = cursor.getString(cursor.getColumnIndexOrThrow("category_minutes_json"))
                val appJson = cursor.getString(cursor.getColumnIndexOrThrow("app_estimates_json"))
                val rawMap: Map<String, Int> = runCatching {
                    gson.fromJson<Map<String, Int>>(categoryJson, categoryMapType)
                }.getOrNull().orEmpty()
                val catMap = rawMap.entries.associate { (k, v) ->
                    ActivityCategory.fromNameOrDefault(k) to v
                }
                val apps: List<AppEstimate> = runCatching {
                    gson.fromJson<List<AppEstimate>>(appJson, appEstimateListType)
                }.getOrNull().orEmpty()

                UserEstimate(
                    sessionId = cursor.getLong(cursor.getColumnIndexOrThrow("session_id")),
                    categoryMinutes = catMap,
                    appEstimates = apps,
                    dailyIntentNote = cursor.getString(cursor.getColumnIndexOrThrow("daily_intent_note")),
                    updatedAtMs = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at_ms")),
                    lockedBeforeReport = cursor.getInt(cursor.getColumnIndexOrThrow("locked_before_report")) == 1
                )
            }
        }.getOrNull()
    }

    fun saveReport(record: StoredReportRecord): Boolean {
        return runCatching {
            val compressedBlob = StorageCompressor.gzipString(gson.toJson(record.report))
            if (compressedBlob.isEmpty()) return false
            val values = ContentValues().apply {
                put("session_id", record.sessionId)
                put("generated_at_ms", record.generatedAtMs)
                put("report_gzip", compressedBlob)
                put("markdown_path", record.markdownPath)
                put("html_path", record.htmlPath)
                put("json_log_path", record.jsonLogPath)
            }
            val rowId = writableDatabase.insertWithOnConflict(
                "reports",
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE
            )
            rowId >= 0L
        }.getOrDefault(false)
    }

    fun getReport(sessionId: Long): StoredReportRecord? {
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT * FROM reports WHERE session_id = ? LIMIT 1",
                arrayOf(sessionId.toString())
            ).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val blob = cursor.getBlob(cursor.getColumnIndexOrThrow("report_gzip"))
                val json = StorageCompressor.gunzipToString(blob)
                if (json.isBlank()) return@use null
                val report = gson.fromJson(json, ActivityReport::class.java) ?: return@use null

                val mdIdx = cursor.getColumnIndexOrThrow("markdown_path")
                val htmlIdx = cursor.getColumnIndexOrThrow("html_path")
                val logIdx = cursor.getColumnIndexOrThrow("json_log_path")

                StoredReportRecord(
                    sessionId = cursor.getLong(cursor.getColumnIndexOrThrow("session_id")),
                    generatedAtMs = cursor.getLong(cursor.getColumnIndexOrThrow("generated_at_ms")),
                    report = report,
                    markdownPath = if (cursor.isNull(mdIdx)) null else cursor.getString(mdIdx),
                    htmlPath = if (cursor.isNull(htmlIdx)) null else cursor.getString(htmlIdx),
                    jsonLogPath = if (cursor.isNull(logIdx)) null else cursor.getString(logIdx)
                )
            }
        }.getOrNull()
    }

    private fun readSession(cursor: Cursor): TrackingSession {
        val endedIdx = cursor.getColumnIndexOrThrow("ended_at_ms")
        val reasonIdx = cursor.getColumnIndexOrThrow("stop_reason")
        return TrackingSession(
            id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
            startedAtMs = cursor.getLong(cursor.getColumnIndexOrThrow("started_at_ms")),
            targetDurationMs = cursor.getLong(cursor.getColumnIndexOrThrow("target_duration_ms")),
            endedAtMs = if (cursor.isNull(endedIdx)) null else cursor.getLong(endedIdx),
            status = SessionStatus.fromNameOrDefault(cursor.getString(cursor.getColumnIndexOrThrow("status"))),
            stopReason = if (cursor.isNull(reasonIdx)) null else cursor.getString(reasonIdx),
            blindEstimateLocked = cursor.getInt(cursor.getColumnIndexOrThrow("blind_estimate_locked")) == 1
        )
    }

    private fun readLogEntry(cursor: Cursor): ActivityLogEntry {
        val keywordsJson = cursor.getString(cursor.getColumnIndexOrThrow("context_keywords"))
        val keywords: List<String> = runCatching {
            gson.fromJson<List<String>>(keywordsJson, stringListType)
        }.getOrNull().orEmpty()
        return ActivityLogEntry(
            id = cursor.getLong(cursor.getColumnIndexOrThrow("id")),
            sessionId = cursor.getLong(cursor.getColumnIndexOrThrow("session_id")),
            timestampMs = cursor.getLong(cursor.getColumnIndexOrThrow("timestamp_ms")),
            intervalMs = cursor.getLong(cursor.getColumnIndexOrThrow("interval_ms")),
            mergedCount = cursor.getInt(cursor.getColumnIndexOrThrow("merged_count")),
            packageName = cursor.getString(cursor.getColumnIndexOrThrow("package_name")),
            appLabel = cursor.getString(cursor.getColumnIndexOrThrow("app_label")),
            category = ActivityCategory.fromNameOrDefault(cursor.getString(cursor.getColumnIndexOrThrow("category"))),
            isScreenOn = cursor.getInt(cursor.getColumnIndexOrThrow("is_screen_on")) == 1,
            windowTitle = cursor.getString(cursor.getColumnIndexOrThrow("window_title")),
            contextSnippet = cursor.getString(cursor.getColumnIndexOrThrow("context_snippet")),
            contextKeywords = keywords,
            contextSource = ContextSource.fromNameOrDefault(
                cursor.getString(cursor.getColumnIndexOrThrow("context_source"))
            ),
            contextHash = cursor.getLong(cursor.getColumnIndexOrThrow("context_hash"))
        )
    }

    companion object {
        private const val DATABASE_NAME = "realitycheck_logs.db"
        private const val DATABASE_VERSION = 3
    }
}
