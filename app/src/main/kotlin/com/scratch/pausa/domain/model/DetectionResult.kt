package com.scratch.pausa.domain.model

/**
 * Strict, mutually exclusive classification produced by every app detector.
 * Only CONFIDENT_FEED and CONFIDENT_REELS may trigger blocking in Normal Mode.
 */
enum class ScreenClassification {
    CONFIDENT_FEED,
    CONFIDENT_REELS,
    NON_TARGET,
    UNKNOWN
}

data class DetectionResult(
    val packageName: String,
    val classification: ScreenClassification,
    val confidence: Float,
    val reason: String,
    val matchedSignals: List<String>,
    val timestampMs: Long,
    val detectorVersion: String = "6.0.0",
    val detectedCategory: ContentCategory? = null,
    val classificationDurationMs: Long = 0L
)
