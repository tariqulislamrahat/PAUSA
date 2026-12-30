package com.scratch.pausa.presentation.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scratch.pausa.core.design.ConfirmationDialog
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.PausaTopBar
import com.scratch.pausa.core.design.SectionHeading
import com.scratch.pausa.domain.model.SessionDurationPreset
import com.scratch.pausa.domain.model.SessionRecord
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            PausaTopBar(
                title = "History & insights",
                onNavigateBack = onBack,
                actions = {
                    if (state.sessions.isNotEmpty() || state.insights.totalBlockedEvents > 0) {
                        IconButton(onClick = { showClearDialog = true }) {
                            Icon(
                                painter = painterResource(PausaIcons.Delete),
                                contentDescription = "Clear history and insights"
                            )
                        }
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (state.sessions.isEmpty() && state.insights.totalBlockedEvents == 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = PausaSpacing.xl),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(PausaIcons.History),
                        contentDescription = null,
                        modifier = Modifier.size(28.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "No activity yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Your completed sessions will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PausaSpacing.screenHorizontal, vertical = PausaSpacing.sm),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                InsightMetric(
                                    label = "Completed",
                                    value = state.insights.completedSessions.toString(),
                                    modifier = Modifier.weight(1f)
                                )
                                InsightMetric(
                                    label = "Committed",
                                    value = SessionDurationPreset.formatMinutes(
                                        state.insights.totalCommittedMinutes.coerceAtLeast(0)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(modifier = Modifier.fillMaxWidth()) {
                                InsightMetric(
                                    label = "Most blocked app",
                                    value = state.insights.mostBlockedApp,
                                    modifier = Modifier.weight(1f)
                                )
                                InsightMetric(
                                    label = "Top section",
                                    value = state.insights.mostBlockedCategory,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    SectionHeading("Sessions")
                }

                itemsIndexed(state.sessions, key = { _, item -> item.id }) { index, record ->
                    HistoryRow(record = record)
                    if (index < state.sessions.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = PausaSpacing.screenHorizontal),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }

    if (showClearDialog) {
        ConfirmationDialog(
            title = "Clear history & insights?",
            description = "This removes all locally stored session records and blocking counts.",
            confirmLabel = "Clear",
            dismissLabel = "Cancel",
            icon = PausaIcons.Delete,
            onConfirm = {
                viewModel.clearHistory()
                showClearDialog = false
            },
            onDismiss = { showClearDialog = false }
        )
    }
}

@Composable
private fun InsightMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun HistoryRow(record: SessionRecord) {
    val zone = ZoneId.systemDefault()
    val startDateTime = Instant.ofEpochMilli(record.startWallMs).atZone(zone)
    val dateText = startDateTime.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    val timeText = startDateTime.format(DateTimeFormatter.ofPattern("h:mm a"))
    val durationText = SessionDurationPreset.formatMinutes(record.durationMinutes)
    val statusLabel = when {
        record.completedNaturally -> "Completed"
        record.status == "ACTIVE" -> "Active"
        record.status == "CANCELLED" -> "Cancelled"
        else -> record.status.lowercase().replaceFirstChar { it.uppercase() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PausaSpacing.screenHorizontal, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "$timeText · $durationText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            shape = MaterialTheme.shapes.small,
            color = if (record.completedNaturally) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ) {
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (record.completedNaturally) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
