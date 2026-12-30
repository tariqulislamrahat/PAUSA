package com.scratch.pausa.core.permissions

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.scratch.pausa.accessibility.service.PausaAccessibilityService
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PermissionMonitor @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val serviceHealthMonitor: ServiceHealthMonitor
) {
    @Volatile
    var cachedSnapshot: PermissionSnapshot? = null
        private set

    @Volatile
    var cachedBatteryRestricted: Boolean? = null
        private set

    fun getSnapshot(): PermissionSnapshot {
        val accessibilityEnabled = isAccessibilityServiceEnabled()
        val serviceConnected = serviceHealthMonitor.healthState.value.isConnected
        val notificationsRequiredByOs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val notificationsGranted = areNotificationsAllowed()
        return PermissionSnapshot(
            isAccessibilityEnabled = accessibilityEnabled,
            isAccessibilityServiceConnected = serviceConnected,
            areNotificationsGranted = notificationsGranted,
            notificationsRequiredByOs = notificationsRequiredByOs
        ).also { cachedSnapshot = it }
    }

    fun warmCache() {
        getSnapshot()
        isIgnoringBatteryOptimizations()
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(context, PausaAccessibilityService::class.java)
        val enabledServices = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull() ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val rawComponent = splitter.next()
            val enabledComponent = ComponentName.unflattenFromString(rawComponent)
            if (enabledComponent != null && enabledComponent == expectedComponent) {
                return true
            }
        }
        return false
    }

    fun areNotificationsAllowed(): Boolean {
        val osPermissionGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return osPermissionGranted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        safeStartActivity(intent)
    }

    fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!safeStartActivity(intent)) {
            openAppDetailsSettings()
        }
    }

    fun openAppDetailsSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        safeStartActivity(intent)
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        val ignoring = runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)
        cachedBatteryRestricted = !ignoring
        return ignoring
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (!safeStartActivity(intent)) {
            openAppDetailsSettings()
        }
    }

    private fun safeStartActivity(intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
