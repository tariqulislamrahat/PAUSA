package com.scratch.pausa.session.manager

import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.core.common.TimeProvider
import com.scratch.pausa.data.repository.HistoryRepository
import com.scratch.pausa.data.repository.SessionPreferenceProvider
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.SessionDurationPreset
import com.scratch.pausa.domain.model.SessionRecord
import com.scratch.pausa.session.model.ActiveSession
import com.scratch.pausa.session.model.SessionStatus
import com.scratch.pausa.session.repository.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class SessionRuntimeState(
    val activeSession: ActiveSession? = null,
    val remainingMs: Long = 0L,
    val progress: Float = 0f,
    val showCompletionDialog: Boolean = false
) {
    val isActive: Boolean get() = activeSession != null && remainingMs > 0L
    val activeMode: ProtectionMode? get() = if (isActive) activeSession?.mode else null
    val isStrictActive: Boolean get() = isActive && activeSession?.mode == ProtectionMode.STRICT
    val isSettingsLocked: Boolean get() = isStrictActive
}

sealed interface StartSessionResult {
    data class Started(val session: ActiveSession) : StartSessionResult
    data object AlreadyActive : StartSessionResult
    data object NoAppsSelected : StartSessionResult
    data object InvalidDuration : StartSessionResult
}

interface SessionExpiryScheduler {
    fun scheduleExpiryCheck(delayMs: Long)
    fun cancel()
}

interface SessionMonitorController {
    fun ensureRunning()
    fun stop()
}

@Singleton
class SessionManager @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val historyRepository: HistoryRepository,
    private val preferenceProvider: SessionPreferenceProvider,
    private val timeProvider: TimeProvider,
    private val sessionNotifier: SessionNotifier,
    private val expiryScheduler: SessionExpiryScheduler,
    private val monitorController: SessionMonitorController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(SessionRuntimeState())
    val state: StateFlow<SessionRuntimeState> = _state.asStateFlow()

    @Volatile
    private var initialized = false
    private var lastScheduledSessionId: String? = null
    private var lastScheduledEndWallMs: Long = 0L

    init {
        scope.launch { restoreAndEvaluate() }
    }

    suspend fun ensureInitialized() {
        if (!initialized) restoreAndEvaluate()
    }

    suspend fun startSession(
        durationMinutes: Int,
        selectedAppIds: Set<String>,
        mode: ProtectionMode = ProtectionMode.NORMAL,
        appBlockConfigs: Map<String, AppBlockConfig> = AppCategoryLabels.defaultConfigMap()
    ): StartSessionResult = mutex.withLock {
        if (!SessionDurationPreset.isValidDurationMinutes(durationMinutes)) {
            return StartSessionResult.InvalidDuration
        }
        val validAppIds = selectedAppIds
            .filter { SupportedApp.fromId(it) != null }
            .toSet()
        if (validAppIds.isEmpty()) {
            return StartSessionResult.NoAppsSelected
        }

        val existing = sessionRepository.getActiveSession()
        if (existing != null) {
            val remaining = computeRemainingMs(existing)
            if (remaining > 0L) {
                publishActiveState(existing, remaining)
                return StartSessionResult.AlreadyActive
            } else {
                completeSessionLocked(existing, notify = false)
            }
        }

        val nowWall = timeProvider.wallTimeMs()
        val nowElapsed = timeProvider.elapsedRealtimeMs()
        val bootCount = timeProvider.bootCount()
        val durationMs = durationMinutes * 60_000L
        val safeConfigs = if (mode == ProtectionMode.STRICT) {
            emptyMap()
        } else {
            AppCategoryLabels.defaultConfigMap().toMutableMap().apply {
                appBlockConfigs.forEach { (id, cfg) ->
                    if (SupportedApp.fromId(id) != null) put(id, cfg)
                }
            }
        }

        val session = ActiveSession(
            id = UUID.randomUUID().toString(),
            startWallMs = nowWall,
            endWallMs = nowWall + durationMs,
            durationMs = durationMs,
            anchorElapsedMs = nowElapsed,
            anchorRemainingMs = durationMs,
            bootCount = bootCount,
            protectedAppIds = validAppIds,
            status = SessionStatus.ACTIVE,
            mode = mode,
            appBlockConfigs = safeConfigs
        )

        sessionRepository.saveSession(session)
        historyRepository.recordSession(
            SessionRecord(
                id = session.id,
                startWallMs = session.startWallMs,
                endWallMs = session.endWallMs,
                durationMinutes = session.durationMinutes,
                protectedAppIds = session.protectedAppIds.sorted(),
                status = SessionStatus.ACTIVE.name,
                completedNaturally = false
            )
        )
        expiryScheduler.scheduleExpiryCheck(durationMs)
        lastScheduledSessionId = session.id
        lastScheduledEndWallMs = session.endWallMs
        monitorController.ensureRunning()
        publishActiveState(session, durationMs)
        initialized = true
        return StartSessionResult.Started(session)
    }

    /**
     * Cancels an active NORMAL mode session at the user's request.
     * STRICT mode sessions can never be cancelled through this API.
     */
    suspend fun cancelNormalSession(): Boolean = mutex.withLock {
        val current = _state.value.activeSession ?: sessionRepository.getActiveSession()
            ?: return false
        if (current.mode == ProtectionMode.STRICT) {
            return false
        }

        sessionRepository.clearSession()
        expiryScheduler.cancel()
        lastScheduledSessionId = null
        lastScheduledEndWallMs = 0L
        monitorController.stop()
        historyRepository.recordSession(
            SessionRecord(
                id = current.id,
                startWallMs = current.startWallMs,
                endWallMs = timeProvider.wallTimeMs(),
                durationMinutes = current.durationMinutes,
                protectedAppIds = current.protectedAppIds.sorted(),
                status = SessionStatus.CANCELLED.name,
                completedNaturally = false
            )
        )
        _state.value = SessionRuntimeState(
            activeSession = null,
            remainingMs = 0L,
            progress = 0f,
            showCompletionDialog = false
        )
        return true
    }

    /**
     * Syncs live Normal Mode config tweaks immediately into the active session.
     * Ignored completely in Strict Mode.
     */
    suspend fun updateActiveNormalConfig(
        appId: String,
        config: AppBlockConfig
    ) = mutex.withLock {
        val current = _state.value.activeSession ?: return@withLock
        if (current.mode == ProtectionMode.STRICT) return@withLock
        if (SupportedApp.fromId(appId) == null) return@withLock
        val updatedConfigs = current.appBlockConfigs.toMutableMap().apply { put(appId, config) }
        val updated = current.copy(appBlockConfigs = updatedConfigs)
        sessionRepository.saveSession(updated)
        val remaining = computeRemainingMs(updated)
        publishActiveState(updated, remaining)
    }

    /**
     * Syncs live Normal Mode app selection changes immediately into the active session.
     * Ignored completely in Strict Mode; refuses removing the last remaining protected app.
     */
    suspend fun updateActiveNormalAppSelection(
        appId: String,
        selected: Boolean
    ): Boolean = mutex.withLock {
        val current = _state.value.activeSession ?: return@withLock true
        if (current.mode == ProtectionMode.STRICT) return@withLock false
        if (SupportedApp.fromId(appId) == null) return@withLock false
        val updatedIds = current.protectedAppIds.toMutableSet()
        if (selected) {
            updatedIds.add(appId)
        } else {
            if (updatedIds.size <= 1 && appId in updatedIds) return@withLock false
            updatedIds.remove(appId)
        }
        val updated = current.copy(protectedAppIds = updatedIds)
        sessionRepository.saveSession(updated)
        val remaining = computeRemainingMs(updated)
        publishActiveState(updated, remaining)
        true
    }

    suspend fun restoreAndEvaluate(
        ensureMonitor: Boolean = true,
        rescheduleExpiry: Boolean = true
    ): SessionRuntimeState = mutex.withLock {
        val persisted = sessionRepository.getActiveSession()
        val pendingCompletion = sessionRepository.unacknowledgedCompletionIdFlow.first() != null
        initialized = true

        if (persisted == null) {
            lastScheduledSessionId = null
            lastScheduledEndWallMs = 0L
            if (ensureMonitor) monitorController.stop()
            val idle = SessionRuntimeState(showCompletionDialog = pendingCompletion)
            _state.value = idle
            return idle
        }

        val remaining = computeRemainingMs(persisted)
        if (remaining <= 0L) {
            completeSessionLocked(persisted, notify = true)
            return _state.value
        }

        val currentBoot = timeProvider.bootCount()
        val currentElapsed = timeProvider.elapsedRealtimeMs()
        val needsReanchor = persisted.bootCount != currentBoot ||
            currentElapsed < persisted.anchorElapsedMs

        val effectiveSession = if (needsReanchor) {
            val updated = persisted.copy(
                anchorElapsedMs = currentElapsed,
                anchorRemainingMs = remaining,
                bootCount = currentBoot
            )
            sessionRepository.saveSession(updated)
            updated
        } else {
            persisted
        }

        val scheduleChanged = lastScheduledSessionId != effectiveSession.id ||
            lastScheduledEndWallMs != effectiveSession.endWallMs ||
            needsReanchor
        if (rescheduleExpiry && scheduleChanged) {
            expiryScheduler.scheduleExpiryCheck(remaining)
            lastScheduledSessionId = effectiveSession.id
            lastScheduledEndWallMs = effectiveSession.endWallMs
        }
        if (ensureMonitor) {
            monitorController.ensureRunning()
        }
        publishActiveState(effectiveSession, remaining)
        return _state.value
    }

    suspend fun evaluateTick(): SessionRuntimeState = mutex.withLock {
        val current = _state.value.activeSession ?: sessionRepository.getActiveSession()
        if (current == null) {
            initialized = true
            return _state.value
        }
        val remaining = computeRemainingMs(current)
        if (remaining <= 0L) {
            completeSessionLocked(current, notify = true)
        } else {
            publishActiveState(current, remaining)
        }
        initialized = true
        return _state.value
    }

    suspend fun acknowledgeCompletion() = mutex.withLock {
        sessionRepository.acknowledgeCompletion()
        _state.value = _state.value.copy(showCompletionDialog = false)
    }

    /**
     * Lock-free monotonic snapshot for high-frequency UI/overlay rendering so countdowns
     * stay mathematically accurate even if a background ticker was delayed by OEM power limits.
     */
    fun currentRuntimeSnapshot(): SessionRuntimeState {
        val current = _state.value
        val session = current.activeSession ?: return current
        val remaining = computeRemainingMs(session)
        if (remaining <= 0L) {
            return current.copy(remainingMs = 0L, progress = 1f)
        }
        val elapsed = (session.durationMs - remaining).coerceIn(0L, session.durationMs)
        val progress = if (session.durationMs > 0L) {
            elapsed.toFloat() / session.durationMs.toFloat()
        } else {
            0f
        }
        return current.copy(remainingMs = remaining, progress = progress)
    }

    fun isPackageProtectedNow(packageName: String): Boolean {
        val active = _state.value.activeSession ?: return false
        val remaining = computeRemainingMs(active)
        if (remaining <= 0L) {
            scope.launch { evaluateTick() }
            return false
        }
        val supportedApp = SupportedApp.fromPackageName(packageName) ?: return false
        return supportedApp.id in active.protectedAppIds
    }

    fun computeRemainingMs(session: ActiveSession): Long {
        val currentBoot = timeProvider.bootCount()
        val currentElapsed = timeProvider.elapsedRealtimeMs()
        val currentWall = timeProvider.wallTimeMs()

        val sameBootValid = session.bootCount >= 0 &&
            currentBoot == session.bootCount &&
            currentElapsed >= session.anchorElapsedMs

        return if (sameBootValid) {
            val elapsedSinceAnchor = currentElapsed - session.anchorElapsedMs
            (session.anchorRemainingMs - elapsedSinceAnchor).coerceAtLeast(0L)
        } else {
            (session.endWallMs - currentWall).coerceAtLeast(0L)
        }
    }

    private suspend fun completeSessionLocked(session: ActiveSession, notify: Boolean) {
        sessionRepository.markSessionCompleted(session.id)
        expiryScheduler.cancel()
        lastScheduledSessionId = null
        lastScheduledEndWallMs = 0L
        monitorController.stop()
        historyRepository.recordSession(
            SessionRecord(
                id = session.id,
                startWallMs = session.startWallMs,
                endWallMs = session.endWallMs,
                durationMinutes = session.durationMinutes,
                protectedAppIds = session.protectedAppIds.sorted(),
                status = SessionStatus.COMPLETED.name,
                completedNaturally = true
            )
        )
        if (notify && preferenceProvider.areSessionNotificationsEnabled()) {
            sessionNotifier.notifySessionCompleted()
        }
        _state.value = SessionRuntimeState(
            activeSession = null,
            remainingMs = 0L,
            progress = 1f,
            showCompletionDialog = true
        )
    }

    private fun publishActiveState(session: ActiveSession, remainingMs: Long) {
        val elapsed = (session.durationMs - remainingMs).coerceIn(0L, session.durationMs)
        val progress = if (session.durationMs > 0L) {
            elapsed.toFloat() / session.durationMs.toFloat()
        } else {
            0f
        }
        _state.value = SessionRuntimeState(
            activeSession = session,
            remainingMs = remainingMs,
            progress = progress,
            showCompletionDialog = false
        )
    }
}
