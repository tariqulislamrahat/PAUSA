package com.scratch.pausa.presentation.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.scratch.pausa.core.design.PausaIcons
import com.scratch.pausa.core.design.PausaMotion
import com.scratch.pausa.core.design.PausaNavDestination
import com.scratch.pausa.core.design.PausaNavigationBar
import com.scratch.pausa.core.design.rememberReducedMotion
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.presentation.dashboard.DashboardScreen
import com.scratch.pausa.presentation.history.HistoryScreen
import com.scratch.pausa.presentation.history.HistoryViewModel
import com.scratch.pausa.presentation.onboarding.OnboardingScreen
import com.scratch.pausa.presentation.permissions.PermissionSetupScreen
import com.scratch.pausa.presentation.protectedapps.ProtectedAppsScreen
import com.scratch.pausa.presentation.settings.PrivacyScreen
import com.scratch.pausa.presentation.settings.RecoveryScreen
import com.scratch.pausa.presentation.settings.SettingsScreen
import com.scratch.pausa.presentation.splash.SplashScreen
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

private const val LAYER_ID_MAIN = "layer_main"
private const val LAYER_ID_SCRIM = "layer_scrim"

private fun tabIndexFor(route: PausaRoute): Int = when (route) {
    PausaRoute.Home -> 0
    PausaRoute.ProtectedApps -> 1
    PausaRoute.Settings -> 2
    else -> 0
}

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

private fun Modifier.blockPointerInputWhen(blocked: Boolean): Modifier =
    if (!blocked) {
        this
    } else {
        this.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

/**
 * High-performance navigation architecture for PAUSA:
 * - Retains the bottom navigation bar and visited tabs in a flat Column (zero Scaffold
 *   SubcomposeLayout overhead) so switching tabs never recomposes PausaNavHost or any tab.
 * - Unplaces inactive tabs and covered screens when settled (zero draw, hit-test, focus, or
 *   accessibility overhead while keeping exact scroll positions and state warm).
 * - Uses Material 3 fade-through + tight 16dp directional slide via CompositingStrategy.ModulateAlpha
 *   strictly during animations: zero offscreen FBO texture allocations, zero CPU redraw per frame,
 *   and crisp text separation at 60Hz/90Hz/120Hz.
 */
@Composable
fun PausaNavHost(
    onboardingCompleted: Boolean,
    isPrefsLoaded: Boolean = true,
    permissionMonitor: PermissionMonitor,
    onCompleteOnboarding: () -> Unit
) {
    val latestOnboardingCompleted by rememberUpdatedState(onboardingCompleted)
    val latestOnCompleteOnboarding by rememberUpdatedState(onCompleteOnboarding)
    val reducedMotion = rememberReducedMotion()
    val flowMs = if (reducedMotion) 0 else PausaMotion.FLOW_MS
    val tabMs = if (reducedMotion) 0 else PausaMotion.TAB_MS
    val screenEnterMs = if (reducedMotion) 0 else PausaMotion.SCREEN_ENTER_MS
    val screenExitMs = if (reducedMotion) 0 else PausaMotion.SCREEN_EXIT_MS

    val latestTabMs by rememberUpdatedState(tabMs)
    val latestEnterMs by rememberUpdatedState(screenEnterMs)
    val latestExitMs by rememberUpdatedState(screenExitMs)

    val stateHolder = rememberSaveableStateHolder()
    val navScope = rememberCoroutineScope()

    var currentFlow by remember { mutableStateOf<PausaRoute>(PausaRoute.Splash) }
    val rootTabState = remember { mutableStateOf<PausaRoute>(PausaRoute.Home) }
    val selectedTabIndexState = remember { mutableIntStateOf(0) }
    val visitedTabs = remember { mutableStateListOf<PausaRoute>(PausaRoute.Home) }
    val outgoingTabState = remember { mutableStateOf<PausaRoute?>(null) }
    val tabDirectionState = remember { mutableStateOf(1f) }
    val tabProgress = remember { Animatable(1f) }
    var tabJob by remember { mutableStateOf<Job?>(null) }
    val isHomeActiveFlow = remember { MutableStateFlow(true) }
    var preloadHistory by remember { mutableStateOf(false) }

    val overlayStack = remember { mutableStateListOf<PausaRoute>() }
    var transitioningOverlay by remember { mutableStateOf<PausaRoute?>(null) }
    var exitingOverlay by remember { mutableStateOf<PausaRoute?>(null) }
    val overlayProgress = remember { Animatable(1f) }
    var overlayJob by remember { mutableStateOf<Job?>(null) }

    val pushRoute: (PausaRoute) -> Unit = remember {
        { route ->
            if (overlayStack.lastOrNull() != route) {
                overlayJob?.cancel()
                exitingOverlay?.let { prev ->
                    if (overlayStack.none { it == prev }) {
                        stateHolder.removeState(stateKeyFor(prev))
                    }
                }
                exitingOverlay = null
                overlayStack.add(route)
                isHomeActiveFlow.value = false
                val duration = latestEnterMs
                if (duration == 0) {
                    transitioningOverlay = null
                    overlayJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        overlayProgress.snapTo(1f)
                    }
                } else {
                    transitioningOverlay = route
                    overlayJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        overlayProgress.snapTo(0f)
                        overlayProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = duration,
                                easing = PausaMotion.SlideEasing
                            )
                        )
                        transitioningOverlay = null
                    }
                }
            }
        }
    }

    val popRoute: () -> Unit = remember {
        {
            if (overlayStack.isNotEmpty()) {
                overlayJob?.cancel()
                exitingOverlay?.let { prev ->
                    if (overlayStack.none { it == prev }) {
                        stateHolder.removeState(stateKeyFor(prev))
                    }
                }
                val popped = overlayStack.removeAt(overlayStack.lastIndex)
                transitioningOverlay = null
                val duration = latestExitMs
                if (duration == 0) {
                    exitingOverlay = null
                    if (overlayStack.none { it == popped }) {
                        stateHolder.removeState(stateKeyFor(popped))
                    }
                    isHomeActiveFlow.value = overlayStack.isEmpty() && rootTabState.value == PausaRoute.Home
                    overlayJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        overlayProgress.snapTo(1f)
                    }
                } else {
                    exitingOverlay = popped
                    overlayJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        overlayProgress.snapTo(0f)
                        overlayProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = duration,
                                easing = PausaMotion.SlideEasing
                            )
                        )
                        exitingOverlay = null
                        if (overlayStack.none { it == popped }) {
                            stateHolder.removeState(stateKeyFor(popped))
                        }
                        isHomeActiveFlow.value = overlayStack.isEmpty() && rootTabState.value == PausaRoute.Home
                    }
                }
            }
        }
    }

    val selectTab: (PausaRoute) -> Unit = remember {
        { target ->
            if (overlayStack.isNotEmpty()) {
                overlayJob?.cancel()
                val removed = overlayStack.toList()
                overlayStack.clear()
                exitingOverlay?.let { prev ->
                    stateHolder.removeState(stateKeyFor(prev))
                }
                exitingOverlay = null
                transitioningOverlay = null
                removed.forEach { stateHolder.removeState(stateKeyFor(it)) }
                overlayJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    overlayProgress.snapTo(1f)
                }
            }
            if (target !in visitedTabs) {
                visitedTabs.add(target)
            }
            val previous = rootTabState.value
            if (previous != target) {
                val nextIndex = tabIndexFor(target)
                tabDirectionState.value = if (nextIndex >= tabIndexFor(previous)) 1f else -1f
                rootTabState.value = target
                selectedTabIndexState.intValue = nextIndex
                isHomeActiveFlow.value = overlayStack.isEmpty() && exitingOverlay == null && target == PausaRoute.Home
                tabJob?.cancel()
                val duration = latestTabMs
                if (duration == 0) {
                    outgoingTabState.value = null
                    tabJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        tabProgress.snapTo(1f)
                    }
                } else {
                    outgoingTabState.value = previous
                    tabJob = navScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        tabProgress.snapTo(0f)
                        tabProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = duration,
                                easing = PausaMotion.TabEasing
                            )
                        )
                        outgoingTabState.value = null
                    }
                }
            }
        }
    }

    val onOpenPermissions = remember { { pushRoute(PausaRoute.PermissionSetup(isInitial = false)) } }
    val onOpenProtectedApps = remember { { selectTab(PausaRoute.ProtectedApps) } }
    val onOpenHistory = remember { { pushRoute(PausaRoute.History) } }
    val onOpenPrivacyPolicy = remember { { pushRoute(PausaRoute.PrivacyPolicy) } }
    val onOpenRecovery = remember { { pushRoute(PausaRoute.Recovery) } }
    val onSelectNavId: (String) -> Unit = remember {
        { id ->
            val nextTab = when (id) {
                "home" -> PausaRoute.Home
                "protected" -> PausaRoute.ProtectedApps
                "settings" -> PausaRoute.Settings
                else -> PausaRoute.Home
            }
            selectTab(nextTab)
        }
    }

    val canNavigateBack by remember {
        derivedStateOf {
            currentFlow == PausaRoute.Home &&
                (overlayStack.isNotEmpty() || rootTabState.value != PausaRoute.Home)
        }
    }
    BackHandler(enabled = canNavigateBack) {
        if (overlayStack.isNotEmpty()) {
            popRoute()
        } else {
            selectTab(PausaRoute.Home)
        }
    }

    AnimatedContent(
        targetState = currentFlow,
        transitionSpec = {
            if (flowMs == 0) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(flowMs, easing = PausaMotion.SlideEasing)) +
                    scaleIn(
                        initialScale = 0.985f,
                        animationSpec = tween(flowMs, easing = PausaMotion.SlideEasing)
                    )) togetherWith fadeOut(tween(durationMillis = (flowMs * 0.7f).toInt()))
            }
        },
        label = "pausa_flow"
    ) { flow ->
        when (flow) {
            PausaRoute.Splash -> SplashScreen(
                isPrefsLoaded = isPrefsLoaded,
                onReady = {
                    currentFlow = if (latestOnboardingCompleted) {
                        PausaRoute.Home
                    } else {
                        PausaRoute.Onboarding
                    }
                }
            )

            PausaRoute.Onboarding -> OnboardingScreen(
                onFinished = { currentFlow = PausaRoute.PermissionSetup(isInitial = true) }
            )

            is PausaRoute.PermissionSetup -> PermissionSetupScreen(
                permissionMonitor = permissionMonitor,
                isInitialSetup = true,
                onBack = null,
                onContinue = {
                    latestOnCompleteOnboarding()
                    currentFlow = PausaRoute.Home
                    rootTabState.value = PausaRoute.Home
                    selectedTabIndexState.intValue = 0
                    if (PausaRoute.Home !in visitedTabs) {
                        visitedTabs.add(PausaRoute.Home)
                    }
                }
            )

            else -> {
                val activeTopOverlay = overlayStack.lastOrNull()
                val isOverlayAnimating = transitioningOverlay != null || exitingOverlay != null
                val isMainCovered = activeTopOverlay != null && !isOverlayAnimating
                val isMainForeground = activeTopOverlay == null && exitingOverlay == null

                SideEffect {
                    isHomeActiveFlow.value = isMainForeground && rootTabState.value == PausaRoute.Home
                }

                // Stagger idle pre-warming after Home's first frame so first taps on Protected,
                // Settings, History, and Permission open instantly with cached data.
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    delay(120L)
                    if (PausaRoute.ProtectedApps !in visitedTabs) {
                        visitedTabs.add(PausaRoute.ProtectedApps)
                    }
                    delay(80L)
                    if (PausaRoute.Settings !in visitedTabs) {
                        visitedTabs.add(PausaRoute.Settings)
                    }
                    delay(80L)
                    preloadHistory = true
                    withContext(Dispatchers.IO) {
                        permissionMonitor.warmCache()
                    }
                }

                if (preloadHistory) {
                    hiltViewModel<HistoryViewModel>()
                }

                val isMainForegroundState = rememberUpdatedState(isMainForeground)
                val homeTabContent = remember(stateHolder) {
                    @Composable {
                        stateHolder.SaveableStateProvider(key = stateKeyFor(PausaRoute.Home)) {
                            DashboardScreen(
                                onOpenPermissions = onOpenPermissions,
                                onOpenProtectedApps = onOpenProtectedApps,
                                onOpenHistory = onOpenHistory,
                                isTabActiveFlow = isHomeActiveFlow
                            )
                        }
                    }
                }
                val protectedTabContent = remember(stateHolder) {
                    @Composable {
                        stateHolder.SaveableStateProvider(key = stateKeyFor(PausaRoute.ProtectedApps)) {
                            ProtectedAppsScreen(onOpenPermissions = onOpenPermissions)
                        }
                    }
                }
                val settingsTabContent = remember(stateHolder) {
                    @Composable {
                        stateHolder.SaveableStateProvider(key = stateKeyFor(PausaRoute.Settings)) {
                            SettingsScreen(
                                onOpenPermissions = onOpenPermissions,
                                onOpenPrivacyPolicy = onOpenPrivacyPolicy,
                                onOpenRecovery = onOpenRecovery
                            )
                        }
                    }
                }

                val underlyingOverlay: PausaRoute? = when {
                    exitingOverlay != null -> activeTopOverlay
                    transitioningOverlay != null && overlayStack.size >= 2 ->
                        overlayStack[overlayStack.lastIndex - 1]
                    else -> null
                }
                val visibleOverlays: List<PausaRoute> = buildList {
                    underlyingOverlay?.let { add(it) }
                    activeTopOverlay?.let { if (it !in this) add(it) }
                    exitingOverlay?.let { if (it !in this) add(it) }
                }
                val renderedOverlays: List<PausaRoute> = buildList {
                    addAll(overlayStack)
                    exitingOverlay?.let { if (it !in this) add(it) }
                }

                val density = LocalDensity.current
                val tabShiftPx = remember(density) { with(density) { 16.dp.toPx() } }

                Layout(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    content = {
                        // Layer 0: Flat retained Column + pre-warmed tabs (zero Scaffold SubcomposeLayout)
                        Column(
                            modifier = Modifier
                                .layoutId(LAYER_ID_MAIN)
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .graphicsLayer {
                                    if (isOverlayAnimating && underlyingOverlay == null) {
                                        val p = overlayProgress.value
                                        val factor = if (exitingOverlay != null) (1f - p) else p
                                        translationX = -size.width * 0.20f * factor
                                    } else {
                                        translationX = 0f
                                    }
                                }
                                .focusProperties { canFocus = isMainForegroundState.value }
                                .blockPointerInputWhen(!isMainForeground)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(
                                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                                        )
                                    )
                                    .clipToBounds()
                            ) {
                                Layout(
                                    modifier = Modifier.fillMaxSize(),
                                    content = {
                                        visitedTabs.forEach { tab ->
                                            key(tab) {
                                                Box(
                                                    modifier = Modifier
                                                        .layoutId(tab)
                                                        .fillMaxSize()
                                                        .graphicsLayer {
                                                            // Material 3 fade-through + tight 16dp slide with
                                                            // ModulateAlpha: zero offscreen FBO allocation on tap.
                                                            val out = outgoingTabState.value
                                                            val target = rootTabState.value
                                                            if (out == null) {
                                                                compositingStrategy = CompositingStrategy.Auto
                                                                alpha = 1f
                                                                translationX = 0f
                                                            } else {
                                                                val p = tabProgress.value
                                                                val dir = tabDirectionState.value
                                                                when (tab) {
                                                                    target -> {
                                                                        compositingStrategy = CompositingStrategy.ModulateAlpha
                                                                        alpha = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
                                                                        translationX = dir * tabShiftPx * (1f - p)
                                                                    }
                                                                    out -> {
                                                                        compositingStrategy = CompositingStrategy.ModulateAlpha
                                                                        alpha = (1f - (p / 0.45f)).coerceIn(0f, 1f)
                                                                        translationX = -dir * tabShiftPx * 0.35f * p
                                                                    }
                                                                    else -> {
                                                                        compositingStrategy = CompositingStrategy.Auto
                                                                        alpha = 1f
                                                                        translationX = 0f
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        .focusProperties {
                                                            canFocus = isMainForegroundState.value &&
                                                                tab == rootTabState.value
                                                        }
                                                ) {
                                                    when (tab) {
                                                        PausaRoute.Home -> homeTabContent()
                                                        PausaRoute.ProtectedApps -> protectedTabContent()
                                                        PausaRoute.Settings -> settingsTabContent()
                                                        else -> Unit
                                                    }
                                                }
                                            }
                                        }
                                    },
                                    measurePolicy = { measurables, constraints ->
                                        val out = outgoingTabState.value
                                        val target = rootTabState.value
                                        var outPlaceable: Placeable? = null
                                        var targetPlaceable: Placeable? = null
                                        for (i in measurables.indices) {
                                            val measurable = measurables[i]
                                            val id = measurable.layoutId
                                            val placeable = measurable.measure(constraints)
                                            if (id == out && out != target) {
                                                outPlaceable = placeable
                                            } else if (id == target) {
                                                targetPlaceable = placeable
                                            }
                                        }
                                        layout(constraints.maxWidth, constraints.maxHeight) {
                                            outPlaceable?.placeRelative(0, 0)
                                            targetPlaceable?.placeRelative(0, 0)
                                        }
                                    }
                                )
                            }

                            PausaNavigationBar(
                                destinations = mainDestinations,
                                selectedIndexState = selectedTabIndexState,
                                onSelect = onSelectNavId
                            )
                        }

                        // Layer 1: Lightweight GPU scrim during overlay push/pop
                        Box(
                            modifier = Modifier
                                .layoutId(LAYER_ID_SCRIM)
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = overlayProgress.value
                                    alpha = when {
                                        transitioningOverlay != null -> p * 0.12f
                                        exitingOverlay != null -> (1f - p) * 0.12f
                                        else -> 0f
                                    }
                                }
                                .background(Color.Black)
                                .blockPointerInputWhen(isOverlayAnimating)
                        )

                        // Layer 2: Active & exiting overlays share the exact same key so popping never recreates the screen
                        renderedOverlays.forEach { overlay ->
                            val overlayKey = stateKeyFor(overlay)
                            key(overlayKey) {
                                val isExiting = overlay == exitingOverlay
                                val isTop = !isExiting && overlay == activeTopOverlay
                                val isEntering = !isExiting && overlay == transitioningOverlay
                                val isUnderlying = !isExiting && overlay == underlyingOverlay
                                val isInteractive = isTop && !isOverlayAnimating
                                OverlayLayerContent(
                                    route = overlay,
                                    stateHolder = stateHolder,
                                    permissionMonitor = permissionMonitor,
                                    showLeadingEdge = isEntering || isExiting,
                                    onBack = popRoute,
                                    modifier = Modifier
                                        .layoutId(overlayKey)
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val p = overlayProgress.value
                                            when {
                                                isExiting -> {
                                                    translationX = size.width * p
                                                }
                                                isEntering -> {
                                                    translationX = size.width * (1f - p)
                                                }
                                                isUnderlying -> {
                                                    val factor = if (exitingOverlay != null) (1f - p) else p
                                                    translationX = -size.width * 0.20f * factor
                                                }
                                                else -> {
                                                    translationX = 0f
                                                }
                                            }
                                        }
                                        .focusProperties { canFocus = isInteractive }
                                        .blockPointerInputWhen(!isInteractive)
                                )
                            }
                        }
                    },
                    measurePolicy = { measurables, constraints ->
                        val byId = LinkedHashMap<Any, Placeable>(measurables.size)
                        for (measurable in measurables) {
                            val id = measurable.layoutId ?: continue
                            byId[id] = measurable.measure(constraints)
                        }
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val showMain = !isMainCovered && (activeTopOverlay == null || underlyingOverlay == null)
                            if (showMain) {
                                byId[LAYER_ID_MAIN]?.placeRelative(0, 0)
                            }
                            if (isOverlayAnimating) {
                                underlyingOverlay?.let { under ->
                                    byId[stateKeyFor(under)]?.placeRelative(0, 0)
                                }
                                byId[LAYER_ID_SCRIM]?.placeRelative(0, 0)
                            }
                            visibleOverlays.forEach { route ->
                                if (route == underlyingOverlay) return@forEach
                                byId[stateKeyFor(route)]?.placeRelative(0, 0)
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun OverlayLayerContent(
    route: PausaRoute,
    stateHolder: SaveableStateHolder,
    permissionMonitor: PermissionMonitor,
    showLeadingEdge: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.background)
    ) {
        stateHolder.SaveableStateProvider(key = stateKeyFor(route)) {
            when (route) {
                is PausaRoute.PermissionSetup -> PermissionSetupScreen(
                    permissionMonitor = permissionMonitor,
                    isInitialSetup = false,
                    onBack = onBack,
                    onContinue = onBack
                )

                PausaRoute.History -> HistoryScreen(onBack = onBack)
                PausaRoute.PrivacyPolicy -> PrivacyScreen(onBack = onBack)
                PausaRoute.Recovery -> RecoveryScreen(onBack = onBack)

                else -> Unit
            }
        }
        if (showLeadingEdge) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
            )
        }
    }
}
