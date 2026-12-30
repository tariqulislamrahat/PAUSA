package com.scratch.pausa.data.repository

import com.scratch.pausa.data.local.DiagnosticLogDao
import com.scratch.pausa.data.local.DiagnosticLogEntity
import com.scratch.pausa.domain.model.DetectionResult
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

interface DiagnosticRepository {
    fun observeLogs(): Flow<List<DiagnosticLogEntity>>
    suspend fun record(result: DetectionResult)
    suspend fun clearLogs()
}

@Singleton
class RoomDiagnosticRepository @Inject constructor(
    private val dao: DiagnosticLogDao
) : DiagnosticRepository {
    override fun observeLogs(): Flow<List<DiagnosticLogEntity>> = dao.observeRecent()

    override suspend fun record(result: DetectionResult) {
        dao.insert(
            DiagnosticLogEntity(
                timestampMs = result.timestampMs,
                packageName = result.packageName,
                classification = result.classification.name,
                confidence = result.confidence,
                reason = result.reason.take(180),
                matchedSignalsCsv = result.matchedSignals.joinToString(", ").take(240),
                detectorVersion = result.detectorVersion
            )
        )
        dao.trimOldEntries()
    }

    override suspend fun clearLogs() {
        dao.clearAll()
    }
}
