package com.tracker.realitycheck.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.tracker.realitycheck.data.TrackerRuntimeState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object NotificationCounterHolder {
    @Volatile
    var isConnected: Boolean = false
        internal set
}

/**
 * Privacy-first daily notification volume store.
 * Stores strictly packageName -> integer count keyed by local calendar day;
 * never reads or stores notification titles, message bodies, extras, or sender identities.
 */
class NotificationCounterStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()
    private val countMapType = object : TypeToken<Map<String, Int>>() {}.type

    fun recordNotification(packageName: String, nowMs: Long = System.currentTimeMillis()) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        synchronized(lock) {
            val todayKey = dayKey(nowMs)
            val current = readMapForKeyLocked(todayKey).toMutableMap()
            current[cleanPkg] = (current[cleanPkg] ?: 0) + 1
            writeAndPruneLocked(todayKey, current)
        }
    }

    fun getTodayCounts(nowMs: Long = System.currentTimeMillis()): Map<String, Int> {
        synchronized(lock) {
            return readMapForKeyLocked(dayKey(nowMs))
        }
    }

    fun pruneStaleDays(nowMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val todayKey = dayKey(nowMs)
            val staleKeys = prefs.all.keys.filter { it != todayKey }
            if (staleKeys.isNotEmpty()) {
                val editor = prefs.edit()
                staleKeys.forEach { editor.remove(it) }
                editor.apply()
            }
        }
    }

    private fun readMapForKeyLocked(key: String): Map<String, Int> {
        val raw = prefs.getString(key, null) ?: return emptyMap()
        return runCatching {
            val parsed: Map<String, Int>? = gson.fromJson(raw, countMapType)
            parsed?.filterKeys { it.isNotBlank() }?.filterValues { it > 0 } ?: emptyMap()
        }.getOrDefault(emptyMap())
    }

    private fun writeAndPruneLocked(todayKey: String, map: Map<String, Int>) {
        val editor = prefs.edit()
        prefs.all.keys.filter { it != todayKey }.forEach { editor.remove(it) }
        editor.putString(todayKey, gson.toJson(map))
        editor.apply()
    }

    private fun dayKey(nowMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return "notif_counts_${fmt.format(Date(nowMs))}"
    }

    companion object {
        private const val PREFS_NAME = "realitycheck_notif_counts"
        private val lock = Any()
    }
}

class ActivityNotificationListenerService : NotificationListenerService() {

    private val counterStore by lazy { NotificationCounterStore(applicationContext) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationCounterHolder.isConnected = true
        TrackerRuntimeState.notifyDataChanged()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        NotificationCounterHolder.isConnected = false
        TrackerRuntimeState.notifyDataChanged()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        runCatching {
            // Privacy guardrail: only inspect packageName, ongoing flag, and group-summary bit.
            val pkg = item.packageName?.trim().orEmpty()
            if (pkg.isEmpty() || pkg == packageName) return
            if (item.isOngoing) return
            val flags = item.notification?.flags ?: 0
            if ((flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

            counterStore.recordNotification(pkg, item.postTime.takeIf { it > 0L } ?: System.currentTimeMillis())
            TrackerRuntimeState.notifyDataChanged()
        }
    }

    override fun onDestroy() {
        NotificationCounterHolder.isConnected = false
        super.onDestroy()
    }

    companion object {
        fun hasPermission(context: Context): Boolean {
            if (NotificationCounterHolder.isConnected) return true
            return runCatching {
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ) ?: return false
                val component = ComponentName(context, ActivityNotificationListenerService::class.java)
                val full = component.flattenToString()
                val shortName = component.flattenToShortString()
                enabled.split(':').any { entry ->
                    entry.equals(full, ignoreCase = true) || entry.equals(shortName, ignoreCase = true)
                }
            }.getOrDefault(false)
        }
    }
}
