package com.scratch.pausa.core.permissions

data class PermissionSnapshot(
    val isAccessibilityEnabled: Boolean,
    val isAccessibilityServiceConnected: Boolean,
    val areNotificationsGranted: Boolean,
    val notificationsRequiredByOs: Boolean
) {
    val isProtectionReady: Boolean
        get() = isAccessibilityEnabled && isAccessibilityServiceConnected
}
