package com.scratch.pausa.presentation.protectedapps

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scratch.pausa.core.design.AppBlockConfigSelector
import com.scratch.pausa.core.design.AppSelectionRow
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.PausaTopBar
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.ProtectionMode

@Composable
fun ProtectedAppsScreen(
    onOpenPermissions: () -> Unit,
    viewModel: ProtectedAppsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onVpnConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> if (wasPaused) {
                    wasPaused = false
                    viewModel.refresh(forceRefresh = true)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isStrict = state.mode == ProtectionMode.STRICT

    Column(modifier = Modifier.fillMaxSize()) {
        PausaTopBar(title = "Protected", windowInsets = WindowInsets(0))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            if (state.isLocked) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PausaSpacing.screenHorizontal, vertical = PausaSpacing.sm),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(PausaSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            painter = painterResource(PausaIcons.Lock),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Locked during active Strict session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            } else if (state.isLoaded && !state.hasAccessibilityPermission) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PausaSpacing.screenHorizontal, vertical = PausaSpacing.sm),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = PausaSpacing.lg, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Accessibility permission required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onOpenPermissions) {
                            Text("Enable", color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            } else if (isStrict) {
                Text(
                    text = "Strict mode blocks selected apps completely.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = PausaSpacing.screenHorizontal,
                        vertical = PausaSpacing.sm
                    )
                )
            }

            if (state.isSessionActive && state.vpnConsentRequired) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PausaSpacing.screenHorizontal, vertical = PausaSpacing.xs),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = PausaSpacing.lg, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Allow VPN to also block app internet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                viewModel.prepareVpnIntent()?.let { vpnConsentLauncher.launch(it) }
                                    ?: viewModel.onVpnConsentResult(true)
                            }
                        ) {
                            Text("Allow", color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
            }

            val selectedCount = state.apps.count { it.isInstalled && it.isSelected }
            state.apps.forEachIndexed { index, info ->
                val cfg = state.appBlockConfigs[info.app.id] ?: AppBlockConfig.REELS_ONLY
                val keepLastActiveApp = state.isSessionActive && !isStrict && info.isSelected && selectedCount <= 1
                val subtitle = when {
                    !info.isInstalled -> "Not installed"
                    isStrict -> "Full app blocked in Strict mode"
                    info.isSelected -> AppCategoryLabels.summaryFor(info.app, cfg)
                    else -> "Off"
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    AppSelectionRow(
                        appName = info.displayName,
                        targetLabel = subtitle,
                        statusLabel = if (!info.isInstalled) {
                            "Unavailable"
                        } else if (state.isLoaded && !state.hasAccessibilityPermission) {
                            "Permission needed"
                        } else if (isStrict) {
                            "Strict app block"
                        } else if (keepLastActiveApp) {
                            "Keep at least 1 active"
                        } else if (info.isSelected && cfg.blocksWholeApp) {
                            "Full app block"
                        } else {
                            "Normal mode"
                        },
                        drawable = info.icon,
                        imageBitmap = info.iconBitmap,
                        isInstalled = info.isInstalled,
                        isSelected = info.isSelected,
                        isLocked = state.isLocked || keepLastActiveApp,
                        statusIsPositive = info.isInstalled &&
                            state.hasAccessibilityPermission &&
                            info.capability == DetectionCapability.VERIFIED,
                        onToggle = { checked -> viewModel.toggleApp(info.app.id, checked) }
                    )

                    // Feed (full-app block, automatically includes Reels) or Reels-only in Normal Mode
                    if (!isStrict && info.isInstalled && info.isSelected) {
                        AppBlockConfigSelector(
                            selectedConfig = cfg,
                            feedLabel = AppCategoryLabels.feedLabel(info.app),
                            reelsLabel = AppCategoryLabels.reelsLabel(info.app),
                            enabled = !state.isLocked,
                            onSelect = { newCfg -> viewModel.setAppBlockConfig(info.app.id, newCfg) },
                            modifier = Modifier.padding(
                                start = PausaSpacing.screenHorizontal,
                                end = PausaSpacing.screenHorizontal,
                                bottom = 14.dp
                            )
                        )
                    }
                }

                if (index < state.apps.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = PausaSpacing.screenHorizontal),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
