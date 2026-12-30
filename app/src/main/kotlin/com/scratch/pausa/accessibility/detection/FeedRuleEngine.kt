package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ScreenClassification
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates modular platform detectors with strict Feed / Reels separation.
 * Only CONFIDENT_FEED and CONFIDENT_REELS may trigger blocking in Normal Mode.
 */
@Singleton
class FeedRuleEngine @Inject constructor(
    instagramDetector: InstagramDetector,
    facebookDetector: FacebookDetector,
    youTubeShortsDetector: YouTubeShortsDetector,
    tikTokDetector: TikTokDetector
) {
    private val detectors: List<FeedDetector> = listOf(
        instagramDetector,
        facebookDetector,
        youTubeShortsDetector,
        tikTokDetector
    )

    private val detectorByPackage: Map<String, FeedDetector> = buildMap {
        detectors.forEach { detector ->
            detector.supportedPackages.forEach { pkg -> put(pkg, detector) }
        }
    }

    fun evaluate(snapshot: FeedNodeSnapshot): DetectionResult {
        val startNs = System.nanoTime()
        val detector = detectorByPackage[snapshot.packageName]
            ?: return DetectionResult(
                packageName = snapshot.packageName,
                classification = ScreenClassification.UNKNOWN,
                confidence = 0f,
                reason = "No detector registered for package",
                matchedSignals = emptyList(),
                timestampMs = snapshot.timestampMs,
                detectorVersion = "none"
            )
        val raw = detector.detect(snapshot)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
        return raw.copy(classificationDurationMs = elapsedMs)
    }

    fun shouldBlock(result: DetectionResult, appConfig: AppBlockConfig): Boolean {
        val threshold = detectorByPackage[result.packageName]?.confidenceThreshold ?: 0.70f
        if (result.confidence < threshold) return false
        return when (result.classification) {
            ScreenClassification.CONFIDENT_FEED ->
                result.detectedCategory == ContentCategory.FEED && appConfig.blockFeed
            ScreenClassification.CONFIDENT_REELS ->
                result.detectedCategory == ContentCategory.REELS && appConfig.blockReels
            ScreenClassification.NON_TARGET,
            ScreenClassification.UNKNOWN -> false
        }
    }

    fun supportedPackages(): Set<String> = detectorByPackage.keys
}
