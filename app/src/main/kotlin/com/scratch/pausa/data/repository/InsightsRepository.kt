package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.BlockingEventDao
import com.scratch.pausa.data.local.BlockingEventEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface InsightsRepository {
    fun observeBlockingEvents(): Flow<List<BlockingEventEntity>>
    suspend fun recordBlock(appId: String, categoryName: String, timestampMs: Long)
    suspend fun clearAll()
}

@Singleton
class RoomInsightsRepository @Inject constructor(
    private val dao: BlockingEventDao
) : InsightsRepository {
    override fun observeBlockingEvents(): Flow<List<BlockingEventEntity>> = dao.observeRecent()

    override suspend fun recordBlock(appId: String, categoryName: String, timestampMs: Long) {
        dao.insert(
            BlockingEventEntity(
                timestampMs = timestampMs,
                appId = appId,
                categoryName = categoryName
            )
        )
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }
}
