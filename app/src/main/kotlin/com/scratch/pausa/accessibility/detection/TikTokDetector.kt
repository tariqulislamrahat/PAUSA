package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ScreenClassification
import javax.inject.Inject

/**
 * Strictly separated Normal-mode detector for TikTok (v6.0).
 *
 * Root-cause fix vs v5.0:
 * - TikTok displays both "Following" and "For You" labels at the top simultaneously.
 *   We now require explicit tab selection (`selectedChromeLabels`) and never fall back
 *   to guessing "For You" merely because both labels exist on screen.
 */
class TikTokDetector @Inject constructor() : FeedDetector {
    override val supportedPackages: Set<String> = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )
    override val detectorVersion: String = "6.0.0-tt"
    override val confidenceThreshold: Float = 0.70f
    override val capability: DetectionCapability = DetectionCapability.DETECTION_NOT_VERIFIED

    override fun detect(snapshot: FeedNodeSnapshot): DetectionResult {
        if (snapshot.packageName !in supportedPackages || snapshot.totalNodesInspected == 0) {
            return unknown(snapshot, "No TikTok snapshot data")
        }
        if (isNonTargetScreen(snapshot)) {
            return nonTarget(snapshot, "non_feed_screen", "TikTok inbox, search, or profile")
        }

        val hasTallSurface = snapshot.hasTallScrollableSurface() ||
            snapshot.hasClassContaining("ViewPager")
        val followingSelected = snapshot.hasSelectedChromeLabel("following")
        val forYouSelected = snapshot.hasSelectedChromeLabel("for you")

        if (followingSelected && forYouSelected) {
            return unknown(snapshot, "Conflicting Following and For You tab selection")
        }
        if (followingSelected && hasTallSurface) {
            return targeted(
                snapshot, ScreenClassification.CONFIDENT_FEED, 0.85f, ContentCategory.FEED, "Feed",
                listOf("tab:following_selected", "layout:tall")
            )
        }
        if (forYouSelected && hasTallSurface) {
            return targeted(
                snapshot, ScreenClassification.CONFIDENT_REELS, 0.85f, ContentCategory.REELS, "For You",
                listOf("tab:for_you_selected", "layout:tall")
            )
        }

        return unknown(snapshot, "No confident selected TikTok tab")
    }

    private fun isNonTargetScreen(snapshot: FeedNodeSnapshot): Boolean {
        if (snapshot.hasEditableInput &&
            snapshot.hasAnyChromeLabel("search", "message", "messages", "inbox")
        ) return true
        if (snapshot.hasSelectedChromeLabel("profile", "inbox", "shop", "friends")) return true
        val windowLower = snapshot.windowClassName.lowercase()
        return windowLower.contains("chat") ||
            windowLower.contains("message") ||
            windowLower.contains("search") ||
            windowLower.contains("profile")
    }

    private fun targeted(
        snapshot: FeedNodeSnapshot,
        classification: ScreenClassification,
        rawScore: Float,
        category: ContentCategory,
        reason: String,
        signals: List<String>
    ) = DetectionResult(
        packageName = snapshot.packageName,
        classification = classification,
        confidence = rawScore.coerceIn(0f, 1f),
        reason = reason,
        matchedSignals = signals,
        timestampMs = snapshot.timestampMs,
        detectorVersion = detectorVersion,
        detectedCategory = category
    )

    private fun nonTarget(snapshot: FeedNodeSnapshot, signal: String, reason: String) = DetectionResult(
        packageName = snapshot.packageName,
        classification = ScreenClassification.NON_TARGET,
        confidence = 0.90f,
        reason = reason,
        matchedSignals = listOf(signal),
        timestampMs = snapshot.timestampMs,
        detectorVersion = detectorVersion
    )

    private fun unknown(snapshot: FeedNodeSnapshot, reason: String, signals: List<String> = emptyList()) =
        DetectionResult(
            packageName = snapshot.packageName,
            classification = ScreenClassification.UNKNOWN,
            confidence = 0f,
            reason = reason,
            matchedSignals = signals,
            timestampMs = snapshot.timestampMs,
            detectorVersion = detectorVersion
        )
}
