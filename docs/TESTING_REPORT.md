# PAUSA — Testing & Verification Report

**Application:** PAUSA (`com.scratch.pausa`)  
**Studio:** SCRATCH  
**Version:** `7.4.0` (`versionCode 28`)  
**Build System:** Gradle `9.1.0` / AGP `9.0.1` / Kotlin `2.3.20` / JDK `17.0.21.1`  
**Target / Compile SDK:** `36` (Android 16) · **Minimum SDK:** `26` (Android 8.0)  

## Verified Commands & Results

### Unit Tests (`.\gradlew.bat testDebugUnitTest --no-daemon`)
- `com.scratch.pausa.accessibility.FeedDetectorsTest`: **15 / 15 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.accessibility.ForegroundWindowPolicyTest`: **4 / 4 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.accessibility.NavigationControlMatcherTest`: **3 / 3 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.core.common.DurationFormatterTest`: **3 / 3 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.domain.ComputeProtectionStatusUseCaseTest`: **6 / 6 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.domain.SessionDurationTest`: **2 / 2 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.session.SessionManagerTest`: **10 / 10 passed** (0 failures, 0 errors, 0 skipped)
- `com.scratch.pausa.system.network.AppNetworkBlockPolicyTest`: **8 / 8 passed** (0 failures, 0 errors, 0 skipped)
- **Total:** **51 / 51 passed**

### Lint (`.\gradlew.bat lintDebug --no-daemon`)
- **Errors / Fatal:** `0`
- **Warnings:** `33` non-blocking warnings (`2` hints)
- HTML report: `app/build/reports/lint-results-debug.html`

### APK Validation
- **Installable APK (R8-minified, resource-shrunk, signed v2/v3 with debug keystore):** `pausa.apk` (also published to release `v7.4.0` as `pausa-v7.4.0.apk`)
  - File size: `1,779,610` bytes (`1.70 MB`)
  - SHA-256: `4D261A5488A24979CA3903574BFC3E59C4743F37CEA6837B252CB2D2878364AA`
  - `aapt2 dump badging`: Valid; `com.scratch.pausa`, `versionCode='28'`, `versionName='7.4.0'`, `minSdkVersion='26'`, `targetSdkVersion='36'`, non-debuggable, ART Baseline Profile included, no `INTERNET` permission
  - `apksigner verify --verbose`: **Verifies** (APK Signature Scheme v2 and v3, 1 signer)
- **Debug APK (`assembleDebug`):** `app/build/outputs/apk/debug/app-debug.apk`
  - File size: `14,387,281` bytes (`13.72 MB`)
  - SHA-256: `CEBAF5CC39EE5340211CD3F10457FC2011F49B4277C7AC1669E181F7D7DDCD32`
- **R8-minified, resource-shrunk release build (`assembleRelease`):** `app/build/outputs/apk/release/app-release-unsigned.apk`
  - File size: `1,757,967` bytes (`1.68 MB` — **~8.2× smaller** than debug)
  - SHA-256: `BA91C145A5C8751E934B1B4C01F3E3BC3678067AFE610FCC9F2F0ADFFE1F28D1`
  - `aapt2 dump badging`: Valid; `com.scratch.pausa`, `versionCode='28'`, `versionName='7.4.0'`, `minSdkVersion='26'`, `targetSdkVersion='36'`, label `PAUSA`, `provides-component:'accessibility'`
  - Built cleanly with R8 minification, resource shrinking, Compose mapping, and ART profile compilation (unsigned; sign with your own keystore per `docs/RELEASE_SIGNING.md`).

### Audits & Cleanup
- Branding audit in `presentation/`: `SCRATCH` appears **only** in `SplashScreen.kt` as plain text directly under the horizontal rule.
- Removed unused `kotlin.serialization` Gradle plugin, 4 unused drawables, 4 unused colors, and 2 unused strings.

## Cross-Device Test Matrix

| Test category | Expected result | Current verification status |
| --- | --- | --- |
| Normal-mode Feed full-app block (`v7.3.0`) | Selecting Feed auto-selects and locks Reels ON, normalizing legacy `FEED_ONLY` to `BOTH`, and strictly blocks the whole app on open/resume | **Unit tested** (`FeedDetectorsTest` 15/15, `SessionManagerTest` 10/10), **compiled** (debug + R8 release), and **installed** on Infinix Hot 20S (Android 12). Live user pass pending. |
| Timer with long durations (`05:30`, `01:30:00`, `07:59:34`, `24:00:00`, `100:00:00`) | Single-line centered layout, no wrapping/overflow inside ring or overlay | **Unit tested** (`DurationFormatterTest` 3/3), **compiled** (adaptive `SessionTimer` + responsive `216dp` ring + `overlay_blocking.xml` `autoSizeTextType="uniform"`). Visual hardware check pending. |
| Timer accuracy & drift | Monotonic elapsed-clock countdown aligned to second boundaries; no drift or stale popup timer | **Unit tested** (`SessionManagerTest` 10/10, `DurationFormatterTest` 3/3); lock-free `currentRuntimeSnapshot()` used by Blocking Popup. Live background/lock check pending. |
| Instagram Reels blocking | Reliable and responsive across entry paths | **Unit tested** (`FeedDetectorsTest`); hardware check pending. |
| Facebook Reels blocking | Reliable and responsive across paths & devices | **Verified live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`):** Home Feed `sel=[home]` -> `CONFIDENT_FEED ALLOW`, scrolled `sel=[]` -> `UNKNOWN ALLOW` (0 false blocks), Reels tab `sel=[reels]` (`ActionBar$Tab` `Reels, tab 2 of 6`, `sel=true`) -> `CONFIDENT_REELS BLOCK` (`0-1ms`), and Feed-suggestion `ImmersiveActivity` (`unified_video_player`, `fsReel=true fbInt=true`) -> `CONFIDENT_REELS BLOCK` (`1ms`). Other OEMs pending. |
| YouTube Shorts blocking | Reliable and responsive; regular videos open | **Unit tested** (`FeedDetectorsTest` + `NavigationControlMatcherTest`); hardware check pending. |
| TikTok For You blocking | Reliable and responsive; other tabs allowed | **Unit tested** (`FeedDetectorsTest`); hardware check pending. |
| Background monitoring & OEM restrictions | Stable within OS limits; truthful status when restricted | Hardened `ForegroundWindowPolicy`, `PausaMonitorService` (`context.startService()` while visible + immediate `startForeground()` + `START_NOT_STICKY`), `ACTION_SCREEN_OFF` retry pause, `onConfigurationChanged` display-metrics refresh, root visibility guard, API 26-32 node recycling, live Recovery status + battery link. **Multi-OEM physical verification pending**. |
| Service recovery & teardown | Proper recovery, truthful UI status, zero `WindowLeaked` tokens | Implemented (`hideImmediate()`, `removeCallbacksAndMessages(null)`, `ComputeProtectionStatusUseCase` truthful status wording). Live kill/re-enable test pending. |
| Per-app VPN internet blocking (`v7.4.0`) | When Feed, Reels, or Strict blocking is active (and VPN consent is granted), only the blocked app(s) lose internet while the existing popup continues appearing; other apps stay online and rules update immediately on toggle/mode change/stop | **Implemented and unit tested** (`AppNetworkBlockPolicyTest` 8/8), **compiled** (debug + R8 release), manifest verified (`BIND_VPN_SERVICE`, no `INTERNET` permission). **On-device live VPN test pending** (no device/emulator connected in this environment). |
| Navigation & R8 build | Smooth, responsive, shrunk release compiles | Retained tabs, GPU slide transitions, warm icon/permission caching, idle pre-warming, and `assembleRelease` verified (`1.68 MB` unsigned, `1.70 MB` signed `pausa.apk` with ART Baseline Profile). |

## Live Hardware Findings Fixed (`v7.2.4` - `v7.3.0`)

- Fixed infinite `PausaMonitorService.onStartCommand()` <-> `SessionManager.restoreAndEvaluate()` loop by passing `ensureMonitor = false, rescheduleExpiry = false` from inside `PausaMonitorService` and deduplicating `expiryScheduler.scheduleExpiryCheck()` calls.
- Fixed Android 12 `ForegroundServiceDidNotStartInTimeException` crash race when `stopService()` ran before `startForeground()` by starting `PausaMonitorService` via `context.startService()` while `MainActivity` is visible (promoting immediately with `startForeground()` inside `onStartCommand()`), switching to `START_NOT_STICKY`, and guarding `stop()` with `startRequested`.
- Added 350ms `lastOverlayShowMs` guard in `PausaAccessibilityService` to prevent duplicate `requestAudioFocus` calls during main-thread overlay mount.
- Fixed Facebook Feed-suggestion Reels bypass (`com.facebook.katana.immersiveactivity.ImmersiveActivity` / `unified_video_player`) where obfuscated view IDs and absent bottom tab bar returned `UNKNOWN`: added `hasFacebookReelsInternalChrome()`, `hasFullScreenReelControl`, `VIEW_CREATOR_REELS_LABEL`, `"open your library"`, and numeric-prefixed / `"Like button."` action-rail parsing while preserving Home Feed and horizontal-video safety guards. Verified live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`).

## Environment Limitation

Live hardware verification covers **Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`)** only. No other OEM devices (Samsung/Xiaomi/Oppo/Vivo/Pixel) or Android emulators were available, so multi-OEM / multi-API live testing remains pending.
