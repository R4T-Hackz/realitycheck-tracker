# RealityCheck Tracker

**A privacy-first Android screen time tracker and Digital Wellbeing alternative built as an open-source Kotlin Jetpack Compose app.**

[![Android Min SDK](https://img.shields.io/badge/Min%20SDK-26%20(Android%208.0)-3DDC84?style=flat-square)](app/build.gradle.kts)
[![Target SDK](https://img.shields.io/badge/Target%20SDK-35%20(Android%2015)-3DDC84?style=flat-square)](app/build.gradle.kts)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-7F52FF?style=flat-square)](build.gradle.kts)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square)](app/build.gradle.kts)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg?style=flat-square)](LICENSE)

<p align="center">
  <img src="assets/banner.png" alt="RealityCheck Tracker Hero Banner" width="100%" />
</p>

RealityCheck is a **quantified self Android app** and calm **phone addiction tracker** built with Material 3, offline-only SQLite storage (`allowBackup="false"`), and **zero screenshots tracking**. Powered by **5-second app usage tracking** via Android's `UsageStatsManager`, this lightweight **app usage tracker** deduplicates unchanged checks into JSON/text logs, compares **screen time perception vs reality** against your self-reported estimates, lets you **export usage data GZIP**-compressed (`json.gz`) alongside Markdown/HTML/JSONL/ZIP bundles, and optionally analyzes your 24-hour text summary using your own **Gemini API key**.

---

## Download APK

**[Download Latest APK from GitHub Releases](https://github.com/R4T-Hackz/realitycheck-tracker/releases/latest)**

1. **Download APK:** Grab the latest `.apk` from [Releases](https://github.com/R4T-Hackz/realitycheck-tracker/releases/latest).
2. **Allow Unknown Sources:** If prompted, enable **Allow from this source** (*Install unknown apps*) for your browser or Files app *(and see the detailed Play Protect steps below if Play Store blocks external APKs)*.
3. **Install & Grant Usage Access:** Open **RealityCheck Tracker**, tap the top-right status dot, and grant **Usage Access** to begin 5-second tracking.

---

## Screenshots

<table align="center">
  <thead>
    <tr>
      <th align="center" width="20%">Home Dashboard<br/><sub>TrackerOrbHero &amp; 24h Aura</sub></th>
      <th align="center" width="20%">My Estimate<br/><sub>Perception vs. Reality</sub></th>
      <th align="center" width="20%">24h Report<br/><sub>Alignment &amp; Gemini AI</sub></th>
      <th align="center" width="20%">Activity Logs<br/><sub>5s Deduplicated Logs</sub></th>
      <th align="center" width="20%">Settings &amp; Privacy<br/><sub>GZIP Sync &amp; API Config</sub></th>
    </tr>
  </thead>
  <tbody>
    <tr>
      <td align="center" width="20%"><img src="assets/screen_dashboard.png" alt="Home Dashboard — TrackerOrbHero, 24h aura ring, and So Far Today overview" width="100%" /></td>
      <td align="center" width="20%"><img src="assets/screen_estimate.png" alt="My Estimate — Perception vs. Reality self-estimate sliders" width="100%" /></td>
      <td align="center" width="20%"><img src="assets/screen_report.png" alt="24h Report — Alignment score, hourly intensity strip, and Gemini AI insights" width="100%" /></td>
      <td align="center" width="20%"><img src="assets/screen_logs.png" alt="Activity Logs — 5s deduplicated searchable background logs" width="100%" /></td>
      <td align="center" width="20%"><img src="assets/screen_settings.png" alt="Settings and Privacy — Gemini API config, GZIP sync, and 24h auto-cleanup" width="100%" /></td>
    </tr>
  </tbody>
</table>

---

## Key Features

- **Minimal, Distraction-Free Material Design 3 UI**
  - Charcoal Dark (`#121212`) and Calm Light (`#FAFAFA`) themes with configurable Contrast Levels (`Standard`, `Medium`, `High`) and `enableEdgeToEdge()` support.
  - Ultra-clean Home canvas featuring only a subtle `RealityCheck` header, top-right **Smart Status Dot** (green when ready, soft pulsing amber when permissions or battery optimization need attention), tabular (`tnum`) live clock, lower-center thumb-zone **`TrackerOrbHero`** with a razor-thin **24-hour progress aura ring**, and a `"So Far Today"` pill.
  - Secondary flows (`PermissionReadinessCard`, `"So Far Today"` telemetry & controls, and stop confirmation) live in Material 3 `ModalBottomSheet`s with zero Home clutter.

- **5-Second App Usage Tracking with Zero Screenshots Tracking & Deduplication**
  - `ActivityTrackerService` runs inside a `specialUse` foreground service paired with screen on/off Doze awareness and an `AlarmManager` 24-hour completion alarm.
  - Uses `UsageStatsManager` (`ACTIVITY_RESUMED` / `MOVE_TO_FOREGROUND`) for **5-second app usage tracking** with **zero screenshots tracking**, and gracefully auto-pauses if Usage Access is revoked mid-session.
  - Consecutive unchanged checks merge directly into the active SQLite row (`interval_ms`, `merged_count`) and split cleanly across local hour buckets and midnight rollovers.
  - Optional `ActivityAccessibilityService` extracts concise, local window titles and non-password text context while redacting password inputs and user-configured **Privacy Excluded Apps**.

- **Digital Wellbeing Telemetry & Optional Privacy-First Notification Counter**
  - `DeviceUsageEventAggregator` calculates daily and session-window **total screen time**, **per-app foreground duration**, **app launches** (merging intra-app activity transitions), **phone unlocks** (`KEYGUARD_HIDDEN`), and **screen wake/sleep cycles** (`SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE`).
  - Optional `ActivityNotificationListenerService` counts daily notifications per `packageName` **only**—never reading notification titles, message bodies, extras, or sender names. UsageStats metrics work seamlessly even if Notification Access is not granted.

- **Self-Estimate Comparison ("Perception vs. Reality") & Gemini AI Reports**
  - **My Estimate** tab (with optional Blind Estimate Gate) lets you estimate minutes per category and app before seeing actual numbers.
  - **24h Report** compiles actual vs. estimated alignment score, category deltas, hourly Tufte-style intensity strip, top app breakdowns, and OS Digital Wellbeing KPIs.
  - Optional **Gemini API Key** integration (`GeminiReportAnalyzer`, default `gemini-2.5-flash`) analyzes the 24-hour text + Wellbeing summary and handles offline, timeout, invalid key, HTTP 429 rate limits, and malformed JSON gracefully without ever losing local logs.

- **GZIP Storage, `Documents/RealityCheck/` Sync & Atomic 24h Auto-Cleanup**
  - Reports are GZIP-compressed (`report_gzip`) in SQLite, while session exports (`jsonl`, `.json.gz`, `.md`, `.html`, `.json`, `.zip`) let you **export usage data GZIP**-compressed or human-readable directly to shared `Documents/RealityCheck/` via Android `MediaStore`.
  - **Atomic 24-Hour Auto-Cleanup**: Once a completed session's 24h report is written and verified non-empty, `TrackerRepository` purges stale raw log rows (`VACUUM`), temporary cache, and intermediate log files while preserving saved reports—backed by a periodic 24-hour `AutoCleanupJobService`.

---

## Who This Is For / Why Use This

- **Users looking for a Digital Wellbeing alternative:** Monitor daily foreground time, app launches, and device unlocks inside a calm, ad-free, **privacy-first screen time app** with zero account walls.
- **Anyone breaking compulsive phone habits:** Use it as an honest **phone addiction tracker** by locking your self-estimates first to measure **screen time perception vs reality**.
- **Quantified-self & data-ownership enthusiasts:** Built as an offline-only **quantified self Android app** with **5-second app usage tracking**, **zero screenshots tracking**, and portable exports so you can **export usage data GZIP**-compressed alongside Markdown, HTML, JSONL, and ZIP archives.
- **Android & Jetpack Compose developers:** Explore a practical **Kotlin Jetpack Compose app** demonstrating Material 3 theming, `UsageStatsManager` event aggregation, optional `AccessibilityService` password redaction, optional `NotificationListenerService` counting, and atomic SQLite cleanup under the MIT License.

---

## Download & Installation (Initial Release `v1.0.0` — GitHub APK)

Because this **initial release (`v1.0.0`)** of **RealityCheck Tracker** is distributed directly through GitHub Releases rather than the Google Play Store, **Google Play Store's Play Protect** and Android's external-app security restrictions can block or warn when you try to install the APK. Follow these steps to install it smoothly:

### Step 1: Download the APK
1. Open the [Releases](https://github.com/R4T-Hackz/realitycheck-tracker/releases) page (latest: [v1.0.0](https://github.com/R4T-Hackz/realitycheck-tracker/releases/tag/v1.0.0)).
2. Under **Assets**, download **`RealityCheckTracker-v1.0.0-debug.apk`** *(and optionally check `SHA256SUMS.txt` to verify file integrity)*.

### Step 2: Disable Google Play Protect in Google Play Store
Google Play Protect actively blocks or restricts external APKs downloaded outside the Play Store:
1. Open the **Google Play Store** app on your phone.
2. Tap your **Profile icon** (top-right corner).
3. Tap **Play Protect**.
4. Tap the **Settings gear icon (⚙️)** (top-right corner).
5. Turn **OFF** **Scan apps with Play Protect** (tap **Turn off** if prompted, and verify with your PIN/fingerprint if asked).
   - *(Optional: also turn off **Improve harmful app detection** during installation.)*

### Step 3: Install the Downloaded APK
1. Open your phone's **Files** app → **Downloads** (or tap the downloaded file in your browser) and tap **`RealityCheckTracker-v1.0.0-debug.apk`**.
2. If Android prompts *"Install unknown apps"*, tap **Settings** → enable **Allow from this source** for your Files app or browser → go back and tap **Install**.
3. Once **RealityCheck Tracker** finishes installing, you may turn **Scan apps with Play Protect** back **ON** in Google Play Store whenever you prefer.

### Step 4: Android 13 / 14 / 15 — Unlock Restricted Permissions (If Needed)
On Android 13+, apps installed outside the Play Store may show greyed-out toggles for **Usage Access**, **Accessibility**, or **Notification Counter**:
1. Go to Android **Settings → Apps → RealityCheck Tracker**.
2. Tap the **three-dot menu (`⋮`)** in the top-right corner → tap **Allow restricted settings** (confirm with your device PIN/fingerprint).
3. Open **RealityCheck Tracker**, tap the top-right **status dot**, and grant **Usage Access (Required)** along with optional **Unrestricted Battery**, **Accessibility Context**, and **Notification Counter**.

---

## Permissions Summary

See [PRIVACY.md](PRIVACY.md) for full details on local data handling.

| Permission | Required? | Purpose |
|---|---|---|
| Usage Access (`PACKAGE_USAGE_STATS`) | **Required** | Resolves foreground app every 5s and computes daily screen time, launches, and phone unlocks. |
| Unrestricted Battery Optimization | Recommended | Prevents Android Doze from suspending 24-hour background logging sessions. |
| Notifications (`POST_NOTIFICATIONS`) | Android 13+ | Displays persistent session chronometer notification and 24h completion alert. |
| Accessibility Service (`BIND_ACCESSIBILITY_SERVICE`) | Optional | Extracts concise local non-password window topics for higher-resolution context. |
| Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`) | Optional | Counts daily notification volume per package (titles & text bodies are never read). |
| `INTERNET` | Optional (Gemini only) | Used strictly when the user supplies a Gemini API key and requests report analysis. |

---

## Tech Stack

- **Language & Build:** Kotlin `2.0.20`, Android Gradle Plugin `8.7.2`, Gradle `8.9`, JVM `17`
- **Android SDK:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`
- **UI:** Jetpack Compose (`compose-bom:2024.10.00`), Material Design 3, `activity-compose:1.9.3`
- **Concurrency & Persistence:** Kotlin Coroutines `1.8.1`, SQLite (`SQLiteOpenHelper`), GZIP / ZIP (`java.util.zip`), Android `MediaStore`, `JobScheduler`
- **Networking & Serialization:** OkHttp `4.12.0`, Gson `2.11.0`
- **Testing:** JUnit `4.13.2`, AndroidX Compose UI Test (`ui-test-junit4`), AndroidX Test (`junit:1.2.1`, `runner:1.6.2`)

---

## Project Structure

```text
app/src/main/java/com/tracker/realitycheck/
├── MainActivity.kt                              # Single-activity shell, M3 edge-to-edge, tab/settings routing
├── RealityCheckApp.kt                           # Repository, DB, preferences, and 24h JobScheduler bootstrap
├── capture/
│   ├── ActivityAccessibilityService.kt          # Optional privacy-filtered window topic capture
│   ├── ActivityNotificationListenerService.kt   # Optional package-only notification counter
│   ├── ActivityTrackerService.kt                # 5s foreground service loop, Doze/screen handling, auto-pause
│   ├── TextContextCleaner.kt                    # Noise & password redaction, local hour slicing, JSONL serializer
│   └── UsageStatsTracker.kt                     # UsageStatsManager queries & DeviceUsageEventAggregator
├── data/
│   ├── AutoCleanupJobService.kt                 # Periodic 24h JobScheduler cleanup sweep
│   ├── PreferencesStore.kt                      # Settings, Gemini config, cleanup timestamps
│   ├── SharedFolderExporter.kt                  # MediaStore sync to Documents/RealityCheck/
│   ├── StorageCompressor.kt                     # Atomic GZIP & ZIP archive helpers
│   ├── TrackerDatabaseHelper.kt                 # SQLite schema & GZIP report storage
│   └── TrackerRepository.kt                     # Repository coordinating logs, reports, Wellbeing & atomic cleanup
├── model/
│   └── TrackerModels.kt                         # Sessions, log entries, Wellbeing models, reports & Formatters
├── report/
│   ├── GeminiReportAnalyzer.kt                  # Gemini REST client & productivity improvement prompt builder
│   ├── ReportExporter.kt                        # Markdown, HTML dashboard & JSON formatters
│   └── ReportGenerator.kt                       # Perception-vs-reality metrics, focus streaks & hourly summaries
└── ui/
    ├── TrackerViewModel.kt                      # StateFlows, debounced service control, Wellbeing refresh
    ├── theme/Theme.kt                           # Charcoal Dark & Calm Light color tokens, ContrastLevel & tnum
    └── screens/
        ├── DashboardScreen.kt                   # Minimal Home orb, Smart Status Dot, Wellbeing & So Far sheets
        ├── EstimateScreen.kt                    # Category & per-app self-estimates
        ├── ReportScreen.kt                      # Comparison KPIs, Tufte strip, Gemini analysis & share sheet
        ├── ActivityLogScreen.kt                 # Searchable change logs & category overrides
        └── SettingsScreen.kt                    # Theme, Gemini key, Privacy Excluded Apps & auto-cleanup controls
```

---

## Building & Running Tests

### Prerequisites
- JDK 17
- Android SDK Platform 35 (`compileSdk = 35`) configured in `local.properties` (never committed; excluded via `.gitignore`):
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

### Standard Build, Lint & Unit Tests
```bash
# Run Android Lint, all 26 JVM unit tests, and build Debug + Instrumentation Test APKs
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
```

### Termux / Low-Memory On-Device Build
If building directly inside Termux on Android, run with the in-process Kotlin compiler strategy:
```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest \
  -Dkotlin.compiler.execution.strategy=in-process \
  -Pkotlin.incremental=false --console=plain
```

### Install APK & Run Instrumentation Tests (via ADB)
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk

# Optional: run on-device Compose UI & SQLite instrumentation tests
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.tracker.realitycheck.test/androidx.test.runner.AndroidJUnitRunner
```

---

## Publishing a Release on GitHub

1. Automated CI runs on every push/PR via [android-ci.yml](.github/workflows/android-ci.yml).
2. Pushing a version tag (`git tag v1.0.0 && git push origin v1.0.0`) or manually triggering **Build and Release APK** ([release-apk.yml](.github/workflows/release-apk.yml)) builds an installable APK and attaches it to a GitHub Release.
   - If repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` are all set, CI builds and signs `RealityCheck-Tracker-<tag>-release.apk` (`assembleRelease`).
   - Otherwise, CI automatically builds `RealityCheck-Tracker-<tag>-preview.apk` (`assembleDebug`) so Android users can install it immediately.

---

## Documentation & Community

- [CHANGELOG.md](CHANGELOG.md) — Release notes and version history
- [PRIVACY.md](PRIVACY.md) — Detailed permission and local data disclosure
- [SECURITY.md](SECURITY.md) — Security posture and vulnerability reporting
- [CONTRIBUTING.md](CONTRIBUTING.md) — Contribution guidelines and PR checklist
- [LICENSE](LICENSE) — MIT License
