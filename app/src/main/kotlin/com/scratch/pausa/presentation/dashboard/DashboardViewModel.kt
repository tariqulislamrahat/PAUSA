package com.scratch.pausa.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.common.DurationFormatter
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.core.permissions.PermissionSnapshot
import com.scratch.pausa.data.repository.SettingsRepository
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.InstalledAppInfo
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.ProtectionStatus
import com.scratch.pausa.domain.model.ProtectionStatusType
import com.scratch.pausa.domain.model.QuickPreset
import com.scratch.pausa.domain.model.SessionDurationPreset
import com.scratch.pausa.domain.usecase.ComputeProtectionStatusUseCase
import com.scratch.pausa.domain.usecase.DiscoverSupportedAppsUseCase
import com.scratch.pausa.session.manager.SessionManager
import com.scratch.pausa.session.manager.SessionRuntimeState
import com.scratch.pausa.session.manager.StartSessionResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class DashboardUiState(
    val protectionStatus: ProtectionStatus = ProtectionStatus(
        type = ProtectionStatusType.PERMISSION_REQUIRED,
        label = "Checking status",
        detail = "Checking Android permissions."
    ),
    val sessionState: SessionRuntimeState = SessionRuntimeState(),
    val selectedDurationMinutes: Int = SessionDurationPreset.THIRTY_MIN.minutes,
    val selectedMode: ProtectionMode = ProtectionMode.NORMAL,
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap(),
    val activePreset: QuickPreset? = null,
    val pausesThisSession: Int = 0,
    val selectedApps: List<InstalledAppInfo> = emptyList(),
    val permissions: PermissionSnapshot = PermissionSnapshot(
        isAccessibilityEnabled = false,
        isAccessibilityServiceConnected = false,
        areNotificationsGranted = false,
        notificationsRequiredByOs = false
    ),
    val hapticsEnabled: Boolean = true,
    val systemStateLoaded: Boolean = false,
    val isStarting: Boolean = false,
    val showStartConfirmation: Boolean = false,
    val showCustomDurationDialog: Boolean = false,
    val inlineMessage: String? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val sessionManager: SessionManager,
    private val settingsRepository: SettingsRepository,
    private val permissionMonitor: PermissionMonitor,
    private val serviceHealthMonitor: ServiceHealthMonitor,
    private val discoverSupportedApps: DiscoverSupportedAppsUseCase,
    private val computeProtectionStatus: ComputeProtectionStatusUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val refreshNonce = MutableStateFlow(0)
    private var cachedSelectedApps: List<InstalledAppInfo> = emptyList()
    private var cachedPermissions: PermissionSnapshot = permissionMonitor.getSnapshot()

    init {
        viewModelScope.launch { sessionManager.restoreAndEvaluate() }

        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow.map { it.selectedAppIds }.distinctUntilChanged(),
                sessionManager.state.map { it.activeSession?.protectedAppIds }.distinctUntilChanged(),
                serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
                refreshNonce
            ) { prefIds, activeIds, _, _ ->
                activeIds ?: prefIds
            }.collect { appIds ->
                val (perms, discovered) = withContext(Dispatchers.IO) {
                    val p = permissionMonitor.getSnapshot()
                    val apps = discoverSupportedApps(
                        selectedAppIds = appIds,
                        hasAccessibilityPermission = p.isProtectionReady
                    ).filter { it.isSelected && it.isInstalled }
                    Pair(p, apps)
                }
                cachedPermissions = perms
                cachedSelectedApps = discovered
                _uiState.update { current ->
                    current.copy(
                        selectedApps = discovered,
                        permissions = perms,
                        systemStateLoaded = true,
                        protectionStatus = computeProtectionStatus(
                            permissions = perms,
                            sessionState = current.sessionState,
                            selectedInstalledApps = discovered
                        ),
                        inlineMessage = if (perms.isProtectionReady &&
                            current.inlineMessage == PERMISSION_REQUIRED_MSG
                        ) {
                            null
                        } else {
                            current.inlineMessage
                        }
                    )
                }
            }
        }

        val healthSlice = serviceHealthMonitor.healthState
            .map { Pair(it.isConnected, it.pausesThisSession) }
            .distinctUntilChanged()

        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow,
                sessionManager.state,
                healthSlice
            ) { prefs, sessionState, (_, pauses) ->
                Triple(prefs, sessionState, pauses)
            }.collect { (prefs, sessionState, pauses) ->
                val status = computeProtectionStatus(
                    permissions = cachedPermissions,
                    sessionState = sessionState,
                    selectedInstalledApps = cachedSelectedApps
                )
                val activeMode = sessionState.activeSession?.mode ?: prefs.protectionMode
                _uiState.update { current ->
                    current.copy(
                        protectionStatus = status,
                        sessionState = sessionState,
                        selectedDurationMinutes = if (sessionState.isActive) {
                            sessionState.activeSession?.durationMinutes ?: prefs.defaultDurationMinutes
                        } else {
                            prefs.defaultDurationMinutes
                        },
                        selectedMode = activeMode,
                        appBlockConfigs = sessionState.activeSession?.appBlockConfigs ?: prefs.appBlockConfigs,
                        pausesThisSession = pauses,
                        permissions = cachedPermissions,
                        hapticsEnabled = prefs.hapticsEnabled
                    )
                }
            }
        }

        // Tick ONLY while a session is active, aligned to exact second boundaries (0 idle wake-ups & 0 drift)
        viewModelScope.launch {
            sessionManager.state
                .map { it.isActive }
                .distinctUntilChanged()
                .collectLatest { active ->
                    if (active) {
                        while (true) {
                            val updated = sessionManager.evaluateTick()
                            if (!updated.isActive) break
                            delay(DurationFormatter.msUntilNextSecond(updated.remainingMs))
                        }
                    }
                }
        }
    }

    fun refreshSystemState() {
        viewModelScope.launch {
            sessionManager.restoreAndEvaluate()
            refreshNonce.update { it + 1 }
        }
    }

    fun selectMode(mode: ProtectionMode) {
        if (_uiState.value.sessionState.isActive) return
        _uiState.update { it.copy(selectedMode = mode, inlineMessage = null) }
        viewModelScope.launch {
            settingsRepository.setProtectionMode(mode)
        }
    }

    fun applyPreset(preset: QuickPreset) {
        if (_uiState.value.sessionState.isActive) return
        val currentMode = _uiState.value.selectedMode
        _uiState.update { it.copy(activePreset = preset, inlineMessage = null) }
        viewModelScope.launch {
            settingsRepository.applyQuickPreset(preset, currentMode)
        }
    }

    fun selectDuration(minutes: Int) {
        if (_uiState.value.sessionState.isActive) return
        if (!SessionDurationPreset.isValidDurationMinutes(minutes)) return
        _uiState.update { it.copy(activePreset = null, inlineMessage = null) }
        viewModelScope.launch {
            settingsRepository.setDefaultDurationMinutes(minutes)
        }
    }

    fun requestStartSession(): Boolean {
        val state = _uiState.value
        if (state.sessionState.isActive || state.isStarting) return true

        val livePerms = permissionMonitor.getSnapshot()
        cachedPermissions = livePerms
        if (!livePerms.isProtectionReady) {
            _uiState.update { current ->
                current.copy(
                    permissions = livePerms,
                    systemStateLoaded = true,
                    protectionStatus = computeProtectionStatus(
                        permissions = livePerms,
                        sessionState = current.sessionState,
                        selectedInstalledApps = cachedSelectedApps
                    ),
                    inlineMessage = PERMISSION_REQUIRED_MSG
                )
            }
            return false
        }

        if (state.selectedApps.isEmpty()) {
            _uiState.update {
                it.copy(inlineMessage = "Choose at least one installed app first.")
            }
            return true
        }
        // Strict Mode requires explicit confirmation; Normal Mode starts cleanly in one tap
        if (state.selectedMode == ProtectionMode.STRICT) {
            _uiState.update { it.copy(showStartConfirmation = true, inlineMessage = null) }
        } else {
            startSessionNow()
        }
        return true
    }

    fun dismissStartConfirmation() {
        _uiState.update { it.copy(showStartConfirmation = false) }
    }

    fun confirmStartSession() {
        val state = _uiState.value
        if (state.sessionState.isActive || state.isStarting) {
            _uiState.update { it.copy(showStartConfirmation = false) }
            return
        }
        _uiState.update { it.copy(showStartConfirmation = false) }
        startSessionNow()
    }

    private fun startSessionNow() {
        val current = _uiState.value
        if (current.isStarting || current.sessionState.isActive) return
        _uiState.update { it.copy(isStarting = true, inlineMessage = null) }

        viewModelScope.launch {
            try {
                val livePerms = withContext(Dispatchers.IO) { permissionMonitor.getSnapshot() }
                cachedPermissions = livePerms
                if (!livePerms.isProtectionReady) {
                    _uiState.update { s ->
                        s.copy(
                            isStarting = false,
                            permissions = livePerms,
                            systemStateLoaded = true,
                            protectionStatus = computeProtectionStatus(
                                permissions = livePerms,
                                sessionState = s.sessionState,
                                selectedInstalledApps = cachedSelectedApps
                            ),
                            inlineMessage = PERMISSION_REQUIRED_MSG
                        )
                    }
                    return@launch
                }

                val selectedIds = current.selectedApps.map { it.app.id }.toSet()
                when (
                    sessionManager.startSession(
                        durationMinutes = current.selectedDurationMinutes,
                        selectedAppIds = selectedIds,
                        mode = current.selectedMode,
                        appBlockConfigs = current.appBlockConfigs
                    )
                ) {
                    is StartSessionResult.Started -> {
                        serviceHealthMonitor.resetSessionPauses()
                        _uiState.update { it.copy(isStarting = false, inlineMessage = null) }
                    }
                    StartSessionResult.NoAppsSelected -> {
                        _uiState.update {
                            it.copy(
                                isStarting = false,
                                inlineMessage = "Choose at least one installed app first."
                            )
                        }
                    }
                    StartSessionResult.InvalidDuration -> {
                        _uiState.update {
                            it.copy(
                                isStarting = false,
                                inlineMessage = "Choose a duration between 5 minutes and 8 hours."
                            )
                        }
                    }
                    StartSessionResult.AlreadyActive -> {
                        sessionManager.restoreAndEvaluate()
                        _uiState.update { it.copy(isStarting = false) }
                    }
                }
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isStarting = false,
                        inlineMessage = "Could not start protection. Please try again."
                    )
                }
            }
        }
    }

    fun cancelNormalGuard() {
        viewModelScope.launch {
            sessionManager.cancelNormalSession()
        }
    }

    fun dismissCompletionDialog() {
        viewModelScope.launch { sessionManager.acknowledgeCompletion() }
    }

    fun openCustomDurationDialog() {
        if (_uiState.value.sessionState.isActive) return
        _uiState.update { it.copy(showCustomDurationDialog = true) }
    }

    fun dismissCustomDurationDialog() {
        _uiState.update { it.copy(showCustomDurationDialog = false) }
    }

    companion object {
        private const val PERMISSION_REQUIRED_MSG =
            "Turn on PAUSA Guard in Accessibility settings to start."
    }
}
