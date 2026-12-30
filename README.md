# PAUSA

Make Time Intentional.

## Download APK

- **Latest Release (`v7.3.0`):** [pausa.apk](https://github.com/tariqulislamrahat/PAUSA/releases/download/v7.3.0/pausa-v7.3.0.apk)
- **Release Page:** [github.com/tariqulislamrahat/PAUSA/releases/tag/v7.3.0](https://github.com/tariqulislamrahat/PAUSA/releases/tag/v7.3.0)
- **Size:** `13.69 MB` (`14,359,234` bytes)
- **SHA-256:** `0CB9CD479DC1704C43440FB8681AE462EE10832207BDECFC497E4FF31ACDE4C9`
- **Build Type:** Installable APK signed with APK Signature Scheme v2 (debug keystore; for production release signing, see [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md))
- **Android 13+ note:** If the Accessibility toggle is restricted after sideloading, open **App info -> More (three dots) -> Allow restricted settings**, then enable **PAUSA Guard** in Accessibility settings.

PAUSA is a local-only Android digital wellbeing application designed to block endless scrolling inside selected social media apps while keeping useful features accessible. It follows a calm, Google Pixel-inspired Material 3 design system with zero accounts, zero ads, zero tracking, and no `INTERNET` permission.

- **Package ID:** `com.scratch.pausa`
- **Version:** `7.3.0` (`versionCode 27`)
- **Platform:** Android 8.0+ (`minSdk 26`, `targetSdk 36`, `compileSdk 36`)
- **Stack:** Kotlin, Jetpack Compose, Material 3, Hilt, Room, DataStore, WorkManager
- **License:** [MIT](LICENSE)

## Features

- **Normal Mode:** Choose **Reels** only (`Shorts` on YouTube, `For You` on TikTok) to keep the rest of the app accessible while blocking short-form feeds across entry paths, or select **Feed** to automatically include Reels and block the entire app strictly while the session is active. Active sessions can be cancelled anytime via Cancel Guard.
- **Strict Mode:** Blocks selected apps completely for the chosen duration with no category exceptions and no in-app cancel button. State persists across app closure and device restart.
- **Dual-Layer Detection:** Combines immediate navigation-control click matching (Layer 1) with destination-level accessibility tree classification (Layer 2) so alternative routes into Reels or Shorts are caught without blocking ordinary videos, messages, search, or profiles.
- **Interactive Blocking Popup:** Displays a calm full-screen overlay with live remaining time, progress bar, end time, **Close App** (pauses cooperative media and returns Home without force-stopping), and **Open PAUSA**.
- **Long-Duration Monotonic Timer:** Anchored to Android's monotonic elapsed clock within the same boot cycle (and persisted wall-clock end across reboots), with second-boundary tick alignment and adaptive single-line formatting from `05:30` to `100:00:00+`.
- **Presets & Custom Duration:** Quick presets (`Study`, `Work`, `Reading`, `Sleep`), fixed durations (`15m`, `30m`, `45m`, `1h`, `2h`), and a stepped custom slider from `5 minutes` to `8 hours`.
- **Local History & Insights:** Tracks completed sessions and block counts locally in Room, with a one-tap clear action.
- **Cross-Device Reliability:** Foreground monitor service during active sessions, OEM transient overlay handling, display-metrics refresh on configuration changes, API 26-32 node recycling, truthful Guard status on Home and Recovery, and battery-optimization recovery guidance.
- **Theme Support:** Material You dynamic color with sage-green fallback across System, Light, and Dark themes.

## Supported Apps

| App | Package Name(s) | Configurable Categories (Normal Mode) |
| --- | --- | --- |
| Instagram | `com.instagram.android` | Feed, Reels |
| Facebook | `com.facebook.katana` | Feed, Reels |
| YouTube | `com.google.android.youtube` | Feed, Shorts |
| TikTok | `com.zhiliaoapp.musically`, `com.ss.android.ugc.trill` | Following (Feed), For You |

## Privacy and Security

- **No network access:** The manifest declares no `INTERNET` permission.
- **No cloud backup:** `android:allowBackup="false"` with all domains excluded in `backup_rules.xml` and `data_extraction_rules.xml`.
- **Minimal permissions:** Uses `BIND_ACCESSIBILITY_SERVICE` (user-enabled PAUSA Guard), `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, and `POST_NOTIFICATIONS`. Declares no `INTERNET`, `QUERY_ALL_PACKAGES`, `SYSTEM_ALERT_WINDOW`, `PACKAGE_USAGE_STATS`, or `KILL_BACKGROUND_PROCESSES`.
- **Content-free inspection:** Accessibility snapshots discard arbitrary user text and store only generic UI chrome matches, resource IDs, class names, and geometry ratios in memory.
- **Debug-only logging:** Technical detector logs (`PAUSA_DETECTOR`) are gated behind `BuildConfig.DEBUG` and contain no user messages, captions, or passwords.
- **Hardened components:** All `PendingIntent` instances use `FLAG_IMMUTABLE`, all runtime receivers use `RECEIVER_NOT_EXPORTED`, all Room queries are parameterized, and `PausaMonitorService` and `BootReceiver` are not exported.

## Project Structure

```text
app/src/main/kotlin/com/scratch/pausa/
  accessibility/    AccessibilityService, dual-layer detectors, overlay manager, media pause helper
  core/             Theme, typography, icons, permissions, duration formatter, app metadata cache
  data/             Room database, DAOs, DataStore preferences, repositories
  di/               Hilt modules
  domain/           Models and use cases
  presentation/     Splash, Onboarding, Home, Protected Apps, History, Settings, Privacy, Recovery
  session/          Monotonic session manager, persistence model, notifications
  system/           Foreground monitor service, boot receiver, WorkManager expiry reconciliation
docs/               Architecture, privacy, recovery, release signing, and testing documentation
```

## Build and Verification

Requirements: JDK 17, Android SDK 36, and Gradle Wrapper (included).

```powershell
# Windows
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleRelease
```

```bash
# Linux / macOS
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Outputs:
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- R8-minified release APK (unsigned): `app/build/outputs/apk/release/app-release-unsigned.apk`

For signing a production release APK, see [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md).

## Installation

### USB (ADB)

```powershell
adb devices -l
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Direct APK Installation

1. Transfer the APK to your Android device and open it from your file manager.
2. On Android 13+, if the Accessibility toggle is restricted after sideloading, open **App info -> More (three dots) -> Allow restricted settings**, then enable **PAUSA Guard** in Accessibility settings.

## Developer Detection Logging (Debug Builds Only)

```powershell
adb logcat -s PAUSA_DETECTOR
```

## Verification Status and Limitations

- **Unit tests:** 43/43 passed across detection, navigation matching, window policy, duration formatting, protection status, and session management.
- **Lint:** 0 fatal, 0 errors.
- **Release build:** R8 minification and resource shrinking succeed (`1.66 MB` unsigned APK).
- **Platform limitations:** Standard third-party Android apps cannot hide the system Accessibility shortcut toggle or prevent the device owner from revoking permissions, force-stopping, or uninstalling the app.
- **Hardware testing:** Verified `v7.2.6` live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`) for `PAUSA Guard` binding, zero `ForegroundServiceDidNotStartInTimeException` crashes, Facebook Home Feed vs Reels tab separation, and Feed-suggestion `ImmersiveActivity` Reels blocking; `v7.3.0` full-app Feed blocking verified by unit tests and install checks (other OEMs/API levels remain pending; see [docs/TESTING_REPORT.md](docs/TESTING_REPORT.md)).

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Privacy](docs/PRIVACY.md)
- [Recovery](docs/RECOVERY.md)
- [Release Signing](docs/RELEASE_SIGNING.md)
- [Testing Report](docs/TESTING_REPORT.md)

## License

PAUSA is open-source software licensed under the [MIT License](LICENSE).

SCRATCH
