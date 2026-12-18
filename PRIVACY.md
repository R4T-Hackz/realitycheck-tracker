# Privacy Policy & Data Handling

**RealityCheck Tracker** is built around **offline-first local privacy** and **zero screenshots**.

## 1. Zero Screenshots or Screen Recording
RealityCheck Tracker does **not** use Android's `MediaProjection` API and never captures screenshots, images, or video of your screen. All activity records are lightweight JSON/text summaries stored on your device.

## 2. How Each Android Permission Is Used

### Usage Access (`PACKAGE_USAGE_STATS` — Required)
- Used by `UsageStatsTracker` inside `ActivityTrackerService` to query foreground app transitions (`UsageEvents`) at the configured interval (default: 5 seconds).
- Also used to compute Digital Wellbeing metrics (total screen time, per-app duration, app launch counts, phone unlocks, and screen wake/sleep counts).
- All data remains in your private app database unless you explicitly enable export sync to your device's `Documents/RealityCheck/` folder or submit a summary to the Gemini API.

### Accessibility Context (`BIND_ACCESSIBILITY_SERVICE` — Optional)
- Used **only** when explicitly enabled by the user to extract concise window titles and topic keywords from non-password views.
- Password fields (`TextContextCleaner.isSensitivePasswordInput`) and any package added to your **Privacy Excluded Apps** list are automatically blocked and replaced with `[Redacted excluded app]` before any text reaches storage.
- Accessibility context is optional; UsageStats tracking works completely without it.

### Notification Counter (`BIND_NOTIFICATION_LISTENER_SERVICE` — Optional)
- Used **only** when explicitly enabled by the user (`ActivityNotificationListenerService`).
- Reads strictly the originating `packageName` and integer flags (`isOngoing`, `FLAG_GROUP_SUMMARY`) to increment an integer counter per package per day.
- **Notification titles, message bodies, notification extras, contact names, and tickers are never accessed or stored.**

### Notifications (`POST_NOTIFICATIONS` — Android 13+)
- Used exclusively to display the ongoing foreground tracking chronometer notification and 24-hour report completion alerts.

### Network Access (`INTERNET` — Optional, User-Initiated Gemini Analysis Only)
- RealityCheck Tracker sends **zero** analytics, crash telemetry, or background network requests.
- Network requests occur **only** when you enter your own Google Gemini API key in Settings (or the Report tab) and trigger report analysis via `GeminiReportAnalyzer`. Only the text summary of your session/report is sent directly to Google's `generativelanguage.googleapis.com` endpoint.

## 3. Local Storage, Sync & 24-Hour Auto-Cleanup
- Reports are stored compressed in local SQLite (`realitycheck_logs.db`) and optionally mirrored to your user-owned `Documents/RealityCheck/` folder via Android `MediaStore`.
- Backups and cloud transfers are disabled (`android:allowBackup="false"`, `data_extraction_rules.xml`, `backup_rules.xml`).
- When **24h Auto-Cleanup** is active, raw log rows (`VACUUM`), temporary cache files, stale daily counters, and intermediate raw files are automatically deleted once your daily report has been verified saved.
