package com.scratch.pausa.core.design

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Shared lightweight motion tokens for PAUSA.
 * Designed for crisp responsiveness without delaying taps or inflating frame work.
 */
object PausaMotion {
    const val CONTROL_MS = 140
    const val TAB_MS = 180
    const val SCREEN_ENTER_MS = 210
    const val SCREEN_EXIT_MS = 175
    val Easing = FastOutSlowInEasing
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        scale == 0f
    }
}
