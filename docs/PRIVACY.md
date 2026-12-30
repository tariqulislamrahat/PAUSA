# PAUSA — Privacy & Local Data

PAUSA operates strictly locally on your Android device.

## Manifest Guarantees

- **No `INTERNET` permission:** Android enforces that PAUSA cannot transmit any data over the network.
- **Local sinkhole `BIND_VPN_SERVICE`:** When Feed, Reels, or Strict blocking is active (and the user grants Android VPN consent), `PausaVpnService` routes only those blocked apps' packages (`addAllowedApplication`) into an offline in-memory sinkhole and immediately discards packets. No traffic is forwarded, inspected, or logged, and all other apps bypass the VPN completely.
- **No `QUERY_ALL_PACKAGES` permission:** Only supported social app package IDs are declared under `<queries>`.
- **No `SYSTEM_ALERT_WINDOW` permission:** Blocking uses Android's built-in `TYPE_ACCESSIBILITY_OVERLAY`.
- **No `PACKAGE_USAGE_STATS` permission:** Active supported apps are observed via `PAUSA Guard` (`AccessibilityService`) only.
- **`FOREGROUND_SERVICE_SPECIAL_USE`:** Runs `PausaMonitorService` strictly while a voluntary session is active to keep session monitoring alive.
- **No `KILL_BACKGROUND_PROCESSES` permission:** Removed after `v6.0.0` switched to the interactive blocking popup (`Close App` navigates Home without force-stopping).
- **No cloud backup (`android:allowBackup="false"`):** Local Room history and DataStore state are excluded from cloud backup and device-to-device transfer in `backup_rules.xml` and `data_extraction_rules.xml`.
- **Transitive WorkManager permissions:** `androidx.work:work-runtime-ktx` merges `WAKE_LOCK` and `ACCESS_NETWORK_STATE` for background expiry reconciliation. PAUSA itself performs no network calls.

## Accessibility Service Data Handling

During an active session, `PausaAccessibilityService` inspects node trees **only** for user-selected supported apps:

- `com.instagram.android`
- `com.facebook.katana`
- `com.google.android.youtube`
- `com.zhiliaoapp.musically` / `com.ss.android.ugc.trill`

In **Normal** mode, PAUSA constructs an ephemeral `FeedNodeSnapshot` strictly from visible, on-screen nodes containing only:

- View resource IDs and explicit selected-tab IDs
- Widget class names
- Scrollable / pager / editable flags
- Exact matches against generic UI chrome labels (e.g., `reels`, `shorts`, `for you`, `following`, `home`, `profile`, `search`, `direct`)

In **Strict** mode, blocking operates at the app level without needing section-level classification.

Arbitrary text (private messages, captions, comments, usernames, search queries, passwords) is discarded immediately and never retained, logged, or stored. Development-only detector logs (`PAUSA_DETECTOR`) are gated strictly by `BuildConfig.DEBUG` and emit technical signals only.

## Local Storage

- **DataStore (`pausa_preferences`):** UI preferences, selected app IDs, mode (`Normal` / `Strict`), per-app `Reels only` / `Feed & Reels (full app)` / `Neither` configs, and active session snapshot.
- **Room (`pausa_local.db`):** Chronological session history (`session_history`) and real blocking counts (`blocking_events`). History and insights can be cleared from inside the app.
