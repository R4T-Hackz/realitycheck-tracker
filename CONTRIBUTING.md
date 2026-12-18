# Contributing to RealityCheck Tracker

Thank you for helping improve **RealityCheck Tracker**!

## Development Philosophy

1. **Calm Technology & Minimalism:** Keep the Home canvas serene and clutter-free; place setup, controls, and detailed analytics inside `ModalBottomSheet`s or dedicated tabs, following Material Design 3 typography (`tnum` on timers/metrics) and >= `48dp` touch targets.
2. **Privacy First:** Never add screenshot/screen capture (`MediaProjection`), ad/analytics SDKs, or unredacted notification/password capture.
3. **Zero-Crash Defensive Kotlin:** Wrap I/O, SQLite, GZIP, and system service calls (`UsageStatsManager`, `JobScheduler`, `PowerManager`, `Settings` intents) safely and fail gracefully.

## Prerequisites

- **JDK:** 17
- **Android SDK:** `compileSdk = 35`, `minSdk = 26`
- Add `local.properties` at the repository root (ignored by `.gitignore`):
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

## Running Checks Locally

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
```

On Termux / memory-constrained Android environments:
```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest \
  -Dkotlin.compiler.execution.strategy=in-process \
  -Pkotlin.incremental=false --console=plain
```

## Pull Request Checklist

- [ ] `lintDebug` completes with `0` errors and no new deprecation/`InlinedApi` warnings.
- [ ] All JVM unit tests pass (`./gradlew testDebugUnitTest`).
- [ ] Relevant Compose UI tests in `RealityCheckUiComposeTest.kt` are updated for UI changes.
- [ ] Any new system API constants above `minSdk = 26` are properly `Build.VERSION.SDK_INT` guarded.
- [ ] New settings, metrics, or permissions preserve privacy redaction and 24-hour atomic auto-cleanup.
- [ ] [CHANGELOG.md](CHANGELOG.md) is updated under `[Unreleased]`.
