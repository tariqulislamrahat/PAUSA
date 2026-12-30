# PAUSA — Safe Recovery & System Limitations

PAUSA is a voluntary digital wellbeing utility, not a device-administration or anti-uninstall lock.

## Lifecycle Scenarios

### Accessibility Service stops
- `ServiceHealthMonitor` updates immediately on `onUnbind()` / `onDestroy()`.
- The Dashboard reports **Detection service unavailable** rather than claiming protection is active.
- Re-enable **PAUSA Guard** in Android **Settings -> Accessibility** to resume detection.

### App process is terminated
- Active session timestamps are persisted in DataStore (never solely in an Activity timer).
- `SessionExpiryWorker` (WorkManager) schedules a safety-net completion check.
- Reopening PAUSA calls `SessionManager.restoreAndEvaluate()` and resumes the exact remaining countdown.

### Device restart
- `BootReceiver` handles `BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, and `TIMEZONE_CHANGED`.
- Cross-reboot remaining time reconciles against the persisted `endWallMs` and re-anchors monotonic `elapsedRealtime()` with the new `Settings.Global.BOOT_COUNT`.

### Clock rollback during an active session
- Within the same boot cycle, remaining time is computed from `SystemClock.elapsedRealtime()` relative to the anchored baseline, so setting the wall clock backward cannot extend an active session.

### Permissions revoked or uninstallation
- Ordinary Android applications cannot prevent a user from revoking Accessibility permissions, force-stopping the app, or uninstalling it.
- PAUSA does not intercept Android Settings, emergency access, or legitimate uninstall flows.

## Emergency Recovery

1. **Leave the overlay:** Press **Home** or **Recents**. The overlay hides automatically whenever you switch away from supported social apps.
2. **Disable feed blocking:** Open **Settings -> Accessibility -> PAUSA Guard** and toggle it off.
3. **Clear stuck state:** Open Android **Settings → Apps → PAUSA → Storage & cache → Clear storage** (this resets all local preferences, active session state, and history).
