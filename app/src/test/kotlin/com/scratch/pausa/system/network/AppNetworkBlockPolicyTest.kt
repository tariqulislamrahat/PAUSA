package com.scratch.pausa.system.network

import com.scratch.pausa.domain.model.AppBlockConfig
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.session.model.ActiveSession
import com.scratch.pausa.session.model.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNetworkBlockPolicyTest {

    private fun session(
        mode: ProtectionMode,
        appIds: Set<String>,
        configs: Map<String, AppBlockConfig> = emptyMap()
    ) = ActiveSession(
        id = "s-test",
        startWallMs = 1_000L,
        endWallMs = 61_000L,
        durationMs = 60_000L,
        anchorElapsedMs = 100L,
        anchorRemainingMs = 60_000L,
        bootCount = 1,
        protectedAppIds = appIds,
        status = SessionStatus.ACTIVE,
        mode = mode,
        appBlockConfigs = configs
    )

    @Test
    fun returnsEmptyWhenSessionIsNullOrExpired() {
        val active = session(ProtectionMode.STRICT, setOf("instagram"))
        assertTrue(AppNetworkBlockPolicy.blockedPackages(null, 10_000L).isEmpty())
        assertTrue(AppNetworkBlockPolicy.blockedPackages(active, 0L).isEmpty())
        assertTrue(AppNetworkBlockPolicy.blockedPackages(active, -100L).isEmpty())
    }

    @Test
    fun normalModeReelsOnlyBlocksAppInternet() {
        val active = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("instagram"),
            configs = mapOf("instagram" to AppBlockConfig.REELS_ONLY)
        )
        assertEquals(
            setOf("com.instagram.android"),
            AppNetworkBlockPolicy.blockedPackages(active, 30_000L)
        )
    }

    @Test
    fun normalModeFeedSelectedBlocksAppInternet() {
        val active = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("facebook", "youtube"),
            configs = mapOf(
                "facebook" to AppBlockConfig.BOTH,
                "youtube" to AppBlockConfig.BOTH
            )
        )
        assertEquals(
            setOf("com.facebook.katana", "com.google.android.youtube"),
            AppNetworkBlockPolicy.blockedPackages(active, 30_000L)
        )
    }

    @Test
    fun normalModeNeitherLeavesAppUnrestricted() {
        val active = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("instagram", "facebook", "youtube"),
            configs = mapOf(
                "instagram" to AppBlockConfig.REELS_ONLY,
                "facebook" to AppBlockConfig.NONE,
                "youtube" to AppBlockConfig.NONE
            )
        )
        assertEquals(
            setOf("com.instagram.android"),
            AppNetworkBlockPolicy.blockedPackages(active, 30_000L)
        )
    }

    @Test
    fun normalModeAllNeitherProducesEmptySet() {
        val active = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("instagram", "facebook"),
            configs = mapOf(
                "instagram" to AppBlockConfig.NONE,
                "facebook" to AppBlockConfig.NONE
            )
        )
        assertTrue(AppNetworkBlockPolicy.blockedPackages(active, 30_000L).isEmpty())
    }

    @Test
    fun normalModeTikTokIncludesBothPackageVariants() {
        val active = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("tiktok"),
            configs = mapOf("tiktok" to AppBlockConfig.REELS_ONLY)
        )
        assertEquals(
            setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"),
            AppNetworkBlockPolicy.blockedPackages(active, 30_000L)
        )
    }

    @Test
    fun strictModeBlocksAllSelectedAppsRegardlessOfConfig() {
        val active = session(
            mode = ProtectionMode.STRICT,
            appIds = setOf("instagram", "youtube", "unknown_app"),
            configs = mapOf(
                "instagram" to AppBlockConfig.NONE,
                "youtube" to AppBlockConfig.NONE
            )
        )
        assertEquals(
            setOf("com.instagram.android", "com.google.android.youtube"),
            AppNetworkBlockPolicy.blockedPackages(active, 30_000L)
        )
    }

    @Test
    fun togglingRulesUpdatesBlockedPackageSetImmediately() {
        val initial = session(
            mode = ProtectionMode.NORMAL,
            appIds = setOf("instagram", "facebook"),
            configs = mapOf(
                "instagram" to AppBlockConfig.REELS_ONLY,
                "facebook" to AppBlockConfig.NONE
            )
        )
        assertEquals(
            setOf("com.instagram.android"),
            AppNetworkBlockPolicy.blockedPackages(initial, 30_000L)
        )

        val updated = initial.copy(
            appBlockConfigs = mapOf(
                "instagram" to AppBlockConfig.NONE,
                "facebook" to AppBlockConfig.BOTH
            )
        )
        assertEquals(
            setOf("com.facebook.katana"),
            AppNetworkBlockPolicy.blockedPackages(updated, 25_000L)
        )

        val switchedToStrict = updated.copy(mode = ProtectionMode.STRICT)
        assertEquals(
            setOf("com.instagram.android", "com.facebook.katana"),
            AppNetworkBlockPolicy.blockedPackages(switchedToStrict, 20_000L)
        )
    }
}
