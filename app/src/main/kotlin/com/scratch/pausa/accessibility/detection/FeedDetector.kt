package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.DetectionResult

/**
 * Modular contract for platform-specific endless-feed detectors.
 * Implementations must operate purely on [FeedNodeSnapshot] without retaining user content.
 */
interface FeedDetector {
    val supportedPackages: Set<String>
    val detectorVersion: String
    val confidenceThreshold: Float
    val capability: DetectionCapability

    fun detect(snapshot: FeedNodeSnapshot): DetectionResult
}
