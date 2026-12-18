package com.tracker.realitycheck.report

import com.google.gson.GsonBuilder
import com.tracker.realitycheck.model.ActivityReport
import com.tracker.realitycheck.model.Formatters
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

object ReportExporter {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun toJson(report: ActivityReport): String = gson.toJson(report)

    fun toMarkdown(report: ActivityReport): String {
        val dtFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val sb = StringBuilder()
        sb.appendLine("# RealityCheck 24-Hour Activity & Productivity Report")
        sb.appendLine()
        sb.appendLine("- **Window:** ${dtFmt.format(Date(report.windowStartMs))} → ${dtFmt.format(Date(report.windowEndMs))}")
        sb.appendLine("- **Verdict:** ${report.headlineVerdict}")
        sb.appendLine("- **Estimate Accuracy Score:** ${report.estimateAccuracyScore}%")
        sb.appendLine("- **Tracked Active Screen Time:** ${Formatters.formatDurationMinutes(report.totalActiveScreenMinutes)}")
        sb.appendLine("- **Estimated Screen Time:** ${Formatters.formatDurationMinutes(report.totalEstimatedScreenMinutes)}")
        sb.appendLine("- **Net Gap (Actual - Estimate):** ${Formatters.formatSignedMinutes(report.netEstimateDeltaMinutes)}")
        sb.appendLine("- **Screen Off Time:** ${Formatters.formatDurationMinutes(report.totalScreenOffMinutes)}")
        sb.appendLine("- **Lightweight Text/JSON Logs:** ${report.totalChecksPerformed} 5s checks → ${report.recordedChangeEvents} change events (${report.deduplicatedChecksSkipped} duplicates merged) · ${Formatters.formatBytes(report.compressedLogBytes)} GZIP (from ${Formatters.formatBytes(report.rawJsonLogBytes)} JSONL)")
        sb.appendLine("- **Shared Folder:** ${report.sharedFolderLabel}")
        sb.appendLine("- **Focus:** ${report.contextSwitches} app switches · longest streak ${Formatters.formatDurationMinutes(report.longestFocusMinutes)} (${report.longestFocusApp})")
        report.deviceWellbeing?.takeIf { it.hasUsagePermission }?.let { wb ->
            val notifText = if (wb.notificationAccessGranted) " · ${wb.totalNotifications} notifications" else ""
            sb.appendLine(
                "- **Device Wellbeing (OS Events):** ${Formatters.formatDurationMinutes(wb.totalScreenTimeMs / 60_000.0)} screen time · ${wb.phoneUnlocks} unlocks · ${wb.totalAppLaunches} launches · ${wb.screenOnCount}/${wb.screenOffCount} screen on/off$notifText"
            )
        }
        if (report.dailyIntentNote.isNotBlank()) {
            sb.appendLine("- **Self-Reported Day Note:** ${report.dailyIntentNote}")
        }
        sb.appendLine()

        if (!report.aiNarrative.isNullOrBlank()) {
            sb.appendLine("## Gemini Daily Productivity Improvement Report (What You Should Have Done Instead)")
            sb.appendLine(report.aiNarrative)
            sb.appendLine()
        }

        sb.appendLine("## Key Insights")
        report.actionableInsights.forEach { insight ->
            sb.appendLine("- $insight")
        }
        sb.appendLine()

        sb.appendLine("## What I Did vs. My Estimate (By Category)")
        sb.appendLine("| Category | Estimated | Actual | Gap (Actual - Est) |")
        sb.appendLine("|---|---:|---:|---:|")
        report.categoryComparisons.forEach { c ->
            sb.appendLine(
                "| ${c.category.displayName} | ${Formatters.formatDurationMinutes(c.estimatedMinutes)} | " +
                    "${Formatters.formatDurationMinutes(c.actualMinutes)} | ${Formatters.formatSignedMinutes(c.deltaMinutes)} |"
            )
        }
        sb.appendLine()

        sb.appendLine("## Top Apps Used")
        sb.appendLine("| App | Category | Actual | Estimated | Switches | Context Topics |")
        sb.appendLine("|---|---|---:|---:|---:|---|")
        report.appBreakdowns.take(20).forEach { app ->
            val estStr = app.estimatedMinutes?.let { Formatters.formatDurationMinutes(it) } ?: "—"
            val kw = if (app.topKeywords.isEmpty()) "—" else app.topKeywords.joinToString(", ")
            sb.appendLine(
                "| ${app.appLabel} | ${app.category.shortLabel} | " +
                    "${Formatters.formatDurationMinutes(app.actualMinutes)} | $estStr | ${app.switchCount} | $kw |"
            )
        }
        sb.appendLine()

        sb.appendLine("## Hourly Activity Timeline")
        report.hourlySummaries.forEach { h ->
            sb.appendLine("- **${h.hourLabel}**: ${h.narrative}")
        }

        return sb.toString()
    }

    fun toHtml(report: ActivityReport): String {
        val dtFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val maxCatMinutes = report.categoryComparisons
            .maxOfOrNull { max(it.actualMinutes, it.estimatedMinutes) }
            ?.coerceAtLeast(1.0) ?: 1.0

        val categoryRows = report.categoryComparisons.joinToString("\n") { c ->
            val estPct = ((c.estimatedMinutes / maxCatMinutes) * 100.0).coerceIn(0.0, 100.0)
            val actPct = ((c.actualMinutes / maxCatMinutes) * 100.0).coerceIn(0.0, 100.0)
            val deltaClass = when {
                c.deltaMinutes > 10.0 -> "delta-up"
                c.deltaMinutes < -10.0 -> "delta-down"
                else -> "delta-flat"
            }
            """
            <div class="cat-row">
              <div class="cat-head">
                <span class="cat-name">${escapeHtml(c.category.displayName)}</span>
                <span class="cat-nums">Est ${Formatters.formatDurationMinutes(c.estimatedMinutes)} · Act ${Formatters.formatDurationMinutes(c.actualMinutes)} · <strong class="$deltaClass">${Formatters.formatSignedMinutes(c.deltaMinutes)}</strong></span>
              </div>
              <div class="bar-wrap">
                <div class="bar est" style="width:${String.format(Locale.US, "%.1f", estPct)}%"></div>
                <div class="bar act" style="width:${String.format(Locale.US, "%.1f", actPct)}%"></div>
              </div>
            </div>
            """.trimIndent()
        }

        val appRows = report.appBreakdowns.take(20).joinToString("\n") { app ->
            val estStr = app.estimatedMinutes?.let { Formatters.formatDurationMinutes(it) } ?: "—"
            val kw = if (app.topKeywords.isEmpty()) "—" else app.topKeywords.joinToString(", ")
            """
            <tr>
              <td><strong>${escapeHtml(app.appLabel)}</strong><div class="sub">${escapeHtml(app.packageName)}</div></td>
              <td>${escapeHtml(app.category.shortLabel)}</td>
              <td>${Formatters.formatDurationMinutes(app.actualMinutes)}</td>
              <td>$estStr</td>
              <td>${app.switchCount}</td>
              <td>${escapeHtml(kw)}</td>
            </tr>
            """.trimIndent()
        }

        val hourlyRows = report.hourlySummaries.joinToString("\n") { h ->
            "<li><strong>${escapeHtml(h.hourLabel)}</strong> — ${escapeHtml(h.narrative)}</li>"
        }

        val insightsHtml = report.actionableInsights.joinToString("\n") {
            "<li>${escapeHtml(it)}</li>"
        }

        val aiBlock = if (!report.aiNarrative.isNullOrBlank()) {
            """
            <section class="card">
              <h2>Gemini 24-Hour Productivity Improvement Report</h2>
              <div class="ai-text">${escapeHtml(report.aiNarrative).replace("\n", "<br/>")}</div>
            </section>
            """.trimIndent()
        } else ""

        val intentNoteBlock = if (report.dailyIntentNote.isNotBlank()) {
            "<p class=\"note\"><strong>Your Note:</strong> ${escapeHtml(report.dailyIntentNote)}</p>"
        } else ""

        val wellbeingKpis = report.deviceWellbeing?.takeIf { it.hasUsagePermission }?.let { wb ->
            val notifKpi = if (wb.notificationAccessGranted) {
                """<div class="kpi"><div class="kpi-label">Notifications</div><div class="kpi-val">${wb.totalNotifications}</div></div>"""
            } else {
                ""
            }
            """
            <div class="kpi"><div class="kpi-label">OS Screen Time</div><div class="kpi-val">${Formatters.formatDurationMinutes(wb.totalScreenTimeMs / 60_000.0)}</div></div>
            <div class="kpi"><div class="kpi-label">Phone Unlocks</div><div class="kpi-val">${wb.phoneUnlocks}</div></div>
            <div class="kpi"><div class="kpi-label">App Launches</div><div class="kpi-val">${wb.totalAppLaunches}</div></div>
            $notifKpi
            """.trimIndent()
        } ?: ""

        return """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>RealityCheck Report — Session ${report.sessionId}</title>
          <style>
            body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #0f172a; color: #e2e8f0; margin: 0; padding: 20px; line-height: 1.5; }
            .container { max-width: 920px; margin: 0 auto; }
            .card { background: #1e293b; border: 1px solid #334155; border-radius: 14px; padding: 18px 20px; margin-bottom: 16px; }
            h1 { margin: 0 0 6px 0; font-size: 1.5rem; color: #f8fafc; }
            h2 { margin: 0 0 12px 0; font-size: 1.1rem; color: #38bdf8; }
            .meta { color: #94a3b8; font-size: 0.9rem; }
            .kpis { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; margin-top: 14px; }
            .kpi { background: #0f172a; border-radius: 10px; padding: 12px; border: 1px solid #334155; }
            .kpi-label { font-size: 0.78rem; color: #94a3b8; text-transform: uppercase; letter-spacing: .04em; }
            .kpi-val { font-size: 1.2rem; font-weight: 700; color: #f8fafc; margin-top: 4px; }
            .cat-row { margin-bottom: 12px; }
            .cat-head { display: flex; justify-content: space-between; font-size: 0.9rem; margin-bottom: 4px; gap: 8px; flex-wrap: wrap; }
            .bar-wrap { background: #0f172a; border-radius: 6px; padding: 4px; }
            .bar { height: 8px; border-radius: 4px; margin: 3px 0; }
            .bar.est { background: #64748b; }
            .bar.act { background: #38bdf8; }
            .legend { font-size: 0.82rem; color: #94a3b8; margin-bottom: 12px; }
            .dot { display: inline-block; width: 10px; height: 10px; border-radius: 3px; margin-right: 5px; }
            .delta-up { color: #fb7185; }
            .delta-down { color: #34d399; }
            .delta-flat { color: #94a3b8; }
            table { width: 100%; border-collapse: collapse; font-size: 0.88rem; }
            th, td { text-align: left; padding: 8px 6px; border-bottom: 1px solid #334155; vertical-align: top; }
            th { color: #94a3b8; font-weight: 600; }
            .sub { color: #64748b; font-size: 0.75rem; }
            ul { margin: 0; padding-left: 18px; }
            li { margin-bottom: 6px; }
            .note { background: #0f172a; padding: 10px 12px; border-left: 3px solid #38bdf8; border-radius: 6px; }
            .ai-text { font-size: 0.95rem; color: #e2e8f0; }
          </style>
        </head>
        <body>
          <div class="container">
            <section class="card">
              <h1>RealityCheck 24h Activity Report</h1>
              <div class="meta">${escapeHtml(dtFmt.format(Date(report.windowStartMs)))} → ${escapeHtml(dtFmt.format(Date(report.windowEndMs)))} · ${escapeHtml(report.sharedFolderLabel)}</div>
              <p>${escapeHtml(report.headlineVerdict)}</p>
              $intentNoteBlock
              <div class="kpis">
                <div class="kpi"><div class="kpi-label">Actual Screen Time</div><div class="kpi-val">${Formatters.formatDurationMinutes(report.totalActiveScreenMinutes)}</div></div>
                <div class="kpi"><div class="kpi-label">Your Estimate</div><div class="kpi-val">${Formatters.formatDurationMinutes(report.totalEstimatedScreenMinutes)}</div></div>
                <div class="kpi"><div class="kpi-label">Alignment Score</div><div class="kpi-val">${report.estimateAccuracyScore}%</div></div>
                <div class="kpi"><div class="kpi-label">Change Events</div><div class="kpi-val">${report.recordedChangeEvents} (${report.deduplicatedChecksSkipped} dup)</div></div>
                <div class="kpi"><div class="kpi-label">GZIP Log Size</div><div class="kpi-val">${Formatters.formatBytes(report.compressedLogBytes)}</div></div>
                $wellbeingKpis
              </div>
            </section>

            $aiBlock

            <section class="card">
              <h2>Key Insights</h2>
              <ul>$insightsHtml</ul>
            </section>

            <section class="card">
              <h2>Estimated vs. Actual by Category</h2>
              <div class="legend"><span class="dot" style="background:#64748b"></span>Estimated &nbsp;&nbsp; <span class="dot" style="background:#38bdf8"></span>Actual</div>
              $categoryRows
            </section>

            <section class="card">
              <h2>Top Apps &amp; Context Topics</h2>
              <table>
                <thead><tr><th>App</th><th>Category</th><th>Actual</th><th>Est</th><th>Switches</th><th>Context Keywords</th></tr></thead>
                <tbody>$appRows</tbody>
              </table>
            </section>

            <section class="card">
              <h2>Hourly Timeline</h2>
              <ul>$hourlyRows</ul>
            </section>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    internal fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }
}
