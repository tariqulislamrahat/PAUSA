package com.scratch.pausa.core.common

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface TimeProvider {
    fun wallTimeMs(): Long
    fun elapsedRealtimeMs(): Long
    fun bootCount(): Int
}

@Singleton
class SystemTimeProvider @Inject constructor(
    @param:ApplicationContext private val context: Context
) : TimeProvider {
    override fun wallTimeMs(): Long = System.currentTimeMillis()

    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    override fun bootCount(): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
}
