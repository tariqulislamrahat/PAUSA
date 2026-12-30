package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.DetectionCapability
import com.scratch.pausa.domain.model.DetectionResult
import com.scratch.pausa.domain.model.ScreenClassification
import javax.inject.Inject

/**
 * Conservative, strictly separated Feed / Reels detector for Facebook (v7.2.3).
 *
 * Root-cause fix for Facebook blocking Home Feed when only Reels is enabled:
 * - Never classifies Facebook as Reels using signals that also exist on ordinary Home Feed
 *   (outer ViewPager, Like/Comment/Share, Follow, Mute/Unmute, Original audio on preview cards,
 *   or an unselected "Reels" tab/tray label).
 * - Matches only viewer-level resource IDs (e.g. `fb_shorts_viewer`, NOT bare `fb_shorts` which
 *   can match in-feed Reels carousels/trays).
 * - Requires zero main-tab-bar chrome before using any modal standalone Reels heuristic.
 * - When uncertain on Facebook, returns UNKNOWN so Home Feed is never falsely blocked as Reels.
 */
class FacebookDetector @Inject constructor() : FeedDetector {
    override val supportedPackages: Set<String> = setOf("com.facebook.katana")
    override val detectorVersion: String = "7.2.6-fb"
    override val confidenceThreshold: Float = 0.70f
    override val capability: DetectionCapability = DetectionCapability.DETECTION_NOT_VERIFIED

    override fun detect(snapshot: FeedNodeSnapshot): DetectionResult {
        if (snapshot.packageName !in supportedPackages || snapshot.totalNodesInspected == 0) {
            return unknown(snapshot, "No Facebook snapshot data")
        }

        val hasLiveReelsId = hasLiveReelsViewerId(snapshot)
        val hasReelsWindowClass = hasReelsWindowClass(snapshot)
        val homeSelected = snapshot.hasSelectedChromeLabel("home", "feed", "news feed")
        val reelsSelected = snapshot.hasSelectedChromeLabel("reels", "reel")
        val nonFeedTabSelected = snapshot.hasSelectedChromeLabel(
            "profile", "menu", "notifications", "marketplace", "friends"
        )
        val hasFeedChrome = snapshot.hasFacebookFeedChrome()
        val hasMainTabBar = snapshot.hasFacebookMainTabBarChrome()
        val hasScroll = snapshot.hasTallScrollableSurface() || snapshot.hasVerticalScrollableContainer

        // 1. Conflict guard: never guess when both Home and Reels claim selected
        if (homeSelected && reelsSelected) {
            return unknown(snapshot, "Conflicting Facebook Home and Reels tabs")
        }

        // 2. Active composer / search / DM typing -> never block
        if (snapshot.hasEditableInput &&
            snapshot.hasAnyChromeLabel("search", "message", "messages", "comment")
        ) {
            return nonTarget(snapshot, "input_active", "Facebook search, chat, or composer")
        }

        // 3. Explicit active Reels tab -> strictly Reels
        if (reelsSelected && !homeSelected && !hasFeedChrome) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.88f,
                ContentCategory.REELS,
                "Reels",
                listOf("tab:reels_selected")
            )
        }

        // 4. Live full-screen Reels viewer resource ID (strictly viewer-level, never tray/card IDs,
        //    and never when Feed-only composer/story chrome is visible)
        if (hasLiveReelsId && !hasFeedChrome) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.90f,
                ContentCategory.REELS,
                "Reels",
                listOf("id:fb_reels_viewer_live")
            )
        }

        // 5. Explicit active Home/Feed tab -> strictly Feed (never Reels!)
        if (homeSelected && !reelsSelected && hasScroll) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_FEED,
                0.88f,
                ContentCategory.FEED,
                "Feed",
                listOf("tab:home_selected", "layout:scroll")
            )
        }

        // 6. Home Feed when top tab bar scrolled off-screen (unambiguous Feed-only composer/story chrome)
        if (!reelsSelected && hasFeedChrome && hasScroll) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_FEED,
                0.84f,
                ContentCategory.FEED,
                "Feed",
                listOf("chrome:fb_feed", "layout:scroll")
            )
        }

        // 7. Explicit non-feed tabs (Profile, Menu, Notifications, Marketplace, Friends)
        if (nonFeedTabSelected && !hasLiveReelsId) {
            return nonTarget(snapshot, "non_feed_tab", "Facebook non-feed tab")
        }

        // 8. Standalone Facebook Reels viewer internal component (e.g. ImmersiveActivity opened
        //    from a Feed suggestion card where view IDs are obfuscated and main tab bar is absent)
        if (!hasMainTabBar &&
            !snapshot.hasAnyPrimaryTabSelected() &&
            !hasFeedChrome &&
            !snapshot.hasEditableInput &&
            snapshot.hasFacebookReelsInternalChrome()
        ) {
            return targeted(
                snapshot,
                ScreenClassification.CONFIDENT_REELS,
                0.90f,
                ContentCategory.REELS,
                "Reels",
                listOf("chrome:fb_reels_internal")
            )
        }

        // 9. Ordinary horizontal video (mid-screen SeekBar)
        if (snapshot.hasHorizontalSeekBar && !snapshot.hasShortFormExclusiveChrome()) {
            return nonTarget(snapshot, "standard_video", "Facebook horizontal video")
        }

        // 10. Standalone full-screen Reels viewer ONLY when the main app tab bar is ABSENT
        //     (impossible on Home Feed, even scrolled down with unselected Reels tab & preview cards)
        if (!hasMainTabBar && !snapshot.hasAnyPrimaryTabSelected() && !hasFeedChrome) {
            if (hasReelsWindowClass) {
                return targeted(
                    snapshot,
                    ScreenClassification.CONFIDENT_REELS,
                    0.85f,
                    ContentCategory.REELS,
                    "Reels",
                    listOf("activity:fb_reels_standalone")
                )
            }
            if (!snapshot.hasEditableInput &&
                !snapshot.hasHorizontalSeekBar &&
                snapshot.hasFullScreenReelControl &&
                (snapshot.hasPlayerActionRail() ||
                    snapshot.hasAnyChromeLabel(
                        FeedNodeSnapshot.VIEW_CREATOR_REELS_LABEL,
                        "open your library"
                    ) ||
                    hasStandaloneReelsChrome(snapshot))
            ) {
                return targeted(
                    snapshot,
                    ScreenClassification.CONFIDENT_REELS,
                    0.87f,
                    ContentCategory.REELS,
                    "Reels",
                    listOf("dest:fb_fullscreen_reel_player")
                )
            }
            if (!snapshot.hasEditableInput &&
                !snapshot.hasHorizontalSeekBar &&
                snapshot.hasTallScrollableSurface(minRatio = 0.78f) &&
                snapshot.hasPlayerActionRail() &&
                hasStandaloneReelsChrome(snapshot)
            ) {
                return targeted(
                    snapshot,
                    ScreenClassification.CONFIDENT_REELS,
                    0.82f,
                    ContentCategory.REELS,
                    "Reels",
                    listOf("dest:fb_standalone_reels")
                )
            }
        }

        return unknown(snapshot, "Insufficient Facebook signals")
    }

    /** Strictly viewer-level resource IDs (excludes tray/card/carousel IDs like fb_shorts_tray). */
    private fun hasLiveReelsViewerId(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasViewIdContaining("fb_shorts_viewer") ||
            snapshot.hasViewIdContaining("reels_viewer") ||
            snapshot.hasViewIdContaining("unified_reels_viewer") ||
            snapshot.hasViewIdContaining("shorts_viewer") ||
            snapshot.hasViewIdContaining("shorts_player_container") ||
            snapshot.hasViewIdContaining("video_shorts_viewer")

    /** Strictly Reels-viewer-only chrome (never bare "reels", "follow", "mute", or "original audio"). */
    private fun hasStandaloneReelsChrome(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasAnyChromeLabel(
            "create reel",
            "create a reel",
            "reels camera",
            "remix this reel",
            "remix this video",
            "use audio",
            "next reel",
            "save reel",
            "double tap to pause reel"
        )

    private fun hasReelsWindowClass(snapshot: FeedNodeSnapshot): Boolean =
        snapshot.hasWindowClassContaining("FbShorts") ||
            snapshot.hasWindowClassContaining("ReelsViewer") ||
            snapshot.hasWindowClassContaining("ReelsFragment") ||
            snapshot.hasWindowClassContaining("ShortsViewer") ||
            snapshot.hasWindowClassContaining("UnifiedReels") ||
            snapshot.hasWindowClassContaining("FbReels")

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
