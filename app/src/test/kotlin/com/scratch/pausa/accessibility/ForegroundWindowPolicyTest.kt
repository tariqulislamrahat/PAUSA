package com.scratch.pausa.accessibility

import android.view.accessibility.AccessibilityEvent
import com.scratch.pausa.accessibility.service.ForegroundWindowPolicy
import com.scratch.pausa.accessibility.service.ForegroundWindowPolicy.SelfPackageAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the v6.0.0 blinking loop where PAUSA's own
 * TYPE_ACCESSIBILITY_OVERLAY window fired TYPE_WINDOWS_CHANGED / FrameLayout events
 * and accidentally dismissed itself.
 */
class ForegroundWindowPolicyTest {

    @Test
    fun selfOverlayWindowsChanged_isIgnored_notTreatedAsOpeningPausa() {
        assertEquals(
            SelfPackageAction.IGNORE_SELF_OVERLAY,
            ForegroundWindowPolicy.classifySelfPackageEvent(
                eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                eventClassName = "android.widget.FrameLayout",
                isMainActivityVisible = false
            )
        )
        assertEquals(
            SelfPackageAction.IGNORE_SELF_OVERLAY,
            ForegroundWindowPolicy.classifySelfPackageEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventClassName = "android.widget.FrameLayout",
                isMainActivityVisible = false
            )
        )
        assertEquals(
            SelfPackageAction.IGNORE_SELF_OVERLAY,
            ForegroundWindowPolicy.classifySelfPackageEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                eventClassName = "android.widget.TextView",
                isMainActivityVisible = false
            )
        )
    }

    @Test
    fun genuineMainActivityTransition_closesOverlay() {
        assertEquals(
            SelfPackageAction.USER_OPENED_PAUSA,
            ForegroundWindowPolicy.classifySelfPackageEvent(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventClassName = "com.scratch.pausa.MainActivity",
                isMainActivityVisible = false
            )
        )
        assertEquals(
            SelfPackageAction.USER_OPENED_PAUSA,
            ForegroundWindowPolicy.classifySelfPackageEvent(
                eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                eventClassName = null,
                isMainActivityVisible = true
            )
        )
    }

    @Test
    fun dismissedSafeguard_expiresAfterShortGracePeriod() {
        assertFalse(ForegroundWindowPolicy.isDismissedExpired(dismissedAtMs = 1_000L, nowMs = 1_400L))
        assertTrue(ForegroundWindowPolicy.isDismissedExpired(dismissedAtMs = 1_000L, nowMs = 1_650L))
    }

    @Test
    fun transientSystemPackages_doNotClearOverlay() {
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("android"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.google.android.inputmethod.latin"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.android.systemui"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.samsung.android.honeyboard"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.samsung.android.app.cocktailbarservice"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.touchtype.swiftkey"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.transsion.smartpanel"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.coloros.smartsidebar"))
        assertTrue(ForegroundWindowPolicy.isTransientSystemPackage("com.vivo.upslide"))
        assertFalse(ForegroundWindowPolicy.isTransientSystemPackage("com.transsion.hilauncher"))
        assertFalse(ForegroundWindowPolicy.isTransientSystemPackage("com.sec.android.app.launcher"))
        assertFalse(ForegroundWindowPolicy.isTransientSystemPackage("com.google.android.apps.nexuslauncher"))
        assertFalse(ForegroundWindowPolicy.isTransientSystemPackage("com.instagram.android"))
    }
}
