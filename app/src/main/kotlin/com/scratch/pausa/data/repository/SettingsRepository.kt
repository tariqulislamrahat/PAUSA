package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.PausaPreferences
import com.scratch.pausa.data.local.UserPreferences
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.QuickPreset
import com.scratch.pausa.domain.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.shareIn
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val preferences: PausaPreferences
) {
    private val shareScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * Single shared preference stream so DataStore decoding happens once per write
     * instead of duplicating across MainActivity and every ViewModel.
     * Uses shareIn(replay = 1) instead of stateIn so callers accurately detect first load.
     */
    val preferencesFlow: Flow<UserPreferences> = preferences.userPreferencesFlow
        .distinctUntilChanged()
        .shareIn(
            scope = shareScope,
            started = SharingStarted.WhileSubscribed(
                stopTimeoutMillis = 5_000L,
                replayExpirationMillis = Long.MAX_VALUE
            ),
            replay = 1
        )

    suspend fun setOnboardingCompleted(completed: Boolean) =
        preferences.setOnboardingCompleted(completed)

    suspend fun setThemeMode(themeMode: ThemeMode) =
        preferences.setThemeMode(themeMode)

    suspend fun setDynamicColorEnabled(enabled: Boolean) =
        preferences.setDynamicColorEnabled(enabled)

    suspend fun setDefaultDurationMinutes(minutes: Int) =
        preferences.setDefaultDurationMinutes(minutes)

    suspend fun setProtectionMode(mode: ProtectionMode) =
        preferences.setProtectionMode(mode)

    suspend fun setHapticsEnabled(enabled: Boolean) =
        preferences.setHapticsEnabled(enabled)

    suspend fun setNotificationsEnabled(enabled: Boolean) =
        preferences.setNotificationsEnabled(enabled)

    suspend fun setDiagnosticModeEnabled(enabled: Boolean) =
        preferences.setDiagnosticModeEnabled(enabled)

    suspend fun toggleAppSelection(appId: String, selected: Boolean) =
        preferences.toggleAppSelection(appId, selected)

    suspend fun setAppBlockConfig(appId: String, config: AppBlockConfig) =
        preferences.setAppBlockConfig(appId, config)

    suspend fun applyQuickPreset(preset: QuickPreset, currentMode: ProtectionMode) =
        preferences.applyQuickPreset(preset, currentMode)
}
