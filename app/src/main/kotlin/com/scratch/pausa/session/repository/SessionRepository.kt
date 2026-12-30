package com.scratch.pausa.session.repository

import androidx.datastore.preferences.core.edit
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.data.local.PausaPreferences
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.session.model.ActiveSession
import com.scratch.pausa.session.model.SessionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface SessionRepository {
    val activeSessionFlow: Flow<ActiveSession?>
    val unacknowledgedCompletionIdFlow: Flow<String?>
    suspend fun getActiveSession(): ActiveSession?
    suspend fun saveSession(session: ActiveSession)
    suspend fun markSessionCompleted(sessionId: String)
    suspend fun acknowledgeCompletion()
    suspend fun clearSession()
}

@Singleton
class DataStoreSessionRepository @Inject constructor(
    private val preferences: PausaPreferences
) : SessionRepository {

    override val activeSessionFlow: Flow<ActiveSession?> =
        preferences.dataStore.data.map { prefs ->
            val id = prefs[PausaPreferences.Keys.SESSION_ID] ?: return@map null
            val statusRaw = prefs[PausaPreferences.Keys.SESSION_STATUS] ?: return@map null
            val status = SessionStatus.entries.firstOrNull { it.name == statusRaw }
                ?: return@map null
            if (status != SessionStatus.ACTIVE) return@map null

            val startWallMs = prefs[PausaPreferences.Keys.SESSION_START_WALL_MS] ?: return@map null
            val endWallMs = prefs[PausaPreferences.Keys.SESSION_END_WALL_MS] ?: return@map null
            val durationMs = prefs[PausaPreferences.Keys.SESSION_DURATION_MS] ?: return@map null
            val anchorElapsedMs =
                prefs[PausaPreferences.Keys.SESSION_ANCHOR_ELAPSED_MS] ?: return@map null
            val anchorRemainingMs =
                prefs[PausaPreferences.Keys.SESSION_ANCHOR_REMAINING_MS] ?: return@map null
            val bootCount = prefs[PausaPreferences.Keys.SESSION_BOOT_COUNT] ?: -1
            val protectedAppIds = prefs[PausaPreferences.Keys.SESSION_PROTECTED_APP_IDS]
                ?.filter { SupportedApp.fromId(it) != null }
                ?.toSet()
                .orEmpty()
            val modeRaw = prefs[PausaPreferences.Keys.SESSION_MODE]
            val mode = ProtectionMode.entries.firstOrNull { it.name == modeRaw }
                ?: ProtectionMode.NORMAL
            val configs = AppCategoryLabels.decodeConfigMap(
                prefs[PausaPreferences.Keys.SESSION_LOCKED_APP_CONFIGS]
            )

            val candidate = ActiveSession(
                id = id,
                startWallMs = startWallMs,
                endWallMs = endWallMs,
                durationMs = durationMs,
                anchorElapsedMs = anchorElapsedMs,
                anchorRemainingMs = anchorRemainingMs,
                bootCount = bootCount,
                protectedAppIds = protectedAppIds,
                status = status,
                mode = mode,
                appBlockConfigs = configs
            )
            candidate.takeIf { it.isValid() }
        }

    override val unacknowledgedCompletionIdFlow: Flow<String?> =
        preferences.dataStore.data.map { prefs ->
            prefs[PausaPreferences.Keys.SESSION_UNACKNOWLEDGED_COMPLETION_ID]
        }

    override suspend fun getActiveSession(): ActiveSession? = activeSessionFlow.first()

    override suspend fun saveSession(session: ActiveSession) {
        require(session.isValid()) { "Cannot persist invalid session configuration." }
        preferences.dataStore.edit { prefs ->
            prefs[PausaPreferences.Keys.SESSION_ID] = session.id
            prefs[PausaPreferences.Keys.SESSION_STATUS] = session.status.name
            prefs[PausaPreferences.Keys.SESSION_MODE] = session.mode.name
            prefs[PausaPreferences.Keys.SESSION_START_WALL_MS] = session.startWallMs
            prefs[PausaPreferences.Keys.SESSION_END_WALL_MS] = session.endWallMs
            prefs[PausaPreferences.Keys.SESSION_DURATION_MS] = session.durationMs
            prefs[PausaPreferences.Keys.SESSION_ANCHOR_ELAPSED_MS] = session.anchorElapsedMs
            prefs[PausaPreferences.Keys.SESSION_ANCHOR_REMAINING_MS] = session.anchorRemainingMs
            prefs[PausaPreferences.Keys.SESSION_BOOT_COUNT] = session.bootCount
            prefs[PausaPreferences.Keys.SESSION_PROTECTED_APP_IDS] = session.protectedAppIds
            prefs[PausaPreferences.Keys.SESSION_LOCKED_APP_CONFIGS] =
                AppCategoryLabels.encodeConfigMap(session.appBlockConfigs)
            prefs.remove(PausaPreferences.Keys.SESSION_UNACKNOWLEDGED_COMPLETION_ID)
        }
    }

    override suspend fun markSessionCompleted(sessionId: String) {
        preferences.dataStore.edit { prefs ->
            clearActiveKeys(prefs)
            prefs[PausaPreferences.Keys.SESSION_STATUS] = SessionStatus.COMPLETED.name
            prefs[PausaPreferences.Keys.SESSION_UNACKNOWLEDGED_COMPLETION_ID] = sessionId
        }
    }

    override suspend fun acknowledgeCompletion() {
        preferences.dataStore.edit { prefs ->
            prefs.remove(PausaPreferences.Keys.SESSION_UNACKNOWLEDGED_COMPLETION_ID)
        }
    }

    override suspend fun clearSession() {
        preferences.dataStore.edit { prefs ->
            clearActiveKeys(prefs)
            prefs[PausaPreferences.Keys.SESSION_STATUS] = SessionStatus.INACTIVE.name
        }
    }

    private fun clearActiveKeys(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        prefs.remove(PausaPreferences.Keys.SESSION_ID)
        prefs.remove(PausaPreferences.Keys.SESSION_MODE)
        prefs.remove(PausaPreferences.Keys.SESSION_START_WALL_MS)
        prefs.remove(PausaPreferences.Keys.SESSION_END_WALL_MS)
        prefs.remove(PausaPreferences.Keys.SESSION_DURATION_MS)
        prefs.remove(PausaPreferences.Keys.SESSION_ANCHOR_ELAPSED_MS)
        prefs.remove(PausaPreferences.Keys.SESSION_ANCHOR_REMAINING_MS)
        prefs.remove(PausaPreferences.Keys.SESSION_BOOT_COUNT)
        prefs.remove(PausaPreferences.Keys.SESSION_PROTECTED_APP_IDS)
        prefs.remove(PausaPreferences.Keys.SESSION_LOCKED_APP_CONFIGS)
    }
}
