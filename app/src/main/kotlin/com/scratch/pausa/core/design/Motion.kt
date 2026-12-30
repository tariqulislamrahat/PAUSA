package com.scratch.pausa.core.design

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Shared lightweight motion tokens for PAUSA.
 * Tuned to match Google Pixel / Material 3 responsiveness using GPU-only transforms.
 */
object PausaMotion {
    const val CONTROL_MS = 100
    const val TAB_MS = 170
    const val TAB_INDICATOR_MS = 170
    const val FLOW_MS = 200
    const val SCREEN_ENTER_MS = 220
    const val SCREEN_EXIT_MS = 185
    val Easing = FastOutSlowInEasing
    val TabEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    // Smooth ease-out curve without Frame-1 teleporting on short full-screen slides.
    val SlideEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1.0f)
    val StandardDecelerate = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val EmphasizedDecelerate = SlideEasing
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
