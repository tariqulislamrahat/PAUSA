package com.scratch.pausa.accessibility.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import com.scratch.pausa.BuildConfig
import com.scratch.pausa.MainActivity
import com.scratch.pausa.accessibility.detection.FeedNodeSnapshot
import com.scratch.pausa.accessibility.detection.FeedRuleEngine
import com.scratch.pausa.accessibility.detection.NavigationControlMatcher
import com.scratch.pausa.accessibility.overlay.BlockingOverlayManager
import com.scratch.pausa.accessibility.overlay.MediaPauseHelper
import com.scratch.pausa.accessibility.overlay.OverlayReason
import com.scratch.pausa.accessibility.overlay.OverlaySessionInfo
import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.core.common.TimeProvider
import com.scratch.pausa.data.repository.InsightsRepository
import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.domain.model.ScreenClassification
import com.scratch.pausa.session.manager.SessionManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

private sealed interface BlockingState {
    data object NoActiveSession : BlockingState
    data object Idle : BlockingState
    data class PopupVisible(
        val packageName: String,
        val mode: ProtectionMode,
        val category: ContentCategory?,
        val isFullAppBlock: Boolean = mode == ProtectionMode.STRICT
    ) : BlockingState
    data class DismissedByUser(
        val packageName: String,
        val dismissedAtMs: Long
    ) : BlockingState
}

/**
 * PAUSA Guard AccessibilityService (v6.0.1):
 * - Fixes the blinking loop caused by PAUSA's own TYPE_ACCESSIBILITY_OVERLAY triggering
 *   TYPE_WINDOWS_CHANGED -> resetToIdleAndHide().
 * - Always resolves real TYPE_APPLICATION windows (skipping TYPE_ACCESSIBILITY_OVERLAY and IME).
 * - Keeps the blocking popup firmly mounted (with live countdown ticks in place) until the user
 *   taps "Close App" or "Open PAUSA", leaves the app, or the session expires.
 * - Cancels pending retry evaluations while PopupVisible so transient frames can never dismiss it.
 * - Expires DismissedByUser safeguard after 1.2s so rapid minimize/reopen never bypasses blocking.
 */
@AndroidEntryPoint
class PausaAccessibilityService : AccessibilityService() {

    @Inject lateinit var ruleEngine: FeedRuleEngine
    @Inject lateinit var sessionManager: SessionManager
    @Inject lateinit var serviceHealthMonitor: ServiceHealthMonitor
    @Inject lateinit var insightsRepository: InsightsRepository
    @Inject lateinit var timeProvider: TimeProvider

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var overlayManager: BlockingOverlayManager? = null
    private var mediaPauseHelper: MediaPauseHelper? = null
    private var unlockReceiver: BroadcastReceiver? = null

    private var pendingImmediate: Runnable? = null
    private var pendingRetry1: Runnable? = null
    private var pendingRetry2: Runnable? = null
    private var pendingRetry3: Runnable? = null
    private var pendingRetry4: Runnable? = null

    @Volatile private var blockingState: BlockingState = BlockingState.NoActiveSession
    @Volatile private var foregroundPackage: String? = null
    @Volatile private var lastActivityClassName: String = ""
    @Volatile private var screenWidthPx: Int = 1080
    @Volatile private var screenHeightPx: Int = 1920

    private var lastEvaluationMs = 0L
    private var lastFacebookProbeMs = 0L
    private var lastInsightRecordedMs = 0L
    private var lastOverlayShowMs = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        val dm = resources.displayMetrics
        screenWidthPx = dm.widthPixels.coerceAtLeast(1)
        screenHeightPx = dm.heightPixels.coerceAtLeast(1)
        mediaPauseHelper = MediaPauseHelper(this)

        val thread = HandlerThread("pausa-accessibility-worker").apply { start() }
        workerThread = thread
        workerHandler = Handler(thread.looper)

        overlayManager = BlockingOverlayManager(
            context = this,
            onCloseApp = { handleUserCloseApp() },
            onOpenPausa = { handleUserOpenPausa() },
            onVisibilityChanged = { showing ->
                serviceHealthMonitor.onOverlayVisibilityChanged(showing)
                if (!showing) {
                    mediaPauseHelper?.scheduleSafetyRelease()
                }
            },
            onError = { error ->
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "Overlay error: $error")
                }
            }
        )
        serviceHealthMonitor.onServiceConnected()
        registerUnlockReceiver()

        serviceScope.launch {
            sessionManager.restoreAndEvaluate()
            evaluateCurrentForegroundWindow()
        }
        serviceScope.launch {
            sessionManager.state.collectLatest { state ->
                if (!state.isActive) {
                    cancelPendingWork()
                    foregroundPackage = null
                    lastActivityClassName = ""
                    lastEvaluationMs = 0L
                    blockingState = BlockingState.NoActiveSession
                    mediaPauseHelper?.release()
                    overlayManager?.hide()
                } else if (blockingState is BlockingState.NoActiveSession) {
                    blockingState = BlockingState.Idle
                    evaluateCurrentForegroundWindow()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshDisplayMetrics()
    }

    private fun refreshDisplayMetrics() {
        val dm = resources.displayMetrics
        screenWidthPx = dm.widthPixels.coerceAtLeast(1)
        screenHeightPx = dm.heightPixels.coerceAtLeast(1)
    }

    private fun registerUnlockReceiver() {
        if (unlockReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        cancelPendingWork()
                        mediaPauseHelper?.onScreenOff()
                    }
                    Intent.ACTION_USER_PRESENT,
                    Intent.ACTION_SCREEN_ON -> {
                        refreshDisplayMetrics()
                        lastEvaluationMs = 0L
                        if (blockingState is BlockingState.DismissedByUser) {
                            blockingState = BlockingState.Idle
                        }
                        evaluateCurrentForegroundWindow()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            unlockReceiver = receiver
        }
    }

    private fun handleUserCloseApp() {
        val currentPkg = (blockingState as? BlockingState.PopupVisible)?.packageName ?: foregroundPackage
        cancelPendingWork()
        lastEvaluationMs = 0L
        blockingState = if (currentPkg != null) {
            BlockingState.DismissedByUser(currentPkg, timeProvider.wallTimeMs())
        } else {
            BlockingState.Idle
        }
        mediaPauseHelper?.endSuppressionWithTail()
        mainHandler.post { runCatching { performGlobalAction(GLOBAL_ACTION_HOME) } }
    }

    private fun handleUserOpenPausa() {
        val currentPkg = (blockingState as? BlockingState.PopupVisible)?.packageName ?: foregroundPackage
        cancelPendingWork()
        lastEvaluationMs = 0L
        blockingState = if (currentPkg != null) {
            BlockingState.DismissedByUser(currentPkg, timeProvider.wallTimeMs())
        } else {
            BlockingState.Idle
        }
        mediaPauseHelper?.endSuppressionWithTail()
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val activeSession = sessionManager.state.value.activeSession ?: return
        val eventType = event.eventType
        val isWindowsChanged = eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        val isWindowTransition = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val rawPkg = event.packageName?.toString()
        val eventClass = event.className?.toString()

        // CRITICAL: Never treat PAUSA's own TYPE_ACCESSIBILITY_OVERLAY window as leaving the app!
        if (rawPkg == packageName) {
            when (
                ForegroundWindowPolicy.classifySelfPackageEvent(
                    eventType = eventType,
                    eventClassName = eventClass,
                    isMainActivityVisible = serviceHealthMonitor.isMainActivityVisible
                )
            ) {
                ForegroundWindowPolicy.SelfPackageAction.USER_OPENED_PAUSA -> resetToIdleAndHide()
                ForegroundWindowPolicy.SelfPackageAction.IGNORE_SELF_OVERLAY -> Unit
            }
            return
        }

        // Resolve the real underlying TYPE_APPLICATION window (ignoring our overlay & IME)
        val resolvedPkg = if (isWindowsChanged) {
            findForegroundApplicationPackage() ?: rawPkg
        } else {
            rawPkg
        } ?: return

        if (ForegroundWindowPolicy.isTransientSystemPackage(resolvedPkg)) {
            return
        }

        // User genuinely switched to PAUSA's MainActivity
        if (resolvedPkg == packageName) {
            if (serviceHealthMonitor.isMainActivityVisible) {
                resetToIdleAndHide()
            }
            return
        }

        // User switched to Home / Recents / another non-protected app
        if (resolvedPkg !in SupportedApp.allPackageNames) {
            if (isWindowTransition || isWindowsChanged) {
                val actualApp = findForegroundApplicationPackage()
                if (actualApp == packageName) {
                    if (serviceHealthMonitor.isMainActivityVisible) resetToIdleAndHide()
                    return
                }
                if (actualApp != null && actualApp in SupportedApp.allPackageNames) {
                    handleProtectedAppEvent(actualApp, event, isTransition = true, mode = activeSession.mode)
                    return
                }
                if (actualApp != null && !ForegroundWindowPolicy.isTransientSystemPackage(actualApp)) {
                    resetToIdleAndHide()
                }
            }
            return
        }

        val currentState = blockingState
        val isFullAppBlockNow = shouldBlockWholeApp(activeSession, resolvedPkg)
        if (currentState is BlockingState.PopupVisible &&
            currentState.packageName == resolvedPkg
        ) {
            if (isFullAppBlockNow && !currentState.isFullAppBlock) {
                showFullAppPopup(resolvedPkg, isStrict = activeSession.mode == ProtectionMode.STRICT)
                return
            }
            if (overlayManager?.isShowing() != true) {
                if (isFullAppBlockNow) {
                    showFullAppPopup(resolvedPkg, isStrict = activeSession.mode == ProtectionMode.STRICT)
                } else {
                    evaluateNormalMode(resolvedPkg)
                }
                return
            }
            if (!isFullAppBlockNow && isWindowTransition) {
                val handler = workerHandler ?: return
                pendingImmediate?.let { handler.removeCallbacks(it) }
                val check = Runnable { evaluateNormalMode(resolvedPkg, isDismissCheck = true) }
                pendingImmediate = check
                handler.post(check)
            }
            return
        }

        // LAYER 1 — Immediate navigation-button / control-click detection (Normal Mode Reels-only)
        val isViewClicked = eventType == AccessibilityEvent.TYPE_VIEW_CLICKED
        if (isViewClicked &&
            !isFullAppBlockNow &&
            activeSession.mode == ProtectionMode.NORMAL &&
            sessionManager.isPackageProtectedNow(resolvedPkg)
        ) {
            val handledByLayer1 = handleNavigationControlClick(resolvedPkg, event, activeSession)
            if (handledByLayer1) return
        }

        // Passing isViewClicked as a transition arms immediate evaluation + finite settle retries
        // so inline card/video->Reels taps on Facebook catch the destination quickly with zero polling.
        handleProtectedAppEvent(
            pkg = resolvedPkg,
            event = event,
            isTransition = isWindowTransition || isWindowsChanged ||
                (isViewClicked && activeSession.mode == ProtectionMode.NORMAL),
            mode = activeSession.mode
        )
    }

    /**
     * Layer 1 fast-path: if the user taps a known Reels/Shorts navigation control while that
     * category is blocked for this app, show the popup immediately before destination inflation.
     */
    private fun handleNavigationControlClick(
        pkg: String,
        event: AccessibilityEvent,
        activeSession: com.scratch.pausa.session.model.ActiveSession
    ): Boolean {
        val supported = SupportedApp.fromPackageName(pkg) ?: return false
        val appConfig = activeSession.configFor(supported.id)
        if (!appConfig.blockReels) return false

        val nowMs = timeProvider.wallTimeMs()
        val currentState = blockingState
        if (currentState is BlockingState.DismissedByUser &&
            currentState.packageName == pkg &&
            !ForegroundWindowPolicy.isDismissedExpired(currentState.dismissedAtMs, nowMs)
        ) {
            return false
        }

        val source = runCatching { event.source }.getOrNull()
        val sourceParent = runCatching { source?.parent }.getOrNull()
        // Only inspect source itself, or its direct single-tab wrapper (childCount <= 3) so tapping
        // a Feed post card or another tab inside a 4-6 tab bar can NEVER falsely match Reels.
        val matchedCategory = try {
            NavigationControlMatcher.matchClickedControl(
                packageName = pkg,
                viewIdResourceName = source?.viewIdResourceName,
                contentDescription = source?.contentDescription ?: event.contentDescription,
                text = source?.text ?: event.text.firstOrNull(),
                isEditable = source?.isEditable == true
            ) ?: sourceParent?.takeIf { it.childCount <= 3 }?.let { parent ->
                NavigationControlMatcher.matchClickedControl(
                    packageName = pkg,
                    viewIdResourceName = parent.viewIdResourceName,
                    contentDescription = parent.contentDescription,
                    text = parent.text,
                    isEditable = parent.isEditable
                )
            }
        } finally {
            recycleNodeSafely(sourceParent)
            recycleNodeSafely(source)
        } ?: return false

        if (!appConfig.allowsCategory(matchedCategory)) return false

        foregroundPackage = pkg
        cancelPendingWork()
        blockingState = BlockingState.PopupVisible(
            packageName = pkg,
            mode = ProtectionMode.NORMAL,
            category = matchedCategory
        )

        val sectionLabel = when (matchedCategory) {
            ContentCategory.FEED -> "Feed"
            ContentCategory.REELS -> when (supported) {
                SupportedApp.YOUTUBE -> "Shorts"
                SupportedApp.TIKTOK -> "For You"
                else -> "Reels"
            }
        }

        overlayManager?.show(
            reason = OverlayReason.TARGETED_SECTION,
            sessionInfoProvider = ::currentOverlaySessionInfo,
            blockedAppLabel = supported.displayName,
            blockedSectionLabel = sectionLabel
        )
        mediaPauseHelper?.beginSuppression(resolveTargetWindowRoot(pkg))
        recordRealBlock(pkg, supported.id, matchedCategory.name, nowMs)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "layer=1 pkg=$pkg cat=$matchedCategory action=BLOCK reason=nav_control_click")
        }
        // Layer 1 fast-path never fires blindly on non-Reels items.
        return true
    }

    /**
     * Returns the visible foreground TYPE_APPLICATION package, explicitly skipping
     * TYPE_ACCESSIBILITY_OVERLAY (PAUSA's own popup) and transient system windows.
     */
    private fun findForegroundApplicationPackage(): String? {
        val windowList = runCatching { windows }.getOrNull()
        if (!windowList.isNullOrEmpty()) {
            val appWindows = windowList.filter { win ->
                if (win.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@filter false
                val pkg = runCatching { win.root?.packageName?.toString() }.getOrNull() ?: return@filter false
                if (pkg == packageName && !serviceHealthMonitor.isMainActivityVisible) return@filter false
                !ForegroundWindowPolicy.isTransientSystemPackage(pkg)
            }
            val focused = appWindows.firstOrNull { it.isActive || it.isFocused }
                ?: appWindows.maxByOrNull { it.layer }
            val focusedPkg = focused?.let { runCatching { it.root?.packageName?.toString() }.getOrNull() }
            if (!focusedPkg.isNullOrBlank()) return focusedPkg
        }

        val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        if (rootPkg == packageName && !serviceHealthMonitor.isMainActivityVisible) return null
        return rootPkg
    }

    private fun resetToIdleAndHide() {
        val state = blockingState
        val overlayShowing = overlayManager?.isShowing() == true
        if (!overlayShowing &&
            foregroundPackage == null &&
            lastActivityClassName.isEmpty() &&
            lastEvaluationMs == 0L &&
            (state is BlockingState.Idle || state is BlockingState.NoActiveSession)
        ) {
            return
        }
        cancelPendingWork()
        foregroundPackage = null
        lastActivityClassName = ""
        lastEvaluationMs = 0L
        if (state !is BlockingState.NoActiveSession) {
            blockingState = BlockingState.Idle
        }
        if (overlayShowing) {
            mediaPauseHelper?.endSuppressionWithTail(focusTailMs = 1_000L, unmuteTailMs = 350L)
            overlayManager?.hide()
        } else if (state is BlockingState.PopupVisible) {
            mediaPauseHelper?.endSuppressionWithTail(focusTailMs = 800L, unmuteTailMs = 250L)
        }
    }

    private fun evaluateCurrentForegroundWindow() {
        val handler = workerHandler ?: return
        handler.post {
            val activeSession = sessionManager.state.value.activeSession ?: return@post
            val fgPkg = findForegroundApplicationPackage() ?: return@post
            if (fgPkg !in SupportedApp.allPackageNames) return@post
            if (!sessionManager.isPackageProtectedNow(fgPkg)) return@post
            foregroundPackage = fgPkg
            if (shouldBlockWholeApp(activeSession, fgPkg)) {
                showFullAppPopup(fgPkg, isStrict = activeSession.mode == ProtectionMode.STRICT)
            } else {
                evaluateNormalMode(fgPkg)
            }
        }
    }

    private fun handleProtectedAppEvent(
        pkg: String,
        event: AccessibilityEvent,
        isTransition: Boolean,
        mode: ProtectionMode
    ) {
        if (!sessionManager.isPackageProtectedNow(pkg)) {
            if (foregroundPackage == pkg) resetToIdleAndHide()
            return
        }

        val nowMs = timeProvider.wallTimeMs()
        val returnedFromOutside = foregroundPackage != pkg
        if (returnedFromOutside) {
            foregroundPackage = pkg
            lastActivityClassName = ""
            lastEvaluationMs = 0L
            if (blockingState is BlockingState.DismissedByUser) {
                blockingState = BlockingState.Idle
            }
        }

        val activeSession = sessionManager.state.value.activeSession ?: return
        val fullAppBlocked = shouldBlockWholeApp(activeSession, pkg)
        val currentState = blockingState
        if (currentState is BlockingState.DismissedByUser && currentState.packageName == pkg) {
            val isRelaunchTransition = fullAppBlocked &&
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                nowMs - currentState.dismissedAtMs >= FULL_BLOCK_RELAUNCH_MS
            if (!isRelaunchTransition &&
                !ForegroundWindowPolicy.isDismissedExpired(currentState.dismissedAtMs, nowMs)
            ) {
                return
            }
            blockingState = BlockingState.Idle
        }

        if (fullAppBlocked) {
            showFullAppPopup(pkg, isStrict = mode == ProtectionMode.STRICT)
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val cls = event.className?.toString().orEmpty()
            // Preserve genuine Activity/Viewer class names instead of letting transient layout frames wipe them
            if (cls.isNotBlank() && isMeaningfulWindowClass(cls)) {
                lastActivityClassName = cls
            }
        }

        if (!returnedFromOutside && !isTransition && nowMs - lastEvaluationMs < EVAL_DEBOUNCE_MS) {
            return
        }
        lastEvaluationMs = nowMs

        val handler = workerHandler ?: return
        pendingImmediate?.let { handler.removeCallbacks(it) }
        val forceProbe = returnedFromOutside || isTransition
        val immediate = Runnable { evaluateNormalMode(pkg, forceViewIdProbes = forceProbe) }
        pendingImmediate = immediate
        handler.post(immediate)

        if (forceProbe) {
            scheduleRetries(handler, pkg)
        }
    }

    private fun isMeaningfulWindowClass(cls: String): Boolean {
        return !cls.startsWith("android.widget.") &&
            !cls.startsWith("android.view.") &&
            !cls.startsWith("androidx.")
    }

    private fun scheduleRetries(handler: Handler, pkg: String) {
        pendingRetry1?.let { handler.removeCallbacks(it) }
        pendingRetry2?.let { handler.removeCallbacks(it) }
        pendingRetry3?.let { handler.removeCallbacks(it) }
        pendingRetry4?.let { handler.removeCallbacks(it) }

        val r1 = Runnable { if (foregroundPackage == pkg && blockingState !is BlockingState.PopupVisible) evaluateNormalMode(pkg, forceViewIdProbes = true) }
        val r2 = Runnable { if (foregroundPackage == pkg && blockingState !is BlockingState.PopupVisible) evaluateNormalMode(pkg, forceViewIdProbes = false) }
        val r3 = Runnable { if (foregroundPackage == pkg && blockingState !is BlockingState.PopupVisible) evaluateNormalMode(pkg, forceViewIdProbes = true) }
        val r4 = Runnable { if (foregroundPackage == pkg && blockingState !is BlockingState.PopupVisible) evaluateNormalMode(pkg, forceViewIdProbes = false) }
        pendingRetry1 = r1
        pendingRetry2 = r2
        pendingRetry3 = r3
        pendingRetry4 = r4
        handler.postDelayed(r1, RETRY_FIRST_DELAY_MS)
        handler.postDelayed(r2, RETRY_SECOND_DELAY_MS)
        handler.postDelayed(r3, RETRY_THIRD_DELAY_MS)
        handler.postDelayed(r4, RETRY_FOURTH_DELAY_MS)
    }

    private fun shouldBlockWholeApp(
        activeSession: com.scratch.pausa.session.model.ActiveSession,
        pkg: String
    ): Boolean {
        if (activeSession.mode == ProtectionMode.STRICT) return true
        val supported = SupportedApp.fromPackageName(pkg) ?: return false
        return activeSession.configFor(supported.id).blocksWholeApp
    }

    private fun showFullAppPopup(pkg: String, isStrict: Boolean) {
        val supported = SupportedApp.fromPackageName(pkg) ?: return
        val nowMs = timeProvider.wallTimeMs()
        cancelPendingWork()
        val expectedMode = if (isStrict) ProtectionMode.STRICT else ProtectionMode.NORMAL
        val alreadyShowing = (blockingState as? BlockingState.PopupVisible)?.let {
            it.packageName == pkg &&
                it.isFullAppBlock &&
                it.mode == expectedMode &&
                overlayManager?.isShowing() == true
        } == true
        if (alreadyShowing) return

        blockingState = BlockingState.PopupVisible(
            packageName = pkg,
            mode = expectedMode,
            category = if (isStrict) null else ContentCategory.FEED,
            isFullAppBlock = true
        )
        // Mount blocking popup immediately BEFORE any binder media-pause or DB logging IPC
        overlayManager?.show(
            reason = if (isStrict) OverlayReason.STRICT_APP_BLOCK else OverlayReason.NORMAL_FULL_APP_BLOCK,
            sessionInfoProvider = ::currentOverlaySessionInfo,
            blockedAppLabel = supported.displayName
        )
        val root = resolveTargetWindowRoot(pkg)
        mediaPauseHelper?.beginSuppression(root)
        recordRealBlock(
            packageName = pkg,
            appId = supported.id,
            categoryKey = if (isStrict) "STRICT_MODE" else "FULL_APP",
            nowMs = nowMs
        )

        if (BuildConfig.DEBUG) {
            val modeLabel = if (isStrict) "STRICT" else "NORMAL_FEED_FULL"
            Log.d(TAG, "pkg=$pkg mode=$modeLabel cat=FULL_APP action=BLOCK reason=FullAppBlock")
        }
    }

    private fun evaluateNormalMode(
        expectedPackage: String,
        isDismissCheck: Boolean = false,
        forceViewIdProbes: Boolean = false
    ) {
        val activeSession = sessionManager.state.value.activeSession ?: return
        if (!sessionManager.isPackageProtectedNow(expectedPackage)) {
            if (foregroundPackage == expectedPackage) resetToIdleAndHide()
            return
        }
        if (shouldBlockWholeApp(activeSession, expectedPackage)) {
            showFullAppPopup(expectedPackage, isStrict = activeSession.mode == ProtectionMode.STRICT)
            return
        }

        val nowMs = timeProvider.wallTimeMs()
        val currentState = blockingState
        if (currentState is BlockingState.DismissedByUser &&
            currentState.packageName == expectedPackage &&
            !ForegroundWindowPolicy.isDismissedExpired(currentState.dismissedAtMs, nowMs)
        ) {
            return
        }

        val supported = SupportedApp.fromPackageName(expectedPackage) ?: return
        val appConfig = activeSession.configFor(supported.id)
        val root = resolveTargetWindowRoot(expectedPackage) ?: return

        val snapshot = runCatching {
            extractSnapshot(expectedPackage, lastActivityClassName, root, nowMs, forceViewIdProbes)
        }.getOrNull() ?: return

        val result = ruleEngine.evaluate(snapshot)
        // Clear stale Reels/Shorts Activity class name once live tab selection shows we left it
        if (result.classification == ScreenClassification.CONFIDENT_FEED ||
            result.classification == ScreenClassification.NON_TARGET
        ) {
            lastActivityClassName = ""
        }
        val shouldBlock = ruleEngine.shouldBlock(result, appConfig)

        if (BuildConfig.DEBUG) {
            logDebugDetection(result, snapshot, appConfig.shortLabel, shouldBlock)
        }

        if (shouldBlock) {
            // Stop retry timers immediately once popup is committed!
            cancelPendingWork()

            val sectionLabel = when (result.detectedCategory) {
                ContentCategory.FEED -> "Feed"
                ContentCategory.REELS -> when (supported) {
                    SupportedApp.YOUTUBE -> "Shorts"
                    SupportedApp.TIKTOK -> "For You"
                    else -> "Reels"
                }
                null -> result.reason
            }
            val categoryKey = result.detectedCategory?.name ?: "REELS"

            if (currentState is BlockingState.PopupVisible &&
                currentState.packageName == expectedPackage &&
                currentState.category == result.detectedCategory &&
                (overlayManager?.isShowing() == true || nowMs - lastOverlayShowMs < 350L)
            ) {
                return
            }

            lastOverlayShowMs = nowMs
            blockingState = BlockingState.PopupVisible(
                packageName = expectedPackage,
                mode = ProtectionMode.NORMAL,
                category = result.detectedCategory
            )
            // Mount popup immediately BEFORE media-pause and DB logging IPC
            overlayManager?.show(
                reason = OverlayReason.TARGETED_SECTION,
                sessionInfoProvider = ::currentOverlaySessionInfo,
                blockedAppLabel = supported.displayName,
                blockedSectionLabel = sectionLabel
            )
            mediaPauseHelper?.beginSuppression(root)
            recordRealBlock(expectedPackage, supported.id, categoryKey, nowMs)
        } else if (isDismissCheck) {
            // Only hide an active Normal popup if user explicitly navigated back to a positively allowed screen
            val positivelyAllowed = result.classification == ScreenClassification.NON_TARGET ||
                (result.classification == ScreenClassification.CONFIDENT_FEED && !appConfig.blockFeed) ||
                (result.classification == ScreenClassification.CONFIDENT_REELS && !appConfig.blockReels)
            if (positivelyAllowed &&
                currentState is BlockingState.PopupVisible &&
                currentState.packageName == expectedPackage
            ) {
                blockingState = BlockingState.Idle
                mediaPauseHelper?.endSuppressionWithTail(focusTailMs = 600L, unmuteTailMs = 200L)
                overlayManager?.hide()
            }
        } else if (blockingState !is BlockingState.PopupVisible) {
            blockingState = BlockingState.Idle
        }
    }

    private fun currentOverlaySessionInfo(): OverlaySessionInfo {
        val state = sessionManager.currentRuntimeSnapshot()
        return OverlaySessionInfo(
            remainingMs = state.remainingMs,
            progress = state.progress,
            endWallMs = state.activeSession?.endWallMs
        )
    }

    private fun logDebugDetection(
        result: DetectionResult,
        snapshot: FeedNodeSnapshot,
        ruleLabel: String,
        blocked: Boolean
    ) {
        val action = if (blocked) "BLOCK" else "ALLOW"
        val signals = result.matchedSignals.joinToString(",")
        val sel = snapshot.selectedChromeLabels.joinToString(",")
        val tabBar = snapshot.hasFacebookMainTabBarChrome()
        val feedChrome = snapshot.hasFacebookFeedChrome()
        val fbInt = snapshot.hasFacebookReelsInternalChrome()
        Log.d(
            TAG,
            "pkg=${result.packageName} cls=${result.classification} cat=${result.detectedCategory} " +
                "conf=${result.confidence} rule=$ruleLabel action=$action " +
                "classifyMs=${result.classificationDurationMs} sel=[$sel] tabBar=$tabBar feedChrome=$feedChrome " +
                "fsReel=${snapshot.hasFullScreenReelControl} fbInt=$fbInt " +
                "pager=${snapshot.hasFullScreenPager} seek=${snapshot.hasHorizontalSeekBar} " +
                "reason=${result.reason} signals=[$signals]"
        )
    }

    private fun recordRealBlock(packageName: String, appId: String, categoryKey: String, nowMs: Long) {
        if (nowMs - lastInsightRecordedMs <= 2_000L) return
        lastInsightRecordedMs = nowMs
        serviceHealthMonitor.recordPauseTriggered()
        serviceHealthMonitor.onEventObserved(packageName, nowMs)
        serviceScope.launch {
            insightsRepository.recordBlock(appId = appId, categoryName = categoryKey, timestampMs = nowMs)
        }
    }

    /**
     * Resolves the real app window root, preferring a single rootInActiveWindow IPC when our
     * overlay is NOT mounted, and falling back to TYPE_APPLICATION window enumeration otherwise.
     */
    private fun resolveTargetWindowRoot(expectedPackage: String): AccessibilityNodeInfo? {
        if (blockingState !is BlockingState.PopupVisible) {
            val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
            if (activeRoot != null && activeRoot.packageName?.toString() == expectedPackage) {
                return activeRoot
            }
        }
        val windowList = runCatching { windows }.getOrNull()
        if (!windowList.isNullOrEmpty()) {
            for (window in windowList) {
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = runCatching { window.root }.getOrNull() ?: continue
                if (r.packageName?.toString() == expectedPackage) return r
            }
        }
        val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
        return if (activeRoot != null && activeRoot.packageName?.toString() == expectedPackage) {
            activeRoot
        } else {
            null
        }
    }

    private fun extractSnapshot(
        packageName: String,
        windowClassName: String,
        root: AccessibilityNodeInfo,
        timestampMs: Long,
        forceViewIdProbes: Boolean
    ): FeedNodeSnapshot {
        val startUptimeMs = SystemClock.uptimeMillis()
        val viewIds = mutableSetOf<String>()
        val selectedTabIds = mutableSetOf<String>()
        val classNames = mutableSetOf<String>()
        val chromeLabels = mutableSetOf<String>()
        val selectedChromeLabels = mutableSetOf<String>()
        var hasVerticalScroll = false
        var hasFullScreenPager = false
        var hasHorizontalSeekBar = false
        var maxScrollableHeightRatio = 0f
        var hasEditableInput = false
        var hasFullScreenReelControl = false
        val tempBounds = Rect()
        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        val effectiveWindowBottom = if (rootBounds.bottom > 0) rootBounds.bottom else screenHeightPx
        val effectiveWindowWidth = if (rootBounds.width() > 0) rootBounds.width() else screenWidthPx
        val effectiveWindowHeight = if (rootBounds.height() > 0) rootBounds.height() else screenHeightPx

        // On Facebook's massive Litho tree, throttle redundant full-tree view-ID IPC walks during
        // content-change bursts (BFS captures viewIdResourceName directly on visited nodes).
        val shouldRunIdProbes = if (packageName == FACEBOOK_PACKAGE) {
            val due = forceViewIdProbes || (timestampMs - lastFacebookProbeMs >= FB_VIEW_ID_PROBE_INTERVAL_MS)
            if (due) lastFacebookProbeMs = timestampMs
            due
        } else {
            true
        }

        if (shouldRunIdProbes) {
            val probes = TARGET_VIEW_ID_PROBES[packageName].orEmpty()
            for (probeId in probes) {
                val hits = runCatching { root.findAccessibilityNodeInfosByViewId(probeId) }.getOrNull()
                if (hits.isNullOrEmpty()) continue
                try {
                    val visibleHits = hits.filter { isNodeVisibleOnScreen(it, tempBounds) }
                    if (visibleHits.isEmpty()) continue
                    viewIds.add(probeId)
                    val anySelected = visibleHits.any { isNodeOrContainerSelected(it) }
                    if (anySelected) {
                        selectedTabIds.add(probeId)
                        when {
                            probeId.endsWith("clips_tab") -> selectedChromeLabels.add("reels")
                            probeId.endsWith("feed_tab") -> selectedChromeLabels.add("home")
                            probeId.endsWith("profile_tab") -> selectedChromeLabels.add("profile")
                            probeId.endsWith("search_tab") -> selectedChromeLabels.add("search")
                            probeId.endsWith("direct_tab") -> selectedChromeLabels.add("direct")
                        }
                    }
                } finally {
                    for (hit in hits) recycleNodeSafely(hit)
                }
            }
        }

        val maxNodes = if (packageName == FACEBOOK_PACKAGE) MAX_NODES_FACEBOOK else MAX_NODES_INSPECTED
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        val toRecycle = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            ArrayList<AccessibilityNodeInfo>(maxNodes + NAV_BAR_SCAN_BUDGET)
        } else {
            null
        }
        var inspectedCount = 0

        try {
            // Pass 1 (navigation-strip priority): capture top & bottom tab bars FIRST before deep
            // Feed post #1 can exhaust the node budget and hide which tab is actually selected.
            // Filters out tall main ViewPager/RecyclerView containers so the full 48-node budget
            // hits actual top/bottom tab buttons on Facebook, Instagram, YouTube, and TikTok.
            seedNavigationStripCandidates(root, queue, toRecycle, effectiveWindowHeight, tempBounds)
            var navScanned = 0
            while (queue.isNotEmpty() && navScanned < NAV_BAR_SCAN_BUDGET) {
                val navNode = queue.removeFirst()
                navScanned++
                if (!isNodeVisibleOnScreen(navNode, tempBounds)) continue
                inspectedCount++
                navNode.viewIdResourceName?.takeIf { it.isNotBlank() }?.let { viewIds.add(it) }
                val descLabel = FeedNodeSnapshot.extractAllowlistedLabel(navNode.contentDescription)
                val textLabel = FeedNodeSnapshot.extractAllowlistedLabel(navNode.text)
                if (descLabel != null || textLabel != null) {
                    if (descLabel != null) chromeLabels.add(descLabel)
                    if (textLabel != null) chromeLabels.add(textLabel)
                    val isPotentialNavTab = (descLabel != null && descLabel in FeedNodeSnapshot.PRIMARY_NAV_TABS) ||
                        (textLabel != null && textLabel in FeedNodeSnapshot.PRIMARY_NAV_TABS)
                    if (isPotentialNavTab && isNodeOrContainerSelected(navNode)) {
                        if (descLabel != null) selectedChromeLabels.add(descLabel)
                        if (textLabel != null) selectedChromeLabels.add(textLabel)
                    }
                }
                val childCount = navNode.childCount.coerceAtMost(12)
                if (navScanned + queue.size < NAV_BAR_SCAN_BUDGET) {
                    for (i in 0 until childCount) {
                        val child = runCatching { navNode.getChild(i) }.getOrNull() ?: continue
                        toRecycle?.add(child)
                        queue.addLast(child)
                    }
                }
            }
            queue.clear()

            // Pass 2: standard BFS starting from root for viewer IDs, scroll surfaces, and action rail
            queue.addLast(root)
            while (queue.isNotEmpty() && inspectedCount < maxNodes) {
                if ((inspectedCount and 0x0F) == 0 && inspectedCount > 0 &&
                    SystemClock.uptimeMillis() - startUptimeMs >= MAX_EXTRACT_DURATION_MS
                ) {
                    break
                }
                val node = queue.removeFirst()
                val isRoot = node === root
                // Never abort on root.isVisibleToUser==false (some OEM builds transiently report
                // false on container roots during transitions); still strictly filter non-root nodes.
                if (!isRoot && !isNodeVisibleOnScreen(node, tempBounds)) continue
                if (isRoot) {
                    node.getBoundsInScreen(tempBounds)
                }
                inspectedCount++

                node.viewIdResourceName?.takeIf { it.isNotBlank() }?.let { viewIds.add(it) }
                val cls = node.className?.toString().orEmpty()
                if (cls.isNotBlank()) {
                    classNames.add(cls)
                    if (cls.contains("ViewPager", ignoreCase = true)) hasFullScreenPager = true
                    // Ignore thin bottom-edge Reels micro-scrubbers relative to the actual app window
                    // bounds so 3-button Android navigation bars / caption bars never mimic horizontal video.
                    val isThinBottomReelsScrubber =
                        tempBounds.height() <= (effectiveWindowHeight * 0.045f).toInt() &&
                            tempBounds.bottom >= effectiveWindowBottom - (effectiveWindowHeight * 0.14f).toInt()
                    if (cls.contains("SeekBar", ignoreCase = true) &&
                        !isThinBottomReelsScrubber &&
                        tempBounds.height() > 0 &&
                        tempBounds.width() > tempBounds.height() * 2
                    ) {
                        hasHorizontalSeekBar = true
                    }
                }

                if (node.isScrollable || (tempBounds.height() > effectiveWindowHeight / 3 && hasScrollAction(node))) {
                    hasVerticalScroll = true
                    val heightRatio = tempBounds.height().toFloat() / effectiveWindowHeight.toFloat()
                    if (heightRatio > maxScrollableHeightRatio) {
                        maxScrollableHeightRatio = heightRatio.coerceIn(0f, 1f)
                    }
                }

                if (node.isEditable) hasEditableInput = true

                val rawDesc = node.contentDescription
                if (!hasFullScreenReelControl &&
                    !node.isEditable &&
                    !cls.contains("Tab", ignoreCase = true) &&
                    tempBounds.width() >= (effectiveWindowWidth * 0.85f).toInt() &&
                    tempBounds.height() >= (effectiveWindowHeight * 0.82f).toInt() &&
                    rawDesc?.toString()?.trim().equals("reel", ignoreCase = true)
                ) {
                    hasFullScreenReelControl = true
                }

                val descLabel = FeedNodeSnapshot.extractAllowlistedLabel(rawDesc)
                val textLabel = FeedNodeSnapshot.extractAllowlistedLabel(node.text)
                if (descLabel != null || textLabel != null) {
                    if (descLabel != null) chromeLabels.add(descLabel)
                    if (textLabel != null) chromeLabels.add(textLabel)
                    // Only pay the node.parent Binder IPC for actual primary navigation tabs
                    val isPotentialNavTab = (descLabel != null && descLabel in FeedNodeSnapshot.PRIMARY_NAV_TABS) ||
                        (textLabel != null && textLabel in FeedNodeSnapshot.PRIMARY_NAV_TABS)
                    if (isPotentialNavTab && isNodeOrContainerSelected(node)) {
                        if (descLabel != null) selectedChromeLabels.add(descLabel)
                        if (textLabel != null) selectedChromeLabels.add(textLabel)
                    }
                }

                val childCount = node.childCount.coerceAtMost(MAX_CHILDREN_PER_NODE)
                for (i in 0 until childCount) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    toRecycle?.add(child)
                    queue.addLast(child)
                }
            }
        } finally {
            if (toRecycle != null) {
                for (n in toRecycle) recycleNodeSafely(n)
            }
        }

        return FeedNodeSnapshot(
            packageName = packageName,
            windowClassName = windowClassName,
            viewIds = viewIds,
            selectedTabIds = selectedTabIds,
            nodeClassNames = classNames,
            chromeLabels = chromeLabels,
            selectedChromeLabels = selectedChromeLabels,
            hasVerticalScrollableContainer = hasVerticalScroll,
            hasFullScreenPager = hasFullScreenPager,
            hasHorizontalSeekBar = hasHorizontalSeekBar,
            maxScrollableHeightRatio = maxScrollableHeightRatio,
            hasEditableInput = hasEditableInput,
            hasFullScreenReelControl = hasFullScreenReelControl,
            totalNodesInspected = inspectedCount,
            timestampMs = timestampMs
        )
    }

    private fun isNodeVisibleOnScreen(node: AccessibilityNodeInfo, bounds: Rect): Boolean {
        if (!runCatching { node.isVisibleToUser }.getOrDefault(false)) return false
        node.getBoundsInScreen(bounds)
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        return bounds.intersects(0, 0, screenWidthPx, screenHeightPx)
    }

    /**
     * Descends shallow single-child wrappers from root and queues ONLY compact top/bottom bar
     * strips (height <= 30% of window height), skipping full-height ViewPager/Feed containers
     * so 100% of the priority scan reaches real tab-bar buttons.
     */
    private fun seedNavigationStripCandidates(
        root: AccessibilityNodeInfo,
        queue: ArrayDeque<AccessibilityNodeInfo>,
        toRecycle: ArrayList<AccessibilityNodeInfo>?,
        effectiveWindowHeight: Int,
        tempBounds: Rect
    ) {
        val maxBarHeight = (effectiveWindowHeight * 0.30f).toInt().coerceAtLeast(1)
        var container = root
        var depth = 0
        while (depth < 5 && container.childCount == 1) {
            val onlyChild = runCatching { container.getChild(0) }.getOrNull() ?: break
            toRecycle?.add(onlyChild)
            container = onlyChild
            depth++
        }
        val count = container.childCount
        if (count <= 0) return
        val candidateIndices = linkedSetOf<Int>()
        candidateIndices.add(0)
        if (count > 1) candidateIndices.add(1)
        if (count > 2) candidateIndices.add(count - 1)
        if (count > 3) candidateIndices.add(count - 2)
        for (idx in candidateIndices) {
            val child = runCatching { container.getChild(idx) }.getOrNull() ?: continue
            toRecycle?.add(child)
            child.getBoundsInScreen(tempBounds)
            if (tempBounds.height() in 1..maxBarHeight) {
                queue.addLast(child)
            }
        }
    }

    private fun isNodeOrContainerSelected(node: AccessibilityNodeInfo): Boolean {
        if (hasNodeSelectedSignal(node)) return true
        val parent = runCatching { node.parent }.getOrNull() ?: return false
        return try {
            // ONLY inspect parent when it wraps a single tab item (icon + label + optional badge).
            // Never inspect multi-tab strips or Feed post containers, which poison sibling tabs!
            parent.childCount <= 3 && hasNodeSelectedSignal(parent)
        } finally {
            recycleNodeSafely(parent)
        }
    }

    private fun hasNodeSelectedSignal(node: AccessibilityNodeInfo): Boolean {
        if (node.isSelected) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val stateDesc = runCatching { node.stateDescription?.toString() }.getOrNull()
            if (FeedNodeSnapshot.hasExplicitSelectedText(stateDesc)) return true
        }
        return FeedNodeSnapshot.hasExplicitSelectedText(
            runCatching { node.contentDescription }.getOrNull()
        )
    }

    @Suppress("DEPRECATION")
    private fun recycleNodeSafely(node: AccessibilityNodeInfo?) {
        if (node != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    private fun hasScrollAction(node: AccessibilityNodeInfo): Boolean {
        val actions = runCatching { node.actionList }.getOrNull() ?: return false
        return actions.any {
            it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
    }

    private fun cancelPendingWork() {
        val handler = workerHandler ?: return
        pendingImmediate?.let { handler.removeCallbacks(it) }
        pendingRetry1?.let { handler.removeCallbacks(it) }
        pendingRetry2?.let { handler.removeCallbacks(it) }
        pendingRetry3?.let { handler.removeCallbacks(it) }
        pendingRetry4?.let { handler.removeCallbacks(it) }
        pendingImmediate = null
        pendingRetry1 = null
        pendingRetry2 = null
        pendingRetry3 = null
        pendingRetry4 = null
    }

    override fun onInterrupt() {
        cancelPendingWork()
        foregroundPackage = null
        blockingState = BlockingState.Idle
        mediaPauseHelper?.release()
        overlayManager?.hide()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        teardown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    private fun teardown() {
        cancelPendingWork()
        workerHandler?.removeCallbacksAndMessages(null)
        unlockReceiver?.let { receiver ->
            runCatching { unregisterReceiver(receiver) }
        }
        unlockReceiver = null
        foregroundPackage = null
        blockingState = BlockingState.NoActiveSession
        mediaPauseHelper?.release()
        overlayManager?.hideImmediate()
        serviceHealthMonitor.onServiceDisconnected()
        workerThread?.quitSafely()
        workerThread = null
        workerHandler = null
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "PAUSA_DETECTOR"
        private const val FACEBOOK_PACKAGE = "com.facebook.katana"
        private const val MAX_NODES_INSPECTED = 200
        private const val MAX_NODES_FACEBOOK = 260
        private const val NAV_BAR_SCAN_BUDGET = 48
        private const val MAX_CHILDREN_PER_NODE = 26
        private const val MAX_EXTRACT_DURATION_MS = 220L
        private const val FB_VIEW_ID_PROBE_INTERVAL_MS = 350L
        private const val EVAL_DEBOUNCE_MS = 120L
        private const val FULL_BLOCK_RELAUNCH_MS = 180L
        private const val RETRY_FIRST_DELAY_MS = 50L
        private const val RETRY_SECOND_DELAY_MS = 180L
        private const val RETRY_THIRD_DELAY_MS = 450L
        private const val RETRY_FOURTH_DELAY_MS = 950L

        // Focused high-signal exclusive probes for Layer 2 (remaining IDs captured during single BFS pass)
        private val TARGET_VIEW_ID_PROBES: Map<String, List<String>> = mapOf(
            "com.instagram.android" to listOf(
                "com.instagram.android:id/clips_viewer_view_pager",
                "com.instagram.android:id/clips_tab",
                "com.instagram.android:id/feed_tab",
                "com.instagram.android:id/profile_tab"
            ),
            "com.google.android.youtube" to listOf(
                "com.google.android.youtube:id/reel_player_page_container",
                "com.google.android.youtube:id/shorts_player_page_container",
                "com.google.android.youtube:id/reel_watch_fragment"
            ),
            "com.facebook.katana" to listOf(
                "com.facebook.katana:id/fb_shorts_viewer_container",
                "com.facebook.katana:id/reels_viewer",
                "com.facebook.katana:id/unified_reels_viewer"
            )
        )
    }
}
