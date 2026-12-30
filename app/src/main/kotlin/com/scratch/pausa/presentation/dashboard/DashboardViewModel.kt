package com.scratch.pausa.presentation.dashboard

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.common.AppInfoHelper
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
import com.scratch.pausa.system.network.AppNetworkBlockController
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

/**
 * Isolated per-second countdown state so timer ticks only recompose the countdown
 * ring/text instead of the entire DashboardScreen.
 */
@Immutable
data class DashboardTimerState(
    val remainingMs: Long = 0L,
    val progress: Float = 0f
)

private data class DashboardPrefSlice(
    val defaultDurationMinutes: Int,
    val protectionMode: ProtectionMode,
    val appBlockConfigs: Map<String, AppBlockConfig>
)

private data class DashboardSessionMeta(
    val activeSessionId: String?,
    val isActive: Boolean,
    val isStrictActive: Boolean,
    val activeMode: ProtectionMode?,
    val durationMinutes: Int?,
    val endWallMs: Long?,
    val protectedAppIds: Set<String>?,
    val appBlockConfigs: Map<String, AppBlockConfig>?,
    val showCompletionDialog: Boolean
)

@Immutable
data class DashboardUiState(
    val protectionStatus: ProtectionStatus = ProtectionStatus(
        type = ProtectionStatusType.PERMISSION_REQUIRED,
        label = "Checking status",
        detail = "Checking Android permissions."
    ),
    val isSessionActive: Boolean = false,
    val isStrictActive: Boolean = false,
    val activeSessionMode: ProtectionMode? = null,
    val activeSessionEndWallMs: Long? = null,
    val showCompletionDialog: Boolean = false,
    val selectedDurationMinutes: Int = SessionDurationPreset.THIRTY_MIN.minutes,
    val selectedMode: ProtectionMode = ProtectionMode.NORMAL,
    val appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap(),
    val activePreset: QuickPreset? = null,
    val pausesThisSession: Int = 0,
    val selectedApps: List<InstalledAppInfo> = emptyList(),
    val selectedAppIds: Set<String> = emptySet(),
    val permissions: PermissionSnapshot = PermissionSnapshot(
        isAccessibilityEnabled = false,
        isAccessibilityServiceConnected = false,
        areNotificationsGranted = false,
        notificationsRequiredByOs = false
    ),
    val vpnConsentRequired: Boolean = false,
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
    private val computeProtectionStatus: ComputeProtectionStatusUseCase,
    private val appInfoHelper: AppInfoHelper,
    private val appNetworkBlockController: AppNetworkBlockController
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _timerState = MutableStateFlow(DashboardTimerState())
    val timerState: StateFlow<DashboardTimerState> = _timerState.asStateFlow()

    private val refreshSignal = MutableStateFlow(Pair(0, false))
    private val isDashboardVisible = MutableStateFlow(true)
    private var cachedAllApps: List<InstalledAppInfo>? = null
    private var cachedSelectedApps: List<InstalledAppInfo> = emptyList()
    private var lastSystemRefreshKey: Pair<Boolean, Int>? = null
    private var cachedPermissions: PermissionSnapshot = PermissionSnapshot(
        isAccessibilityEnabled = false,
        isAccessibilityServiceConnected = false,
        areNotificationsGranted = false,
        notificationsRequiredByOs = false
    )
    private var latestSessionState: SessionRuntimeState = sessionManager.state.value

    init {
        viewModelScope.launch { sessionManager.restoreAndEvaluate() }

        viewModelScope.launch {
            combine(
                settingsRepository.preferencesFlow.map { it.selectedAppIds }.distinctUntilChanged(),
                sessionManager.state.map { it.activeSession?.protectedAppIds }.distinctUntilChanged(),
                serviceHealthMonitor.healthState.map { it.isConnected }.distinctUntilChanged(),
                refreshSignal
            ) { prefIds, activeIds, isConnected, (nonce, forceRefresh) ->
                Triple(activeIds ?: prefIds, Pair(isConnected, nonce), forceRefresh)
            }.collect { (appIds, systemKey, forceRefresh) ->
                val needsIoReload = cachedAllApps == null || forceRefresh || systemKey != lastSystemRefreshKey
                val (perms, discovered) = if (needsIoReload) {
                    val (p, all) = withContext(Dispatchers.IO) {
                        appInfoHelper.warmSelfInfo()
                        val permsSnapshot = permissionMonitor.getSnapshot()
                        permissionMonitor.isIgnoringBatteryOptimizations()
                        val list = discoverSupportedApps(
                            selectedAppIds = appIds,
                            hasAccessibilityPermission = permsSnapshot.isProtectionReady,
                            forceRefresh = forceRefresh
                        )
                        Pair(permsSnapshot, list)
                    }
                    cachedAllApps = all
                    lastSystemRefreshKey = systemKey
                    Pair(p, all.filter { it.isSelected && it.isInstalled })
                } else {
                    // Pure in-memory filter on app-selection toggle (zero IPC while animating toggles)
                    val remapped = cachedAllApps!!.map { info ->
                        val nowSelected = info.app.id in appIds
                        if (info.isSelected == nowSelected) info else info.copy(isSelected = nowSelected)
                    }
                    cachedAllApps = remapped
                    Pair(cachedPermissions, remapped.filter { it.isSelected && it.isInstalled })
                }
                cachedPermissions = perms
                cachedSelectedApps = discovered
                val ids = discovered.map { it.app.id }.toSet()
                _uiState.update { current ->
                    val nextApps = if (current.selectedApps == discovered) current.selectedApps else discovered
                    val nextIds = if (current.selectedAppIds == ids) current.selectedAppIds else ids
                    val nextStatus = computeProtectionStatus(
                        permissions = perms,
                        sessionState = latestSessionState,
                        selectedInstalledApps = nextApps
                    )
                    val nextMessage = if (perms.isProtectionReady &&
                        current.inlineMessage == PERMISSION_REQUIRED_MSG
                    ) {
                        null
                    } else {
                        current.inlineMessage
                    }
                    if (current.selectedApps === nextApps &&
                        current.selectedAppIds === nextIds &&
                        current.permissions == perms &&
                        current.systemStateLoaded &&
                        current.protectionStatus == nextStatus &&
                        current.inlineMessage == nextMessage
                    ) {
                        current
                    } else {
                        current.copy(
                            selectedApps = nextApps,
                            selectedAppIds = nextIds,
                            permissions = perms,
                            systemStateLoaded = true,
                            protectionStatus = nextStatus,
                            inlineMessage = nextMessage
                        )
                    }
                }
            }
        }

        val prefSliceFlow = settingsRepository.preferencesFlow
            .map {
                DashboardPrefSlice(
                    defaultDurationMinutes = it.defaultDurationMinutes,
                    protectionMode = it.protectionMode,
                    appBlockConfigs = it.appBlockConfigs
                )
            }
            .distinctUntilChanged()

        val sessionMetaFlow = sessionManager.state
            .map { s ->
                DashboardSessionMeta(
                    activeSessionId = s.activeSession?.id,
                    isActive = s.isActive,
                    isStrictActive = s.isStrictActive,
                    activeMode = s.activeMode,
                    durationMinutes = s.activeSession?.durationMinutes,
                    endWallMs = s.activeSession?.endWallMs,
                    protectedAppIds = s.activeSession?.protectedAppIds,
                    appBlockConfigs = s.activeSession?.appBlockConfigs,
                    showCompletionDialog = s.showCompletionDialog
                )
            }
            .distinctUntilChanged()

        val healthSlice = serviceHealthMonitor.healthState
            .map { Pair(it.isConnected, it.pausesThisSession) }
            .distinctUntilChanged()

        viewModelScope.launch {
            combine(
                prefSliceFlow,
                sessionMetaFlow,
                healthSlice
            ) { prefs, meta, (_, pauses) ->
                Triple(prefs, meta, pauses)
            }.collect { (prefs, meta, pauses) ->
                latestSessionState = sessionManager.currentRuntimeSnapshot()
                if (meta.isActive) {
                    _timerState.value = DashboardTimerState(
                        remainingMs = latestSessionState.remainingMs,
                        progress = latestSessionState.progress
                    )
                } else {
                    _timerState.value = DashboardTimerState()
                }
                val activeMode = meta.activeMode ?: prefs.protectionMode
                _uiState.update { current ->
                    val status = if (current.systemStateLoaded) {
                        computeProtectionStatus(
                            permissions = cachedPermissions,
                            sessionState = latestSessionState,
                            selectedInstalledApps = cachedSelectedApps
                        )
                    } else {
                        current.protectionStatus
                    }
                    current.copy(
                        protectionStatus = status,
                        isSessionActive = meta.isActive,
                        isStrictActive = meta.isStrictActive,
                        activeSessionMode = meta.activeMode,
                        activeSessionEndWallMs = meta.endWallMs,
                        showCompletionDialog = meta.showCompletionDialog,
                        selectedDurationMinutes = if (meta.isActive) {
                            meta.durationMinutes ?: prefs.defaultDurationMinutes
                        } else {
                            prefs.defaultDurationMinutes
                        },
                        selectedMode = activeMode,
                        appBlockConfigs = meta.appBlockConfigs ?: prefs.appBlockConfigs,
                        pausesThisSession = pauses,
                        permissions = if (current.systemStateLoaded) cachedPermissions else current.permissions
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

        // Lock-free countdown updates strictly while Home is visible and a session is active.
        viewModelScope.launch {
            combine(
                sessionManager.state.map { it.isActive }.distinctUntilChanged(),
                isDashboardVisible
            ) { active, visible -> active && visible }
                .distinctUntilChanged()
                .collectLatest { shouldTick ->
                    if (shouldTick) {
                        while (true) {
                            val snap = sessionManager.currentRuntimeSnapshot()
                            if (!snap.isActive) {
                                sessionManager.evaluateTick()
                                break
                            }
                            _timerState.value = DashboardTimerState(
                                remainingMs = snap.remainingMs,
                                progress = snap.progress
                            )
                            delay(DurationFormatter.msUntilNextSecond(snap.remainingMs))
                        }
                    }
                }
        }
    }

    fun setDashboardVisible(visible: Boolean) {
        if (visible && !isDashboardVisible.value) {
            val snap = sessionManager.currentRuntimeSnapshot()
            if (snap.isActive) {
                _timerState.value = DashboardTimerState(
                    remainingMs = snap.remainingMs,
                    progress = snap.progress
                )
            }
        }
        isDashboardVisible.value = visible
    }

    fun refreshSystemState(forceRefresh: Boolean = true) {
        viewModelScope.launch {
            sessionManager.restoreAndEvaluate()
            refreshSignal.update { Pair(it.first + 1, forceRefresh) }
        }
    }

    fun selectMode(mode: ProtectionMode) {
        if (_uiState.value.isSessionActive) return
        _uiState.update { it.copy(selectedMode = mode, inlineMessage = null) }
        viewModelScope.launch {
            settingsRepository.setProtectionMode(mode)
        }
    }

    fun applyPreset(preset: QuickPreset) {
        if (_uiState.value.isSessionActive) return
        val currentMode = _uiState.value.selectedMode
        _uiState.update {
            it.copy(
                activePreset = preset,
                selectedDurationMinutes = preset.durationMinutes,
                inlineMessage = null
            )
        }
        viewModelScope.launch {
            settingsRepository.applyQuickPreset(preset, currentMode)
        }
    }

    fun selectDuration(minutes: Int) {
        if (_uiState.value.isSessionActive) return
        if (!SessionDurationPreset.isValidDurationMinutes(minutes)) return
        _uiState.update {
            it.copy(
                activePreset = null,
                selectedDurationMinutes = minutes,
                inlineMessage = null
            )
        }
        viewModelScope.launch {
            settingsRepository.setDefaultDurationMinutes(minutes)
        }
    }

    fun prepareVpnIntent(): Intent? = appNetworkBlockController.prepareVpnIntent()

    fun onVpnConsentResult(granted: Boolean) {
        appNetworkBlockController.onVpnConsentResult(granted)
        if (granted) {
            _uiState.update {
                if (it.inlineMessage == VPN_PERMISSION_MSG) it.copy(inlineMessage = null) else it
            }
        }
    }

    fun startSessionAfterVpnConsent(granted: Boolean) {
        appNetworkBlockController.onVpnConsentResult(granted)
        if (!granted) {
            _uiState.update { it.copy(inlineMessage = VPN_PERMISSION_MSG) }
        }
        startSessionNow()
    }

    fun requestStartSession(): Boolean {
        val state = _uiState.value
        if (state.isSessionActive || state.isStarting) return true

        val livePerms = permissionMonitor.getSnapshot()
        cachedPermissions = livePerms
        if (!livePerms.isProtectionReady) {
            _uiState.update { current ->
                current.copy(
                    permissions = livePerms,
                    systemStateLoaded = true,
                    protectionStatus = computeProtectionStatus(
                        permissions = livePerms,
                        sessionState = latestSessionState,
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

    fun needsVpnConsentForSelection(): Boolean {
        val state = _uiState.value
        if (state.selectedApps.isEmpty()) return false
        val needsInternetBlock = state.selectedMode == ProtectionMode.STRICT ||
            state.selectedApps.any { info ->
                val cfg = state.appBlockConfigs[info.app.id] ?: com.scratch.pausa.domain.model.AppBlockConfig.REELS_ONLY
                cfg.blockFeed || cfg.blockReels
            }
        return needsInternetBlock && appNetworkBlockController.prepareVpnIntent() != null
    }

    fun dismissStartConfirmation() {
        _uiState.update { it.copy(showStartConfirmation = false) }
    }

    fun confirmStartSession() {
        val state = _uiState.value
        if (state.isSessionActive || state.isStarting) {
            _uiState.update { it.copy(showStartConfirmation = false) }
            return
        }
        _uiState.update { it.copy(showStartConfirmation = false) }
        startSessionNow()
    }

    private fun startSessionNow() {
        val current = _uiState.value
        if (current.isStarting || current.isSessionActive) return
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
                                sessionState = latestSessionState,
                                selectedInstalledApps = cachedSelectedApps
                            ),
                            inlineMessage = PERMISSION_REQUIRED_MSG
                        )
                    }
                    return@launch
                }

                val selectedIds = current.selectedAppIds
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
        if (_uiState.value.isSessionActive) return
        _uiState.update { it.copy(showCustomDurationDialog = true) }
    }

    fun dismissCustomDurationDialog() {
        _uiState.update { it.copy(showCustomDurationDialog = false) }
    }

    companion object {
        private const val PERMISSION_REQUIRED_MSG =
            "Turn on PAUSA Guard in Accessibility settings to start."
        private const val VPN_PERMISSION_MSG =
            "Popup active. Allow VPN permission to also block app internet."
    }
}
