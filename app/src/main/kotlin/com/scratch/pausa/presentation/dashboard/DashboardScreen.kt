package com.scratch.pausa.presentation.dashboard

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.core.design.ConfirmationDialog
import com.scratch.pausa.core.design.FocusStatusCard
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaSelectableChip
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.ProtectionModeSwitcher
import com.scratch.pausa.core.design.SessionCompletionDialog
import com.scratch.pausa.core.design.SessionTimer
import com.scratch.pausa.core.design.rememberReducedMotion
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.ProtectionStatusType
import com.scratch.pausa.domain.model.QuickPreset
import com.scratch.pausa.domain.model.SessionDurationPreset
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.StateFlow

private val END_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
private val DURATION_ROW_1 = listOf(
    SessionDurationPreset.FIFTEEN_MIN,
    SessionDurationPreset.THIRTY_MIN,
    SessionDurationPreset.FORTY_FIVE_MIN
)
private val DURATION_ROW_2 = listOf(
    SessionDurationPreset.ONE_HOUR,
    SessionDurationPreset.TWO_HOURS
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    onOpenPermissions: () -> Unit,
    onOpenProtectedApps: () -> Unit,
    onOpenHistory: () -> Unit,
    isTabActive: Boolean = true,
    isTabActiveFlow: StateFlow<Boolean>? = null,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = rememberReducedMotion()
    var pendingStartAfterVpn by remember { mutableStateOf(false) }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val granted = result.resultCode == Activity.RESULT_OK
        if (pendingStartAfterVpn) {
            pendingStartAfterVpn = false
            viewModel.startSessionAfterVpnConsent(granted)
        } else {
            viewModel.onVpnConsentResult(granted)
        }
    }

    val latestIsTabActive by rememberUpdatedState(isTabActive)
    LaunchedEffect(isTabActiveFlow, isTabActive) {
        if (isTabActiveFlow != null) {
            isTabActiveFlow.collect { active ->
                val started = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                viewModel.setDashboardVisible(active && started)
            }
        } else {
            viewModel.setDashboardVisible(isTabActive)
        }
    }

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    wasPaused = true
                    viewModel.setDashboardVisible(false)
                }
                Lifecycle.Event.ON_RESUME -> {
                    val activeNow = isTabActiveFlow?.value ?: latestIsTabActive
                    if (activeNow) {
                        viewModel.setDashboardVisible(true)
                    }
                    if (wasPaused) {
                        wasPaused = false
                        viewModel.refreshSystemState(forceRefresh = true)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isActive = state.isSessionActive
    val isStrictActive = state.isStrictActive
    val endTimeFormatted = remember(state.activeSessionEndWallMs) {
        val endMs = state.activeSessionEndWallMs
        if (endMs != null) {
            Instant.ofEpochMilli(endMs)
                .atZone(ZoneId.systemDefault())
                .format(END_TIME_FORMATTER)
        } else {
            ""
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Consistent PAUSA robot-face brand mark beside title inside compact header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(start = PausaSpacing.screenHorizontal, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Image(
                    painter = painterResource(PausaIcons.BrandShield),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "PAUSA",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            IconButton(onClick = onOpenHistory) {
                Icon(
                    painter = painterResource(PausaIcons.History),
                    contentDescription = "Session history",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PausaSpacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = when {
                        isStrictActive -> "Strict mode active"
                        isActive -> "Guard active"
                        else -> "Stay intentional"
                    },
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (!isActive) {
                    Text(
                        text = if (state.selectedMode == ProtectionMode.STRICT) {
                            "Blocks selected apps until the timer ends."
                        } else {
                            "Pauses Feed & Reels · Cancel anytime."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Show status banner only when permission/service needs user action
            val needsAttention = state.systemStateLoaded && (
                state.protectionStatus.type == ProtectionStatusType.PERMISSION_REQUIRED ||
                    state.protectionStatus.type == ProtectionStatusType.SERVICE_UNAVAILABLE ||
                    state.protectionStatus.type == ProtectionStatusType.PARTIALLY_AVAILABLE
                )
            AnimatedVisibility(
                visible = needsAttention,
                enter = if (reducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)) + expandVertically(tween(180)),
                exit = if (reducedMotion) fadeOut(tween(0)) else fadeOut(tween(120)) + shrinkVertically(tween(150))
            ) {
                FocusStatusCard(
                    status = state.protectionStatus,
                    actionLabel = when (state.protectionStatus.type) {
                        ProtectionStatusType.PERMISSION_REQUIRED,
                        ProtectionStatusType.SERVICE_UNAVAILABLE -> "Fix"
                        ProtectionStatusType.PARTIALLY_AVAILABLE -> if (isActive) null else "Protected"
                        else -> null
                    },
                    onActionClick = when (state.protectionStatus.type) {
                        ProtectionStatusType.PERMISSION_REQUIRED,
                        ProtectionStatusType.SERVICE_UNAVAILABLE -> onOpenPermissions
                        ProtectionStatusType.PARTIALLY_AVAILABLE -> if (isActive) null else onOpenProtectedApps
                        else -> null
                    }
                )
            }

            if (isActive) {
                if (state.vpnConsentRequired) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Allow VPN permission to also pause app internet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    viewModel.prepareVpnIntent()?.let { intent ->
                                        pendingStartAfterVpn = false
                                        vpnConsentLauncher.launch(intent)
                                    } ?: viewModel.onVpnConsentResult(true)
                                }
                            ) {
                                Text("Allow", color = MaterialTheme.colorScheme.onTertiaryContainer)
                            }
                        }
                    }
                }

                ActiveCountdownSection(
                    timerStateFlow = viewModel.timerState,
                    endTimeFormatted = endTimeFormatted,
                    blockedCount = state.pausesThisSession,
                    modeLabel = (state.activeSessionMode ?: state.selectedMode).label
                )

                // Normal Mode allows cancelling anytime; Strict Mode provides zero cancel/pause/disable controls
                if (!isStrictActive) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.cancelNormalGuard() },
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .widthIn(min = 180.dp, max = 260.dp)
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp)
                        ) {
                            Text("Cancel Guard", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painter = painterResource(PausaIcons.Lock),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Locked until the timer ends.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Exactly TWO modes: Normal / Strict
                ProtectionModeSwitcher(
                    selectedMode = state.selectedMode,
                    enabled = true,
                    onSelect = { mode ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectMode(mode)
                    }
                )

                // Preserved presets: Study / Work / Reading / Sleep
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Presets",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickPreset.entries.forEach { preset ->
                            PausaSelectableChip(
                                label = preset.label,
                                selected = state.activePreset == preset,
                                heightDp = 38,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.applyPreset(preset)
                                }
                            )
                        }
                    }
                }

                // Balanced 3x2 duration grid with tight, exact 8dp rhythm
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Duration",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val isCustomSelected = SessionDurationPreset.fromMinutes(state.selectedDurationMinutes) == null
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DURATION_ROW_1.forEach { preset ->
                                PausaSelectableChip(
                                    label = preset.shortLabel,
                                    selected = state.selectedDurationMinutes == preset.minutes,
                                    heightDp = 40,
                                    fillTextWidth = true,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectDuration(preset.minutes)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DURATION_ROW_2.forEach { preset ->
                                PausaSelectableChip(
                                    label = preset.shortLabel,
                                    selected = state.selectedDurationMinutes == preset.minutes,
                                    heightDp = 40,
                                    fillTextWidth = true,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectDuration(preset.minutes)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            PausaSelectableChip(
                                label = if (isCustomSelected) {
                                    SessionDurationPreset.formatCompact(state.selectedDurationMinutes)
                                } else {
                                    "Custom"
                                },
                                selected = isCustomSelected,
                                heightDp = 40,
                                fillTextWidth = true,
                                onClick = { viewModel.openCustomDurationDialog() },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            )

            // Compact Protected Apps overview: exactly 4 monochrome theme-matched icons in one centered row
            val selectedIds = state.selectedAppIds
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isStrictActive) "Blocked apps" else "Protected apps",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!isStrictActive) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                            TextButton(
                                onClick = onOpenProtectedApps,
                                modifier = Modifier.height(32.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text("Edit", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SupportedApp.entries.forEach { app ->
                        val isProtected = app.id in selectedIds
                        val iconRes = when (app) {
                            SupportedApp.INSTAGRAM -> PausaIcons.AppInstagramMono
                            SupportedApp.FACEBOOK -> PausaIcons.AppFacebookMono
                            SupportedApp.YOUTUBE -> PausaIcons.AppYouTubeMono
                            SupportedApp.TIKTOK -> PausaIcons.AppTikTokMono
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .widthIn(min = 46.dp, max = 54.dp)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isProtected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    }
                                )
                                .clickable(enabled = !isStrictActive) { onOpenProtectedApps() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = if (isProtected) {
                                    "${app.displayName}, protected"
                                } else {
                                    "${app.displayName}, off"
                                },
                                modifier = Modifier.size(23.dp),
                                tint = if (isProtected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
                                }
                            )
                        }
                    }
                }
            }

            // Balanced Start guard control: extra breathing room from icons above, tighter bottom margin
            if (!isActive) {
                StartGuardControl(
                    selectedMode = state.selectedMode,
                    systemStateLoaded = state.systemStateLoaded,
                    isProtectionReady = state.permissions.isProtectionReady,
                    isStarting = state.isStarting,
                    inlineMessage = state.inlineMessage,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (state.systemStateLoaded && !state.permissions.isProtectionReady) {
                            onOpenPermissions()
                        } else if (state.selectedMode == ProtectionMode.NORMAL &&
                            state.selectedApps.isNotEmpty() &&
                            viewModel.needsVpnConsentForSelection()
                        ) {
                            val vpnIntent = viewModel.prepareVpnIntent()
                            if (vpnIntent != null) {
                                pendingStartAfterVpn = true
                                vpnConsentLauncher.launch(vpnIntent)
                            } else {
                                val startedOrHandled = viewModel.requestStartSession()
                                if (!startedOrHandled) {
                                    onOpenPermissions()
                                }
                            }
                        } else {
                            val startedOrHandled = viewModel.requestStartSession()
                            if (!startedOrHandled) {
                                onOpenPermissions()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (state.showStartConfirmation) {
        ConfirmationDialog(
            title = "Start strict session?",
            description = "Selected apps will be blocked completely for ${SessionDurationPreset.formatMinutes(state.selectedDurationMinutes)}. You cannot cancel or edit this session inside PAUSA.",
            confirmLabel = "Confirm",
            dismissLabel = "Cancel",
            icon = PausaIcons.ShieldLock,
            onConfirm = {
                if (viewModel.needsVpnConsentForSelection()) {
                    viewModel.dismissStartConfirmation()
                    val vpnIntent = viewModel.prepareVpnIntent()
                    if (vpnIntent != null) {
                        pendingStartAfterVpn = true
                        vpnConsentLauncher.launch(vpnIntent)
                    } else {
                        viewModel.confirmStartSession()
                    }
                } else {
                    viewModel.confirmStartSession()
                }
            },
            onDismiss = { viewModel.dismissStartConfirmation() }
        )
    }

    if (state.showCompletionDialog) {
        SessionCompletionDialog(onDismiss = { viewModel.dismissCompletionDialog() })
    }

    if (state.showCustomDurationDialog) {
        CustomDurationDialog(
            initialMinutes = state.selectedDurationMinutes,
            onConfirm = { minutes ->
                viewModel.selectDuration(minutes)
                viewModel.dismissCustomDurationDialog()
            },
            onDismiss = { viewModel.dismissCustomDurationDialog() }
        )
    }
}

@Composable
private fun StartGuardControl(
    selectedMode: ProtectionMode,
    systemStateLoaded: Boolean,
    isProtectionReady: Boolean,
    isStarting: Boolean,
    inlineMessage: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed && !isStarting) 0.975f else 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 90),
        label = "start_guard_press_scale"
    )
    val needsPermission = systemStateLoaded && !isProtectionReady
    val enabled = systemStateLoaded && !isStarting
    val label = when {
        isStarting -> "Starting…"
        needsPermission -> "Enable PAUSA Guard"
        selectedMode == ProtectionMode.STRICT -> "Start strict session"
        else -> "Start guard"
    }
    val iconRes = when {
        needsPermission -> PausaIcons.Accessibility
        selectedMode == ProtectionMode.STRICT -> PausaIcons.ShieldLock
        else -> PausaIcons.PlayArrow
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = RoundedCornerShape(25.dp),
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .widthIn(min = 200.dp, max = 264.dp)
                .height(50.dp)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
        ) {
            if (isStarting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
        if (inlineMessage != null) {
            Text(
                text = inlineMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ActiveCountdownSection(
    timerStateFlow: StateFlow<DashboardTimerState>,
    endTimeFormatted: String,
    blockedCount: Int,
    modeLabel: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val ringSize = minOf(216.dp, maxWidth.coerceAtLeast(168.dp))
                val innerWidthDp = (ringSize - 44.dp).value
                ActiveCountdownRing(
                    timerStateFlow = timerStateFlow,
                    ringSize = ringSize,
                    innerWidthDp = innerWidthDp,
                    endTimeFormatted = endTimeFormatted
                )
            }
            Text(
                text = "$modeLabel · $blockedCount blocked",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ActiveCountdownRing(
    timerStateFlow: StateFlow<DashboardTimerState>,
    ringSize: androidx.compose.ui.unit.Dp,
    innerWidthDp: Float,
    endTimeFormatted: String
) {
    val timerState by timerStateFlow.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier.size(ringSize),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { timerState.progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 8.dp,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            strokeCap = StrokeCap.Round
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SessionTimer(
                remainingMs = timerState.remainingMs,
                availableWidthDp = innerWidthDp
            )
            Text(
                text = "Ends at $endTimeFormatted",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun CustomDurationDialog(
    initialMinutes: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val stops = SessionDurationPreset.CUSTOM_STOPS
    val initialIndex = remember(initialMinutes) {
        SessionDurationPreset.nearestStopIndex(initialMinutes)
    }
    var stopIndex by remember { mutableStateOf(initialIndex) }
    val selectedMinutes = stops[stopIndex]
    val formatted = SessionDurationPreset.formatMinutes(selectedMinutes)
    val haptic = LocalHapticFeedback.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Custom duration",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = formatted,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Slider(
                        value = stopIndex.toFloat(),
                        onValueChange = { raw ->
                            val next = raw.roundToInt().coerceIn(0, stops.lastIndex)
                            if (next != stopIndex) {
                                stopIndex = next
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        valueRange = 0f..stops.lastIndex.toFloat(),
                        steps = stops.size - 2,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            activeTickColor = MaterialTheme.colorScheme.primary.copy(alpha = 0f),
                            inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { stateDescription = formatted }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "5 min",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "8 hours",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMinutes) },
                shape = RoundedCornerShape(24.dp)
            ) { Text("Set") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge
    )
}
