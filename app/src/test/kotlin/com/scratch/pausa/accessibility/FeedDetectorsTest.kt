package com.scratch.pausa.accessibility

import com.scratch.pausa.accessibility.detection.FacebookDetector
import com.scratch.pausa.accessibility.detection.FeedNodeSnapshot
import com.scratch.pausa.accessibility.detection.FeedRuleEngine
import com.scratch.pausa.accessibility.detection.InstagramDetector
import com.scratch.pausa.accessibility.detection.TikTokDetector
import com.scratch.pausa.accessibility.detection.YouTubeShortsDetector
import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.AppCategoryLabels
import com.scratch.pausa.domain.model.ContentCategory
import com.scratch.pausa.domain.model.ScreenClassification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying v7.3 Feed (full-app + auto Reels) / Reels-only separation,
 * elimination of unselected-tab cross-category false positives, conflict guards, and
 * legacy FEED_ONLY normalization.
 */
class FeedDetectorsTest {

    private val instagram = InstagramDetector()
    private val facebook = FacebookDetector()
    private val youtube = YouTubeShortsDetector()
    private val tiktok = TikTokDetector()
    private val engine = FeedRuleEngine(instagram, facebook, youtube, tiktok)

    @Test
    fun allowlistedLabelExtraction_matchesChromeAndDiscardsPrivateUserContent() {
        assertEquals("reels", FeedNodeSnapshot.extractAllowlistedLabel("Reels"))
        assertEquals("reels", FeedNodeSnapshot.extractAllowlistedLabel("Tab 4 of 5, Reels"))
        assertEquals("like", FeedNodeSnapshot.extractAllowlistedLabel("Like, 14.2K"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("Hey, meet me at 6pm for coffee"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("my_secret_password_123"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("@private_username"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("This is a long caption talking about reels and shorts all day"))
    }

    @Test
    fun appBlockConfig_autoSelectsReelsWithFeed_normalizesLegacyFeedOnly_andRoundTrips() {
        assertEquals(3, AppBlockConfig.entries.size)
        // Selecting Feed always selects Reels and enables whole-app blocking
        assertEquals(AppBlockConfig.BOTH, AppBlockConfig.fromToggles(true, false))
        assertEquals(AppBlockConfig.BOTH, AppBlockConfig.fromToggles(true, true))
        assertEquals(AppBlockConfig.REELS_ONLY, AppBlockConfig.fromToggles(false, true))
        assertEquals(AppBlockConfig.NONE, AppBlockConfig.fromToggles(false, false))
        assertTrue(AppBlockConfig.BOTH.blocksWholeApp)
        assertTrue(AppBlockConfig.BOTH.blockReels)
        assertFalse(AppBlockConfig.REELS_ONLY.blocksWholeApp)
        assertFalse(AppBlockConfig.NONE.blocksWholeApp)
        assertEquals(AppBlockConfig.BOTH, AppBlockConfig.fromStorage("FEED_ONLY"))

        val original = mapOf(
            "instagram" to AppBlockConfig.BOTH,
            "facebook" to AppBlockConfig.BOTH,
            "youtube" to AppBlockConfig.REELS_ONLY,
            "tiktok" to AppBlockConfig.NONE
        )
        val decoded = AppCategoryLabels.decodeConfigMap(AppCategoryLabels.encodeConfigMap(original))
        assertEquals(original, decoded)
        assertEquals(
            AppBlockConfig.BOTH,
            AppCategoryLabels.decodeConfigMap(setOf("instagram:FEED_ONLY"))["instagram"]
        )
    }

    @Test
    fun instagram_feedWithUnselectedReelsTabAndPostActions_isStrictlyFeed() {
        // Real-world regression: Instagram Home Feed always shows unselected "Reels" tab + Like/Comment/Send
        val homeFeedWithReelsTab = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            viewIds = setOf("com.instagram.android:id/feed_recycler_view"),
            selectedTabIds = setOf("com.instagram.android:id/feed_tab"),
            chromeLabels = setOf("home", "reels", "like", "comment", "send", "share"),
            selectedChromeLabels = setOf("home"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.85f,
            totalNodesInspected = 72,
            timestampMs = 1_000L
        )
        val result = engine.evaluate(homeFeedWithReelsTab)
        assertEquals(ScreenClassification.CONFIDENT_FEED, result.classification)
        assertEquals(ContentCategory.FEED, result.detectedCategory)
        assertTrue(engine.shouldBlock(result, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(result, AppBlockConfig.REELS_ONLY))
        assertFalse(engine.shouldBlock(result, AppBlockConfig.NONE))
    }

    @Test
    fun instagram_reelsViewerAndNonTargetScreens_areStrictlySeparated() {
        val reels = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            viewIds = setOf(
                "com.instagram.android:id/clips_viewer_view_pager",
                "com.instagram.android:id/clips_action_bar"
            ),
            selectedTabIds = setOf("com.instagram.android:id/clips_tab"),
            chromeLabels = setOf("home", "reels", "like", "comment", "send"),
            selectedChromeLabels = setOf("reels"),
            hasFullScreenPager = true,
            totalNodesInspected = 42,
            timestampMs = 1_100L
        )
        val reelsResult = engine.evaluate(reels)
        assertEquals(ScreenClassification.CONFIDENT_REELS, reelsResult.classification)
        assertEquals(ContentCategory.REELS, reelsResult.detectedCategory)
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(reelsResult, AppBlockConfig.NONE))

        val dm = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            viewIds = setOf("com.instagram.android:id/direct_thread_recycler_view"),
            chromeLabels = setOf("direct", "message"),
            hasEditableInput = true,
            totalNodesInspected = 28,
            timestampMs = 1_200L
        )
        val dmResult = engine.evaluate(dm)
        assertEquals(ScreenClassification.NON_TARGET, dmResult.classification)
        assertFalse(engine.shouldBlock(dmResult, AppBlockConfig.BOTH))

        val profile = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            viewIds = setOf("com.instagram.android:id/profile_header_container"),
            selectedTabIds = setOf("com.instagram.android:id/profile_tab"),
            selectedChromeLabels = setOf("profile"),
            totalNodesInspected = 35,
            timestampMs = 1_300L
        )
        val profileResult = engine.evaluate(profile)
        assertEquals(ScreenClassification.NON_TARGET, profileResult.classification)
        assertFalse(engine.shouldBlock(profileResult, AppBlockConfig.BOTH))

        // Conflicting tabs return UNKNOWN and never block
        val conflict = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            selectedTabIds = setOf("com.instagram.android:id/feed_tab", "com.instagram.android:id/clips_tab"),
            selectedChromeLabels = setOf("home", "reels"),
            hasVerticalScrollableContainer = true,
            totalNodesInspected = 40,
            timestampMs = 1_400L
        )
        assertEquals(ScreenClassification.UNKNOWN, engine.evaluate(conflict).classification)
        assertFalse(engine.shouldBlock(engine.evaluate(conflict), AppBlockConfig.BOTH))
    }

    @Test
    fun facebook_unselectedReelsLabelOnFeed_neverTriggersReelsBlock() {
        val feedWithReelsTab = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("home", "reels", "like", "comment", "share"),
            selectedChromeLabels = setOf("home"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.88f,
            totalNodesInspected = 95,
            timestampMs = 2_000L
        )
        val feedResult = engine.evaluate(feedWithReelsTab)
        assertEquals(ScreenClassification.CONFIDENT_FEED, feedResult.classification)
        assertEquals(ContentCategory.FEED, feedResult.detectedCategory)
        assertTrue(engine.shouldBlock(feedResult, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(feedResult, AppBlockConfig.REELS_ONLY))
        assertFalse(engine.shouldBlock(feedResult, AppBlockConfig.NONE))

        val reels = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("home", "reels", "like", "comment", "share"),
            selectedChromeLabels = setOf("reels"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.90f,
            totalNodesInspected = 110,
            timestampMs = 2_100L
        )
        val reelsResult = engine.evaluate(reels)
        assertEquals(ScreenClassification.CONFIDENT_REELS, reelsResult.classification)
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.BOTH))
    }

    @Test
    fun youtube_unselectedShortsTabOnFeed_neverTriggersShortsBlock() {
        val homeFeedWithShortsTab = FeedNodeSnapshot(
            packageName = "com.google.android.youtube",
            chromeLabels = setOf("home", "shorts", "like", "comment", "share"),
            selectedChromeLabels = setOf("home"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.85f,
            totalNodesInspected = 75,
            timestampMs = 3_000L
        )
        val feedResult = engine.evaluate(homeFeedWithShortsTab)
        assertEquals(ScreenClassification.CONFIDENT_FEED, feedResult.classification)
        assertTrue(engine.shouldBlock(feedResult, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(feedResult, AppBlockConfig.REELS_ONLY))

        val shorts = FeedNodeSnapshot(
            packageName = "com.google.android.youtube",
            viewIds = setOf("com.google.android.youtube:id/reel_player_page_container"),
            chromeLabels = setOf("shorts", "like", "comment", "share"),
            selectedChromeLabels = setOf("shorts"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.88f,
            totalNodesInspected = 90,
            timestampMs = 3_100L
        )
        val shortsResult = engine.evaluate(shorts)
        assertEquals(ScreenClassification.CONFIDENT_REELS, shortsResult.classification)
        assertTrue(engine.shouldBlock(shortsResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(shortsResult, AppBlockConfig.BOTH))

        val normalVideo = FeedNodeSnapshot(
            packageName = "com.google.android.youtube",
            viewIds = setOf(
                "com.google.android.youtube:id/watch_while_time_bar",
                "com.google.android.youtube:id/video_info_container"
            ),
            chromeLabels = setOf("like", "share", "subscribe"),
            totalNodesInspected = 50,
            timestampMs = 3_200L
        )
        assertEquals(ScreenClassification.NON_TARGET, engine.evaluate(normalVideo).classification)
        assertFalse(engine.shouldBlock(engine.evaluate(normalVideo), AppBlockConfig.BOTH))
    }

    @Test
    fun tiktok_requiresExplicitTabSelection_andSeparatesFollowingFromForYou() {
        // Regression: both "For You" and "Following" labels visible without selection must return UNKNOWN
        val ambiguous = FeedNodeSnapshot(
            packageName = "com.zhiliaoapp.musically",
            nodeClassNames = setOf("androidx.viewpager.widget.ViewPager"),
            chromeLabels = setOf("for you", "following", "like", "comment", "share"),
            selectedChromeLabels = emptySet(),
            hasFullScreenPager = true,
            maxScrollableHeightRatio = 0.95f,
            totalNodesInspected = 88,
            timestampMs = 4_000L
        )
        assertEquals(ScreenClassification.UNKNOWN, engine.evaluate(ambiguous).classification)
        assertFalse(engine.shouldBlock(engine.evaluate(ambiguous), AppBlockConfig.BOTH))

        val forYou = ambiguous.copy(selectedChromeLabels = setOf("for you"))
        val forYouResult = engine.evaluate(forYou)
        assertEquals(ScreenClassification.CONFIDENT_REELS, forYouResult.classification)
        assertTrue(engine.shouldBlock(forYouResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(forYouResult, AppBlockConfig.BOTH))

        val following = ambiguous.copy(selectedChromeLabels = setOf("following"))
        val followingResult = engine.evaluate(following)
        assertEquals(ScreenClassification.CONFIDENT_FEED, followingResult.classification)
        assertTrue(engine.shouldBlock(followingResult, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(followingResult, AppBlockConfig.REELS_ONLY))
    }

    @Test
    fun unknownPackage_isNeverBlocked() {
        val result = engine.evaluate(
            FeedNodeSnapshot(
                packageName = "com.android.settings",
                totalNodesInspected = 30,
                timestampMs = 5_000L
            )
        )
        assertEquals(ScreenClassification.UNKNOWN, result.classification)
        assertFalse(engine.shouldBlock(result, AppBlockConfig.BOTH))
    }

    @Test
    fun facebook_modalReelsFromVideoOrDeepLink_isDetected_ordinaryVideoAllowed() {
        // Standalone modal Reels viewer (NO main tab bar, explicit Reels-only chrome)
        val modalReels = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("like", "comment", "share", "remix this reel", "use audio"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.90f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 110,
            timestampMs = 6_000L
        )
        val reelsResult = engine.evaluate(modalReels)
        assertEquals(ScreenClassification.CONFIDENT_REELS, reelsResult.classification)
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.BOTH))

        // Ordinary horizontal video (has horizontal SeekBar, no short-form remix/original-audio chrome)
        val ordinaryVideo = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("like", "comment", "share"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.80f,
            hasHorizontalSeekBar = true,
            totalNodesInspected = 75,
            timestampMs = 6_100L
        )
        assertEquals(ScreenClassification.NON_TARGET, engine.evaluate(ordinaryVideo).classification)
        assertFalse(engine.shouldBlock(engine.evaluate(ordinaryVideo), AppBlockConfig.REELS_ONLY))
    }

    @Test
    fun instagramAndYoutube_modalDeepLinks_areDetectedWithoutTabSelection() {
        val igDeepLinkReels = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            viewIds = setOf("com.instagram.android:id/clips_viewer_view_pager"),
            chromeLabels = setOf("like", "comment", "send"),
            selectedTabIds = setOf("com.instagram.android:id/profile_tab"),
            selectedChromeLabels = setOf("profile"),
            hasFullScreenPager = true,
            maxScrollableHeightRatio = 0.94f,
            totalNodesInspected = 64,
            timestampMs = 7_000L
        )
        assertEquals(ScreenClassification.CONFIDENT_REELS, engine.evaluate(igDeepLinkReels).classification)
        assertTrue(engine.shouldBlock(engine.evaluate(igDeepLinkReels), AppBlockConfig.REELS_ONLY))

        val ytModalShorts = FeedNodeSnapshot(
            packageName = "com.google.android.youtube",
            chromeLabels = setOf("shorts", "like", "comment", "share", "remix"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.92f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 82,
            timestampMs = 7_100L
        )
        assertEquals(ScreenClassification.CONFIDENT_REELS, engine.evaluate(ytModalShorts).classification)
        assertTrue(engine.shouldBlock(engine.evaluate(ytModalShorts), AppBlockConfig.REELS_ONLY))
    }

    @Test
    fun facebook_homeFeedWithReelPreviewCard_staysStrictlyFeed_andStaleActivityIsIgnored() {
        // Real-world confusion regression: Home Feed displaying a tall Reel preview card with
        // "Original audio", "Remix", and "Reels" labels — PLUS a stale FbShortsViewerActivity name!
        val homeWithReelCard = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            windowClassName = "com.facebook.fbshorts.FbShortsViewerActivity",
            chromeLabels = setOf("home", "reels", "like", "comment", "share", "remix", "original audio"),
            selectedChromeLabels = setOf("home"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.92f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 135,
            timestampMs = 8_000L
        )
        val result = engine.evaluate(homeWithReelCard)
        assertEquals(ScreenClassification.CONFIDENT_FEED, result.classification)
        assertEquals(ContentCategory.FEED, result.detectedCategory)
        assertTrue(engine.shouldBlock(result, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(result, AppBlockConfig.REELS_ONLY))
        assertFalse(engine.shouldBlock(result, AppBlockConfig.NONE))

        // Live fb_shorts viewer view-ID overrides background tab cleanly
        val liveModalReels = homeWithReelCard.copy(
            viewIds = setOf("com.facebook.katana:id/fb_shorts_viewer_container")
        )
        val liveResult = engine.evaluate(liveModalReels)
        assertEquals(ScreenClassification.CONFIDENT_REELS, liveResult.classification)
        assertTrue(engine.shouldBlock(liveResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(liveResult, AppBlockConfig.BOTH))
    }

    @Test
    fun facebook_ambiguousCardWithoutTabOrFullRail_isUnknown_neverFalseBlocksFeed() {
        assertEquals(
            "original audio",
            FeedNodeSnapshot.extractAllowlistedLabel("Studio Creator · Original audio")
        )
        assertEquals(
            "next reel",
            FeedNodeSnapshot.extractAllowlistedLabel("Swipe up for next reel")
        )
        // Strict label extraction rejects captions that previously caused false chrome matches
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("Home tour"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("Short haircut"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("Like my photo"))
        assertEquals("reels", FeedNodeSnapshot.extractAllowlistedLabel("Reels, 2 new, tab 2 of 6, not selected"))
        assertTrue(FeedNodeSnapshot.hasExplicitSelectedText("Reels, tab 2 of 6, selected"))
        assertFalse(FeedNodeSnapshot.hasExplicitSelectedText("Reels, tab 2 of 6, not selected"))
        assertFalse(FeedNodeSnapshot.hasExplicitSelectedText("Selected photos"))

        // Partial snippet ("original audio" + "follow" only, no tab, no live ID, no 3-button rail)
        // MUST return UNKNOWN rather than falsely blocking Home Feed as Reels
        val ambiguous = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("original audio", "follow"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.91f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 90,
            timestampMs = 9_000L
        )
        val result = engine.evaluate(ambiguous)
        assertEquals(ScreenClassification.UNKNOWN, result.classification)
        assertFalse(engine.shouldBlock(result, AppBlockConfig.BOTH))
    }

    @Test
    fun instagramAndYoutube_staleReelsWindowClass_neverBlocksHomeFeedOrNormalVideo() {
        val igHomeWithStaleClass = FeedNodeSnapshot(
            packageName = "com.instagram.android",
            windowClassName = "com.instagram.clips.ClipsViewerActivity",
            selectedTabIds = setOf("com.instagram.android:id/feed_tab"),
            chromeLabels = setOf("home", "reels", "like", "comment", "send", "original audio"),
            selectedChromeLabels = setOf("home"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.88f,
            totalNodesInspected = 90,
            timestampMs = 10_000L
        )
        val igResult = engine.evaluate(igHomeWithStaleClass)
        assertEquals(ScreenClassification.CONFIDENT_FEED, igResult.classification)
        assertFalse(engine.shouldBlock(igResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(igResult, AppBlockConfig.BOTH))

        val ytVideoWithStaleClass = FeedNodeSnapshot(
            packageName = "com.google.android.youtube",
            windowClassName = "com.google.android.apps.youtube.app.extensions.reel.watch.ReelWatchActivity",
            viewIds = setOf("com.google.android.youtube:id/watch_while_time_bar"),
            chromeLabels = setOf("like", "share", "subscribe"),
            hasHorizontalSeekBar = true,
            totalNodesInspected = 70,
            timestampMs = 10_100L
        )
        val ytResult = engine.evaluate(ytVideoWithStaleClass)
        assertEquals(ScreenClassification.NON_TARGET, ytResult.classification)
        assertFalse(engine.shouldBlock(ytResult, AppBlockConfig.BOTH))
    }

    @Test
    fun facebook_scrolledFeedWithUnselectedTabBarAndReelCard_neverTriggersReelsBlock() {
        // Exact v7.2.2 real-world failure mode: Facebook Home Feed scrolled past composer,
        // Home tab NOT reporting isSelected, outer ViewPager present, Feed post has Like/Comment/
        // Share/Follow/Mute/Original audio, AND Reels tray/tab label visible on screen.
        val realWorldFeed = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            viewIds = setOf("com.facebook.katana:id/fb_shorts_tray"),
            chromeLabels = setOf(
                "home", "reels", "friends", "marketplace", "notifications", "menu",
                "like", "comment", "share", "follow", "mute", "original audio"
            ),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            hasFullScreenPager = true,
            maxScrollableHeightRatio = 0.90f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 180,
            timestampMs = 11_000L
        )
        val feedAttempt = engine.evaluate(realWorldFeed)
        assertFalse(feedAttempt.classification == ScreenClassification.CONFIDENT_REELS)
        assertFalse(engine.shouldBlock(feedAttempt, AppBlockConfig.REELS_ONLY))

        // Scrolled Home Feed with composer/story chrome -> CONFIDENT_FEED
        val scrolledFeed = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("what's on your mind", "add to story", "like", "comment", "share", "original audio"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.89f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 140,
            timestampMs = 11_050L
        )
        val feedResult = engine.evaluate(scrolledFeed)
        assertEquals(ScreenClassification.CONFIDENT_FEED, feedResult.classification)
        assertTrue(engine.shouldBlock(feedResult, AppBlockConfig.BOTH))
        assertFalse(engine.shouldBlock(feedResult, AppBlockConfig.REELS_ONLY))

        // Standalone modal Reels viewer (no main tab bar, explicit Reels-only chrome) -> CONFIDENT_REELS
        val standaloneReels = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("like", "comment", "share", "create reel", "remix this reel"),
            selectedChromeLabels = emptySet(),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.92f,
            hasHorizontalSeekBar = false,
            totalNodesInspected = 130,
            timestampMs = 11_100L
        )
        val reelsResult = engine.evaluate(standaloneReels)
        assertEquals(ScreenClassification.CONFIDENT_REELS, reelsResult.classification)
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(reelsResult, AppBlockConfig.BOTH))

        // Regular Profile tab remains NON_TARGET
        val profile = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            chromeLabels = setOf("profile", "friends"),
            selectedChromeLabels = setOf("profile"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.85f,
            totalNodesInspected = 80,
            timestampMs = 11_200L
        )
        assertEquals(ScreenClassification.NON_TARGET, engine.evaluate(profile).classification)
    }

    @Test
    fun facebook_immersiveReelOpenedFromFeedSuggestion_isBlockedStrictlyAsReels() {
        // Verify real Facebook 591.1.0.61.56 ImmersiveActivity accessibility label extraction
        assertEquals(
            FeedNodeSnapshot.FB_REELS_INTERNAL_LABEL,
            FeedNodeSnapshot.extractAllowlistedLabel("FbShortsComposerAttachmentComponentSpec_STICKER")
        )
        assertEquals(
            FeedNodeSnapshot.VIEW_CREATOR_REELS_LABEL,
            FeedNodeSnapshot.extractAllowlistedLabel("View Studio's reels")
        )
        assertEquals(
            FeedNodeSnapshot.VIEW_CREATOR_REELS_LABEL,
            FeedNodeSnapshot.extractAllowlistedLabel("View Creator\u2019s reels")
        )
        assertEquals(
            "like",
            FeedNodeSnapshot.extractAllowlistedLabel("Like button. Double tap and hold to react.")
        )
        assertEquals("comment", FeedNodeSnapshot.extractAllowlistedLabel("1 comment"))
        assertEquals("share", FeedNodeSnapshot.extractAllowlistedLabel("2 shares"))
        assertEquals("open your library", FeedNodeSnapshot.extractAllowlistedLabel("Open your library"))
        assertNull(FeedNodeSnapshot.extractAllowlistedLabel("View my profile photos"))

        // Path A: internal FbShorts composer attachment label present (ImmersiveActivity, no tab bar)
        val withInternalLabel = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            windowClassName = "com.facebook.katana.immersiveactivity.ImmersiveActivity",
            chromeLabels = setOf(
                "reel",
                "like",
                "comment",
                "share",
                "open your library",
                FeedNodeSnapshot.FB_REELS_INTERNAL_LABEL,
                FeedNodeSnapshot.VIEW_CREATOR_REELS_LABEL
            ),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.97f,
            hasFullScreenReelControl = true,
            totalNodesInspected = 73,
            timestampMs = 12_000L
        )
        val internalResult = engine.evaluate(withInternalLabel)
        assertEquals(ScreenClassification.CONFIDENT_REELS, internalResult.classification)
        assertTrue(engine.shouldBlock(internalResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(internalResult, AppBlockConfig.BOTH))

        // Path B: even without the internal Meta label, full-screen Reel control + rail/library/creator blocks
        val fallbackReelPlayer = withInternalLabel.copy(
            chromeLabels = setOf("reel", "like", "comment", "share", "open your library")
        )
        val fallbackResult = engine.evaluate(fallbackReelPlayer)
        assertEquals(ScreenClassification.CONFIDENT_REELS, fallbackResult.classification)
        assertTrue(engine.shouldBlock(fallbackResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(fallbackResult, AppBlockConfig.BOTH))

        // Safety check: same chrome on Home Feed (with main tab bar or Home selected) stays allowed in Reels-only
        val feedWithSuggestionCard = withInternalLabel.copy(
            chromeLabels = withInternalLabel.chromeLabels + setOf("home", "friends", "marketplace", "notifications"),
            selectedChromeLabels = setOf("home")
        )
        val feedResult = engine.evaluate(feedWithSuggestionCard)
        assertEquals(ScreenClassification.CONFIDENT_FEED, feedResult.classification)
        assertFalse(engine.shouldBlock(feedResult, AppBlockConfig.REELS_ONLY))
        assertTrue(engine.shouldBlock(feedResult, AppBlockConfig.BOTH))

        // Safety check: regular horizontal video inside ImmersiveActivity remains NON_TARGET
        val horizontalVideo = FeedNodeSnapshot(
            packageName = "com.facebook.katana",
            windowClassName = "com.facebook.katana.immersiveactivity.ImmersiveActivity",
            chromeLabels = setOf("like", "comment", "share", "open your library"),
            hasVerticalScrollableContainer = true,
            maxScrollableHeightRatio = 0.85f,
            hasHorizontalSeekBar = true,
            hasFullScreenReelControl = false,
            totalNodesInspected = 60,
            timestampMs = 12_100L
        )
        assertEquals(ScreenClassification.NON_TARGET, engine.evaluate(horizontalVideo).classification)
    }
}
