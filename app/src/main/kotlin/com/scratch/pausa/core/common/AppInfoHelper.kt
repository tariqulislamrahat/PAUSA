package com.scratch.pausa.core.common

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledPackageMetadata(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val versionName: String?
)

private data class CachedAppEntry(
    val lastUpdateTime: Long,
    val metadata: InstalledPackageMetadata
)

@Singleton
class AppInfoHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val packageManager: PackageManager = context.packageManager
    private val metadataCache = ConcurrentHashMap<String, CachedAppEntry>()

    fun resolveInstalledApp(supportedApp: SupportedApp): InstalledPackageMetadata? {
        for (pkg in supportedApp.packageNames) {
            val info = getPackageInfoOrNull(pkg) ?: run {
                metadataCache.remove(pkg)
                continue
            }
            val cached = metadataCache[pkg]
            if (cached != null && cached.lastUpdateTime == info.lastUpdateTime) {
                return cached.metadata
            }
            val appInfo = info.applicationInfo ?: continue
            val label = runCatching {
                packageManager.getApplicationLabel(appInfo).toString()
            }.getOrDefault(supportedApp.displayName)
            val icon = runCatching {
                packageManager.getApplicationIcon(appInfo)
            }.getOrNull()
            val metadata = InstalledPackageMetadata(
                packageName = pkg,
                label = label,
                icon = icon,
                versionName = info.versionName
            )
            metadataCache[pkg] = CachedAppEntry(info.lastUpdateTime, metadata)
            return metadata
        }
        return null
    }

    fun getSelfVersionName(): String {
        val info = getPackageInfoOrNull(context.packageName)
        return info?.versionName ?: "1.0.0"
    }

    fun getSelfVersionCode(): Long {
        val info = getPackageInfoOrNull(context.packageName) ?: return 1L
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun getPackageInfoOrNull(packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
        }.getOrNull()
    }
}
