# PAUSA — Testing & Verification Report

**Application:** PAUSA (`com.scratch.pausa`)  
**Studio:** SCRATCH  
**Version:** `7.2.6` (`versionCode 26`)  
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
- **Total:** **43 / 43 passed**

### Lint (`.\gradlew.bat lintDebug --no-daemon`)
- **Errors / Fatal:** `0`
- **Warnings:** `31` non-blocking warnings (down from `42` after removing unused resources; + `1` `AutoboxingStateCreation` hint)
- HTML report: `app/build/reports/lint-results-debug.html`

### APK Validation
- **Installable APK (signed v2, debug build):** `pausa.apk` (copied from `app/build/outputs/apk/debug/app-debug.apk`)
  - File size: `14,322,391` bytes (`13.66 MB`)
  - SHA-256: `686D604ADB252A79E3DE23C27EBEF762C581FF812857C9305C3D90C5BB8B8D9E`
  - `aapt2 dump badging`: Valid; `com.scratch.pausa`, `versionCode='26'`, `versionName='7.2.6'`, `minSdkVersion='26'`, `targetSdkVersion='36'`, label `PAUSA`, `provides-component:'accessibility'`
  - `aapt2 dump permissions`: `RECEIVE_BOOT_COMPLETED`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, plus transitive WorkManager permissions (`WAKE_LOCK`, `ACCESS_NETWORK_STATE`). No `INTERNET`, `QUERY_ALL_PACKAGES`, `SYSTEM_ALERT_WINDOW`, `PACKAGE_USAGE_STATS`, or `KILL_BACKGROUND_PROCESSES`.
  - `apksigner verify --verbose`: **Verifies** (APK Signature Scheme v2, 1 signer)
- **R8-minified, resource-shrunk release build (`assembleRelease`):** `app/build/outputs/apk/release/app-release-unsigned.apk`
  - File size: `1,741,787` bytes (`1.66 MB` — **~8.2× smaller** than debug)
  - SHA-256: `72DE8D353420973F39AB2572E78107B52646E71D5889A8FF0E6948BED65EA341`
  - `aapt2 dump badging`: Valid; `com.scratch.pausa`, `versionCode='20'`, `versionName='7.2.0'`, label `PAUSA`, `launchable-activity: com.scratch.pausa.MainActivity`, `provides-component:'accessibility'`
  - Built cleanly with R8 minification, resource shrinking, Compose mapping, and ART profile compilation (unsigned; sign with your own keystore per `docs/RELEASE_SIGNING.md`).

### Audits & Cleanup
- Branding audit in `presentation/`: `SCRATCH` appears **only** in `SplashScreen.kt` as plain text directly under the horizontal rule.
- Removed unused `kotlin.serialization` Gradle plugin, 4 unused drawables (`ic_ms_home_exit`, `ic_ms_touch_app`, `ic_ms_visibility_off`, `overlay_shield_circle`), 4 unused colors, and 2 unused strings.

## Cross-Device Test Matrix

| Test category | Expected result | Current verification status |
| --- | --- | --- |
| Timer with long durations (`05:30`, `01:30:00`, `07:59:34`, `24:00:00`, `100:00:00`) | Single-line centered layout, no wrapping/overflow inside ring or overlay | **Unit tested** (`DurationFormatterTest` 3/3), **compiled** (adaptive `SessionTimer` + responsive `216dp` ring + `overlay_blocking.xml` `autoSizeTextType="uniform"`). Visual hardware check pending. |
| Timer accuracy & drift | Monotonic elapsed-clock countdown aligned to second boundaries; no drift or stale popup timer | **Unit tested** (`SessionManagerTest` 10/10, `DurationFormatterTest` 3/3); lock-free `currentRuntimeSnapshot()` used by Blocking Popup. Live background/lock check pending. |
| Instagram blocking | Reliable and responsive | **Unit tested** (`FeedDetectorsTest`); hardware check pending. |
| Facebook Reels blocking | Reliable and responsive across paths & devices | **Verified live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`):** Home Feed `sel=[home]` → `CONFIDENT_FEED ALLOW`, scrolled `sel=[]` → `UNKNOWN ALLOW` (0 false blocks), Reels tab `sel=[reels]` (`ActionBar$Tab` `Reels, tab 2 of 6`, `sel=true`) → `CONFIDENT_REELS BLOCK` (`0-1ms`), and Feed-suggestion `ImmersiveActivity` (`unified_video_player`, `fsReel=true fbInt=true`) → `CONFIDENT_REELS BLOCK` (`1ms`). Other OEMs pending. |
| YouTube blocking | Reliable and responsive; regular videos open | **Unit tested** (`FeedDetectorsTest` + `NavigationControlMatcherTest`); hardware check pending. |
| Background monitoring & OEM restrictions | Stable within OS limits; truthful status when restricted | Hardened `ForegroundWindowPolicy` (Samsung/Xiaomi/Oppo/Vivo/Infinix/SwiftKey overlays), `ACTION_SCREEN_OFF` retry pause, `onConfigurationChanged` display-metrics refresh, root visibility guard, API 26–29 `contentDescription` selection + grandparent check, live Recovery status + battery settings link. **Multi-OEM physical verification pending**. |
| Service recovery & teardown | Proper recovery, truthful UI status, zero `WindowLeaked` tokens | Implemented (`hideImmediate()`, `removeCallbacksAndMessages(null)`, `ComputeProtectionStatusUseCase` truthful status wording). Live kill/re-enable test pending. |
| Memory usage | No unnecessary growth or unrecycled API 26–32 nodes | Pooled non-root `AccessibilityNodeInfo` recycling added for API < 33; `220ms` BFS cap; `node.parent` skipped on non-tab nodes. Live profiler check pending. |
| Battery consumption | Efficient background operation | Second-aligned tick loops, minute-precision notification updates (only notified on change), `ACTION_SCREEN_OFF` stops tickers & retries, zero continuous polling. Live battery check pending. |
| Navigation & R8 build | Smooth, responsive, shrunk release compiles | `SaveableStateHolder`, instant tab swaps, `assembleRelease` verified at **1.66 MB**. Multi-device runtime test pending. |

## Live Hardware Findings Fixed (`v7.2.4` - `v7.2.6`)

- Fixed infinite `PausaMonitorService.onStartCommand()` <-> `SessionManager.restoreAndEvaluate()` loop (150+/sec WorkManager churn and logcat overflow) by passing `ensureMonitor = false, rescheduleExpiry = false` from inside `PausaMonitorService` and deduplicating `expiryScheduler.scheduleExpiryCheck()` calls.
- Fixed Android 12 `ForegroundServiceDidNotStartInTimeException` crash by starting `PausaMonitorService` only when `MainActivity` is visible (`serviceHealthMonitor.isMainActivityVisible`), relying on system-bound `PausaAccessibilityService` and `WorkManager` while backgrounded.
- Added 350ms `lastOverlayShowMs` guard in `PausaAccessibilityService` to prevent duplicate `requestAudioFocus` calls during main-thread overlay mount.
- Fixed Facebook Feed-suggestion Reels bypass (`com.facebook.katana.immersiveactivity.ImmersiveActivity` / `unified_video_player`) where obfuscated view IDs and absent bottom tab bar returned `UNKNOWN`: added `hasFacebookReelsInternalChrome()` (`FbShortsComposerAttachmentComponentSpec` / `FbShortsViewer` sentinel), `hasFullScreenReelControl` (`Button("Reel")` >= 85% width x 82% height), `VIEW_CREATOR_REELS_LABEL`, `"open your library"`, and numeric-prefixed / `"Like button."` action-rail parsing while keeping all Home Feed and horizontal-video safety guards intact. Verified live on Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`) (`cls=CONFIDENT_REELS conf=0.9 classifyMs=1 fsReel=true fbInt=true signals=[chrome:fb_reels_internal]`).

## Environment Limitation

Live hardware verification was completed on **Infinix Hot 20S (Android 12, Facebook `591.1.0.61.56`)** via Wireless Debugging. No other OEM devices (Samsung/Xiaomi/Oppo/Vivo/Pixel) or Android emulators were available, so multi-OEM / multi-API live testing remains pending.
