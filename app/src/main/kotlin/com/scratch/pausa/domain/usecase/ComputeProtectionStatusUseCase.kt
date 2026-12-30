package com.scratch.pausa.domain.usecase

import com.scratch.pausa.core.permissions.PermissionSnapshot
import com.scratch.pausa.domain.model.InstalledAppInfo
import com.scratch.pausa.domain.model.ProtectionStatus
import com.scratch.pausa.domain.model.ProtectionStatusType
import com.scratch.pausa.session.manager.SessionRuntimeState
import javax.inject.Inject

class ComputeProtectionStatusUseCase @Inject constructor() {
    operator fun invoke(
        permissions: PermissionSnapshot,
        sessionState: SessionRuntimeState,
        selectedInstalledApps: List<InstalledAppInfo>
    ): ProtectionStatus {
        return when {
            !permissions.isAccessibilityEnabled -> ProtectionStatus(
                type = ProtectionStatusType.PERMISSION_REQUIRED,
                label = "Accessibility permission required",
                detail = "Enable PAUSA Feed Protection in Android Settings to detect endless feeds."
            )

            !permissions.isAccessibilityServiceConnected -> ProtectionStatus(
                type = ProtectionStatusType.SERVICE_UNAVAILABLE,
                label = "Detection service unavailable",
                detail = "Enabled in Settings, but Android paused the service. Re-enable PAUSA Guard to resume."
            )

            sessionState.isActive -> {
                if (selectedInstalledApps.isEmpty()) {
                    ProtectionStatus(
                        type = ProtectionStatusType.PARTIALLY_AVAILABLE,
                        label = "Protection partially available",
                        detail = "Session is locked, but none of the selected apps are currently installed."
                    )
                } else {
                    ProtectionStatus(
                        type = ProtectionStatusType.ACTIVE,
                        label = "Protection active",
                        detail = "Settings are locked until this focus session ends."
                    )
                }
            }

            sessionState.showCompletionDialog -> ProtectionStatus(
                type = ProtectionStatusType.SESSION_COMPLETED,
                label = "Session completed",
                detail = "You made time for what matters."
            )

            selectedInstalledApps.isEmpty() -> ProtectionStatus(
                type = ProtectionStatusType.PARTIALLY_AVAILABLE,
                label = "Protection partially available",
                detail = "Select at least one installed social app before starting a session."
            )

            else -> ProtectionStatus(
                type = ProtectionStatusType.READY,
                label = "Ready to protect",
                detail = "Connected locally for supported app layouts."
            )
        }
    }
}
