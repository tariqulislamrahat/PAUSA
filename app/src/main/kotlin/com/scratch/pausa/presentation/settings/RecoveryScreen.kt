package com.scratch.pausa.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.PausaTopBar

private data class RecoveryPoint(
    val title: String,
    val body: String
)

private val howItRecovers = listOf(
    RecoveryPoint(
        title = "Service disconnected",
        body = "If PAUSA Guard stops, Home reflects the real status right away. Re-enable it above to resume protection."
    ),
    RecoveryPoint(
        title = "Restart or reboot",
        body = "Active session timestamps and boot count are stored locally, so remaining time reconciles automatically."
    ),
    RecoveryPoint(
        title = "Clock changes",
        body = "Within the same boot cycle, remaining time uses Android's monotonic elapsed clock so changing system time cannot extend a session."
    )
)

private val yourControl = listOf(
    RecoveryPoint(
        title = "Permissions and uninstall",
        body = "PAUSA never blocks Android Settings, emergency access, or uninstallation. Protection cannot continue if permissions are revoked."
    ),
    RecoveryPoint(
        title = "If a popup gets stuck",
        body = "Tap Close App, leave via Home or Recents, or turn off PAUSA Guard in Accessibility settings."
    )
)

/**
 * Clean, native-feeling Recovery screen aligned with Privacy's header,
 * margins, dividers, and typographic hierarchy.
 */
@Composable
fun RecoveryScreen(
    guardStatusLabel: String = "",
    isBatteryRestricted: Boolean = false,
    onOpenGuardSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit = {},
    onOpenAppInfo: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            PausaTopBar(title = "Recovery", onNavigateBack = onBack)
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PausaSpacing.screenHorizontal)
        ) {
            Text(
                text = "Built to stay reliable and keep you in control.",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = if (guardStatusLabel.isNotBlank()) 6.dp else 16.dp)
            )
            if (guardStatusLabel.isNotBlank()) {
                Text(
                    text = guardStatusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 14.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenGuardSettings,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Icon(
                        painter = painterResource(PausaIcons.Accessibility),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "Open PAUSA Guard settings",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                if (isBatteryRestricted) {
                    OutlinedButton(
                        onClick = onOpenBatterySettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                    ) {
                        Text(
                            text = "Allow unrestricted battery",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                OutlinedButton(
                    onClick = onOpenAppInfo,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Text(
                        text = "Open App info",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            RecoveryGroup(eyebrow = "How PAUSA recovers", items = howItRecovers)
            Spacer(modifier = Modifier.height(8.dp))
            RecoveryGroup(eyebrow = "Your control", items = yourControl)
            Spacer(modifier = Modifier.height(28.dp))
        }
    }
}

@Composable
private fun RecoveryGroup(
    eyebrow: String,
    items: List<RecoveryPoint>
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
        items.forEach { item ->
            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 15.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = item.body,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
