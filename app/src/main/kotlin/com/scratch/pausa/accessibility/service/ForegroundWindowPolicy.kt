package com.scratch.pausa.accessibility.service

import android.view.accessibility.AccessibilityEvent

/**
 * Pure, testable policy preventing PAUSA's own TYPE_ACCESSIBILITY_OVERLAY window
 * from ever being mistaken for the user opening PAUSA or leaving a protected app
 * (which previously caused an infinite show -> hide -> show blinking loop).
 */
object ForegroundWindowPolicy {

    enum class SelfPackageAction {
        /** Event came from our own overlay window — ignore completely. */
        IGNORE_SELF_OVERLAY,
        /** User genuinely opened PAUSA's MainActivity — hide overlay and reset. */
        USER_OPENED_PAUSA
    }

    fun classifySelfPackageEvent(
        eventType: Int,
        eventClassName: String?,
        isMainActivityVisible: Boolean
    ): SelfPackageAction {
        if (isMainActivityVisible) return SelfPackageAction.USER_OPENED_PAUSA
        if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventClassName?.contains("MainActivity", ignoreCase = true) == true
        ) {
            return SelfPackageAction.USER_OPENED_PAUSA
        }
        return SelfPackageAction.IGNORE_SELF_OVERLAY
    }

    fun isDismissedExpired(dismissedAtMs: Long, nowMs: Long, ttlMs: Long = 650L): Boolean =
        nowMs - dismissedAtMs >= ttlMs

    fun isTransientSystemPackage(pkg: String): Boolean {
        if (pkg == "android") return true
        val lower = pkg.lowercase()
        if (lower.contains("launcher") && !lower.contains("smartpanel")) return false
        return lower.contains("inputmethod") ||
            lower.contains("honeyboard") ||
            lower.contains("swiftkey") ||
            lower.contains("gboard") ||
            lower.contains("cocktailbar") ||
            lower.contains("smartpanel") ||
            lower.contains("smartsidebar") ||
            lower.contains("freeform") ||
            lower.contains("upslide") ||
            lower.contains("aodservice") ||
            lower.contains("volumeui") ||
            lower.contains("systemui")
    }
}
