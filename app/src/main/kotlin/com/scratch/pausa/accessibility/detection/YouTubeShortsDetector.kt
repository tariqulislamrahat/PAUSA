package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ScreenClassification
import javax.inject.Inject

/**
 * Layer 2 destination-level detector for YouTube (v6.7).
 * Catches Shorts via Shorts tab AND alternative entry paths (Home Shorts shelf, search,
 * recommendations, channel grids, shared/deep links) while keeping ordinary horizontal
 * video playback 100% open.
 */
class YouTubeShortsDetector @Inject constructor() : FeedDetector {
    override val supportedPackages: Set<String> = setOf("com.google.android.youtube")
    override val detectorVersion: String = "7.2.1-yt"
    override val confidenceThreshold: Float = 0.70f
    override val capability: DetectionCapability = DetectionCapability.DETECTION_NOT_VERIFIED

    override fun detect(snapshot: FeedNodeSnapshot): DetectionResult {
        if (snapshot.packageName !in supportedPackages || snapshot.totalNodesInspected == 0) {
            return unknown(snapshot, "No YouTube snapshot data")
        }

        val hasLiveShortsId = hasLiveShortsViewId(snapshot)
        val hasShortsWindowClass = hasShortsWindowClass(snapshot)
        val shortsTabSelected = snapshot.hasSelectedChromeLabel("shorts", "short")
        val homeTabSelected = snapshot.hasSelectedChromeLabel("home")
        val hasScroll = snapshot.hasTallScrollableSurface() || snapshot.hasVerticalScrollableContainer

        // 1. Live dedicated Shorts player view-ID always wins
        if (hasLiveShortsId) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.90f,
                ContentCategory.REELS,
                "Shorts",
                listOf("id:shorts_container_live")
            )
        }

        // 2. Conflict guard
        if (homeTabSelected && shortsTabSelected) {
            return unknown(snapshot, "Conflicting YouTube Home and Shorts tab selection")
        }

        // 3. Explicit active Shorts tab -> strictly Shorts
        if (shortsTabSelected && !homeTabSelected) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.85f,
                ContentCategory.REELS,
                "Shorts",
                listOf("tab:shorts_selected")
            )
        }

        // 4. Standard horizontal video / search / non-feed tabs (ignores stale windowClassName)
        if (isStandardVideoWatch(snapshot)) {
            return nonTarget(snapshot, "standard_watch_player", "YouTube video playback")
        }
        if (snapshot.hasEditableInput && snapshot.hasChromeLabel("search")) {
            return nonTarget(snapshot, "search_typing", "YouTube search")
        }
        if (snapshot.hasSelectedChromeLabel("subscriptions", "library", "you")) {
            return nonTarget(snapshot, "non_feed_tab", "YouTube non-feed tab")
        }

        // 5. Explicit active Home tab -> strictly Feed (ignores Shorts shelves on Home Feed)
        if (homeTabSelected && !shortsTabSelected && hasScroll) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_FEED,
                0.85f,
                ContentCategory.FEED,
                "Feed",
                listOf("tab:home_selected", "layout:scroll")
            )
        }

        // 6. Standalone modal Shorts player (only when NO primary tab is selected)
        val noPrimaryTabSelected = !snapshot.hasAnyPrimaryTabSelected()
        if (noPrimaryTabSelected && hasShortsWindowClass) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.85f,
                ContentCategory.REELS,
                "Shorts",
                listOf("activity:shorts")
            )
        }
        if (noPrimaryTabSelected &&
            !snapshot.hasEditableInput &&
            snapshot.hasTallScrollableSurface(minRatio = 0.72f) &&
            snapshot.hasPlayerActionRail() &&
            snapshot.hasAnyChromeLabel("shorts", "short", "remix", "original sound")
        ) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.80f,
                ContentCategory.REELS,
                "Shorts",
                listOf("dest:standalone_modal_shorts")
            )
        }

        return unknown(snapshot, "Insufficient YouTube signals")
    }

    private fun hasLiveShortsViewId(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasViewIdContaining("reel_watch_fragment") ||
            snapshot.hasViewIdContaining("reel_player_page_container") ||
            snapshot.hasViewIdContaining("shorts_player_page_container") ||
            snapshot.hasViewIdContaining("reel_recycler") ||
            snapshot.hasViewIdContaining("reel_watch_player")

    private fun hasShortsWindowClass(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasWindowClassContaining("ReelWatch") ||
            snapshot.hasWindowClassContaining("Shorts")

    private fun isStandardVideoWatch(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasViewIdContaining("watch_while_time_bar") ||
            snapshot.hasViewIdContaining("video_info_container") ||
            snapshot.hasViewIdContaining("watch_player") ||
            snapshot.hasHorizontalSeekBar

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
