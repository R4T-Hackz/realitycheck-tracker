# Changelog

All notable changes to **RealityCheck Tracker** (`com.tracker.realitycheck`) are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.0] - 2026-12-18

_Initial release of RealityCheck Tracker on GitHub._

### Added
- **Minimalist Material Design 3 UI (`DashboardScreen`, `Theme.kt`, `MainActivity`)**
  - Charcoal Dark (`#121212`) and Calm Light (`#FAFAFA`) themes with `Standard`, `Medium`, and `High` contrast levels, edge-to-edge system bar handling, and tabular figures (`tnum`) for live timers and KPIs.
  - Ultra-minimal Home canvas with a left-aligned `RealityCheck` header, top-right **Smart Status Dot** (`48dp` target), generous negative space, lower-center **`TrackerOrbHero`** (`OFF`, breathing cyan-emerald/teal `ON`, soft amber `PAUSED`), concentric razor-thin **24-hour progress aura ring**, and translucent `"So Far Today"` pill.
  - `ModalBottomSheet` secondary flows for **Permissions & Ambient Setup** (`PermissionReadinessCard`), **`"So Far Today"`** live telemetry & session controls, and **Stop Active Session?** confirmation.
- **Zero-Screenshot Activity Logging (`ActivityTrackerService`, `UsageStatsTracker`, `ActivityAccessibilityService`)**
  - `specialUse` Foreground Service capturing active app metadata every 5 seconds via `UsageStatsManager` with Doze-friendly screen-off batching, `AlarmManager.setAndAllowWhileIdle` 24-hour completion timer, and change-only SQLite row merging.
  - Optional `ActivityAccessibilityService` extracting concise local window titles and non-password context keywords while automatically redacting password inputs and user-specified **Privacy Excluded Apps**.
- **Digital Wellbeing Telemetry & Optional Notification Counter**
  - `DeviceUsageEventAggregator` computing daily & session-window screen time, per-app usage, launch counts (filtering intra-app activity hops), `KEYGUARD_HIDDEN` phone unlocks, and `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` counts.
  - Optional privacy-first `ActivityNotificationListenerService` (`NotificationCounterStore`) counting daily notification volume per `packageName` only—never reading notification titles or message text.
  - Integrated Wellbeing metrics into `"So Far Today"`, **24h Report** KPIs, Markdown/HTML exports, and Gemini prompts.
- **Self-Estimate Comparison, Gemini AI Reports & Storage Management**
  - **My Estimate** screen with category/app estimates and Blind Estimate Gate.
  - `ReportGenerator` and `ReportExporter` outputting Markdown, responsive HTML dashboards, JSON, and compressed ZIP bundles synced to `Documents/RealityCheck/` via Android `MediaStore`.
  - `GeminiReportAnalyzer` (BYOK Gemini API integration) with resilience for missing/invalid keys, offline state, HTTP `429` rate limits, slow timeouts, and malformed responses.
  - Atomic 24-hour auto-cleanup (`TrackerRepository.performAutoCleanup`, `CleanupFileUtils`, and periodic `AutoCleanupJobService` via `JobScheduler`) preserving saved reports while purging raw SQLite logs (`VACUUM`), temporary files, stale daily counters, and intermediate raw exports.
- **Automated Tests & GitHub Release Scaffolding**
  - 26 JVM unit tests across 6 suites (`DeviceWellbeingAggregatorTest`, `ReportGeneratorTest`, `ReportExporterTest`, `StorageCompressorAndGeminiTest`, `TextContextAndClassifierTest`, `AutoCleanupAndRetentionTest`) and instrumentation tests (`RealityCheckUiComposeTest`, `DatabaseAndCleanupInstrumentationTest`).
  - GitHub Actions CI & Release workflows, issue/PR templates, `PRIVACY.md`, `SECURITY.md`, `CONTRIBUTING.md`, `.gitignore`, `.gitattributes`, and MIT `LICENSE`.

### Fixed & Hardened
- Added null-safety and `runCatching` guards across SQLite CRUD, GZIP/ZIP compression, `JobScheduler`, `FileProvider`, and `UsageStatsManager` system queries.
- Handled mid-session revocation of `PACKAGE_USAGE_STATS` cleanly by transitioning active tracking sessions to `PAUSED` without throwing `SecurityException`.
- Guarded `ACTIVITY_RESUMED` / `ACTIVITY_PAUSED` (`API 29+`), `KEYGUARD_HIDDEN` / `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` (`API 28+`), and replaced `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` fallback for clean `lintDebug` (`0` errors).
