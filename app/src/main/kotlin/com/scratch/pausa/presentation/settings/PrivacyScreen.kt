package com.scratch.pausa.presentation.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scratch.pausa.core.common.DeveloperConfig
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaSpacing
import com.scratch.pausa.core.design.PausaTopBar

private data class PrivacyItem(
    val title: String,
    val body: String
)

private val privacyItems = listOf(
    PrivacyItem(
        title = "On-device only",
        body = "No internet permission is declared. Preferences, timers, and history stay on your phone."
    ),
    PrivacyItem(
        title = "Local per-app network guard",
        body = "When feed or strict blocking is active, an optional local sinkhole VPN pauses internet access strictly for those blocked apps without forwarding, inspecting, or logging traffic. Other apps keep normal connectivity."
    ),
    PrivacyItem(
        title = "Accessibility access",
        body = "During an active session, PAUSA checks temporary visible layout signals—view IDs, selection states, and generic labels like Feed, Reels, or Shorts—for selected apps only. Snapshots are discarded right after classification."
    ),
    PrivacyItem(
        title = "Not collected",
        body = "No accounts, ads, analytics, passwords, messages, screenshots, or media. Debug builds alone may write technical signals to local developer logs."
    ),
    PrivacyItem(
        title = "Local storage",
        body = "Session history and blocking counts remain in private app storage and can be cleared anytime from History."
    )
)

/**
 * Clean, calm Privacy screen matching PAUSA's native header rhythm, with
 * understated Email and GitHub developer contact pills at the bottom.
 */
@Composable
fun PrivacyScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            PausaTopBar(title = "Privacy", onNavigateBack = onBack)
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
                text = "Everything stays on your device.",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            privacyItems.forEach { item ->
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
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

            HorizontalDivider(
                thickness = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Get in Touch",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Found an issue or have something to share? Get in touch.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ContactPillButton(
                        label = "Email",
                        icon = PausaIcons.Mail,
                        contentDescription = "Email developer",
                        modifier = Modifier.weight(1f),
                        onClick = { openDeveloperEmail(context) }
                    )
                    ContactPillButton(
                        label = "GitHub",
                        icon = PausaIcons.GitHub,
                        contentDescription = "Open GitHub profile",
                        modifier = Modifier.weight(1f),
                        onClick = { openDeveloperGitHub(context) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ContactPillButton(
    label: String,
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

private fun openDeveloperEmail(context: Context) {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${DeveloperConfig.SUPPORT_EMAIL}")).apply {
        putExtra(Intent.EXTRA_EMAIL, arrayOf(DeveloperConfig.SUPPORT_EMAIL))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val opened = runCatching {
        context.startActivity(Intent.createChooser(intent, "Email"))
        true
    }.getOrDefault(false)
    if (!opened) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Email", DeveloperConfig.SUPPORT_EMAIL))
        Toast.makeText(context, "No email app found. Address copied.", Toast.LENGTH_SHORT).show()
    }
}

private fun openDeveloperGitHub(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DeveloperConfig.GITHUB_URL)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Could not open browser.", Toast.LENGTH_SHORT).show()
    }
}
