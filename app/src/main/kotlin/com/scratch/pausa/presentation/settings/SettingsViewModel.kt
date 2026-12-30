package com.scratch.pausa.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.common.AppInfoHelper
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.data.local.UserPreferences
import com.scratch.pausa.data.repository.SettingsRepository
import com.scratch.pausa.domain.model.ThemeMode
import com.scratch.pausa.session.manager.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val isSessionActive: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isServiceConnected: Boolean = false,
    val appVersionName: String = "6.0.0"
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val sessionManager: SessionManager,
    private val permissionMonitor: PermissionMonitor,
    private val serviceHealthMonitor: ServiceHealthMonitor,
    appInfoHelper: AppInfoHelper
) : ViewModel() {

    private val versionName = appInfoHelper.getSelfVersionName()
    private val refreshNonce = MutableStateFlow(0)

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepository.preferencesFlow,
        sessionManager.state.map { it.isActive }.distinctUntilChanged(),
        serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
        refreshNonce
    ) { prefs, isActive, connected, _ ->
        val permissions = permissionMonitor.getSnapshot()
        SettingsUiState(
            preferences = prefs,
            isSessionActive = isActive,
            isAccessibilityEnabled = permissions.isAccessibilityEnabled,
            isServiceConnected = connected,
            appVersionName = versionName
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(appVersionName = versionName)
    )

    fun refresh() {
        refreshNonce.update { it + 1 }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColorEnabled(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHapticsEnabled(enabled) }
    }
}
