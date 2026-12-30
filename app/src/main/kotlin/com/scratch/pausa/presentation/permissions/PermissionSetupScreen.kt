package com.scratch.pausa.presentation.permissions

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.PausaTopBar
import com.scratch.pausa.core.design.PermissionStatusRow
import com.scratch.pausa.core.design.PrimaryActionButton
import com.scratch.pausa.core.permissions.PermissionMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PermissionSetupScreen(
    permissionMonitor: PermissionMonitor,
    isInitialSetup: Boolean,
    onBack: (() -> Unit)?,
    onContinue: () -> Unit
) {
    var snapshot by remember { mutableStateOf(permissionMonitor.cachedSnapshot) }
    var isBatteryRestricted by remember { mutableStateOf(permissionMonitor.cachedBatteryRestricted) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(permissionMonitor, refreshTrigger) {
        val (permSnap, batteryRestricted) = withContext(Dispatchers.IO) {
            val snap = permissionMonitor.getSnapshot()
            val restricted = !permissionMonitor.isIgnoringBatteryOptimizations()
            Pair(snap, restricted)
        }
        snapshot = permSnap
        isBatteryRestricted = batteryRestricted
    }

    DisposableEffect(lifecycleOwner) {
        var wasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wasPaused = true
                Lifecycle.Event.ON_RESUME -> if (wasPaused) {
                    wasPaused = false
                    refreshTrigger += 1
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val currentSnapshot = snapshot
    val isLoaded = currentSnapshot != null
    val isGuardReady = currentSnapshot?.isProtectionReady == true
    val batteryRestrictedNow = isBatteryRestricted

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            PausaTopBar(
                title = "Permission",
                onNavigateBack = onBack
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            val guardStatusText = when {
                currentSnapshot == null -> "Required · Checking status…"
                currentSnapshot.isAccessibilityEnabled && currentSnapshot.isAccessibilityServiceConnected ->
                    "Required · Enabled and connected"
                currentSnapshot.isAccessibilityEnabled ->
                    "Required · Enabled, waiting to connect"
                else -> "Required · Not enabled"
            }

            PermissionStatusRow(
                title = "PAUSA Guard",
                purpose = "Required for PAUSA to function. Detects Feed or Reels in Normal mode and blocks selected apps in Strict mode.",
                dataAccessNote = "Checks temporary layout signals for selected apps only. Messages, passwords, and screenshots are never collected.",
                statusLabel = guardStatusText,
                isGranted = isGuardReady,
                isRequired = isLoaded,
                actionLabel = if (currentSnapshot?.isAccessibilityEnabled == true) {
                    "Review PAUSA Guard"
                } else {
                    "Enable PAUSA Guard"
                },
                onActionClick = { permissionMonitor.openAccessibilitySettings() }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                currentSnapshot != null &&
                !currentSnapshot.isAccessibilityEnabled
            ) {
                Surface(
                    modifier = Modifier.padding(
                        horizontal = PausaSpacing.screenHorizontal,
                        vertical = PausaSpacing.xs
                    ),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text(
                        text = "Installed from an APK? If the toggle is greyed out, allow restricted settings in Android App info for PAUSA, then return to enable PAUSA Guard.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(PausaSpacing.lg)
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(
                    horizontal = PausaSpacing.screenHorizontal,
                    vertical = PausaSpacing.sm
                ),
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            val batteryStatusText = when (batteryRestrictedNow) {
                null -> "Optional · Checking status…"
                false -> "Optional · Unrestricted"
                true -> "Optional · Restricted"
            }

            PermissionStatusRow(
                title = "Allow Unrestricted Battery",
                purpose = "Optional. Helps PAUSA stay reliable in the background during active sessions.",
                dataAccessNote = "You can continue without this permission, though battery restrictions may interrupt background protection on some devices.",
                statusLabel = batteryStatusText,
                isGranted = batteryRestrictedNow == false,
                isRequired = false,
                actionLabel = if (batteryRestrictedNow == true) {
                    "Allow unrestricted battery"
                } else {
                    null
                },
                onActionClick = if (batteryRestrictedNow == true) {
                    { permissionMonitor.openBatteryOptimizationSettings() }
                } else {
                    null
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Column(modifier = Modifier.padding(horizontal = PausaSpacing.screenHorizontal)) {
                val canProceed = !isInitialSetup || isGuardReady
                PrimaryActionButton(
                    text = if (isInitialSetup) {
                        if (isGuardReady) "Go to PAUSA" else "Enable PAUSA Guard to continue"
                    } else {
                        "Done"
                    },
                    enabled = canProceed,
                    onClick = onContinue
                )
                if (isInitialSetup && !isGuardReady) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "PAUSA Guard is mandatory before continuing setup. Allow Unrestricted Battery is optional.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}
