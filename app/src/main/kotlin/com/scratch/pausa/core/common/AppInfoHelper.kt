package com.scratch.pausa.core.common

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class InstalledPackageMetadata(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val iconBitmap: ImageBitmap?,
    val versionName: String?
)

private data class CachedAppEntry(
    val lastUpdateTime: Long,
    val cachedAtElapsedMs: Long,
    val metadata: InstalledPackageMetadata
)

private data class CachedMissingEntry(
    val cachedAtElapsedMs: Long
)

@Singleton
class AppInfoHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val packageManager: PackageManager = context.packageManager
    private val metadataCache = ConcurrentHashMap<String, CachedAppEntry>()
    private val missingCache = ConcurrentHashMap<String, CachedMissingEntry>()

    @Volatile
    private var cachedSelfVersionName: String? = null

    @Volatile
    private var cachedSelfVersionCode: Long? = null

    fun resolveInstalledApp(
        supportedApp: SupportedApp,
        forceRefresh: Boolean = false
    ): InstalledPackageMetadata? {
        val nowElapsed = SystemClock.elapsedRealtime()
        for (pkg in supportedApp.packageNames) {
            if (!forceRefresh) {
                val cached = metadataCache[pkg]
                if (cached != null && nowElapsed - cached.cachedAtElapsedMs < CACHE_TTL_MS) {
                    return cached.metadata
                }
                val missing = missingCache[pkg]
                if (missing != null && nowElapsed - missing.cachedAtElapsedMs < CACHE_TTL_MS) {
                    continue
                }
            }

            val info = getPackageInfoOrNull(pkg) ?: run {
                metadataCache.remove(pkg)
                missingCache[pkg] = CachedMissingEntry(nowElapsed)
                continue
            }
            missingCache.remove(pkg)

            val cached = metadataCache[pkg]
            if (cached != null && cached.lastUpdateTime == info.lastUpdateTime) {
                metadataCache[pkg] = cached.copy(cachedAtElapsedMs = nowElapsed)
                return cached.metadata
            }
            val appInfo = info.applicationInfo ?: continue
            val label = runCatching {
                packageManager.getApplicationLabel(appInfo).toString()
            }.getOrDefault(supportedApp.displayName)
            val icon = runCatching {
                packageManager.getApplicationIcon(appInfo)
            }.getOrNull()
            val iconBitmap = icon?.let { drawable ->
                runCatching {
                    drawable.toBitmap(width = ICON_SIZE_PX, height = ICON_SIZE_PX).asImageBitmap()
                }.getOrNull()
            }
            val metadata = InstalledPackageMetadata(
                packageName = pkg,
                label = label,
                icon = icon,
                iconBitmap = iconBitmap,
                versionName = info.versionName
            )
            metadataCache[pkg] = CachedAppEntry(info.lastUpdateTime, nowElapsed, metadata)
            return metadata
        }
        return null
    }

    fun getSelfVersionName(): String {
        cachedSelfVersionName?.let { return it }
        val info = getPackageInfoOrNull(context.packageName)
        return (info?.versionName ?: "1.0.0").also { cachedSelfVersionName = it }
    }

    fun getSelfVersionCode(): Long {
        cachedSelfVersionCode?.let { return it }
        val info = getPackageInfoOrNull(context.packageName) ?: return 1L
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        return code.also { cachedSelfVersionCode = it }
    }

    fun warmSelfInfo() {
        getSelfVersionName()
        getSelfVersionCode()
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

    companion object {
        private const val CACHE_TTL_MS = 30_000L
        private const val ICON_SIZE_PX = 128
    }
}
