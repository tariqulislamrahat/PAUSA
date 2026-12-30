# PAUSA

Make Time Intentional.

![Version](https://img.shields.io/badge/version-7.4.0-536F57?style=flat-square)
![Platform](https://img.shields.io/badge/Android-8.0%2B-536F57?style=flat-square)
![License](https://img.shields.io/badge/license-MIT-536F57?style=flat-square)
![Network](https://img.shields.io/badge/network-offline%20only-536F57?style=flat-square)

![PAUSA promotional preview](assets/pausa-preview.gif)


## Download

| Item | Details |
| --- | --- |
| **Latest APK (`v7.4.0`)** | [pausa.apk](https://github.com/tariqulislamrahat/PAUSA/releases/download/v7.4.0/pausa-v7.4.0.apk) |
| **Release Page** | [v7.4.0 Release Notes](https://github.com/tariqulislamrahat/PAUSA/releases/tag/v7.4.0) |
| **Package ID** | `com.scratch.pausa` (`versionCode 28`) |
| **File Size** | `1.70 MB` (`1,779,610` bytes) |
| **SHA-256** | `4D261A5488A24979CA3903574BFC3E59C4743F37CEA6837B252CB2D2878364AA` |
| **Signing** | APK Signature Scheme v2/v3 (debug keystore; see [Release Signing](docs/RELEASE_SIGNING.md) for production keys) |

> **Android 13+ sideloading:** If the Accessibility toggle is restricted after installing the APK, open **App info -> More (three dots) -> Allow restricted settings**, then enable **PAUSA Guard** in Accessibility settings.

## Installation Notice

PAUSA is not currently available on the Google Play Store and is not Google Play Protect verified. Depending on your Android version and phone brand, you may see installation warnings, compatibility errors, or your device may block installation. Please review any warning carefully and decide based on your own comfort with sideloaded apps.

---

PAUSA is an open-source, offline-only Android digital wellbeing app that stops endless scrolling on selected social media apps while keeping useful features accessible. Built with a calm, Google Pixel-inspired Material 3 interface, it requires no account, shows no ads, collects no analytics, and declares no `INTERNET` permission.

## How Blocking Works

| Mode / Selection | Behavior | Cancellable During Session |
| --- | --- | --- |
| **Normal - Reels only** | Leaves the app open and usable (messages, search, profiles, regular videos); blocks Reels, Shorts, or For You across entry paths. | Yes (Cancel Guard) |
| **Normal - Feed selected** | Automatically includes and locks Reels ON, blocking the entire app strictly on open or resume. | Yes (Cancel Guard) |
| **Strict Mode** | Blocks every selected app completely for the chosen duration with no per-section exceptions. | No |

When a restricted screen or app is triggered, PAUSA displays a calm full-screen overlay with the live remaining countdown, progress bar, end time, **Close App** (pauses cooperative media and returns Home without force-stopping), and **Open PAUSA**.

## Key Features

- **Dual-Layer Detection:** Pairs instant navigation-control click matching (Layer 1) with destination-level accessibility tree classification (Layer 2) so alternative routes into Reels or Shorts are caught without interfering with ordinary videos or direct messages.
- **Monotonic Long-Duration Timer:** Anchors countdowns to Android's `elapsedRealtime()` within each boot cycle (reconciling against persisted `endWallMs` across reboots), with second-boundary alignment and adaptive single-line display from `05:30` to `100:00:00+`.
- **Presets and Custom Slider:** Quick presets (`Study`, `Work`, `Reading`, `Sleep`), fixed durations (`15m`, `30m`, `45m`, `1h`, `2h`), and a stepped custom range from `5 minutes` to `8 hours`.
- **Local History and Insights:** Stores completed sessions and real block counts strictly on-device in Room, with one-tap clearing.
- **Cross-Device Reliability:** Handles OEM transient overlays, refreshes display metrics on configuration changes, recycles nodes on API 26-32, pauses work on screen-off, and reports truthful service health with battery-optimization recovery links.
- **Material You Design:** Dynamic color on Android 12+ with a sage-green fallback across System, Light, and Dark themes.

## Supported Apps

| App | Package Name(s) | Reels-Only Target | Feed Selected |
| --- | --- | --- | --- |
| Instagram | `com.instagram.android` | Reels | Full app blocked (Feed + Reels) |
| Facebook | `com.facebook.katana` | Reels | Full app blocked (Feed + Reels) |
| YouTube | `com.google.android.youtube` | Shorts | Full app blocked (Feed + Shorts) |
| TikTok | `com.zhiliaoapp.musically`, `com.ss.android.ugc.trill` | For You | Full app blocked (Following + For You) |

## Privacy and Security

- **Offline by manifest:** Declares no `INTERNET` permission. Android enforces network isolation.
- **No cloud backup:** Sets `android:allowBackup="false"` and excludes all domains in `backup_rules.xml` and `data_extraction_rules.xml`.
- **Minimal permissions:** Uses only `BIND_ACCESSIBILITY_SERVICE` (user-enabled PAUSA Guard), optional `BIND_VPN_SERVICE` (local offline sinkhole for blocked apps only — zero traffic forwarded, zero inspection), `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, and optional `POST_NOTIFICATIONS`. Declares no `QUERY_ALL_PACKAGES`, `SYSTEM_ALERT_WINDOW`, `PACKAGE_USAGE_STATS`, or `KILL_BACKGROUND_PROCESSES`.
- **Content-free inspection:** Accessibility snapshots immediately discard arbitrary text (messages, captions, usernames, passwords) and inspect only allowlisted chrome labels, resource IDs, class names, selection states, and geometry ratios in memory.
- **Hardened components:** Immutable `PendingIntent` flags, `RECEIVER_NOT_EXPORTED` runtime receivers, parameterized Room queries, and non-exported `PausaMonitorService` and `BootReceiver`.
- **Debug-only logging:** Technical `PAUSA_DETECTOR` logs are gated behind `BuildConfig.DEBUG`.

See [docs/PRIVACY.md](docs/PRIVACY.md) for the full breakdown.

## Installation

### Direct APK

1. Download [pausa.apk](https://github.com/tariqulislamrahat/PAUSA/releases/download/v7.4.0/pausa-v7.4.0.apk) on your Android device and open it to install.
2. On Android 13+, open **App info -> More (three dots) -> Allow restricted settings** if the Accessibility toggle is blocked.
3. Launch **PAUSA**, complete onboarding, and enable **PAUSA Guard** in Accessibility settings.

### ADB (USB or Wireless Debugging)

```powershell
adb devices -l
adb install -r pausa.apk
```

## Build from Source

**Requirements:** JDK 17, Android SDK 36 (`minSdk 26`, `targetSdk 36`), and the included Gradle Wrapper.

```powershell
# Windows
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleRelease
```

```bash
# Linux / macOS
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```

**Outputs:**
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- R8-minified release APK (unsigned): `app/build/outputs/apk/release/app-release-unsigned.apk`

For signing a production release APK, see [docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md).

**Debug detector logs (debug builds only):**

```powershell
adb logcat -s PAUSA_DETECTOR
```

## Project Layout

```text
app/src/main/kotlin/com/scratch/pausa/
  accessibility/    PausaAccessibilityService, dual-layer detectors, overlay, media pause helper
  core/             Theme, typography, icons, permissions, DurationFormatter, metadata cache
  data/             Room database, DAOs, DataStore preferences, repositories
  di/               Hilt modules
  domain/           Models and use cases
  presentation/     Splash, Onboarding, Home, Protected Apps, History, Settings, Privacy, Recovery
  session/          Monotonic SessionManager, persistence model, notifications
  system/           PausaMonitorService, BootReceiver, WorkManager expiry reconciliation
app/src/test/       Unit tests for detectors, window policy, timer, status, and session logic
docs/               Architecture, privacy, recovery, release signing, and testing documentation
```

## Verification and Limitations

- **Unit tests:** 51/51 passed across detection, navigation matching, window policy, duration formatting, protection status, session management, and per-app network blocking policy.
- **Lint:** 0 fatal, 0 errors.
- **Release build:** R8 minification, resource shrinking, and ART Baseline Profile succeed (`1.68 MB` unsigned APK; `1.70 MB` signed).
- **Hardware testing:** Verified `v7.2.6` live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`) for `PAUSA Guard` binding, Facebook Home Feed vs Reels tab separation, and Feed-suggestion `ImmersiveActivity` Reels blocking. `v7.3.0` was built, unit tested, and installed on the same device with zero post-install crashes. Live testing on other OEMs (Samsung, Xiaomi, Oppo, Vivo, Pixel) and full live passes on Instagram, YouTube, and TikTok remain pending.
- **Platform limitations:** Standard third-party Android apps cannot hide the system Accessibility shortcut toggle or stop the device owner from revoking permissions, force-stopping, or uninstalling the app.

See [docs/TESTING_REPORT.md](docs/TESTING_REPORT.md) for the full verification matrix.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Privacy](docs/PRIVACY.md)
- [Recovery](docs/RECOVERY.md)
- [Release Signing](docs/RELEASE_SIGNING.md)
- [Testing Report](docs/TESTING_REPORT.md)

## Contributing

Bug reports, device-specific detection findings, and pull requests are welcome. Open an issue at [github.com/tariqulislamrahat/PAUSA/issues](https://github.com/tariqulislamrahat/PAUSA/issues) with your Android version, device model, and target app version when reporting blocking issues.

## License

PAUSA is open-source software licensed under the [MIT License](LICENSE).

SCRATCH
