package com.scratch.pausa.system.network

import com.scratch.pausa.core.common.SupportedApp
import com.scratch.pausa.domain.model.ProtectionMode
import com.scratch.pausa.session.model.ActiveSession

/**
 * Pure, testable policy that computes which supported app IDs and Android package names
 * must have internet access paused while a focus session is active.
 *
 * - Inactive / expired session: no apps restricted.
 * - Strict mode: every selected supported app loses internet access.
 * - Normal mode: any selected app with Feed or Reels blocking enabled loses internet access;
 *   apps configured as Neither remain unrestricted.
 */
object AppNetworkBlockPolicy {

    fun blockedAppIds(session: ActiveSession?, remainingMs: Long): Set<String> {
        if (session == null || remainingMs <= 0L) return emptySet()
        return when (session.mode) {
            ProtectionMode.STRICT -> session.protectedAppIds
                .filter { SupportedApp.fromId(it) != null }
                .toSet()
            ProtectionMode.NORMAL -> session.protectedAppIds
                .filter { appId ->
                    if (SupportedApp.fromId(appId) == null) return@filter false
                    val config = session.configFor(appId)
                    config.blockFeed || config.blockReels
                }
                .toSet()
        }
    }

    fun blockedPackages(session: ActiveSession?, remainingMs: Long): Set<String> {
        val appIds = blockedAppIds(session, remainingMs)
        if (appIds.isEmpty()) return emptySet()
        return buildSet {
            for (appId in appIds) {
                SupportedApp.fromId(appId)?.packageNames?.let { addAll(it) }
            }
        }
    }
}
