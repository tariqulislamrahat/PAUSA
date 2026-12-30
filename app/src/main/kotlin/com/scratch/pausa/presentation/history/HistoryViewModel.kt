package com.scratch.pausa.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.data.repository.HistoryRepository
import com.scratch.pausa.data.repository.InsightsRepository
import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.SessionRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class UsageInsightsSummary(
    val completedSessions: Int = 0,
    val totalCommittedMinutes: Int = 0,
    val totalBlockedEvents: Int = 0,
    val mostBlockedApp: String = "—",
    val mostBlockedCategory: String = "—"
)

data class HistoryUiState(
    val sessions: List<SessionRecord> = emptyList(),
    val insights: UsageInsightsSummary = UsageInsightsSummary()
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
            sessions = sessions,
            insights = UsageInsightsSummary(
                completedSessions = completed.size,
                totalCommittedMinutes = completed.sumOf { it.durationMinutes },
                totalBlockedEvents = events.size,
                mostBlockedApp = topAppLabel,
                mostBlockedCategory = topCatLabel
            )
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HistoryUiState()
    )

    fun clearHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            insightsRepository.clearAll()
        }
    }
}
