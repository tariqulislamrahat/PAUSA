package com.scratch.pausa.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.QuickPreset
import com.scratch.pausa.domain.model.SessionDurationPreset
import com.scratch.pausa.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.pausaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pausa_preferences"
)

data class UserPreferences(
    val onboardingCompleted: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColorEnabled: Boolean = false,
    val defaultDurationMinutes: Int = SessionDurationPreset.THIRTY_MIN.minutes,
    val protectionMode: ProtectionMode = ProtectionMode.NORMAL,
    val hapticsEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val diagnosticModeEnabled: Boolean = false,
    val selectedAppIds: Set<String> = SupportedApp.entries
        .filter { it.defaultSelected }
        .map { it.id }
        .toSet(),
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap()
) {
    fun configFor(appId: String): AppBlockConfig =
        appBlockConfigs[appId] ?: AppBlockConfig.REELS_ONLY
}

@Singleton
class PausaPreferences @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    val dataStore: DataStore<Preferences> get() = context.pausaDataStore

    object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR_ENABLED = booleanPreferencesKey("dynamic_color_enabled")
        val DEFAULT_DURATION_MINUTES = intPreferencesKey("default_duration_minutes")
        val PROTECTION_MODE = stringPreferencesKey("protection_mode_v5")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val DIAGNOSTIC_MODE_ENABLED = booleanPreferencesKey("diagnostic_mode_enabled")
        val SELECTED_APP_IDS = stringSetPreferencesKey("selected_app_ids")
        val APP_BLOCK_CONFIGS = stringSetPreferencesKey("app_block_configs_v5")

        // Active commitment session snapshot (atomic write/clear in DataStore)
        val SESSION_ID = stringPreferencesKey("session_id")
        val SESSION_STATUS = stringPreferencesKey("session_status")
        val SESSION_MODE = stringPreferencesKey("session_mode_v5")
        val SESSION_START_WALL_MS = longPreferencesKey("session_start_wall_ms")
        val SESSION_END_WALL_MS = longPreferencesKey("session_end_wall_ms")
        val SESSION_DURATION_MS = longPreferencesKey("session_duration_ms")
        val SESSION_ANCHOR_ELAPSED_MS = longPreferencesKey("session_anchor_elapsed_ms")
        val SESSION_ANCHOR_REMAINING_MS = longPreferencesKey("session_anchor_remaining_ms")
        val SESSION_BOOT_COUNT = intPreferencesKey("session_boot_count")
        val SESSION_PROTECTED_APP_IDS = stringSetPreferencesKey("session_protected_app_ids")
        val SESSION_LOCKED_APP_CONFIGS = stringSetPreferencesKey("session_locked_app_configs_v5")
        val SESSION_UNACKNOWLEDGED_COMPLETION_ID =
            stringPreferencesKey("session_unacknowledged_completion_id")
    }

    val userPreferencesFlow: Flow<UserPreferences> = dataStore.data.map { prefs ->
        val defaultApps = SupportedApp.entries
            .filter { it.defaultSelected }
            .map { it.id }
            .toSet()
        val themeMode = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] }
            ?: ThemeMode.LIGHT
        val rawDuration = prefs[Keys.DEFAULT_DURATION_MINUTES]
            ?: SessionDurationPreset.THIRTY_MIN.minutes
        val safeDuration = if (SessionDurationPreset.isValidDurationMinutes(rawDuration)) {
            rawDuration
        } else {
            SessionDurationPreset.THIRTY_MIN.minutes
        }
        val mode = ProtectionMode.entries.firstOrNull { it.name == prefs[Keys.PROTECTION_MODE] }
            ?: ProtectionMode.NORMAL
        val safeApps = prefs[Keys.SELECTED_APP_IDS]
            ?.filter { SupportedApp.fromId(it) != null }
            ?.toSet()
            ?: defaultApps
        val configs = AppCategoryLabels.decodeConfigMap(prefs[Keys.APP_BLOCK_CONFIGS])

        UserPreferences(
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeMode = themeMode,
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR_ENABLED] ?: false,
            defaultDurationMinutes = safeDuration,
            protectionMode = mode,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            diagnosticModeEnabled = prefs[Keys.DIAGNOSTIC_MODE_ENABLED] ?: false,
            selectedAppIds = safeApps,
            appBlockConfigs = configs
        )
    }.distinctUntilChanged()

    suspend fun setOnboardingCompleted(completed: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setThemeMode(themeMode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = themeMode.name }
    }

    suspend fun setDynamicColorEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR_ENABLED] = enabled }
    }

    suspend fun setDefaultDurationMinutes(minutes: Int) {
        if (!SessionDurationPreset.isValidDurationMinutes(minutes)) return
        dataStore.edit { it[Keys.DEFAULT_DURATION_MINUTES] = minutes }
    }

    suspend fun setProtectionMode(mode: ProtectionMode) {
        dataStore.edit { it[Keys.PROTECTION_MODE] = mode.name }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HAPTICS_ENABLED] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setDiagnosticModeEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DIAGNOSTIC_MODE_ENABLED] = enabled }
    }

    suspend fun toggleAppSelection(appId: String, selected: Boolean) {
        if (SupportedApp.fromId(appId) == null) return
        dataStore.edit { prefs ->
            val current = prefs[Keys.SELECTED_APP_IDS]
                ?.filter { SupportedApp.fromId(it) != null }
                ?.toMutableSet()
                ?: SupportedApp.entries.filter { it.defaultSelected }.map { it.id }.toMutableSet()
            if (selected) current.add(appId) else current.remove(appId)
            prefs[Keys.SELECTED_APP_IDS] = current
        }
    }

    suspend fun setAppBlockConfig(appId: String, config: AppBlockConfig) {
        if (SupportedApp.fromId(appId) == null) return
        dataStore.edit { prefs ->
            val map = AppCategoryLabels.decodeConfigMap(prefs[Keys.APP_BLOCK_CONFIGS]).toMutableMap()
            map[appId] = config
            prefs[Keys.APP_BLOCK_CONFIGS] = AppCategoryLabels.encodeConfigMap(map)
        }
    }

    /**
     * Applies a quick-start preset duration WITHOUT overwriting the user's explicit
     * per-app Feed / Reels preferences configured in Protected Apps.
     */
    suspend fun applyQuickPreset(preset: QuickPreset, @Suppress("UNUSED_PARAMETER") currentMode: ProtectionMode) {
        dataStore.edit { prefs ->
            prefs[Keys.DEFAULT_DURATION_MINUTES] = preset.durationMinutes
        }
    }
}
