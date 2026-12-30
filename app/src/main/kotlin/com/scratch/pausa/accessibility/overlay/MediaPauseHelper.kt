package com.scratch.pausa.accessibility.overlay

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Best-effort media pause utility using documented Android APIs only:
 * 1. Requests brief transient audio focus (released after 900 ms) so cooperative players pause.
 * 2. Sends KEYCODE_MEDIA_PAUSE through AudioManager.dispatchMediaKeyEvent.
 * 3. Clicks an accessible visible Pause/Mute control node when exposed.
 *
 * Platform limitation: Android allows some third-party apps to ignore audio focus or keep
 * playback alive in the background. PAUSA never falsely guarantees stopping every player.
 */
class MediaPauseHelper(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeFocusRequest: AudioFocusRequest? = null
    private var releaseRunnable: Runnable? = null

    fun attemptPauseMedia(rootNode: AccessibilityNodeInfo? = null) {
        if (rootNode != null) {
            clickVisiblePauseControl(rootNode)
        }
        sendMediaPauseKey()
        requestBriefAudioFocus()
    }

    private fun requestBriefAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            releaseRunnable?.let { mainHandler.removeCallbacks(it) }
            activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { }
                .build()
            activeFocusRequest = request
            am.requestAudioFocus(request)

            val release = Runnable {
                runCatching { am.abandonAudioFocusRequest(request) }
                if (activeFocusRequest === request) activeFocusRequest = null
            }
            releaseRunnable = release
            mainHandler.postDelayed(release, FOCUS_HOLD_MS)
        }
    }

    private fun sendMediaPauseKey() {
        val am = audioManager ?: return
        runCatching {
            if (!am.isMusicActive) return@runCatching
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE))
        }
    }

    private fun clickVisiblePauseControl(root: AccessibilityNodeInfo) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var inspected = 0
        while (queue.isNotEmpty() && inspected < 64) {
            val node = queue.removeFirst()
            inspected++
            val label = (node.contentDescription ?: node.text)?.toString()?.trim()?.lowercase()
            if (node.isClickable && label != null && label in PAUSE_LABELS) {
                runCatching { node.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
                return
            }
            val count = node.childCount.coerceAtMost(20)
            for (i in 0 until count) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                queue.addLast(child)
            }
        }
    }

    fun release() {
        releaseRunnable?.let { mainHandler.removeCallbacks(it) }
        releaseRunnable = null
        val am = audioManager
        val req = activeFocusRequest
        activeFocusRequest = null
        if (am != null && req != null) {
            runCatching { am.abandonAudioFocusRequest(req) }
        }
    }

    companion object {
        private const val FOCUS_HOLD_MS = 900L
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
