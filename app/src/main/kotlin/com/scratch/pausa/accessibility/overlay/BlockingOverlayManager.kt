package com.scratch.pausa.accessibility.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.scratch.pausa.R
import com.scratch.pausa.core.common.DurationFormatter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class OverlayReason {
    TARGETED_SECTION,
    NORMAL_FULL_APP_BLOCK,
    STRICT_APP_BLOCK
}

data class OverlaySessionInfo(
    val remainingMs: Long,
    val progress: Float,
    val endWallMs: Long?
)

/**
 * Quiet Timer Sheet TYPE_ACCESSIBILITY_OVERLAY blocking popup (v6.7.1).
 * Updates countdown, hairline progress bar, and completion time in place every second
 * with zero teardown or flickering, staying anchored until "Close App" or "Open PAUSA".
 */
class BlockingOverlayManager(
    private val context: Context,
    private val onCloseApp: () -> Unit,
    private val onOpenPausa: () -> Unit,
    private val onVisibilityChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    @Volatile
    private var overlayView: View? = null

    @Volatile
    private var pendingShow: Boolean = false

    private var cachedRemainingView: TextView? = null
    private var cachedProgressView: ProgressBar? = null
    private var cachedEndsAtView: TextView? = null

    private var sessionInfoProvider: (() -> OverlaySessionInfo)? = null
    private var countdownTick: Runnable? = null
    private var cachedEndWallMs: Long? = null
    private var cachedEndTimeText: String = ""

    fun show(
        reason: OverlayReason,
        sessionInfoProvider: () -> OverlaySessionInfo,
        blockedAppLabel: String? = null,
        blockedSectionLabel: String? = null,
        onShowResult: ((Boolean) -> Unit)? = null
    ) {
        val action = Runnable {
            pendingShow = false
            this.sessionInfoProvider = sessionInfoProvider
            val existing = overlayView
            if (existing != null) {
                bindContent(existing, reason, sessionInfoProvider(), blockedAppLabel, blockedSectionLabel)
                ensureCountdownTicking()
                onShowResult?.invoke(true)
                return@Runnable
            }

            val wm = windowManager
            if (wm == null) {
                onError("window_manager_unavailable")
                onShowResult?.invoke(false)
                return@Runnable
            }

            val view = LayoutInflater.from(context).inflate(R.layout.overlay_blocking, null).apply {
                isClickable = true
                isFocusable = true
                setOnTouchListener { v, event ->
                    if (event.action == MotionEvent.ACTION_UP) v.performClick()
                    true
                }
                val contentContainer = findViewById<View>(R.id.pausa_overlay_content)
                ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
                    val safe = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                    )
                    val density = context.resources.displayMetrics.density
                    val baseH = (28 * density).toInt()
                    val baseTop = (20 * density).toInt()
                    val baseBottom = (24 * density).toInt()
                    contentContainer?.setPadding(
                        baseH + safe.left,
                        baseTop + safe.top,
                        baseH + safe.right,
                        baseBottom + safe.bottom
                    )
                    insets
                }
                findViewById<View>(R.id.pausa_overlay_exit_app)?.setOnClickListener {
                    hideInternal()
                    onCloseApp()
                }
                findViewById<View>(R.id.pausa_overlay_open_pausa)?.setOnClickListener {
                    hideInternal()
                    onOpenPausa()
                }
            }
            bindContent(view, reason, sessionInfoProvider(), blockedAppLabel, blockedSectionLabel)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.OPAQUE
            )

            val error = try {
                wm.addView(view, params)
                null
            } catch (t: Throwable) {
                "${t.javaClass.simpleName}: ${t.message}"
            }

            if (error == null) {
                overlayView = view
                cachedRemainingView = view.findViewById(R.id.pausa_overlay_remaining)
                cachedProgressView = view.findViewById(R.id.pausa_overlay_progress)
                cachedEndsAtView = view.findViewById(R.id.pausa_overlay_ends_at)
                ensureCountdownTicking()
                onVisibilityChanged(true)
                onShowResult?.invoke(true)
            } else {
                onError(error)
                onShowResult?.invoke(false)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            pendingShow = true
            mainHandler.postAtFrontOfQueue(action)
        }
    }

    private fun ensureCountdownTicking() {
        countdownTick?.let { mainHandler.removeCallbacks(it) }
        val tick = object : Runnable {
            override fun run() {
                val view = overlayView ?: return
                val provider = sessionInfoProvider ?: return
                val info = provider()
                updateLiveTimer(view, info)
                mainHandler.postDelayed(this, DurationFormatter.msUntilNextSecond(info.remainingMs))
            }
        }
        countdownTick = tick
        val initialDelay = sessionInfoProvider?.let { DurationFormatter.msUntilNextSecond(it().remainingMs) } ?: 1_000L
        mainHandler.postDelayed(tick, initialDelay)
    }

    private fun bindContent(
        view: View,
        reason: OverlayReason,
        info: OverlaySessionInfo,
        blockedAppLabel: String?,
        blockedSectionLabel: String?
    ) {
        val contextView = view.findViewById<TextView>(R.id.pausa_overlay_context)
        val titleView = view.findViewById<TextView>(R.id.pausa_overlay_title)
        val subtitleView = view.findViewById<TextView>(R.id.pausa_overlay_subtitle)
        val closeButton = view.findViewById<TextView>(R.id.pausa_overlay_exit_app)
        val openPausaView = view.findViewById<View>(R.id.pausa_overlay_open_pausa)

        closeButton?.setText(R.string.overlay_close_app)
        openPausaView?.visibility = View.VISIBLE

        when (reason) {
            OverlayReason.STRICT_APP_BLOCK -> {
                contextView?.text = if (!blockedAppLabel.isNullOrBlank()) {
                    "$blockedAppLabel · Strict mode"
                } else {
                    "Strict mode"
                }
                titleView?.text = "Stay with your plan."
                subtitleView?.text = "Blocked until your session ends."
            }
            OverlayReason.NORMAL_FULL_APP_BLOCK -> {
                contextView?.text = if (!blockedAppLabel.isNullOrBlank()) {
                    "$blockedAppLabel · Feed blocked"
                } else {
                    "Feed blocked"
                }
                titleView?.text = "Stay with your plan."
                subtitleView?.text = "Full app paused while Feed is blocked."
            }
            OverlayReason.TARGETED_SECTION -> {
                contextView?.text = when {
                    !blockedAppLabel.isNullOrBlank() && !blockedSectionLabel.isNullOrBlank() ->
                        "$blockedAppLabel $blockedSectionLabel"
                    !blockedAppLabel.isNullOrBlank() -> blockedAppLabel
                    else -> "PAUSA"
                }
                titleView?.text = "Take a breath."
                subtitleView?.text = "Paused while your session runs."
            }
        }

        updateLiveTimer(view, info)
    }

    private fun updateLiveTimer(view: View, info: OverlaySessionInfo) {
        val remainingView = cachedRemainingView ?: view.findViewById<TextView>(R.id.pausa_overlay_remaining)
        val progressView = cachedProgressView ?: view.findViewById<ProgressBar>(R.id.pausa_overlay_progress)
        val endsAtView = cachedEndsAtView ?: view.findViewById<TextView>(R.id.pausa_overlay_ends_at)

        if (info.remainingMs > 0L) {
            remainingView?.text = DurationFormatter.formatCountdown(info.remainingMs)
            remainingView?.visibility = View.VISIBLE

            val scaled = (info.progress.coerceIn(0f, 1f) * 1000f).toInt()
            progressView?.progress = scaled
            progressView?.visibility = View.VISIBLE

            if (info.endWallMs != null && info.endWallMs > 0L) {
                if (cachedEndWallMs != info.endWallMs) {
                    cachedEndWallMs = info.endWallMs
                    cachedEndTimeText = "Ends ${
                        Instant.ofEpochMilli(info.endWallMs)
                            .atZone(ZoneId.systemDefault())
                            .format(END_TIME_FORMATTER)
                    }"
                }
                endsAtView?.text = cachedEndTimeText
                endsAtView?.visibility = View.VISIBLE
            } else {
                endsAtView?.visibility = View.GONE
            }
        } else {
            remainingView?.visibility = View.GONE
            progressView?.visibility = View.GONE
            endsAtView?.visibility = View.GONE
        }
    }

    fun hide() {
        // Avoid flooding the main Looper with no-op Runnables during in-app navigation events
        if (overlayView == null && countdownTick == null && !pendingShow) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideInternal()
        } else {
            mainHandler.post { hideInternal() }
        }
    }

    /** Synchronous teardown helper for Service.onDestroy/onUnbind to avoid WindowLeaked tokens. */
    fun hideImmediate() {
        if (overlayView == null && countdownTick == null && !pendingShow) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            hideInternal()
        } else {
            mainHandler.postAtFrontOfQueue { hideInternal() }
        }
    }

    private fun hideInternal() {
        pendingShow = false
        countdownTick?.let { mainHandler.removeCallbacks(it) }
        countdownTick = null
        sessionInfoProvider = null
        cachedRemainingView = null
        cachedProgressView = null
        cachedEndsAtView = null
        val view = overlayView ?: return
        overlayView = null
        runCatching { windowManager?.removeViewImmediate(view) }
            .onFailure { runCatching { windowManager?.removeView(view) } }
        onVisibilityChanged(false)
    }

    fun isShowing(): Boolean = overlayView != null

    companion object {
        private val END_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
    }
}
