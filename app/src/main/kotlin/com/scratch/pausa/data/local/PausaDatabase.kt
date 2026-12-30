package com.scratch.pausa.data.local

import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.RoomDatabase

@Entity(tableName = "session_history")
data class SessionHistoryEntity(
    @PrimaryKey val id: String,
    val startWallMs: Long,
    val endWallMs: Long,
    val durationMinutes: Int,
    val protectedAppIdsCsv: String,
    val status: String,
    val completedNaturally: Boolean
)

/**
 * Technical-only detection outcome record (opt-in diagnostic mode).
 * Intentionally stores zero user text, messages, captions, or media content.
 */
@Entity(tableName = "diagnostic_logs")
data class DiagnosticLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val packageName: String,
    val classification: String,
    val confidence: Float,
    val reason: String,
    val matchedSignalsCsv: String,
    val detectorVersion: String
)

/**
 * Content-free local record of real blocking interventions for Usage Insights.
 */
@Entity(tableName = "blocking_events")
data class BlockingEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val appId: String,
    val categoryName: String
)

@Database(
    entities = [
        SessionHistoryEntity::class,
        DiagnosticLogEntity::class,
        BlockingEventEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class PausaDatabase : RoomDatabase() {
    abstract fun sessionHistoryDao(): SessionHistoryDao
    abstract fun diagnosticLogDao(): DiagnosticLogDao
    abstract fun blockingEventDao(): BlockingEventDao
}
