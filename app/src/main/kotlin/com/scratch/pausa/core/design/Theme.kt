package com.scratch.pausa.core.design

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.scratch.pausa.domain.model.ThemeMode

val PausaLightColorScheme = lightColorScheme(
    primary = PausaPrimary,
    onPrimary = PausaOnPrimary,
    primaryContainer = PausaPrimaryContainer,
    onPrimaryContainer = PausaOnPrimaryContainer,
    secondary = PausaSecondary,
    onSecondary = PausaOnSecondary,
    secondaryContainer = PausaSecondaryContainer,
    onSecondaryContainer = PausaOnSecondaryContainer,
    tertiary = PausaTertiary,
    onTertiary = PausaOnTertiary,
    tertiaryContainer = PausaTertiaryContainer,
    onTertiaryContainer = PausaOnTertiaryContainer,
    background = PausaBackground,
    onBackground = PausaTextPrimary,
    surface = PausaSurface,
    onSurface = PausaTextPrimary,
    surfaceVariant = PausaSurfaceContainerHigh,
    onSurfaceVariant = PausaTextSecondary,
    surfaceContainerLowest = PausaSurfaceContainerLowest,
    surfaceContainerLow = PausaSurfaceContainerLow,
    surfaceContainer = PausaSurfaceContainer,
    surfaceContainerHigh = PausaSurfaceContainerHigh,
    surfaceContainerHighest = PausaSurfaceContainerHighest,
    outline = PausaOutline,
    outlineVariant = PausaOutlineVariant,
    error = PausaError,
    onError = PausaOnError,
    errorContainer = PausaErrorContainer,
    onErrorContainer = PausaOnErrorContainer
)

val PausaDarkColorScheme = darkColorScheme(
    primary = PausaDarkPrimary,
    onPrimary = PausaDarkOnPrimary,
    primaryContainer = PausaDarkPrimaryContainer,
    onPrimaryContainer = PausaDarkOnPrimaryContainer,
    secondary = PausaDarkSecondary,
    onSecondary = PausaDarkOnSecondary,
    secondaryContainer = PausaDarkSecondaryContainer,
    onSecondaryContainer = PausaDarkOnSecondaryContainer,
    tertiary = PausaDarkTertiary,
    onTertiary = PausaDarkOnTertiary,
    tertiaryContainer = PausaDarkTertiaryContainer,
    onTertiaryContainer = PausaDarkOnTertiaryContainer,
    background = PausaDarkBackground,
    onBackground = PausaDarkTextPrimary,
    surface = PausaDarkSurface,
    onSurface = PausaDarkTextPrimary,
    surfaceVariant = PausaDarkSurfaceContainerHigh,
    onSurfaceVariant = PausaDarkTextSecondary,
    surfaceContainerLowest = PausaDarkSurfaceContainerLowest,
    surfaceContainerLow = PausaDarkSurfaceContainerLow,
    surfaceContainer = PausaDarkSurfaceContainer,
    surfaceContainerHigh = PausaDarkSurfaceContainerHigh,
    surfaceContainerHighest = PausaDarkSurfaceContainerHighest,
    outline = PausaDarkOutline,
    outlineVariant = PausaDarkOutlineVariant,
    error = PausaDarkError,
    onError = PausaDarkOnError,
    errorContainer = PausaDarkErrorContainer,
    onErrorContainer = PausaDarkOnErrorContainer
)

@Composable
fun PausaTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        if (useDark) PausaDarkColorScheme else PausaLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = PausaTypography,
        shapes = PausaShapes,
        content = content
    )
}
