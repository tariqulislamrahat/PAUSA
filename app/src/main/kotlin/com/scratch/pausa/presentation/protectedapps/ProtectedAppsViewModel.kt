package com.scratch.pausa.presentation.protectedapps

import android.content.Intent
import androidx.compose.runtime.Immutable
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
import com.scratch.pausa.system.network.AppNetworkBlockController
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

@Immutable
data class ProtectedAppsUiState(
    val apps: List<InstalledAppInfo> = emptyList(),
    val mode: ProtectionMode = ProtectionMode.NORMAL,
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap(),
    val isLocked: Boolean = false,
    val isSessionActive: Boolean = false,
    val hasAccessibilityPermission: Boolean = false,
    val vpnConsentRequired: Boolean = false,
    val isLoaded: Boolean = false
)

@HiltViewModel
class ProtectedAppsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val sessionManager: SessionManager,
    private val permissionMonitor: PermissionMonitor,
    private val serviceHealthMonitor: ServiceHealthMonitor,
    private val discoverSupportedApps: DiscoverSupportedAppsUseCase,
    private val appNetworkBlockController: AppNetworkBlockController
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProtectedAppsUiState())
    val uiState: StateFlow<ProtectedAppsUiState> = _uiState.asStateFlow()

    private val refreshSignal = MutableStateFlow(Pair(0, false))
    private var cachedAllApps: List<InstalledAppInfo>? = null
    private var cachedHasPermission: Boolean = false
    private var lastSystemRefreshKey: Pair<Boolean, Int>? = null

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow.map { it.selectedAppIds }.distinctUntilChanged(),
                sessionManager.state.map {
                    Triple(it.isStrictActive, it.activeSession?.protectedAppIds, it.isActive)
                }.distinctUntilChanged(),
                serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
                refreshSignal
            ) { prefIds, sessionInfo, isConnected, (nonce, forceRefresh) ->
                listOf(sessionInfo.second ?: prefIds, sessionInfo.first, sessionInfo.third, isConnected, nonce, forceRefresh)
            }.collect { values ->
                @Suppress("UNCHECKED_CAST")
                val activeIds = values[0] as Set<String>
                val isStrictLocked = values[1] as Boolean
                val isActive = values[2] as Boolean
                val isConnected = values[3] as Boolean
                val nonce = values[4] as Int
                val forceRefresh = values[5] as Boolean

                val systemKey = Pair(isConnected, nonce)
                val needsIoReload = cachedAllApps == null || forceRefresh || systemKey != lastSystemRefreshKey

                val (hasPerm, apps) = if (needsIoReload) {
                    withContext(Dispatchers.IO) {
                        val ready = permissionMonitor.getSnapshot().isProtectionReady
                        val list = discoverSupportedApps(
                            selectedAppIds = activeIds,
                            hasAccessibilityPermission = ready,
                            forceRefresh = forceRefresh
                        )
                        Pair(ready, list)
                    }.also { (ready, list) ->
                        cachedHasPermission = ready
                        cachedAllApps = list
                        lastSystemRefreshKey = systemKey
                    }
                } else {
                    // Pure in-memory update when only app selection changed (zero IPC during switch animation)
                    val remapped = cachedAllApps!!.map { info ->
                        val nowSelected = info.app.id in activeIds
                        if (info.isSelected == nowSelected) info else info.copy(isSelected = nowSelected)
                    }
                    cachedAllApps = remapped
                    Pair(cachedHasPermission, remapped)
                }

                _uiState.update { current ->
                    val nextApps = if (current.apps == apps) current.apps else apps
                    if (current.apps === nextApps &&
                        current.isLocked == isStrictLocked &&
                        current.isSessionActive == isActive &&
                        current.hasAccessibilityPermission == hasPerm &&
                        current.isLoaded
                    ) {
                        current
                    } else {
                        current.copy(
                            apps = nextApps,
                            isLocked = isStrictLocked,
                            isSessionActive = isActive,
                            hasAccessibilityPermission = hasPerm,
                            isLoaded = true
                        )
                    }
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
                _uiState.update { current ->
                    current.copy(
                        mode = mode,
                        appBlockConfigs = configs
                    )
                }
            }
        }

        viewModelScope.launch {
            appNetworkBlockController.vpnConsentRequired.collect { needed ->
                _uiState.update { current ->
                    if (current.vpnConsentRequired == needed) current else current.copy(vpnConsentRequired = needed)
                }
            }
        }
    }

    fun prepareVpnIntent(): Intent? = appNetworkBlockController.prepareVpnIntent()

    fun onVpnConsentResult(granted: Boolean) {
        appNetworkBlockController.onVpnConsentResult(granted)
    }

    fun refresh(forceRefresh: Boolean = true) {
        refreshSignal.update { Pair(it.first + 1, forceRefresh) }
    }

    fun toggleApp(appId: String, selected: Boolean) {
        val current = _uiState.value
        if (current.isLocked) return
        val previousApps = current.apps
        _uiState.update { state ->
            state.copy(
                apps = state.apps.map { app ->
                    if (app.app.id == appId) app.copy(isSelected = selected) else app
                }
            )
        }
        viewModelScope.launch {
            val applied = sessionManager.updateActiveNormalAppSelection(appId, selected)
            if (applied) {
                settingsRepository.toggleAppSelection(appId, selected)
            } else {
                _uiState.update { it.copy(apps = previousApps) }
            }
        }
    }

    fun setAppBlockConfig(appId: String, config: AppBlockConfig) {
        val current = _uiState.value
        if (current.mode == ProtectionMode.STRICT || current.isLocked) return
        _uiState.update { state ->
            state.copy(
                appBlockConfigs = state.appBlockConfigs.toMutableMap().apply { put(appId, config) }
            )
        }
        viewModelScope.launch {
            settingsRepository.setAppBlockConfig(appId, config)
            sessionManager.updateActiveNormalConfig(appId, config)
        }
    }
}
