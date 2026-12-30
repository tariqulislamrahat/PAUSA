package com.scratch.pausa.accessibility.overlay

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Silences background audio while PAUSA's blocking popup is visible, using documented Android APIs only:
 * 1. Clicks an accessible visible Pause/Mute control node when exposed.
 * 2. Holds permanent [AudioManager.AUDIOFOCUS_GAIN] for the full lifetime of the blocking popup
 *    (plus a brief tail on exit) so cooperative players stop instead of auto-resuming after 900 ms.
 * 3. Sends [KeyEvent.KEYCODE_MEDIA_PAUSE] immediately and on short finite retries while suppressing
 *    so late-buffering Reels/Shorts/TikTok videos are paused as soon as playback starts.
 * 4. Invisibly mutes [AudioManager.STREAM_MUSIC] (no volume HUD, only if not already muted) while
 *    the blocking popup is mounted, and guarantees [AudioManager.ADJUST_UNMUTE] on every exit path.
 */
class MediaPauseHelper(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    // Main-thread-only state
    private var activeFocusRequest: AudioFocusRequest? = null
    private var focusReleaseRunnable: Runnable? = null
    private var unmuteRunnable: Runnable? = null
    private val pausePulseRunnables = ArrayList<Runnable>(PAUSE_PULSE_DELAYS_MS.size)
    private var isSuppressing: Boolean = false
    private var didMuteStream: Boolean = false

    fun beginSuppression(rootNode: AccessibilityNodeInfo? = null) {
        // Click visible Pause/Mute immediately on caller thread before worker-thread node recycling.
        if (rootNode != null) {
            clickVisiblePauseControl(rootNode)
        }
        runOnMain {
            cancelPendingReleases()
            isSuppressing = true
            muteMediaStreamIfNeeded()
            acquirePermanentAudioFocus()
            sendMediaPauseKey()
            schedulePausePulses()
        }
    }

    fun endSuppressionWithTail(
        focusTailMs: Long = DEFAULT_FOCUS_TAIL_MS,
        unmuteTailMs: Long = DEFAULT_UNMUTE_TAIL_MS
    ) {
        runOnMain {
            isSuppressing = false
            cancelPausePulses()
            cancelPendingReleases()
            sendMediaPauseKey()
            // Keep focus briefly so players finish pausing while the blocked app leaves foreground.
            if (activeFocusRequest == null) {
                acquirePermanentAudioFocus()
            }

            val unmute = Runnable {
                unmuteMediaStreamIfNeeded()
                unmuteRunnable = null
            }
            unmuteRunnable = unmute
            if (unmuteTailMs > 0L) {
                mainHandler.postDelayed(unmute, unmuteTailMs)
            } else {
                unmute.run()
            }

            val releaseFocus = Runnable {
                abandonAudioFocus()
                focusReleaseRunnable = null
            }
            focusReleaseRunnable = releaseFocus
            if (focusTailMs > 0L) {
                mainHandler.postDelayed(releaseFocus, focusTailMs)
            } else {
                releaseFocus.run()
            }
        }
    }

    /**
     * Safety net invoked when the overlay window is removed directly (outside explicit
     * Close App / Open PAUSA / reset handlers) so STREAM_MUSIC can never remain stuck muted.
     */
    fun scheduleSafetyRelease(delayMs: Long = SAFETY_UNMUTE_DELAY_MS) {
        runOnMain {
            if (!isSuppressing && unmuteRunnable != null) return@runOnMain
            if (isSuppressing) {
                isSuppressing = false
                cancelPausePulses()
            }
            if (unmuteRunnable == null && didMuteStream) {
                val unmute = Runnable {
                    unmuteMediaStreamIfNeeded()
                    unmuteRunnable = null
                }
                unmuteRunnable = unmute
                mainHandler.postDelayed(unmute, delayMs)
            }
            if (focusReleaseRunnable == null && activeFocusRequest != null) {
                val releaseFocus = Runnable {
                    abandonAudioFocus()
                    focusReleaseRunnable = null
                }
                focusReleaseRunnable = releaseFocus
                mainHandler.postDelayed(releaseFocus, delayMs.coerceAtLeast(DEFAULT_FOCUS_TAIL_MS))
            }
        }
    }

    fun onScreenOff() {
        runOnMain {
            sendMediaPauseKey()
            releaseImmediateOnMain()
        }
    }

    fun release() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseImmediateOnMain()
        } else {
            mainHandler.postAtFrontOfQueue { releaseImmediateOnMain() }
        }
    }

    private fun releaseImmediateOnMain() {
        isSuppressing = false
        cancelPausePulses()
        cancelPendingReleases()
        unmuteMediaStreamIfNeeded()
        abandonAudioFocus()
    }

    private fun muteMediaStreamIfNeeded() {
        if (didMuteStream) return
        val am = audioManager ?: return
        val alreadyMuted = runCatching {
            am.isStreamMute(AudioManager.STREAM_MUSIC) ||
                am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        }.getOrDefault(false)
        if (alreadyMuted) return

        val muted = runCatching {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
            true
        }.getOrDefault(false)
        if (muted) {
            didMuteStream = true
        }
    }

    private fun unmuteMediaStreamIfNeeded() {
        if (!didMuteStream) return
        didMuteStream = false
        val am = audioManager ?: return
        runCatching {
            // ADJUST_UNMUTE is idempotent and preserves the user's previous volume step.
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        }
    }

    private fun acquirePermanentAudioFocus() {
        val am = audioManager ?: return
        if (activeFocusRequest != null) return
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            activeFocusRequest = request
            val result = am.requestAudioFocus(request)
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                activeFocusRequest = null
            }
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        val req = activeFocusRequest ?: return
        activeFocusRequest = null
        runCatching { am.abandonAudioFocusRequest(req) }
    }

    private fun sendMediaPauseKey() {
        val am = audioManager ?: return
        runCatching {
            // KEYCODE_MEDIA_PAUSE is safe even when isMusicActive is momentarily false during Reel startup.
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun schedulePausePulses() {
        cancelPausePulses()
        for (delayMs in PAUSE_PULSE_DELAYS_MS) {
            val pulse = Runnable {
                if (!isSuppressing) return@Runnable
                muteMediaStreamIfNeeded()
                acquirePermanentAudioFocus()
                sendMediaPauseKey()
            }
            pausePulseRunnables.add(pulse)
            mainHandler.postDelayed(pulse, delayMs)
        }
    }

    private fun cancelPausePulses() {
        for (runnable in pausePulseRunnables) {
            mainHandler.removeCallbacks(runnable)
        }
        pausePulseRunnables.clear()
    }

    private fun cancelPendingReleases() {
        focusReleaseRunnable?.let { mainHandler.removeCallbacks(it) }
        focusReleaseRunnable = null
        unmuteRunnable?.let { mainHandler.removeCallbacks(it) }
        unmuteRunnable = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.postAtFrontOfQueue(block)
        }
    }

    private fun clickVisiblePauseControl(root: AccessibilityNodeInfo) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var inspected = 0
        try {
            while (queue.isNotEmpty() && inspected < 64) {
                val node = queue.removeFirst()
                val isRoot = node === root
                inspected++
                val label = (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase()
                if (node.isClickable && label != null && label in PAUSE_LABELS) {
                    runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                    if (!isRoot) recycleChildSafely(node)
                    return
                }
                val count = node.childCount.coerceAtMost(20)
                for (i in 0 until count) {
                    val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                    queue.addLast(child)
                }
                if (!isRoot) recycleChildSafely(node)
            }
        } finally {
            while (queue.isNotEmpty()) {
                val remaining = queue.removeFirst()
                if (remaining !== root) recycleChildSafely(remaining)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun recycleChildSafely(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    companion object {
        private const val DEFAULT_FOCUS_TAIL_MS = 1_200L
        private const val DEFAULT_UNMUTE_TAIL_MS = 450L
        private const val SAFETY_UNMUTE_DELAY_MS = 500L
        private val PAUSE_PULSE_DELAYS_MS = longArrayOf(300L, 800L, 1_500L)
        private val PAUSE_LABELS = setOf(
            "pause",
            "pause video",
            "pause reel",
            "pause short",
            "mute",
            "mute video",
            "mute audio"
        )
    }
}
