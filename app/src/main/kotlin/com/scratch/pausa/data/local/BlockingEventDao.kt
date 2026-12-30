package com.scratch.pausa.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockingEventDao {
    @Query("SELECT * FROM blocking_events ORDER BY timestampMs DESC LIMIT 500")
    fun observeRecent(): Flow<List<BlockingEventEntity>>

    @Insert
    suspend fun insert(entity: BlockingEventEntity)

    @Query("DELETE FROM blocking_events")
    suspend fun clearAll()
}
