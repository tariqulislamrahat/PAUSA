package com.scratch.pausa.domain.model

import com.scratch.pausa.core.common.SupportedApp

/**
 * The exactly two operating modes of PAUSA.
 */
enum class ProtectionMode(
    val label: String,
    val description: String
) {
    NORMAL(
        label = "Normal",
        description = "Block Reels only, or select Feed to block the whole app."
    ),
    STRICT(
        label = "Strict",
        description = "Blocks selected apps completely until the timer ends."
    )
}

/**
 * The only two supported section categories in Normal Mode.
 */
enum class ContentCategory(val displayName: String) {
    FEED("Feed"),
    REELS("Reels")
}

/**
 * Valid Feed/Reels rule combinations in Normal Mode:
 * - REELS_ONLY: app remains accessible; entering Reels/Shorts/For You is blocked
 * - BOTH: Feed automatically includes Reels and blocks the entire app
 * - NONE: neither blocked ("Neither")
 *
 * Legacy `FEED_ONLY` values are normalized to `BOTH` during decoding.
 */
enum class AppBlockConfig(
    val blockFeed: Boolean,
    val blockReels: Boolean,
    val shortLabel: String,
    val summary: String
) {
    REELS_ONLY(false, true, "Reels", "Reels only"),
    BOTH(true, true, "Feed & Reels", "Full app blocked"),
    NONE(false, false, "Neither", "Feed & Reels allowed");

    /** Selecting Feed strictly blocks the entire app (including Reels) from opening. */
    val blocksWholeApp: Boolean get() = blockFeed

    fun allowsCategory(category: ContentCategory?): Boolean = when (category) {
        ContentCategory.FEED -> blockFeed
        ContentCategory.REELS -> blockReels
        null -> false
    }

    companion object {
        fun fromToggles(blockFeed: Boolean, blockReels: Boolean): AppBlockConfig = when {
            blockFeed -> BOTH
            blockReels -> REELS_ONLY
            else -> NONE
        }

        fun fromStorage(raw: String?): AppBlockConfig = when (raw) {
            "FEED_ONLY", "BOTH" -> BOTH
            "NONE" -> NONE
            "REELS_ONLY" -> REELS_ONLY
            else -> REELS_ONLY
        }
    }
}

/**
 * Platform-appropriate display labels keeping "Feed" uniform everywhere.
 */
object AppCategoryLabels {
    fun feedLabel(@Suppress("UNUSED_PARAMETER") app: SupportedApp): String = "Feed"

    fun reelsLabel(app: SupportedApp): String = when (app) {
        SupportedApp.INSTAGRAM -> "Reels"
        SupportedApp.FACEBOOK -> "Reels"
        SupportedApp.YOUTUBE -> "Shorts"
        SupportedApp.TIKTOK -> "For You"
    }

    fun summaryFor(app: SupportedApp, config: AppBlockConfig): String {
        val reelsName = reelsLabel(app)
        return when (config) {
            AppBlockConfig.REELS_ONLY -> "$reelsName only"
            AppBlockConfig.BOTH -> "Full app blocked (Feed & $reelsName)"
            AppBlockConfig.NONE -> "Neither (allowed)"
        }
    }

    fun shortLabelFor(app: SupportedApp, config: AppBlockConfig): String = when (config) {
        AppBlockConfig.REELS_ONLY -> reelsLabel(app)
        AppBlockConfig.BOTH -> "Full app"
        AppBlockConfig.NONE -> "Neither"
    }

    fun defaultConfigMap(): Map<String, AppBlockConfig> =
        SupportedApp.entries.associate { it.id to AppBlockConfig.REELS_ONLY }

    fun encodeConfigMap(map: Map<String, AppBlockConfig>): Set<String> =
        map.entries.map { (appId, cfg) -> "$appId:${cfg.name}" }.toSet()

    fun decodeConfigMap(encoded: Set<String>?): Map<String, AppBlockConfig> {
        val base = defaultConfigMap().toMutableMap()
        encoded?.forEach { entry ->
            val parts = entry.split(":", limit = 2)
            if (parts.size == 2 && SupportedApp.fromId(parts[0]) != null) {
                base[parts[0]] = AppBlockConfig.fromStorage(parts[1])
            }
        }
        return base
    }
}

/**
 * Preserved quick-start presets compatible with both Normal Mode and Strict Mode.
 * In Strict Mode, presets adjust duration only and never weaken full-app blocking.
 */
enum class QuickPreset(
    val label: String,
    val durationMinutes: Int,
    val normalConfig: AppBlockConfig
) {
    STUDY("Study", 45, AppBlockConfig.BOTH),
    WORK("Work", 60, AppBlockConfig.BOTH),
    READING("Reading", 30, AppBlockConfig.REELS_ONLY),
    SLEEP("Sleep", 120, AppBlockConfig.BOTH)
}
