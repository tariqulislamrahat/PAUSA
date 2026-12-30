package com.scratch.pausa.session.model

import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.ProtectionMode

enum class SessionStatus {
    INACTIVE,
    ACTIVE,
    COMPLETED,
    CANCELLED
}

/**
 * Immutable snapshot of an active commitment session.
 * Persists both the operating mode (NORMAL / STRICT) and locked per-app Feed/Reels configs
 * so process termination or device reboot can never weaken or alter an active commitment.
 */
data class ActiveSession(
    val id: String,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMs: Long,
    val anchorElapsedMs: Long,
    val anchorRemainingMs: Long,
    val bootCount: Int,
    val protectedAppIds: Set<String>,
    val status: SessionStatus,
    val mode: ProtectionMode = ProtectionMode.NORMAL,
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap()
) {
    val durationMinutes: Int get() = (durationMs / 60_000L).toInt().coerceAtLeast(1)

    fun configFor(appId: String): AppBlockConfig =
        appBlockConfigs[appId] ?: AppBlockConfig.REELS_ONLY

    fun isValid(): Boolean =
        id.isNotBlank() &&
            startWallMs > 0L &&
            durationMs > 0L &&
            endWallMs > startWallMs &&
            anchorRemainingMs >= 0L &&
            protectedAppIds.isNotEmpty()
}
