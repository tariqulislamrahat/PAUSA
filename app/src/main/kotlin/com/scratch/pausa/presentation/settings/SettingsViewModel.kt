package com.scratch.pausa.presentation.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.common.AppInfoHelper
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.data.repository.SettingsRepository
import com.scratch.pausa.domain.model.ThemeMode
import com.scratch.pausa.session.manager.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private data class SettingsPrefSlice(
    val themeMode: ThemeMode,
    val dynamicColorEnabled: Boolean,
    val selectedAppCount: Int,
    val hapticsEnabled: Boolean
)

@Immutable
data class SettingsUiState(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColorEnabled: Boolean = false,
    val selectedAppCount: Int = 0,
    val hapticsEnabled: Boolean = true,
    val isSessionActive: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isServiceConnected: Boolean = false,
    val isPermissionsLoaded: Boolean = false,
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
    private val _uiState = MutableStateFlow(SettingsUiState(appVersionName = versionName))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val refreshNonce = MutableStateFlow(0)

    init {
        val prefSliceFlow = settingsRepository.preferencesFlow
            .map {
                SettingsPrefSlice(
                    themeMode = it.themeMode,
                    dynamicColorEnabled = it.dynamicColorEnabled,
                    selectedAppCount = it.selectedAppIds.size,
                    hapticsEnabled = it.hapticsEnabled
                )
            }
            .distinctUntilChanged()

        viewModelScope.launch {
            combine(
                prefSliceFlow,
                sessionManager.state.map { it.isActive }.distinctUntilChanged()
            ) { prefs, isActive -> Pair(prefs, isActive) }
                .collect { (prefs, isActive) ->
                    _uiState.update { current ->
                        current.copy(
                            themeMode = prefs.themeMode,
                            dynamicColorEnabled = prefs.dynamicColorEnabled,
                            selectedAppCount = prefs.selectedAppCount,
                            hapticsEnabled = prefs.hapticsEnabled,
                            isSessionActive = isActive
                        )
                    }
                }
        }

        viewModelScope.launch {
            combine(
                serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
                refreshNonce
            ) { connected, _ -> connected }
                .collect { connected ->
                    val permissions = withContext(Dispatchers.IO) {
                        permissionMonitor.getSnapshot()
                    }
                    _uiState.update { current ->
                        current.copy(
                            isAccessibilityEnabled = permissions.isAccessibilityEnabled,
                            isServiceConnected = connected,
                            isPermissionsLoaded = true
                        )
                    }
                }
        }
    }

    fun refresh() {
        refreshNonce.update { it + 1 }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        _uiState.update { it.copy(dynamicColorEnabled = enabled) }
        viewModelScope.launch { settingsRepository.setDynamicColorEnabled(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _uiState.update { it.copy(hapticsEnabled = enabled) }
        viewModelScope.launch { settingsRepository.setHapticsEnabled(enabled) }
    }
}
