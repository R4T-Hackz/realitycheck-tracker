package com.tracker.realitycheck.capture

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.tracker.realitycheck.RealityCheckApp
import com.tracker.realitycheck.data.TrackerRuntimeState
import java.util.concurrent.atomic.AtomicReference

data class AccessibilitySnapshot(
    val packageName: String = "",
    val windowTitle: String = "",
    val snippet: String = "",
    val keywords: List<String> = emptyList(),
    val updatedAtMs: Long = 0L
)

object AccessibilityContextHolder {
    private val latestSnapshot = AtomicReference(AccessibilitySnapshot())

    @Volatile
    var isServiceConnected: Boolean = false
        internal set

    fun update(snapshot: AccessibilitySnapshot) {
        latestSnapshot.set(snapshot)
    }

    fun getRecentForPackage(packageName: String, nowMs: Long, maxAgeMs: Long = 15_000L): AccessibilitySnapshot? {
        val snap = latestSnapshot.get()
        if (snap.packageName != packageName) return null
        if (nowMs - snap.updatedAtMs > maxAgeMs) return null
        return snap
    }

    fun clear() {
        latestSnapshot.set(AccessibilitySnapshot())
    }
}

class ActivityAccessibilityService : AccessibilityService() {

    private var lastSampledAtMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityContextHolder.isServiceConnected = true
        TrackerRuntimeState.notifyDataChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        AccessibilityContextHolder.isServiceConnected = false
        AccessibilityContextHolder.clear()
        TrackerRuntimeState.notifyDataChanged()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty()) return

        val app = applicationContext as? RealityCheckApp
        val settings = app?.preferencesStore?.current()
        if (settings != null && !settings.captureAccessibilityContext) {
            return
        }
        if (settings != null && pkg in settings.excludedPackages) {
            AccessibilityContextHolder.update(
                AccessibilitySnapshot(
                    packageName = pkg,
                    windowTitle = "[Redacted excluded app]",
                    snippet = "",
                    keywords = emptyList(),
                    updatedAtMs = System.currentTimeMillis()
                )
            )
            return
        }

        val now = System.currentTimeMillis()
        val isWindowSwitch = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowSwitch && now - lastSampledAtMs < MIN_CONTENT_SAMPLE_INTERVAL_MS) {
            return
        }
        lastSampledAtMs = now

        val titleFromEvent = event.text?.firstOrNull()?.toString().orEmpty()
        val collectedLines = mutableListOf<String>()
        val root = runCatching { rootInActiveWindow }.getOrNull()
        if (root != null) {
            try {
                collectVisibleText(root, collectedLines, depth = 0)
            } finally {
                recycleNodeIfLegacy(root)
            }
        }

        val cleaned = TextContextCleaner.cleanWindowAndTexts(
            windowTitleRaw = titleFromEvent,
            textLines = collectedLines
        )
        AccessibilityContextHolder.update(
            AccessibilitySnapshot(
                packageName = pkg,
                windowTitle = cleaned.windowTitle,
                snippet = cleaned.snippet,
                keywords = cleaned.keywords,
                updatedAtMs = now
            )
        )
    }

    override fun onInterrupt() {
        // Nothing required
    }

    override fun onDestroy() {
        AccessibilityContextHolder.isServiceConnected = false
        AccessibilityContextHolder.clear()
        TrackerRuntimeState.notifyDataChanged()
        super.onDestroy()
    }

    private fun collectVisibleText(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        depth: Int
    ) {
        if (depth > MAX_TREE_DEPTH || out.size >= MAX_COLLECTED_LINES) return
        if (TextContextCleaner.isSensitivePasswordInput(node.isPassword, node.inputType)) return

        val text = node.text?.toString()?.trim()
        if (!text.isNullOrBlank() && text.length in 3..140) {
            out.add(text)
        } else {
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrBlank() && desc.length in 3..140) {
                out.add(desc)
            }
        }

        val count = node.childCount
        for (i in 0 until count) {
            if (out.size >= MAX_COLLECTED_LINES) break
            val child = node.getChild(i) ?: continue
            try {
                collectVisibleText(child, out, depth + 1)
            } finally {
                recycleNodeIfLegacy(child)
            }
        }
    }

    private fun recycleNodeIfLegacy(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            runCatching { node.recycle() }
        }
    }

    companion object {
        private const val MIN_CONTENT_SAMPLE_INTERVAL_MS = 1_500L
        private const val MAX_TREE_DEPTH = 10
        private const val MAX_COLLECTED_LINES = 24
    }
}
