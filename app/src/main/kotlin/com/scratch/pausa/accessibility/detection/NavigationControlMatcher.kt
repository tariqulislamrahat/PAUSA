package com.scratch.pausa.accessibility.detection

import com.scratch.pausa.domain.model.ContentCategory

/**
 * Layer 1 — Immediate navigation-button / control-click detection.
 *
 * Matches ONLY genuine short navigation labels or known tab/entry view IDs (never arbitrary
 * user text, messages, captions, or editable inputs). Works alongside Layer 2 destination
 * detection so either layer can trigger blocking independently without duplicate overlays.
 */
object NavigationControlMatcher {

    fun matchClickedControl(
        packageName: String,
        viewIdResourceName: String?,
        contentDescription: CharSequence?,
        text: CharSequence?,
        isEditable: Boolean
    ): ContentCategory? {
        if (isEditable) return null

        val idLower = viewIdResourceName?.trim()?.lowercase().orEmpty()
        val descNorm = normalizeShortNavLabel(contentDescription)
        val textNorm = normalizeShortNavLabel(text)

        return when (packageName) {
            "com.facebook.katana" -> matchFacebook(idLower, descNorm, textNorm)
            "com.instagram.android" -> matchInstagram(idLower, descNorm, textNorm)
            "com.google.android.youtube" -> matchYouTube(idLower, descNorm, textNorm)
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill" -> matchTikTok(descNorm, textNorm)
            else -> null
        }
    }

    private fun matchFacebook(id: String, desc: String?, text: String?): ContentCategory? {
        if (id.contains("fb_shorts") || id.contains("reels_tab") || id.contains("reels_viewer") ||
            id.contains("video_shorts") || id.contains("unified_reels")
        ) {
            return ContentCategory.REELS
        }
        val labels = listOfNotNull(desc, text)
        if (labels.any { it in FACEBOOK_REELS_LABELS }) {
            return ContentCategory.REELS
        }
        return null
    }

    private fun matchInstagram(id: String, desc: String?, text: String?): ContentCategory? {
        if (id.endsWith("clips_tab") || id.contains("clips_viewer") || id.contains("reel_tab")) {
            return ContentCategory.REELS
        }
        val labels = listOfNotNull(desc, text)
        if (labels.any { it in INSTAGRAM_REELS_LABELS }) {
            return ContentCategory.REELS
        }
        return null
    }

    private fun matchYouTube(id: String, desc: String?, text: String?): ContentCategory? {
        if (id.contains("pivot_shorts") || id.contains("shorts_tab") ||
            id.contains("reel_player") || id.contains("shorts_player")
        ) {
            return ContentCategory.REELS
        }
        val labels = listOfNotNull(desc, text)
        if (labels.any { it in YOUTUBE_SHORTS_LABELS }) {
            return ContentCategory.REELS
        }
        return null
    }

    private fun matchTikTok(desc: String?, text: String?): ContentCategory? {
        val labels = listOfNotNull(desc, text)
        if (labels.any { it == "for you" }) return ContentCategory.REELS
        return null
    }

    private fun normalizeShortNavLabel(raw: CharSequence?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.toString().trim().lowercase()
        if (trimmed.length > 48) return null
        // Strip accessibility tab-index/state/badge noise (e.g., "Reels, 2 new, tab 2 of 6, selected")
        val cleaned = trimmed
            .replace(TAB_PREFIX_REGEX, "")
            .replace(TAB_STATE_REGEX, "")
            .replace(TAB_BADGE_REGEX, "")
            .replace(TAB_SUFFIX_REGEX, "")
            .replace(TAB_STATE_REGEX, "")
            .trim()
            .trimEnd(',', ':', '·', '•')
            .trim()
        return cleaned.takeIf { it.isNotEmpty() && it.length <= 26 }
    }

    private val TAB_PREFIX_REGEX = Regex("^tab\\s+\\d+\\s+of\\s+\\d+[,:\\s]+")
    private val TAB_SUFFIX_REGEX = Regex("[,:\\s]+tab\\s+\\d+\\s+of\\s+\\d+$")
    private val TAB_BADGE_REGEX = Regex("[,:\\s]+(\\d+\\+?\\s+new(\\s+notification[s]?)?|new\\s+notification[s]?)(?=,|$)")
    private val TAB_STATE_REGEX = Regex("[,:\\s]+(not\\s+selected|selected)$")

    private val FACEBOOK_REELS_LABELS = setOf(
        "reels",
        "reel",
        "watch reels",
        "see more reels",
        "reels and short videos",
        "reels and videos",
        "open reels",
        "play reel"
    )

    private val INSTAGRAM_REELS_LABELS = setOf(
        "reels",
        "reel",
        "watch reels",
        "open reels"
    )

    private val YOUTUBE_SHORTS_LABELS = setOf(
        "shorts",
        "short",
        "open shorts",
        "watch shorts"
    )
}
