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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import com.scratch.pausa.core.design.SecondaryActionButton
import com.scratch.pausa.core.permissions.PermissionMonitor

@Composable
fun PermissionSetupScreen(
    permissionMonitor: PermissionMonitor,
    isInitialSetup: Boolean,
    onBack: (() -> Unit)?,
    onContinue: () -> Unit
) {
    var snapshot by remember { mutableStateOf(permissionMonitor.getSnapshot()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = permissionMonitor.getSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            val statusText = when {
                snapshot.isAccessibilityEnabled && snapshot.isAccessibilityServiceConnected ->
                    "Enabled and connected"
                snapshot.isAccessibilityEnabled ->
                    "Enabled · Waiting to connect"
                else -> "Not enabled"
            }

            PermissionStatusRow(
                title = "PAUSA Guard",
                purpose = "Required to detect Feed or Reels in Normal mode and block selected apps in Strict mode.",
                dataAccessNote = "Checks temporary layout signals for selected apps only. Messages, passwords, and screenshots are never collected.",
                statusLabel = statusText,
                isGranted = snapshot.isAccessibilityEnabled && snapshot.isAccessibilityServiceConnected,
                isRequired = true,
                actionLabel = if (snapshot.isAccessibilityEnabled) {
                    "Review PAUSA Guard"
                } else {
                    "Enable PAUSA Guard"
                },
                onActionClick = { permissionMonitor.openAccessibilitySettings() }
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !snapshot.isAccessibilityEnabled) {
                Surface(
                    modifier = Modifier.padding(
                        horizontal = PausaSpacing.screenHorizontal,
                        vertical = PausaSpacing.xs
                    ),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(modifier = Modifier.padding(PausaSpacing.lg)) {
                        Text(
                            text = "Installed from an APK? If the toggle is greyed out, open App info → ⋮ → Allow restricted settings, then return to enable PAUSA Guard.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        SecondaryActionButton(
                            text = "Open App info",
                            onClick = { permissionMonitor.openAppDetailsSettings() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Column(modifier = Modifier.padding(horizontal = PausaSpacing.screenHorizontal)) {
                PrimaryActionButton(
                    text = if (isInitialSetup) {
                        if (snapshot.isProtectionReady) "Go to PAUSA" else "Continue"
                    } else {
                        "Done"
                    },
                    onClick = onContinue
                )
            }

            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}
