package com.scratch.pausa.system.network

import android.content.Context
import android.content.Intent
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.session.manager.SessionManager
import com.scratch.pausa.system.service.PausaVpnService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps [PausaVpnService] synchronized with the active session's feed-blocking rules.
 *
 * Updates are applied immediately whenever a session starts, expires, is cancelled,
 * switches mode, or changes per-app Feed / Reels configuration.
 */
@Singleton
class AppNetworkBlockController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sessionManager: SessionManager,
    private val permissionMonitor: PermissionMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _vpnConsentRequired = MutableStateFlow(false)
    val vpnConsentRequired: StateFlow<Boolean> = _vpnConsentRequired.asStateFlow()

    val vpnStatus = PausaVpnService.status

    @Volatile
    private var lastAppliedPackages: Set<String> = emptySet()

    init {
        scope.launch {
            sessionManager.state
                .map { state ->
                    AppNetworkBlockPolicy.blockedPackages(
                        session = state.activeSession,
                        remainingMs = state.remainingMs
                    )
                }
                .distinctUntilChanged()
                .collect { targetPackages ->
                    reconcile(targetPackages)
                }
        }
    }

    fun prepareVpnIntent(): Intent? = permissionMonitor.prepareVpnIntent()

    fun syncNow() {
        val snapshot = sessionManager.currentRuntimeSnapshot()
        val targetPackages = AppNetworkBlockPolicy.blockedPackages(
            session = snapshot.activeSession,
            remainingMs = snapshot.remainingMs
        )
        reconcile(targetPackages, forceReapply = true)
    }

    fun onVpnConsentResult(granted: Boolean) {
        if (granted) {
            _vpnConsentRequired.value = false
            syncNow()
        } else {
            val snapshot = sessionManager.currentRuntimeSnapshot()
            val hasTargets = AppNetworkBlockPolicy.blockedPackages(
                session = snapshot.activeSession,
                remainingMs = snapshot.remainingMs
            ).isNotEmpty()
            _vpnConsentRequired.value = hasTargets
        }
    }

    private fun reconcile(targetPackages: Set<String>, forceReapply: Boolean = false) {
        if (targetPackages.isEmpty()) {
            _vpnConsentRequired.value = false
            if (lastAppliedPackages.isNotEmpty() || PausaVpnService.status.value.isRunning) {
                lastAppliedPackages = emptySet()
                PausaVpnService.stop(context)
            }
            return
        }

        if (!permissionMonitor.isVpnPermissionGranted()) {
            _vpnConsentRequired.value = true
            lastAppliedPackages = emptySet()
            return
        }

        _vpnConsentRequired.value = false
        val runningPackages = PausaVpnService.status.value.blockedPackages
        if (!forceReapply &&
            PausaVpnService.status.value.isRunning &&
            runningPackages == targetPackages
        ) {
            lastAppliedPackages = targetPackages
            return
        }

        lastAppliedPackages = targetPackages
        PausaVpnService.applyRules(context, targetPackages)
    }
}
