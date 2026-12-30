package com.scratch.pausa.domain.usecase

import com.scratch.pausa.core.common.AppInfoHelper
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.InstalledAppInfo
import javax.inject.Inject

class DiscoverSupportedAppsUseCase @Inject constructor(
    private val appInfoHelper: AppInfoHelper
) {
    operator fun invoke(
        selectedAppIds: Set<String>,
        hasAccessibilityPermission: Boolean,
        forceRefresh: Boolean = false
    ): List<InstalledAppInfo> {
        return SupportedApp.entries.map { supportedApp ->
            val installed = appInfoHelper.resolveInstalledApp(
                supportedApp = supportedApp,
                forceRefresh = forceRefresh
            )
            val capability = when {
                installed == null -> DetectionCapability.DETECTION_NOT_VERIFIED
                !hasAccessibilityPermission -> DetectionCapability.PERMISSION_UNAVAILABLE
                else -> supportedApp.detectorCapability
            }
            InstalledAppInfo(
                app = supportedApp,
                displayName = installed?.label ?: supportedApp.displayName,
                packageName = installed?.packageName ?: supportedApp.packageNames.first(),
                versionName = installed?.versionName,
                icon = installed?.icon,
                iconBitmap = installed?.iconBitmap,
                isInstalled = installed != null,
                isSelected = supportedApp.id in selectedAppIds,
                capability = capability
            )
        }
    }
}
