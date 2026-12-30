package com.scratch.pausa.presentation.protectedapps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.data.repository.SettingsRepository
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.InstalledAppInfo
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.usecase.DiscoverSupportedAppsUseCase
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

data class ProtectedAppsUiState(
    val apps: List<InstalledAppInfo> = emptyList(),
    val mode: ProtectionMode = ProtectionMode.NORMAL,
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap(),
    val isLocked: Boolean = false,
    val isSessionActive: Boolean = false,
    val hasAccessibilityPermission: Boolean = false
)

@HiltViewModel
class ProtectedAppsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val sessionManager: SessionManager,
    private val permissionMonitor: PermissionMonitor,
    private val serviceHealthMonitor: ServiceHealthMonitor,
    private val discoverSupportedApps: DiscoverSupportedAppsUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProtectedAppsUiState())
    val uiState: StateFlow<ProtectedAppsUiState> = _uiState.asStateFlow()

    private val refreshNonce = MutableStateFlow(0)
    private var cachedApps: List<InstalledAppInfo> = emptyList()
    private var cachedHasPermission: Boolean = false

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow.map { it.selectedAppIds }.distinctUntilChanged(),
                sessionManager.state.map {
                    Triple(it.isStrictActive, it.activeSession?.protectedAppIds, it.isActive)
                }.distinctUntilChanged(),
                serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
                refreshNonce
            ) { prefIds, sessionInfo, _, _ ->
                Triple(sessionInfo.second ?: prefIds, sessionInfo.first, sessionInfo.third)
            }.collect { (activeIds, isStrictLocked, isActive) ->
                val (hasPerm, apps) = withContext(Dispatchers.IO) {
                    val ready = permissionMonitor.getSnapshot().isProtectionReady
                    val list = discoverSupportedApps(
                        selectedAppIds = activeIds,
                        hasAccessibilityPermission = ready
                    )
                    Pair(ready, list)
                }
                cachedHasPermission = hasPerm
                cachedApps = apps
                _uiState.update {
                    it.copy(
                        apps = apps,
                        isLocked = isStrictLocked,
                        isSessionActive = isActive,
                        hasAccessibilityPermission = hasPerm
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow.map { Pair(it.protectionMode, it.appBlockConfigs) }
                    .distinctUntilChanged(),
                sessionManager.state.map { Pair(it.activeSession?.mode, it.activeSession?.appBlockConfigs) }
                    .distinctUntilChanged()
            ) { (prefMode, prefConfigs), (activeMode, activeConfigs) ->
                Pair(activeMode ?: prefMode, activeConfigs ?: prefConfigs)
            }.collect { (mode, configs) ->
                _uiState.update {
                    it.copy(
                        apps = cachedApps,
                        mode = mode,
                        appBlockConfigs = configs,
                        hasAccessibilityPermission = cachedHasPermission
                    )
                }
            }
        }
    }

    fun refresh() {
        refreshNonce.update { it + 1 }
    }

    fun toggleApp(appId: String, selected: Boolean) {
        if (_uiState.value.isLocked) return
        viewModelScope.launch {
            val applied = sessionManager.updateActiveNormalAppSelection(appId, selected)
            if (applied) {
                settingsRepository.toggleAppSelection(appId, selected)
            }
        }
    }

    fun setAppBlockConfig(appId: String, config: AppBlockConfig) {
        if (_uiState.value.mode == ProtectionMode.STRICT || _uiState.value.isLocked) return
        viewModelScope.launch {
            settingsRepository.setAppBlockConfig(appId, config)
            sessionManager.updateActiveNormalConfig(appId, config)
        }
    }
}
