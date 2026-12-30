package com.scratch.pausa.system.lifecycle

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.scratch.pausa.session.manager.SessionExpiryScheduler
import com.scratch.pausa.session.manager.SessionManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Safety-net background reconciliation worker.
 * Never used for per-second countdown UI updates — only ensures session expiry is persisted
 * and notified if the app process is terminated or asleep when a session finishes.
 */
class SessionExpiryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface SessionExpiryEntryPoint {
        fun sessionManager(): SessionManager
    }

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            SessionExpiryEntryPoint::class.java
        )
        entryPoint.sessionManager().restoreAndEvaluate()
        return Result.success()
    }
}

@Singleton
class WorkManagerSessionExpiryScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context
) : SessionExpiryScheduler {

    companion object {
        private const val UNIQUE_WORK_NAME = "pausa_session_expiry_check"
    }

    override fun scheduleExpiryCheck(delayMs: Long) {
        val safeDelayMs = delayMs.coerceAtLeast(1_000L)
        val request = OneTimeWorkRequestBuilder<SessionExpiryWorker>()
            .setInitialDelay(safeDelayMs, TimeUnit.MILLISECONDS)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    override fun cancel() {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
