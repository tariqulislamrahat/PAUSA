package com.scratch.pausa.accessibility.detection

/**
 * Ephemeral, content-free structural snapshot extracted ONLY from visible, on-screen
 * AccessibilityNodeInfo nodes.
 *
 * Privacy guarantee: arbitrary text (messages, captions, usernames, search queries, passwords)
 * is never copied into this object. Only visible resource IDs, widget class names, scroll/pager
 * geometry ratios, explicit selection states, seekbar presence, and exact matches against generic
 * UI chrome labels are recorded.
 */
data class FeedNodeSnapshot(
    val packageName: String,
    val windowClassName: String = "",
    val viewIds: Set<String> = emptySet(),
    val selectedTabIds: Set<String> = emptySet(),
    val nodeClassNames: Set<String> = emptySet(),
    val chromeLabels: Set<String> = emptySet(),
    val selectedChromeLabels: Set<String> = emptySet(),
    val hasVerticalScrollableContainer: Boolean = false,
    val hasFullScreenPager: Boolean = false,
    val hasHorizontalSeekBar: Boolean = false,
    val maxScrollableHeightRatio: Float = 0f,
    val hasEditableInput: Boolean = false,
    val hasFullScreenReelControl: Boolean = false,
    val totalNodesInspected: Int = 0,
    val timestampMs: Long = 0L
) {
    fun hasViewIdContaining(fragment: String): Boolean =
        viewIds.any { it.contains(fragment, ignoreCase = true) }

    fun hasSelectedTabIdContaining(fragment: String): Boolean =
        selectedTabIds.any { it.contains(fragment, ignoreCase = true) }

    fun hasChromeLabel(label: String): Boolean =
        chromeLabels.contains(label.lowercase())

    fun hasSelectedChromeLabel(vararg labels: String): Boolean =
        labels.any { selectedChromeLabels.contains(it.lowercase()) }

    fun hasAnyChromeLabel(vararg labels: String): Boolean =
        labels.any { chromeLabels.contains(it.lowercase()) }

    fun hasClassContaining(fragment: String): Boolean =
        nodeClassNames.any { it.contains(fragment, ignoreCase = true) } ||
            windowClassName.contains(fragment, ignoreCase = true)

    fun hasWindowClassContaining(fragment: String): Boolean =
        windowClassName.contains(fragment, ignoreCase = true)

    fun hasTallScrollableSurface(minRatio: Float = 0.45f): Boolean =
        hasFullScreenPager || (hasVerticalScrollableContainer && maxScrollableHeightRatio >= minRatio)

    fun hasAnyPrimaryTabSelected(): Boolean =
        selectedTabIds.isNotEmpty() || selectedChromeLabels.any { it in PRIMARY_NAV_TABS }

    fun hasPlayerActionRail(): Boolean =
        hasAnyChromeLabel("like", "likes", "liked", "like button") &&
            hasAnyChromeLabel("comment", "comments", "comment button") &&
            hasAnyChromeLabel("share", "share button", "send", "repost")

    fun hasShortFormExclusiveChrome(): Boolean =
        hasAnyChromeLabel(
            "original audio",
            "original sound",
            "use audio",
            "remix",
            "remix this reel",
            "remix this video",
            "reels camera",
            "create reel",
            "create a reel",
            "see more reels",
            "watch reels",
            "next reel",
            "save reel",
            "double tap to pause reel"
        )

    /** Chrome emitted solely inside Facebook's standalone Reels viewer (never Home Feed cards). */
    fun hasFacebookReelsInternalChrome(): Boolean =
        chromeLabels.contains(FB_REELS_INTERNAL_LABEL)

    /** Chrome present exclusively on Facebook Home Feed (never on standalone Reels viewers). */
    fun hasFacebookFeedChrome(): Boolean =
        hasAnyChromeLabel(
            "what's on your mind",
            "create a post",
            "add to story",
            "your story",
            "stories",
            "messenger",
            "write something"
        )

    /** True when at least two Facebook main navigation-bar destinations are visible together. */
    fun hasFacebookMainTabBarChrome(): Boolean {
        var count = 0
        if (hasChromeLabel("marketplace")) count++
        if (hasChromeLabel("friends")) count++
        if (hasChromeLabel("notifications")) count++
        if (hasChromeLabel("menu")) count++
        if (hasChromeLabel("messenger")) count++
        return count >= 2
    }

    companion object {
        val PRIMARY_NAV_TABS: Set<String> = setOf(
            "home",
            "feed",
            "news feed",
            "reels",
            "reel",
            "shorts",
            "short",
            "for you",
            "following",
            "search",
            "explore",
            "profile",
            "inbox",
            "direct",
            "subscriptions",
            "library",
            "you",
            "notifications",
            "menu",
            "marketplace",
            "friends",
            "watch",
            "video",
            "videos"
        )

        /**
         * Fixed allowlist of generic navigation and player chrome keywords.
         * Any node text/contentDescription outside this set is immediately discarded.
         */
        val ALLOWED_CHROME_LABELS: Set<String> = setOf(
            "reels",
            "reel",
            "watch reels",
            "see more reels",
            "create reel",
            "create a reel",
            "reels camera",
            "next reel",
            "save reel",
            "double tap to pause reel",
            "open your library",
            "shorts",
            "short",
            "for you",
            "following",
            "home",
            "feed",
            "news feed",
            "what's on your mind",
            "create a post",
            "add to story",
            "your story",
            "stories",
            "messenger",
            "write something",
            "search",
            "explore",
            "profile",
            "inbox",
            "direct",
            "messages",
            "message",
            "create",
            "camera",
            "live",
            "shop",
            "friends",
            "subscriptions",
            "library",
            "you",
            "notifications",
            "menu",
            "marketplace",
            "watch",
            "video",
            "videos",
            "like",
            "likes",
            "liked",
            "like button",
            "comment",
            "comments",
            "comment button",
            "share",
            "share button",
            "send",
            "repost",
            "remix",
            "remix this reel",
            "remix this video",
            "original audio",
            "original sound",
            "use audio",
            "audio",
            "sound",
            "subscribe",
            "subscribed",
            "follow",
            "mute",
            "unmute"
        )

        private val FACEBOOK_FEED_PHRASES: List<String> = listOf(
            "what's on your mind",
            "create a post",
            "add to story",
            "your story",
            "write something"
        )

        /**
         * Unambiguous short-form-only player phrases safe to match anywhere within short
         * accessibility labels (<= 56 chars), e.g., "CreatorName · Original audio".
         */
        private val SHORT_FORM_EXCLUSIVE_PHRASES: List<String> = listOf(
            "original audio",
            "original sound",
            "use audio",
            "remix this reel",
            "remix this video",
            "create a reel",
            "create reel",
            "reels camera",
            "see more reels",
            "watch reels",
            "next reel",
            "save reel",
            "double tap to pause reel"
        )

        const val FB_REELS_INTERNAL_LABEL = "fb_reels_internal"
        const val VIEW_CREATOR_REELS_LABEL = "view_creator_reels"

        private val TAB_PREFIX_REGEX = Regex("^tab\\s+\\d+\\s+of\\s+\\d+[,:\\s]+")
        private val TAB_SUFFIX_REGEX = Regex("[,:\\s]+tab\\s+\\d+\\s+of\\s+\\d+$")
        private val TAB_BADGE_REGEX = Regex("[,:\\s]+(\\d+\\+?\\s+new(\\s+notification[s]?)?|new\\s+notification[s]?)(?=,|$)")
        private val TAB_STATE_REGEX = Regex("[,:\\s]+(not\\s+selected|selected)$")
        private val ACTION_COUNT_SUFFIX_REGEX = Regex("^([a-z ]+)(?:[,:]\\s*.*|\\s+button(?:[,:\\s].*)?|\\s+\\d[\\d.,]*[km]?)$")
        private val ACTION_COUNT_PREFIX_REGEX = Regex("^\\d[\\d.,]*[km]?\\s+(like|likes|comment|comments|share|shares)$")
        private val VIEW_CREATOR_REELS_REGEX = Regex("^view\\s+.{1,48}['’]s\\s+reels$")

        /**
         * Strictly matches genuine UI chrome / tab / action labels while rejecting captions,
         * usernames, and arbitrary phrases (such as "Home tour", "Short hair", "Like my photo").
         */
        fun extractAllowlistedLabel(rawText: CharSequence?): String? {
            if (rawText.isNullOrBlank()) return null
            val normalized = rawText.toString().trim().lowercase()
            // Internal Facebook Reels-only component identifier (never copies raw text)
            if (normalized.contains("fbshortscomposer") || normalized.contains("fbshortsviewer")) {
                return FB_REELS_INTERNAL_LABEL
            }
            if (normalized.length > 56) return null
            if (normalized in ALLOWED_CHROME_LABELS) return normalized
            // Facebook Reels accessibility label: "Like button. Double tap and hold to react."
            if (normalized.startsWith("like button.") || normalized.startsWith("like button,")) {
                return "like"
            }
            // Facebook Reels creator avatar button: "View <name>'s reels" (name is discarded)
            if (VIEW_CREATOR_REELS_REGEX.matches(normalized)) {
                return VIEW_CREATOR_REELS_LABEL
            }
            // Numeric-prefixed action rail labels: "1 comment", "12 reactions", "2 shares"
            ACTION_COUNT_PREFIX_REGEX.matchEntire(normalized)?.let { match ->
                return when (match.groupValues[1]) {
                    "likes" -> "like"
                    "comments" -> "comment"
                    "shares" -> "share"
                    else -> match.groupValues[1]
                }
            }

            // 1. Short-form-only player phrases (ignored by detectors when a non-Reels tab is active)
            SHORT_FORM_EXCLUSIVE_PHRASES.firstOrNull { phrase ->
                normalized.contains(phrase)
            }?.let { return it }

            // 1b. Facebook Home Feed composer/story chrome (never present inside standalone Reels)
            FACEBOOK_FEED_PHRASES.firstOrNull { phrase ->
                normalized.contains(phrase)
            }?.let { return it }

            // 2. Primary navigation tab labels with Android accessibility tab-index / badge / state
            val cleanedTab = normalized
                .replace(TAB_PREFIX_REGEX, "")
                .replace(TAB_STATE_REGEX, "")
                .replace(TAB_BADGE_REGEX, "")
                .replace(TAB_SUFFIX_REGEX, "")
                .replace(TAB_STATE_REGEX, "")
                .trim()
                .trimEnd(',', ':', '·', '•')
                .trim()
            if (cleanedTab in PRIMARY_NAV_TABS) return cleanedTab

            // 3. Action rail labels strictly followed by punctuation, "button", or numeric count
            if (normalized.length <= 40) {
                val match = ACTION_COUNT_SUFFIX_REGEX.matchEntire(normalized)
                if (match != null) {
                    val base = match.groupValues[1].trim()
                    if (base in ALLOWED_CHROME_LABELS && base !in PRIMARY_NAV_TABS) {
                        return base
                    }
                }
            }
            return null
        }

        /** True only when a tab node explicitly states it is selected (never "not selected"). */
        fun hasExplicitSelectedText(rawText: CharSequence?): Boolean {
            if (rawText.isNullOrBlank()) return false
            val lower = rawText.toString().trim().lowercase()
            if (lower.contains("not selected") || lower.contains("unselected")) return false
            return lower == "selected" ||
                lower.endsWith(", selected") ||
                lower.endsWith(" selected") ||
                lower.startsWith("selected,") ||
                lower.contains(", selected,")
        }
    }
}
