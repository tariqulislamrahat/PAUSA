package com.scratch.pausa.domain.model

import kotlin.math.abs

enum class SessionDurationPreset(val minutes: Int, val shortLabel: String, val displayLabel: String) {
    FIFTEEN_MIN(15, "15 min", "15 minutes"),
    THIRTY_MIN(30, "30 min", "30 minutes"),
    FORTY_FIVE_MIN(45, "45 min", "45 minutes"),
    ONE_HOUR(60, "1 hour", "1 hour"),
    TWO_HOURS(120, "2 hours", "2 hours");

    val durationMs: Long get() = minutes * 60_000L

    companion object {
        /**
         * Sensible stepped slider stops:
         * 5-min steps under 1 hour, 15-min steps from 1–2 hours,
         * 30-min steps from 2–4 hours, and 1-hour steps from 4–8 hours.
         */
        val CUSTOM_STOPS: List<Int> = listOf(
            5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55,
            60, 75, 90, 105, 120,
            150, 180, 210, 240,
            300, 360, 420, 480
        )

        const val MIN_CUSTOM_MINUTES = 5
        const val MAX_CUSTOM_MINUTES = 480

        fun fromMinutes(minutes: Int): SessionDurationPreset? =
            entries.firstOrNull { it.minutes == minutes }

        fun isValidDurationMinutes(minutes: Int): Boolean =
            minutes in MIN_CUSTOM_MINUTES..MAX_CUSTOM_MINUTES

        fun nearestStopIndex(minutes: Int): Int {
            var bestIdx = 0
            var bestDiff = Int.MAX_VALUE
            CUSTOM_STOPS.forEachIndexed { idx, value ->
                val diff = abs(value - minutes)
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = idx
                }
            }
            return bestIdx
        }

        fun formatMinutes(minutes: Int): String {
            return when {
                minutes < 60 -> if (minutes == 1) "1 minute" else "$minutes minutes"
                minutes % 60 == 0 -> {
                    val hours = minutes / 60
                    if (hours == 1) "1 hour" else "$hours hours"
                }
                else -> {
                    val hours = minutes / 60
                    val rem = minutes % 60
                    val hourWord = if (hours == 1) "hour" else "hours"
                    val minWord = if (rem == 1) "minute" else "minutes"
                    "$hours $hourWord $rem $minWord"
                }
            }
        }

        fun formatCompact(minutes: Int): String = when {
            minutes < 60 -> "${minutes}m"
            minutes % 60 == 0 -> "${minutes / 60}h"
            else -> "${minutes / 60}h ${minutes % 60}m"
        }
    }
}
