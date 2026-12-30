package com.scratch.pausa.core.common

import com.scratch.pausa.domain.model.DetectionCapability

/**
 * Registry of social media applications supported by PAUSA's modular detectors.
 * Package names match the explicit <queries> block in AndroidManifest.xml.
 */
enum class SupportedApp(
    val id: String,
    val displayName: String,
    val targetLabel: String,
    val packageNames: List<String>,
    val detectorCapability: DetectionCapability,
    val defaultSelected: Boolean
) {
    INSTAGRAM(
        id = "instagram",
        displayName = "Instagram",
        targetLabel = "Reels endless feed",
        packageNames = listOf("com.instagram.android"),
        detectorCapability = DetectionCapability.DETECTION_NOT_VERIFIED,
        defaultSelected = true
    ),
    FACEBOOK(
        id = "facebook",
        displayName = "Facebook",
        targetLabel = "Reels and short feeds",
        packageNames = listOf("com.facebook.katana"),
        detectorCapability = DetectionCapability.DETECTION_NOT_VERIFIED,
        defaultSelected = true
    ),
    YOUTUBE(
        id = "youtube",
        displayName = "YouTube",
        targetLabel = "Shorts (keeps normal videos playable)",
        packageNames = listOf("com.google.android.youtube"),
        detectorCapability = DetectionCapability.DETECTION_NOT_VERIFIED,
        defaultSelected = true
    ),
    TIKTOK(
        id = "tiktok",
        displayName = "TikTok",
        targetLabel = "Endless video feed",
        packageNames = listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
        detectorCapability = DetectionCapability.DETECTION_NOT_VERIFIED,
        defaultSelected = true
    );

    companion object {
        val allPackageNames: Set<String> =
            entries.flatMap { it.packageNames }.toSet()

        fun fromPackageName(packageName: String): SupportedApp? =
            entries.firstOrNull { packageName in it.packageNames }

        fun fromId(id: String): SupportedApp? =
            entries.firstOrNull { it.id == id }
    }
}
