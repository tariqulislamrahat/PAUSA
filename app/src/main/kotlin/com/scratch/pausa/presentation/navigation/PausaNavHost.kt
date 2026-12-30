package com.scratch.pausa.presentation.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaNavDestination
import com.scratch.pausa.core.design.PausaNavigationBar
import com.scratch.pausa.core.design.rememberReducedMotion
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.presentation.dashboard.DashboardScreen
import com.scratch.pausa.presentation.history.HistoryScreen
import com.scratch.pausa.presentation.onboarding.OnboardingScreen
import com.scratch.pausa.presentation.permissions.PermissionSetupScreen
import com.scratch.pausa.presentation.protectedapps.ProtectedAppsScreen
import com.scratch.pausa.presentation.settings.PrivacyScreen
import com.scratch.pausa.presentation.settings.RecoveryScreen
import com.scratch.pausa.presentation.settings.SettingsScreen
import com.scratch.pausa.presentation.splash.SplashScreen

sealed interface PausaRoute {
    data object Splash : PausaRoute
    data object Onboarding : PausaRoute
    data class PermissionSetup(val isInitial: Boolean) : PausaRoute
    data object Home : PausaRoute
    data object ProtectedApps : PausaRoute
    data object Settings : PausaRoute
    data object History : PausaRoute
    data object PrivacyPolicy : PausaRoute
    data object Recovery : PausaRoute
}

private val mainDestinations = listOf(
    PausaNavDestination("home", "Home", PausaIcons.Home, PausaIcons.HomeFilled),
    PausaNavDestination("protected", "Protected", PausaIcons.Shield, PausaIcons.ShieldFilled),
    PausaNavDestination("settings", "Settings", PausaIcons.Settings, PausaIcons.SettingsFilled)
)

private fun stateKeyFor(route: PausaRoute): String = when (route) {
    PausaRoute.Home -> "tab_home"
    PausaRoute.ProtectedApps -> "tab_protected"
    PausaRoute.Settings -> "tab_settings"
    PausaRoute.History -> "overlay_history"
    PausaRoute.PrivacyPolicy -> "overlay_privacy"
    PausaRoute.Recovery -> "overlay_recovery"
    is PausaRoute.PermissionSetup -> if (route.isInitial) "setup_perms" else "overlay_perms"
    PausaRoute.Onboarding -> "setup_onboarding"
    PausaRoute.Splash -> "setup_splash"
}

/**
 * Lightweight, zero-jank navigation host:
 * - Uses SaveableStateHolder to preserve exact scroll positions across tabs & Back navigation.
 * - Keeps the root Scaffold & PausaNavigationBar permanently mounted across tab switches.
 * - Uses instant tab swaps (zero double-subtree layout lag) and a single gentle 110ms alpha
 *   Crossfade for top-level / overlay transitions (0ms when reduced motion is enabled).
 */
@Composable
fun PausaNavHost(
    onboardingCompleted: Boolean,
    isPrefsLoaded: Boolean = true,
    permissionMonitor: PermissionMonitor,
    onCompleteOnboarding: () -> Unit
) {
    val latestOnboardingCompleted by rememberUpdatedState(onboardingCompleted)
    val fadeMs = if (rememberReducedMotion()) 0 else 110
    val stateHolder = rememberSaveableStateHolder()

    var currentFlow by remember { mutableStateOf<PausaRoute>(PausaRoute.Splash) }
    var rootTab by remember { mutableStateOf<PausaRoute>(PausaRoute.Home) }
    val overlayStack = remember { mutableStateListOf<PausaRoute>() }

    val activeOverlay: PausaRoute? = overlayStack.lastOrNull()
    val isInMainFlow = currentFlow == PausaRoute.Home

    val pushRoute: (PausaRoute) -> Unit = { route ->
        if (overlayStack.lastOrNull() != route) {
            overlayStack.add(route)
        }
    }

    val popRoute: () -> Unit = {
        if (overlayStack.isNotEmpty()) {
            overlayStack.removeAt(overlayStack.lastIndex)
        }
    }

    val selectTab: (PausaRoute) -> Unit = { target ->
        if (overlayStack.isNotEmpty()) {
            overlayStack.clear()
        }
        rootTab = target
    }

    val canNavigateBack = isInMainFlow && (overlayStack.isNotEmpty() || rootTab != PausaRoute.Home)
    BackHandler(enabled = canNavigateBack) {
        if (overlayStack.isNotEmpty()) {
            popRoute()
        } else {
            rootTab = PausaRoute.Home
        }
    }

    val flowKey: PausaRoute = when {
        !isInMainFlow -> currentFlow
        activeOverlay != null -> activeOverlay
        else -> PausaRoute.Home
    }

    Crossfade(
        targetState = flowKey,
        animationSpec = tween(durationMillis = fadeMs),
        label = "pausa_flow"
    ) { target ->
        when (target) {
            PausaRoute.Splash -> SplashScreen(
                isPrefsLoaded = isPrefsLoaded,
                onReady = {
                    currentFlow = if (latestOnboardingCompleted) PausaRoute.Home else PausaRoute.Onboarding
                }
            )

            PausaRoute.Onboarding -> OnboardingScreen(
                onFinished = { currentFlow = PausaRoute.PermissionSetup(isInitial = true) }
            )

            is PausaRoute.PermissionSetup -> {
                if (target.isInitial) {
                    PermissionSetupScreen(
                        permissionMonitor = permissionMonitor,
                        isInitialSetup = true,
                        onBack = null,
                        onContinue = {
                            onCompleteOnboarding()
                            currentFlow = PausaRoute.Home
                            rootTab = PausaRoute.Home
                        }
                    )
                } else {
                    val key = stateKeyFor(target)
                    DisposableEffect(key) {
                        onDispose {
                            if (overlayStack.none { stateKeyFor(it) == key }) {
                                stateHolder.removeState(key)
                            }
                        }
                    }
                    stateHolder.SaveableStateProvider(key = key) {
                        PermissionSetupScreen(
                            permissionMonitor = permissionMonitor,
                            isInitialSetup = false,
                            onBack = popRoute,
                            onContinue = popRoute
                        )
                    }
                }
            }

            PausaRoute.History,
            PausaRoute.PrivacyPolicy,
            PausaRoute.Recovery -> {
                val key = stateKeyFor(target)
                DisposableEffect(key) {
                    onDispose {
                        if (overlayStack.none { stateKeyFor(it) == key }) {
                            stateHolder.removeState(key)
                        }
                    }
                }
                stateHolder.SaveableStateProvider(key = key) {
                    when (target) {
                        PausaRoute.History -> HistoryScreen(onBack = popRoute)
                        PausaRoute.PrivacyPolicy -> PrivacyScreen(onBack = popRoute)
                        PausaRoute.Recovery -> {
                            val snapshot = permissionMonitor.getSnapshot()
                            val guardStatus = when {
                                snapshot.isProtectionReady -> "PAUSA Guard: Connected"
                                snapshot.isAccessibilityEnabled -> "PAUSA Guard: Enabled, waiting to reconnect"
                                else -> "PAUSA Guard: Off"
                            }
                            RecoveryScreen(
                                guardStatusLabel = guardStatus,
                                isBatteryRestricted = !permissionMonitor.isIgnoringBatteryOptimizations(),
                                onOpenGuardSettings = { permissionMonitor.openAccessibilitySettings() },
                                onOpenBatterySettings = { permissionMonitor.openBatteryOptimizationSettings() },
                                onOpenAppInfo = { permissionMonitor.openAppDetailsSettings() },
                                onBack = popRoute
                            )
                        }
                    }
                }
            }

            PausaRoute.Home,
            PausaRoute.ProtectedApps,
            PausaRoute.Settings -> {
                val selectedId = when (rootTab) {
                    PausaRoute.Home -> "home"
                    PausaRoute.ProtectedApps -> "protected"
                    PausaRoute.Settings -> "settings"
                    else -> "home"
                }
                Scaffold(
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        PausaNavigationBar(
                            destinations = mainDestinations,
                            selectedRouteId = selectedId,
                            onSelect = { id ->
                                val nextTab = when (id) {
                                    "home" -> PausaRoute.Home
                                    "protected" -> PausaRoute.ProtectedApps
                                    "settings" -> PausaRoute.Settings
                                    else -> PausaRoute.Home
                                }
                                selectTab(nextTab)
                            }
                        )
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .clipToBounds()
                    ) {
                        // Instant swap + SaveableStateHolder: 0ms touch lag & exact scroll restoration!
                        stateHolder.SaveableStateProvider(key = stateKeyFor(rootTab)) {
                            when (rootTab) {
                                PausaRoute.Home -> DashboardScreen(
                                    onOpenPermissions = { pushRoute(PausaRoute.PermissionSetup(isInitial = false)) },
                                    onOpenProtectedApps = { selectTab(PausaRoute.ProtectedApps) },
                                    onOpenHistory = { pushRoute(PausaRoute.History) }
                                )

                                PausaRoute.ProtectedApps -> ProtectedAppsScreen(
                                    onOpenPermissions = { pushRoute(PausaRoute.PermissionSetup(isInitial = false)) }
                                )

                                PausaRoute.Settings -> SettingsScreen(
                                    onOpenProtectedApps = { selectTab(PausaRoute.ProtectedApps) },
                                    onOpenPermissions = { pushRoute(PausaRoute.PermissionSetup(isInitial = false)) },
                                    onOpenPrivacyPolicy = { pushRoute(PausaRoute.PrivacyPolicy) },
                                    onOpenRecovery = { pushRoute(PausaRoute.Recovery) }
                                )

                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
}
