package com.scratch.pausa.domain

import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.core.permissions.PermissionSnapshot
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.InstalledAppInfo
import com.scratch.pausa.domain.model.ProtectionStatusType
import com.scratch.pausa.domain.usecase.ComputeProtectionStatusUseCase
import com.scratch.pausa.session.manager.SessionRuntimeState
import com.scratch.pausa.session.model.ActiveSession
import com.scratch.pausa.session.model.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ComputeProtectionStatusUseCaseTest {

    private val useCase = ComputeProtectionStatusUseCase()

    private val sampleApp = InstalledAppInfo(
        app = SupportedApp.INSTAGRAM,
        displayName = "Instagram",
        packageName = "com.instagram.android",
        versionName = "1.0",
        icon = null,
        isInstalled = true,
        isSelected = true,
        capability = DetectionCapability.DETECTION_NOT_VERIFIED
    )

    private val readyPerms = PermissionSnapshot(
        isAccessibilityEnabled = true,
        isAccessibilityServiceConnected = true,
        areNotificationsGranted = true,
        notificationsRequiredByOs = true
    )

    @Test
    fun returnsPermissionRequiredWhenAccessibilityDisabled() {
        val status = useCase(
            permissions = readyPerms.copy(isAccessibilityEnabled = false),
            sessionState = SessionRuntimeState(),
            selectedInstalledApps = listOf(sampleApp)
        )
        assertEquals(ProtectionStatusType.PERMISSION_REQUIRED, status.type)
    }

    @Test
    fun returnsServiceUnavailableWhenEnabledButNotConnected() {
        val status = useCase(
            permissions = readyPerms.copy(isAccessibilityServiceConnected = false),
            sessionState = SessionRuntimeState(),
            selectedInstalledApps = listOf(sampleApp)
        )
        assertEquals(ProtectionStatusType.SERVICE_UNAVAILABLE, status.type)
    }

    @Test
    fun returnsActiveWhenServiceConnectedAndSessionRunningWithApps() {
        val activeSession = ActiveSession(
            id = "s-1",
            startWallMs = 1_000L,
            endWallMs = 61_000L,
            durationMs = 60_000L,
            anchorElapsedMs = 100L,
            anchorRemainingMs = 60_000L,
            bootCount = 1,
            protectedAppIds = setOf("instagram"),
            status = SessionStatus.ACTIVE
        )
        val status = useCase(
            permissions = readyPerms,
            sessionState = SessionRuntimeState(activeSession = activeSession, remainingMs = 30_000L),
            selectedInstalledApps = listOf(sampleApp)
        )
        assertEquals(ProtectionStatusType.ACTIVE, status.type)
    }

    @Test
    fun returnsPartiallyAvailableWhenNoInstalledAppsSelected() {
        val status = useCase(
            permissions = readyPerms,
            sessionState = SessionRuntimeState(),
            selectedInstalledApps = emptyList()
        )
        assertEquals(ProtectionStatusType.PARTIALLY_AVAILABLE, status.type)
    }

    @Test
    fun returnsCompletedWhenCompletionDialogPending() {
        val status = useCase(
            permissions = readyPerms,
            sessionState = SessionRuntimeState(showCompletionDialog = true),
            selectedInstalledApps = listOf(sampleApp)
        )
        assertEquals(ProtectionStatusType.SESSION_COMPLETED, status.type)
    }

    @Test
    fun returnsReadyWhenIdleAndConfigured() {
        val status = useCase(
            permissions = readyPerms,
            sessionState = SessionRuntimeState(),
            selectedInstalledApps = listOf(sampleApp)
        )
        assertEquals(ProtectionStatusType.READY, status.type)
    }
}
