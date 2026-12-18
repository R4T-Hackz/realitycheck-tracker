# Security Policy

## Supported Versions

| Version | Supported |
| --- | --- |
| `1.0.x` | Supported |

## Built-in Security Safeguards

- **Local-First Architecture:** All tracking logs and SQLite databases remain on-device (`allowBackup="false"`, `data_extraction_rules.xml` & `backup_rules.xml` exclude sensitive local storage from cloud backup/transfer).
- **Sensitive Input & App Redaction:**
  - `ActivityAccessibilityService` checks `TextContextCleaner.isSensitivePasswordInput` (`isPassword`, password `inputType` variants) and drops password fields immediately.
  - Packages added to `excludedPackages` in Settings are redacted at capture time (`[Redacted excluded app]`).
- **Privacy-First Notification Counter:** `ActivityNotificationListenerService` never accesses `notification.extras`, titles, or text content—only `packageName` count per day.
- **No Unsolicited Network Calls:** `INTERNET` permission is exercised solely by `GeminiReportAnalyzer` when a user supplies their own Gemini API key. API keys are passed via the `x-goog-api-key` HTTP header over HTTPS rather than URL query parameters.

## Reporting a Vulnerability

If you discover a security or privacy bug (for example, unintended context leakage, unsafe `FileProvider` exposure, or unredacted sensitive fields):

1. **Do not** open a public issue containing sensitive logs, API keys, or exploit payloads.
2. Report privately via GitHub's **Security Advisories** (*Security → Advisories → Report a vulnerability*) if enabled on your repository, or open a brief contact issue asking maintainers for a private channel.
3. Include affected class/file names, Android version, and minimal reproduction steps.
