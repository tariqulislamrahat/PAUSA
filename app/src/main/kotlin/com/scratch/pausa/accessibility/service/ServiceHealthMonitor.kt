package com.scratch.pausa.accessibility.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class ServiceHealthState(
    val isConnected: Boolean = false,
    val lastEventTimestampMs: Long = 0L,
    val isOverlayShowing: Boolean = false,
    val lastObservedPackage: String? = null,
    val pausesThisSession: Int = 0
)

@Singleton
class ServiceHealthMonitor @Inject constructor() {
    private val _healthState = MutableStateFlow(ServiceHealthState())
    val healthState: StateFlow<ServiceHealthState> = _healthState.asStateFlow()

    @Volatile
    var isMainActivityVisible: Boolean = false
        private set

    fun onMainActivityVisibilityChanged(visible: Boolean) {
        isMainActivityVisible = visible
    }

    fun onServiceConnected() {
        _healthState.value = _healthState.value.copy(isConnected = true)
    }

    fun onServiceDisconnected() {
        _healthState.value = ServiceHealthState(isConnected = false)
    }

    fun onEventObserved(packageName: String, timestampMs: Long) {
        _healthState.value = _healthState.value.copy(
            lastEventTimestampMs = timestampMs,
            lastObservedPackage = packageName
        )
    }

    fun onOverlayVisibilityChanged(showing: Boolean) {
        _healthState.value = _healthState.value.copy(isOverlayShowing = showing)
    }

    fun recordPauseTriggered() {
        _healthState.value = _healthState.value.copy(
            pausesThisSession = _healthState.value.pausesThisSession + 1
        )
    }

    fun resetSessionPauses() {
        _healthState.value = _healthState.value.copy(pausesThisSession = 0)
    }
}
