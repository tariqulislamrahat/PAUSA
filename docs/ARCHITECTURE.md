# PAUSA — Architecture Overview

**Application:** PAUSA  
**Studio:** SCRATCH  
**Application ID:** `com.scratch.pausa`  
**Minimum SDK:** 26 (Android 8.0)  
**Target / Compile SDK:** 36 (Android 16)  

## Product Principles

- **Selective intervention:** Target endless scrolling feeds (Feed, Reels, Shorts, TikTok vertical feed) while keeping ordinary app features (messages, search, profiles, normal videos) accessible.
- **Offline-first and private:** Zero `INTERNET` permission, zero accounts, zero analytics, and zero ads. Only structural accessibility signals are inspected transiently in memory; user content is never retained or logged.
- **Honest status reporting:** Clearly distinguish between installed, enabled, verified, and unverified detectors. Never report protection as active when the Accessibility Service is unavailable.
- **Voluntary commitment:** Session state persists across app closure and device restart without deceptive anti-uninstall mechanisms or obstructing Android system recovery.
- **Google Pixel-inspired visual identity:** Calm sage-green Material 3 / Material You palette with dynamic color support on Android 12+ and Roboto typography with tabular numerals.

## Package Structure

```text
app/src/main/kotlin/com/scratch/pausa/
├── PausaApplication.kt       Hilt application root and notification channels
├── MainActivity.kt           Edge-to-edge host, splash handoff, and navigation root
├── di/                       Hilt SingletonComponent bindings
├── core/
│   ├── design/               Color, theme, typography, shape, icons, and shared M3 components
│   ├── common/               TimeProvider, SupportedApp registry, DurationFormatter, DeveloperConfig
│   └── permissions/          PermissionStatus and live PermissionMonitor
├── data/
│   ├── local/                DataStore preferences and Room database
│   └── repository/           Settings, session history, and insights repositories
├── domain/
│   ├── model/                ProtectionMode, AppBlockConfig, SessionDuration, DetectionResult, etc.
│   └── usecase/              ComputeProtectionStatusUseCase, DiscoverSupportedAppsUseCase
├── session/
│   ├── model/                ActiveSession and SessionState
│   ├── repository/           Atomic DataStore session persistence
│   └── manager/              SessionManager (monotonic + wall-clock) and SessionNotificationHelper
├── accessibility/
│   ├── service/              PausaAccessibilityService, ForegroundWindowPolicy, ServiceHealthMonitor
│   ├── detection/            FeedDetector, FeedNodeSnapshot, FeedRuleEngine, platform detectors
│   └── overlay/              BlockingOverlayManager (TYPE_ACCESSIBILITY_OVERLAY) and MediaPauseHelper
├── system/
│   ├── network/              AppNetworkBlockPolicy and AppNetworkBlockController
│   ├── service/              PausaMonitorService and local per-app PausaVpnService
│   ├── receiver/             BootReceiver (boot, package replace, clock/timezone changes)
│   └── lifecycle/            SessionExpiryWorker (WorkManager expiry reconciliation)
└── presentation/
    ├── navigation/           PausaNavHost (3 primary tabs and secondary routes)
    ├── splash/               PAUSA splash screen with SCRATCH studio credit
    ├── onboarding/           3-step introduction
    ├── permissions/          Permission setup with live refresh on resume
    ├── dashboard/            Home screen (inactive/active states, presets, duration selector)
    ├── protectedapps/        Per-app Feed and Reels configuration
    ├── settings/             Appearance, protection, privacy, and recovery screens
    └── history/              Chronological local session and block history
```

## Key Technical Decisions

1. **Zero `INTERNET` permission:** Offline operation is enforced by the Android OS manifest sandbox.
2. **Minimal permissions:** Declares only `BIND_ACCESSIBILITY_SERVICE`, `BIND_VPN_SERVICE` (local offline per-app sinkhole for blocked apps only), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `RECEIVE_BOOT_COMPLETED`, and `POST_NOTIFICATIONS` (optional on API 33+). `TYPE_ACCESSIBILITY_OVERLAY` avoids `SYSTEM_ALERT_WINDOW`, and `AccessibilityService` window events avoid `PACKAGE_USAGE_STATS`.
3. **Explicit `<queries>` visibility:** Lists only supported social app package names (`com.instagram.android`, `com.facebook.katana`, `com.google.android.youtube`, `com.zhiliaoapp.musically`, `com.ss.android.ugc.trill`) instead of `QUERY_ALL_PACKAGES`.
4. **Reboot-safe monotonic timing:** Persists `startWallMs`, `endWallMs`, `durationMs`, `startElapsedRealtimeMs`, and `BOOT_COUNT`. Within the same boot cycle, countdown uses `elapsedRealtime()`; across reboots, it reconciles against `endWallMs` and re-anchors monotonic state.
5. **Dual-layer pure-Kotlin detection:** Combines navigation-control click matching (Layer 1) with ephemeral destination snapshots (Layer 2) containing only allowlisted chrome labels, view IDs, class names, selection states, and geometry ratios. Ambiguous screens classify as `UNKNOWN` and are never blocked in Normal Mode.
6. **Native overlay (`TYPE_ACCESSIBILITY_OVERLAY`):** Avoids `ComposeView` lifecycle owners inside `AccessibilityService`, blocks underlying touch input while mounted, and cleans up synchronously on service teardown.
7. **Background reliability:** `PausaMonitorService` is started only while `MainActivity` is visible (avoiding Android 12+ background foreground-service start restrictions), while system-bound `PausaAccessibilityService` and `WorkManager` enforce protection and expiry in the background.
8. **Bundled vector drawables:** Adaptive icons and vector assets are bundled locally in `res/drawable/` for crisp offline rendering and small release size.
