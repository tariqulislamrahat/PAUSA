package com.scratch.pausa.presentation.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scratch.pausa.core.design.PausaGroupedCard
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaTopBar
import com.scratch.pausa.core.design.SectionHeading
import com.scratch.pausa.core.design.SettingsItem
import com.scratch.pausa.domain.model.ThemeMode

@Composable
fun SettingsScreen(
    onOpenProtectedApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenRecovery: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> if (wasPaused) {
                    wasPaused = false
                    viewModel.refresh()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showThemeDialog by remember { mutableStateOf(false) }

    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val guardSubtitle = when {
        !state.isPermissionsLoaded -> "Checking status…"
        state.isAccessibilityEnabled && state.isServiceConnected -> "PAUSA Guard connected"
        state.isAccessibilityEnabled -> "Waiting to connect"
        else -> "Enable PAUSA Guard"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PausaTopBar(title = "Settings", windowInsets = WindowInsets(0))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            SectionHeading("Appearance")
            PausaGroupedCard {
                SettingsItem(
                    title = "Theme",
                    subtitle = state.themeMode.label,
                    icon = when (state.themeMode) {
                        ThemeMode.SYSTEM -> PausaIcons.BrightnessAuto
                        ThemeMode.LIGHT -> PausaIcons.LightMode
                        ThemeMode.DARK -> PausaIcons.DarkMode
                    },
                    onClick = { showThemeDialog = true }
                )
                GroupDivider()
                SettingsItem(
                    title = "Dynamic colour",
                    subtitle = if (dynamicSupported) "Follow wallpaper palette" else "Android 12+",
                    icon = PausaIcons.Palette,
                    enabled = dynamicSupported,
                    trailing = {
                        Switch(
                            checked = dynamicSupported && state.dynamicColorEnabled,
                            onCheckedChange = viewModel::setDynamicColorEnabled,
                            enabled = dynamicSupported
                        )
                    },
                    onClick = if (dynamicSupported) {
                        { viewModel.setDynamicColorEnabled(!state.dynamicColorEnabled) }
                    } else null
                )
            }

            SectionHeading("Protection")
            PausaGroupedCard {
                SettingsItem(
                    title = "Protected",
                    subtitle = "${state.selectedAppCount} selected",
                    icon = PausaIcons.Shield,
                    onClick = onOpenProtectedApps
                )
                GroupDivider()
                SettingsItem(
                    title = "Permission",
                    subtitle = guardSubtitle,
                    icon = PausaIcons.Accessibility,
                    onClick = onOpenPermissions
                )
            }

            SectionHeading("General")
            PausaGroupedCard {
                SettingsItem(
                    title = "Haptics",
                    icon = PausaIcons.Vibration,
                    trailing = {
                        Switch(
                            checked = state.hapticsEnabled,
                            onCheckedChange = viewModel::setHapticsEnabled
                        )
                    },
                    onClick = { viewModel.setHapticsEnabled(!state.hapticsEnabled) }
                )
            }

            SectionHeading("About")
            PausaGroupedCard {
                SettingsItem(
                    title = "PAUSA",
                    subtitle = "Version ${state.appVersionName}",
                    icon = PausaIcons.Shield
                )
                GroupDivider()
                SettingsItem(
                    title = "Privacy",
                    icon = PausaIcons.PrivacyTip,
                    onClick = onOpenPrivacyPolicy
                )
                GroupDivider()
                SettingsItem(
                    title = "Recovery",
                    icon = PausaIcons.Refresh,
                    onClick = onOpenRecovery
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }

    if (showThemeDialog) {
        SimpleRadioDialog(
            title = "Theme",
            items = ThemeMode.entries,
            selected = state.themeMode,
            label = { it.label },
            onSelect = { viewModel.setThemeMode(it); showThemeDialog = false },
            onDismiss = { showThemeDialog = false }
        )
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.background)
}

@Composable
private fun <T> SimpleRadioDialog(
    title: String,
    items: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                items.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(item) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(selected = item == selected, onClick = { onSelect(item) })
                        Text(text = label(item), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge
    )
}
