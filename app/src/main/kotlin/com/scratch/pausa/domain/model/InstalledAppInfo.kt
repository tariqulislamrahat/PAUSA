package com.scratch.pausa.domain.model

import android.graphics.drawable.Drawable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import com.scratch.pausa.core.common.SupportedApp

enum class DetectionCapability(val label: String) {
    VERIFIED("Detection supported"),
    DETECTION_NOT_VERIFIED("Detection not verified on hardware"),
    PERMISSION_UNAVAILABLE("Permission unavailable")
}

@Immutable
data class InstalledAppInfo(
    val app: SupportedApp,
    val displayName: String,
    val packageName: String,
    val versionName: String?,
    val icon: Drawable?,
    val iconBitmap: ImageBitmap? = null,
    val isInstalled: Boolean,
    val isSelected: Boolean,
    val capability: DetectionCapability
) {
    fun statusSummary(hasAccessibilityPermission: Boolean): String {
        return when {
            !isInstalled -> "Not installed"
            !hasAccessibilityPermission -> "Permission unavailable"
            isSelected && capability == DetectionCapability.DETECTION_NOT_VERIFIED ->
                "Selected · Detection not verified"
            isSelected && capability == DetectionCapability.VERIFIED ->
                "Selected · Detection supported"
            capability == DetectionCapability.DETECTION_NOT_VERIFIED ->
                "Detection not verified"
            else -> capability.label
        }
    }
}
