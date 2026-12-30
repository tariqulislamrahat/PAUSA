package com.scratch.pausa.session

import com.scratch.pausa.core.common.TimeProvider
import com.scratch.pausa.data.repository.HistoryRepository
import com.scratch.pausa.data.repository.SessionPreferenceProvider
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.SessionRecord
import com.scratch.pausa.session.manager.SessionExpiryScheduler
import com.scratch.pausa.session.manager.SessionManager
import com.scratch.pausa.session.manager.SessionMonitorController
import com.scratch.pausa.session.manager.SessionNotifier
import com.scratch.pausa.session.manager.StartSessionResult
import com.scratch.pausa.session.model.ActiveSession
import com.scratch.pausa.session.model.SessionStatus
import com.scratch.pausa.session.repository.SessionRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure unit tests for SessionManager covering creation, lock enforcement,
 * monotonic clock-rollback resistance, reboot recovery, expiry while asleep,
 * completion notifications, and dialog acknowledgment.
 */
class SessionManagerTest {

    private class FakeTimeProvider(
        var wallMs: Long = 1_700_000_000_000L,
        var elapsedMs: Long = 50_000L,
        var boot: Int = 7
    ) : TimeProvider {
        override fun wallTimeMs(): Long = wallMs
        override fun elapsedRealtimeMs(): Long = elapsedMs
        override fun bootCount(): Int = boot
    }

    private class InMemorySessionRepository : SessionRepository {
        private val activeFlow = MutableStateFlow<ActiveSession?>(null)
        private val unackFlow = MutableStateFlow<String?>(null)

        override val activeSessionFlow: Flow<ActiveSession?> = activeFlow
        override val unacknowledgedCompletionIdFlow: Flow<String?> = unackFlow

        override suspend fun getActiveSession(): ActiveSession? = activeFlow.value

        override suspend fun saveSession(session: ActiveSession) {
            activeFlow.value = session
            unackFlow.value = null
        }

        override suspend fun markSessionCompleted(sessionId: String) {
            activeFlow.value = null
            unackFlow.value = sessionId
        }

        override suspend fun acknowledgeCompletion() {
            unackFlow.value = null
        }

        override suspend fun clearSession() {
            activeFlow.value = null
        }
    }

    private class InMemoryHistoryRepository : HistoryRepository {
        val records = mutableListOf<SessionRecord>()
        override fun observeHistory(): Flow<List<SessionRecord>> = flowOf(records.toList())
        override suspend fun recordSession(record: SessionRecord) {
            val idx = records.indexOfFirst { it.id == record.id }
            if (idx >= 0) records[idx] = record else records.add(record)
        }
        override suspend fun clearHistory() {
            records.clear()
        }
    }

    private class FakeNotifier : SessionNotifier {
        var notificationsSent = 0
        override fun notifySessionCompleted() {
            notificationsSent++
        }
    }

    private class FakeScheduler : SessionExpiryScheduler {
        var lastScheduledDelayMs: Long? = null
        var cancelledCount = 0
        override fun scheduleExpiryCheck(delayMs: Long) {
            lastScheduledDelayMs = delayMs
        }
        override fun cancel() {
            cancelledCount++
        }
    }

    private class FakeMonitorController : SessionMonitorController {
        var startedCount = 0
        var stoppedCount = 0
        override fun ensureRunning() {
            startedCount++
        }
        override fun stop() {
            stoppedCount++
        }
    }

    private class FakePreferenceProvider(
        var notificationsEnabled: Boolean = true
    ) : SessionPreferenceProvider {
        override suspend fun areSessionNotificationsEnabled(): Boolean = notificationsEnabled
    }

    @Test
    fun activeSessionValidation_rejectsEmptyOrInvalidFields() {
        val valid = ActiveSession(
            id = "s-1",
            startWallMs = 1_000L,
            endWallMs = 61_000L,
            durationMs = 60_000L,
            anchorElapsedMs = 100L,
            anchorRemainingMs = 60_000L,
            bootCount = 1,
            protectedAppIds = setOf("instagram"),
            status = SessionStatus.ACTIVE
        )
        assertTrue(valid.isValid())
        assertFalse(valid.copy(id = "").isValid())
        assertFalse(valid.copy(endWallMs = 500L).isValid())
        assertFalse(valid.copy(durationMs = 0L).isValid())
        assertFalse(valid.copy(protectedAppIds = emptySet()).isValid())
    }

    @Test
    fun monotonicCountdown_resistsWallClockRollbackWithinSameBoot() {
        val clock = FakeTimeProvider(wallMs = 100_000L, elapsedMs = 10_000L, boot = 3)
        val manager = createManager(clock = clock).manager

        val session = ActiveSession(
            id = "s-clock",
            startWallMs = 100_000L,
            endWallMs = 100_000L + 30 * 60_000L,
            durationMs = 30 * 60_000L,
            anchorElapsedMs = 10_000L,
            anchorRemainingMs = 30 * 60_000L,
            bootCount = 3,
            protectedAppIds = setOf("instagram"),
            status = SessionStatus.ACTIVE
        )

        // Advance monotonic clock by 10 minutes while user rolls wall clock BACK by 2 hours
        clock.elapsedMs += 10 * 60_000L
        clock.wallMs -= 2 * 60 * 60_000L

        assertEquals(20 * 60_000L, manager.computeRemainingMs(session))
    }

    @Test
    fun crossRebootCountdown_usesPersistedWallClockEnd() {
        val clock = FakeTimeProvider(wallMs = 100_000L, elapsedMs = 50_000L, boot = 5)
        val manager = createManager(clock = clock).manager

        val session = ActiveSession(
            id = "s-reboot",
            startWallMs = 100_000L,
            endWallMs = 100_000L + 30 * 60_000L,
            durationMs = 30 * 60_000L,
            anchorElapsedMs = 50_000L,
            anchorRemainingMs = 30 * 60_000L,
            bootCount = 5,
            protectedAppIds = setOf("youtube"),
            status = SessionStatus.ACTIVE
        )

        clock.boot = 6
        clock.elapsedMs = 4_000L
        clock.wallMs = 100_000L + 12 * 60_000L

        assertEquals(18 * 60_000L, manager.computeRemainingMs(session))
    }

    @Test
    fun startSession_rejectsInvalidDurationAndEmptyApps() = runTest {
        val env = createManager()

        assertEquals(
            StartSessionResult.InvalidDuration,
            env.manager.startSession(durationMinutes = 1, selectedAppIds = setOf("instagram"))
        )
        assertEquals(
            StartSessionResult.InvalidDuration,
            env.manager.startSession(durationMinutes = 481, selectedAppIds = setOf("instagram"))
        )
        assertEquals(
            StartSessionResult.NoAppsSelected,
            env.manager.startSession(durationMinutes = 30, selectedAppIds = emptySet())
        )
    }

    @Test
    fun startSession_normalMode_allowsCancelAndLiveConfigUpdates() = runTest {
        val env = createManager()

        val result = env.manager.startSession(
            durationMinutes = 15,
            selectedAppIds = setOf("instagram", "youtube"),
            mode = ProtectionMode.NORMAL,
            appBlockConfigs = mapOf(
                "instagram" to AppBlockConfig.BOTH,
                "youtube" to AppBlockConfig.REELS_ONLY
            )
        )
        assertTrue(result is StartSessionResult.Started)
        assertTrue(env.manager.state.value.isActive)
        assertFalse(env.manager.state.value.isStrictActive)
        assertFalse(env.manager.state.value.isSettingsLocked)
        assertEquals(AppBlockConfig.BOTH, env.manager.state.value.activeSession?.configFor("instagram"))
        assertTrue(env.manager.state.value.activeSession?.configFor("instagram")?.blocksWholeApp == true)
        assertEquals(AppBlockConfig.REELS_ONLY, env.manager.state.value.activeSession?.configFor("youtube"))
        assertFalse(env.manager.state.value.activeSession?.configFor("youtube")?.blocksWholeApp == true)

        // Live Normal Mode config & app edits persist
        env.manager.updateActiveNormalConfig("instagram", AppBlockConfig.REELS_ONLY)
        assertEquals(AppBlockConfig.REELS_ONLY, env.repo.getActiveSession()?.configFor("instagram"))

        assertTrue(env.manager.updateActiveNormalAppSelection("facebook", true))
        assertTrue(env.manager.isPackageProtectedNow("com.facebook.katana"))
        assertTrue(env.manager.updateActiveNormalAppSelection("youtube", false))
        assertTrue(env.manager.updateActiveNormalAppSelection("facebook", false))
        // Cannot drop the last remaining protected app while active
        assertFalse(env.manager.updateActiveNormalAppSelection("instagram", false))
        assertTrue(env.manager.isPackageProtectedNow("com.instagram.android"))

        // Cancel Guard stops session and marks history CANCELLED
        val stopsBeforeCancel = env.monitor.stoppedCount
        assertTrue(env.manager.cancelNormalSession())
        assertFalse(env.manager.state.value.isActive)
        assertNull(env.repo.getActiveSession())
        assertEquals(1, env.scheduler.cancelledCount)
        assertEquals(stopsBeforeCancel + 1, env.monitor.stoppedCount)
        assertEquals("CANCELLED", env.history.records.first().status)
        assertFalse(env.history.records.first().completedNaturally)
    }

    @Test
    fun startSession_strictMode_locksSettingsRefusesCancelAndIgnoresEdits() = runTest {
        val env = createManager()

        val result = env.manager.startSession(
            durationMinutes = 30,
            selectedAppIds = setOf("instagram", "youtube"),
            mode = ProtectionMode.STRICT,
            appBlockConfigs = mapOf("instagram" to AppBlockConfig.BOTH)
        )
        assertTrue(result is StartSessionResult.Started)
        assertTrue(env.manager.state.value.isActive)
        assertTrue(env.manager.state.value.isStrictActive)
        assertTrue(env.manager.state.value.isSettingsLocked)
        assertEquals(30 * 60_000L, env.scheduler.lastScheduledDelayMs)
        assertEquals(1, env.history.records.size)
        assertEquals("ACTIVE", env.history.records.first().status)
        assertTrue(env.manager.state.value.activeSession?.appBlockConfigs?.isEmpty() == true)
        assertTrue(env.manager.isPackageProtectedNow("com.instagram.android"))
        assertFalse(env.manager.isPackageProtectedNow("com.facebook.katana"))

        // Strict Mode refuses duplicate starts, cancellation, config edits, and app changes
        assertEquals(
            StartSessionResult.AlreadyActive,
            env.manager.startSession(durationMinutes = 60, selectedAppIds = setOf("tiktok"))
        )
        assertFalse(env.manager.cancelNormalSession())
        assertTrue(env.manager.state.value.isActive)
        env.manager.updateActiveNormalConfig("instagram", AppBlockConfig.BOTH)
        assertTrue(env.repo.getActiveSession()?.appBlockConfigs?.isEmpty() == true)
        assertFalse(env.manager.updateActiveNormalAppSelection("facebook", true))
        assertFalse(env.manager.isPackageProtectedNow("com.facebook.katana"))
    }

    @Test
    fun restoreAndEvaluate_preservesModeAndAppBlockConfigsAcrossReboot() = runTest {
        val clock = FakeTimeProvider(wallMs = 1_000_000L, elapsedMs = 20_000L, boot = 1)
        val env = createManager(clock = clock)

        env.manager.startSession(
            durationMinutes = 30,
            selectedAppIds = setOf("instagram"),
            mode = ProtectionMode.NORMAL,
            appBlockConfigs = mapOf("instagram" to AppBlockConfig.BOTH)
        )
        clock.boot = 2
        clock.elapsedMs = 5_000L
        clock.wallMs = 1_000_000L + 10 * 60_000L

        val restored = env.manager.restoreAndEvaluate()
        assertTrue(restored.isActive)
        assertEquals(ProtectionMode.NORMAL, restored.activeMode)
        assertEquals(AppBlockConfig.BOTH, restored.activeSession?.configFor("instagram"))
        assertEquals(20 * 60_000L, restored.remainingMs)
        assertEquals(20 * 60_000L, env.scheduler.lastScheduledDelayMs)
        assertEquals(2, env.repo.getActiveSession()?.bootCount)
        assertEquals(5_000L, env.repo.getActiveSession()?.anchorElapsedMs)
    }

    @Test
    fun evaluateTick_onExpiry_unlocksSettingsRecordsHistoryAndNotifies() = runTest {
        val clock = FakeTimeProvider(wallMs = 2_000_000L, elapsedMs = 10_000L, boot = 4)
        val env = createManager(clock = clock, notificationsEnabled = true)

        env.manager.startSession(15, setOf("tiktok"))
        clock.elapsedMs += 16 * 60_000L
        clock.wallMs += 16 * 60_000L

        val stopsBeforeExpiry = env.monitor.stoppedCount
        val afterExpiry = env.manager.evaluateTick()
        assertFalse(afterExpiry.isActive)
        assertFalse(afterExpiry.isSettingsLocked)
        assertTrue(afterExpiry.showCompletionDialog)
        assertNull(env.repo.getActiveSession())
        assertEquals(1, env.scheduler.cancelledCount)
        assertEquals(stopsBeforeExpiry + 1, env.monitor.stoppedCount)
        assertEquals(1, env.notifier.notificationsSent)
        assertEquals("COMPLETED", env.history.records.first().status)
        assertTrue(env.history.records.first().completedNaturally)
    }

    @Test
    fun evaluateTick_onExpiry_respectsDisabledNotificationPreference() = runTest {
        val clock = FakeTimeProvider(wallMs = 2_000_000L, elapsedMs = 10_000L, boot = 4)
        val env = createManager(clock = clock, notificationsEnabled = false)

        env.manager.startSession(15, setOf("instagram"))
        clock.elapsedMs += 15 * 60_000L
        clock.wallMs += 15 * 60_000L

        val afterExpiry = env.manager.evaluateTick()
        assertFalse(afterExpiry.isActive)
        assertEquals(0, env.notifier.notificationsSent)
        assertTrue(afterExpiry.showCompletionDialog)
    }

    @Test
    fun acknowledgeCompletion_clearsDialogFlag() = runTest {
        val env = createManager()
        env.repo.markSessionCompleted("old-session")
        val state = env.manager.restoreAndEvaluate()
        assertFalse(state.isActive)
        assertTrue(state.showCompletionDialog)
        assertNull(state.activeSession)

        env.manager.acknowledgeCompletion()
        assertFalse(env.manager.state.value.showCompletionDialog)
    }

    private data class TestEnv(
        val manager: SessionManager,
        val repo: InMemorySessionRepository,
        val history: InMemoryHistoryRepository,
        val notifier: FakeNotifier,
        val scheduler: FakeScheduler,
        val monitor: FakeMonitorController
    )

    private fun createManager(
        clock: FakeTimeProvider = FakeTimeProvider(),
        notificationsEnabled: Boolean = true
    ): TestEnv {
        val repo = InMemorySessionRepository()
        val history = InMemoryHistoryRepository()
        val notifier = FakeNotifier()
        val scheduler = FakeScheduler()
        val monitor = FakeMonitorController()
        val prefs = FakePreferenceProvider(notificationsEnabled)
        val manager = SessionManager(
            sessionRepository = repo,
            historyRepository = history,
            preferenceProvider = prefs,
            timeProvider = clock,
            sessionNotifier = notifier,
            expiryScheduler = scheduler,
            monitorController = monitor
        )
        return TestEnv(manager, repo, history, notifier, scheduler, monitor)
    }
}
