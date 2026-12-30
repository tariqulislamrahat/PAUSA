package com.scratch.pausa.presentation.history

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.data.repository.HistoryRepository
import com.scratch.pausa.data.repository.InsightsRepository
import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.SessionDurationPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

private val HISTORY_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
private val HISTORY_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")

@Immutable
data class UsageInsightsSummary(
    val completedSessions: Int = 0,
    val totalCommittedMinutes: Int = 0,
    val totalBlockedEvents: Int = 0,
    val mostBlockedApp: String = "—",
    val mostBlockedCategory: String = "—"
)

@Immutable
data class HistoryRowUi(
    val id: String,
    val dateText: String,
    val subtitleText: String,
    val statusLabel: String,
    val completedNaturally: Boolean
)

@Immutable
data class HistoryUiState(
    val sessions: List<HistoryRowUi> = emptyList(),
    val insights: UsageInsightsSummary = UsageInsightsSummary(),
    val isLoaded: Boolean = false
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val historyRepository: HistoryRepository,
    private val insightsRepository: InsightsRepository
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> = combine(
        historyRepository.observeHistory(),
        insightsRepository.observeBlockingEvents()
    ) { sessions, events ->
        val zone = ZoneId.systemDefault()
        val rows = sessions.map { record ->
            val startDateTime = Instant.ofEpochMilli(record.startWallMs).atZone(zone)
            val dateText = startDateTime.format(HISTORY_DATE_FORMATTER)
            val timeText = startDateTime.format(HISTORY_TIME_FORMATTER)
            val durationText = SessionDurationPreset.formatMinutes(record.durationMinutes)
            val statusLabel = when {
                record.completedNaturally -> "Completed"
                record.status == "ACTIVE" -> "Active"
                record.status == "CANCELLED" -> "Cancelled"
                else -> record.status.lowercase().replaceFirstChar { it.uppercase() }
            }
            HistoryRowUi(
                id = record.id,
                dateText = dateText,
                subtitleText = "$timeText · $durationText",
                statusLabel = statusLabel,
                completedNaturally = record.completedNaturally
            )
        }
        val completed = sessions.filter { it.completedNaturally }
        val topAppId = events.groupingBy { it.appId }.eachCount().maxByOrNull { it.value }?.key
        val topAppLabel = topAppId?.let { SupportedApp.fromId(it)?.displayName ?: it } ?: "—"
        val topCatKey = events.groupingBy { it.categoryName }.eachCount().maxByOrNull { it.value }?.key
        val topCatLabel = when (topCatKey) {
            null -> "—"
            "STRICT_MODE" -> "Strict mode"
            "FEED", "NEWS_FEED" -> "Feed"
            "REELS" -> "Reels"
            else -> ContentCategory.entries.firstOrNull { it.name == topCatKey }?.displayName ?: topCatKey
        }
        HistoryUiState(
            sessions = rows,
            insights = UsageInsightsSummary(
                completedSessions = completed.size,
                totalCommittedMinutes = completed.sumOf { it.durationMinutes },
                totalBlockedEvents = events.size,
                mostBlockedApp = topAppLabel,
                mostBlockedCategory = topCatLabel
            ),
            isLoaded = true
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = HistoryUiState()
        )

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            insightsRepository.clearAll()
        }
    }
}
