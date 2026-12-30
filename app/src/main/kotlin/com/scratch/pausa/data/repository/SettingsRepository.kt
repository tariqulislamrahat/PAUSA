package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.PausaPreferences
import com.scratch.pausa.data.local.UserPreferences
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.QuickPreset
import com.scratch.pausa.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val preferences: PausaPreferences
) {
    val preferencesFlow: Flow<UserPreferences> = preferences.userPreferencesFlow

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
