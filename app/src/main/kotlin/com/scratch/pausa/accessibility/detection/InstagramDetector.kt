package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ScreenClassification
import javax.inject.Inject

/**
 * Layer 2 destination-level detector for Instagram (v6.7).
 * Catches Reels via Reels tab AND alternative entry paths (DMs, profile grids, search,
 * suggested posts, shared/deep links) without treating Home Feed or ordinary posts as Reels.
 */
class InstagramDetector @Inject constructor() : FeedDetector {
    override val supportedPackages: Set<String> = setOf("com.instagram.android")
    override val detectorVersion: String = "7.2.1-ig"
    override val confidenceThreshold: Float = 0.70f
    override val capability: DetectionCapability = DetectionCapability.DETECTION_NOT_VERIFIED

    override fun detect(snapshot: FeedNodeSnapshot): DetectionResult {
        if (snapshot.packageName !in supportedPackages || snapshot.totalNodesInspected == 0) {
            return unknown(snapshot, "No Instagram snapshot data")
        }

        val hasLiveReelsId = hasLiveReelsViewId(snapshot)
        val hasReelsWindowClass = hasReelsWindowClass(snapshot)
        val homeTabSelected = snapshot.hasSelectedTabIdContaining("feed_tab") ||
            snapshot.hasSelectedChromeLabel("home")
        val reelsTabSelected = snapshot.hasSelectedTabIdContaining("clips_tab") ||
            snapshot.hasSelectedChromeLabel("reels", "reel")
        val hasScroll = snapshot.hasTallScrollableSurface() || snapshot.hasVerticalScrollableContainer

        // 1. Live dedicated Clips viewer view-ID always wins (even over lingering background tab)
        if (hasLiveReelsId) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.90f,
                ContentCategory.REELS,
                "Reels",
                listOf("id:clips_viewer_live")
            )
        }

        // 2. Conflict guard: never block if both tabs claim selected
        if (homeTabSelected && reelsTabSelected) {
            return unknown(snapshot, "Conflicting Home and Reels tab selection")
        }

        // 3. Explicit Reels tab -> strictly Reels
        if (reelsTabSelected && !homeTabSelected) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.85f,
                ContentCategory.REELS,
                "Reels",
                listOf("tab:reels_selected")
            )
        }

        // 4. Explicit Home tab -> strictly Feed (ignores stale windowClassName & in-feed Reel posts)
        if (homeTabSelected && !reelsTabSelected && hasScroll) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_FEED,
                0.85f,
                ContentCategory.FEED,
                "Feed",
                listOf("tab:home_selected", "layout:scroll")
            )
        }

        // 5. Non-target screens (Messages, Profile, Search/Explore)
        val nonTargetReason = detectNonTarget(snapshot)
        if (nonTargetReason != null) {
            return nonTarget(snapshot, nonTargetReason.first, nonTargetReason.second)
        }

        // 6. Feed container without conflicting Reels signals
        val hasFeedContainer = snapshot.hasViewIdContaining("feed_recycler_view") ||
            snapshot.hasViewIdContaining("main_feed_listview") ||
            snapshot.hasViewIdContaining("sticky_header_list")
        if (hasFeedContainer && hasScroll) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_FEED,
                0.78f,
                ContentCategory.FEED,
                "Feed",
                listOf("id:feed_container", "layout:scroll")
            )
        }

        // 7. Standalone modal Reels player (only when NO primary tab is selected)
        val noPrimaryTabSelected = !snapshot.hasAnyPrimaryTabSelected()
        if (noPrimaryTabSelected && hasReelsWindowClass) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.85f,
                ContentCategory.REELS,
                "Reels",
                listOf("activity:clips")
            )
        }
        if (noPrimaryTabSelected &&
            !snapshot.hasEditableInput &&
            !snapshot.hasHorizontalSeekBar &&
            snapshot.hasTallScrollableSurface(minRatio = 0.72f) &&
            snapshot.hasPlayerActionRail() &&
            snapshot.hasShortFormExclusiveChrome()
        ) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.80f,
                ContentCategory.REELS,
                "Reels",
                listOf("dest:standalone_modal_reels")
            )
        }

        return unknown(snapshot, "Insufficient Instagram signals")
    }

    private fun hasLiveReelsViewId(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasViewIdContaining("clips_viewer_view_pager") ||
            snapshot.hasViewIdContaining("clips_video_container") ||
            snapshot.hasViewIdContaining("clips_viewer_container") ||
            snapshot.hasViewIdContaining("clips_swipe_refresh_container")

    private fun hasReelsWindowClass(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasWindowClassContaining("ClipsViewer") ||
            snapshot.hasWindowClassContaining("ClipsActivity") ||
            snapshot.hasWindowClassContaining("ReelClips")

    private fun detectNonTarget(snapshot: FeedNodeSnapshot): Pair<String, String>? {
        if (snapshot.hasViewIdContaining("direct_thread") ||
            snapshot.hasViewIdContaining("row_inbox") ||
            snapshot.hasViewIdContaining("message_composer") ||
            snapshot.hasWindowClassContaining("DirectThread") ||
            (snapshot.hasEditableInput && snapshot.hasAnyChromeLabel("direct", "messages", "message"))
        ) {
            return "direct_message" to "Instagram Messages"
        }
        if (snapshot.hasViewIdContaining("profile_header") ||
            snapshot.hasViewIdContaining("profile_bio") ||
            snapshot.hasSelectedTabIdContaining("profile_tab") ||
            snapshot.hasSelectedChromeLabel("profile")
        ) {
            return "profile" to "Instagram Profile"
        }
        if (snapshot.hasSelectedTabIdContaining("search_tab") ||
            snapshot.hasSelectedChromeLabel("search", "explore") ||
            snapshot.hasViewIdContaining("explore_grid") ||
            (snapshot.hasEditableInput && snapshot.hasChromeLabel("search"))
        ) {
            return "search_explore" to "Instagram Search/Explore"
        }
        return null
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
