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
        description = "Block Feed, Reels, or both per app. Cancel anytime."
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
 * Exact independent Feed/Reels rule combinations in Normal Mode:
 * - FEED_ONLY: block Feed, allow Reels
 * - REELS_ONLY: allow Feed, block Reels
 * - BOTH: block Feed, block Reels
 * - NONE: allow Feed, allow Reels ("Neither")
 */
enum class AppBlockConfig(
    val blockFeed: Boolean,
    val blockReels: Boolean,
    val shortLabel: String,
    val summary: String
) {
    FEED_ONLY(true, false, "Feed", "Feed only"),
    REELS_ONLY(false, true, "Reels", "Reels only"),
    BOTH(true, true, "Both", "Feed & Reels"),
    NONE(false, false, "Neither", "Feed & Reels allowed");

    fun allowsCategory(category: ContentCategory?): Boolean = when (category) {
        ContentCategory.FEED -> blockFeed
        ContentCategory.REELS -> blockReels
        null -> false
    }

    companion object {
        fun fromToggles(blockFeed: Boolean, blockReels: Boolean): AppBlockConfig = when {
            blockFeed && blockReels -> BOTH
            blockFeed -> FEED_ONLY
            blockReels -> REELS_ONLY
            else -> NONE
        }

        fun fromStorage(raw: String?): AppBlockConfig =
            entries.firstOrNull { it.name == raw } ?: REELS_ONLY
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
            AppBlockConfig.FEED_ONLY -> "Feed only"
            AppBlockConfig.REELS_ONLY -> "$reelsName only"
            AppBlockConfig.BOTH -> "Feed & $reelsName"
            AppBlockConfig.NONE -> "Neither (allowed)"
        }
    }

    fun shortLabelFor(app: SupportedApp, config: AppBlockConfig): String = when (config) {
        AppBlockConfig.FEED_ONLY -> "Feed"
        AppBlockConfig.REELS_ONLY -> reelsLabel(app)
        AppBlockConfig.BOTH -> "Both"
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
