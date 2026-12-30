package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.SessionHistoryDao
import com.scratch.pausa.data.local.SessionHistoryEntity
import com.scratch.pausa.domain.model.SessionRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface HistoryRepository {
    fun observeHistory(): Flow<List<SessionRecord>>
    suspend fun recordSession(record: SessionRecord)
    suspend fun clearHistory()
}

@Singleton
class RoomHistoryRepository @Inject constructor(
    private val dao: SessionHistoryDao
) : HistoryRepository {
    override fun observeHistory(): Flow<List<SessionRecord>> =
        dao.observeAll().map { entities ->
            entities.map { entity ->
                SessionRecord(
                    id = entity.id,
                    startWallMs = entity.startWallMs,
                    endWallMs = entity.endWallMs,
                    durationMinutes = entity.durationMinutes,
                    protectedAppIds = entity.protectedAppIdsCsv
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() },
                    status = entity.status,
                    completedNaturally = entity.completedNaturally
                )
            }
        }

    override suspend fun recordSession(record: SessionRecord) {
        dao.upsert(
            SessionHistoryEntity(
                id = record.id,
                startWallMs = record.startWallMs,
                endWallMs = record.endWallMs,
                durationMinutes = record.durationMinutes,
                protectedAppIdsCsv = record.protectedAppIds.joinToString(","),
                status = record.status,
                completedNaturally = record.completedNaturally
            )
        )
    }

    override suspend fun clearHistory() {
        dao.clearAll()
    }
}
