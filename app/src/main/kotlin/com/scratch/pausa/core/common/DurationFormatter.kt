package com.scratch.pausa.core.common

import java.util.Locale

/**
 * Shared, drift-free countdown and notification formatter supporting short sessions
 * (`05:30`), extended sessions (`01:30:00`, `24:00:00`), and 100h+ sessions (`100:00:00`).
 */
object DurationFormatter {

    fun formatCountdown(remainingMs: Long): String {
        val clamped = remainingMs.coerceAtLeast(0L)
        val totalSeconds = if (clamped == 0L) 0L else (clamped + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    /**
     * Delay until the next displayed second transition so UI/overlay loops never drift
     * or skip seconds across long-running sessions.
     */
    fun msUntilNextSecond(remainingMs: Long): Long {
        if (remainingMs <= 0L) return 1_000L
        val mod = remainingMs % 1_000L
        val delay = if (mod == 0L) 1_000L else mod
        return delay.coerceIn(50L, 1_000L)
    }

    /**
     * Concise minute-precision text for ongoing status notifications (avoids showing
     * frozen seconds and cuts NotificationManager IPC dramatically).
     */
    fun formatNotificationRemaining(remainingMs: Long): String {
        if (remainingMs <= 0L) return "Finishing…"
        val totalMinutes = (remainingMs + 59_999L) / 60_000L
        return when {
            totalMinutes <= 1L && remainingMs < 60_000L -> "Less than a minute left"
            totalMinutes < 60L -> "$totalMinutes min left"
            totalMinutes % 60L == 0L -> "${totalMinutes / 60L}h left"
            else -> "${totalMinutes / 60L}h ${totalMinutes % 60L}m left"
        }
    }
}
