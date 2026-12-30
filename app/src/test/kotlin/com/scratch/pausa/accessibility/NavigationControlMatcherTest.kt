package com.scratch.pausa.accessibility

import com.scratch.pausa.accessibility.detection.NavigationControlMatcher
import com.scratch.pausa.domain.model.ContentCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for Layer 1 immediate navigation-button detection across Facebook,
 * Instagram, YouTube, and TikTok, verifying strict guards against arbitrary user text.
 */
class NavigationControlMatcherTest {

    @Test
    fun facebook_matchesReelsButtonsAndTabs_ignoresMessagesAndLongCaptions() {
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = null,
                contentDescription = "Reels, tab 2 of 6",
                text = null,
                isEditable = false
            )
        )
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = "com.facebook.katana:id/fb_shorts_entry",
                contentDescription = null,
                text = null,
                isEditable = false
            )
        )
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = null,
                contentDescription = "Reels, 2 new, tab 2 of 6, selected",
                text = null,
                isEditable = false
            )
        )
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = null,
                contentDescription = "Watch reels",
                text = null,
                isEditable = false
            )
        )
        assertNull(
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = null,
                contentDescription = null,
                text = "Check out these funny reels later tonight",
                isEditable = false
            )
        )
        assertNull(
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.facebook.katana",
                viewIdResourceName = null,
                contentDescription = "Reels",
                text = null,
                isEditable = true
            )
        )
    }

    @Test
    fun instagram_matchesClipsTabAndReelsButtons() {
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.instagram.android",
                viewIdResourceName = "com.instagram.android:id/clips_tab",
                contentDescription = "Reels",
                text = null,
                isEditable = false
            )
        )
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.instagram.android",
                viewIdResourceName = null,
                contentDescription = "Tab 4 of 5, Reels",
                text = null,
                isEditable = false
            )
        )
        assertNull(
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.instagram.android",
                viewIdResourceName = "com.instagram.android:id/feed_tab",
                contentDescription = "Home",
                text = null,
                isEditable = false
            )
        )
    }

    @Test
    fun youtube_matchesShortsTabAndPivotId_ignoresNormalVideos() {
        assertEquals(
            ContentCategory.REELS,
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.google.android.youtube",
                viewIdResourceName = "com.google.android.youtube:id/pivot_shorts",
                contentDescription = "Shorts",
                text = null,
                isEditable = false
            )
        )
        assertNull(
            NavigationControlMatcher.matchClickedControl(
                packageName = "com.google.android.youtube",
                viewIdResourceName = null,
                contentDescription = "Home",
                text = "Home",
                isEditable = false
            )
        )
    }
}
