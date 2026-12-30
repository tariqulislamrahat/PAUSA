package com.scratch.pausa

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.design.PausaTheme
import com.scratch.pausa.core.permissions.PermissionMonitor
import com.scratch.pausa.data.repository.SettingsRepository
import com.scratch.pausa.domain.model.ThemeMode
import com.scratch.pausa.presentation.navigation.PausaNavHost
import com.scratch.pausa.system.network.AppNetworkBlockController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class RootUiPrefs(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val dynamicColorEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val isLoaded: Boolean = false
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var permissionMonitor: PermissionMonitor
    @Inject lateinit var serviceHealthMonitor: ServiceHealthMonitor
    @Inject lateinit var appNetworkBlockController: AppNetworkBlockController

    override fun onResume() {
        super.onResume()
        serviceHealthMonitor.onMainActivityVisibilityChanged(true)
        appNetworkBlockController.syncNow()
    }

    override fun onPause() {
        serviceHealthMonitor.onMainActivityVisibilityChanged(false)
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            // Collect only root theme/onboarding fields so unrelated writes never recompose root
            val rootPrefsFlow = remember {
                settingsRepository.preferencesFlow
                    .map {
                        RootUiPrefs(
                            themeMode = it.themeMode,
                            dynamicColorEnabled = it.dynamicColorEnabled,
                            onboardingCompleted = it.onboardingCompleted,
                            isLoaded = true
                        )
                    }
                    .distinctUntilChanged()
            }
            val rootPrefs by rootPrefsFlow.collectAsStateWithLifecycle(initialValue = RootUiPrefs())
            val systemDark = isSystemInDarkTheme()
            val isDark = when (rootPrefs.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            val scope = rememberCoroutineScope()

            PausaTheme(
                themeMode = rootPrefs.themeMode,
                dynamicColor = rootPrefs.dynamicColorEnabled
            ) {
                PausaNavHost(
                    onboardingCompleted = rootPrefs.onboardingCompleted,
                    isPrefsLoaded = rootPrefs.isLoaded,
                    permissionMonitor = permissionMonitor,
                    onCompleteOnboarding = {
                        scope.launch {
                            settingsRepository.setOnboardingCompleted(true)
                        }
                    }
                )
            }
        }
    }
}
