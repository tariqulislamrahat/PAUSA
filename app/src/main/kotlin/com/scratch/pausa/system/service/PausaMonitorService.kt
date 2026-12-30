package com.scratch.pausa.system.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.scratch.pausa.MainActivity
import com.scratch.pausa.R
import com.scratch.pausa.accessibility.service.ServiceHealthMonitor
import com.scratch.pausa.core.common.DurationFormatter
import com.scratch.pausa.session.manager.SessionManager
import com.scratch.pausa.session.manager.SessionMonitorController
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ongoing foreground service active strictly while a voluntary focus session is running.
 * Prevents aggressive OEM background killers from stopping session monitoring when PAUSA
 * is minimized or swiped away from Recents, and keeps the session timer accurate.
 */
@AndroidEntryPoint
class PausaMonitorService : Service() {

    @Inject lateinit var sessionManager: SessionManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private var screenInteractive = true
    private var isInForeground = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    stopTickLoop()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenInteractive = true
                    startTickLoop()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!isInForeground) {
            val notification = buildNotification(
                remainingMs = sessionManager.state.value.remainingMs,
                scopeLabel = "Protection active"
            )
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                isInForeground = true
            }.onFailure {
                isInForeground = false
                stopSelf()
                return START_NOT_STICKY
            }
        }

        serviceScope.launch {
            // Never recursively re-trigger startForegroundService or reschedule WorkManager from inside itself!
            val state = sessionManager.restoreAndEvaluate(
                ensureMonitor = false,
                rescheduleExpiry = false
            )
            if (!state.isActive) {
                stopSelf()
                return@launch
            }
            if (screenInteractive) {
                startTickLoop()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isInForeground = false
        stopTickLoop()
        runCatching { unregisterReceiver(screenReceiver) }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startTickLoop() {
        if (tickJob?.isActive == true) return
        tickJob = serviceScope.launch {
            var lastNotificationText: String? = null
            while (isActive) {
                val state = sessionManager.evaluateTick()
                if (!state.isActive) {
                    stopSelf()
                    break
                }
                val modeLabel = state.activeSession?.mode?.label ?: "Active"
                val displayText = DurationFormatter.formatNotificationRemaining(state.remainingMs)
                if (displayText != lastNotificationText) {
                    lastNotificationText = displayText
                    updateNotification(state.remainingMs, "$modeLabel mode")
                }
                delay(DurationFormatter.msUntilNextSecond(state.remainingMs))
            }
        }
    }

    private fun stopTickLoop() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun updateNotification(remainingMs: Long, scopeLabel: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(remainingMs, scopeLabel))
        }
    }

    private fun buildNotification(remainingMs: Long, scopeLabel: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            1,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val timeText = if (remainingMs > 0L) {
            DurationFormatter.formatNotificationRemaining(remainingMs)
        } else {
            "Active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pausa)
            .setContentTitle("PAUSA · $scopeLabel")
            .setContentText(timeText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_monitor_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_monitor_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "pausa_active_monitor"
        private const val NOTIFICATION_ID = 4102

        fun start(context: Context) {
            val intent = Intent(context, PausaMonitorService::class.java)
            // Called only while MainActivity is visible; using startService() avoids Android 12+
            // ForegroundServiceDidNotStartInTimeException if stopService() races before onStartCommand().
            // onStartCommand() immediately promotes the service via startForeground().
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, PausaMonitorService::class.java)
            runCatching {
                context.stopService(intent)
            }
        }
    }
}

@Singleton
class AndroidSessionMonitorController @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val serviceHealthMonitor: ServiceHealthMonitor
) : SessionMonitorController {
    @Volatile
    private var lastStartAttemptMs: Long = 0L

    @Volatile
    private var startRequested: Boolean = false

    override fun ensureRunning() {
        // Android 12+ restricts background foreground-service starts.
        // PausaAccessibilityService (system-bound) and WorkManager handle background protection/expiry.
        if (!serviceHealthMonitor.isMainActivityVisible) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastStartAttemptMs != 0L && now - lastStartAttemptMs < 15_000L) return
        lastStartAttemptMs = now
        startRequested = true
        PausaMonitorService.start(context)
    }

    override fun stop() {
        lastStartAttemptMs = 0L
        if (!startRequested) return
        startRequested = false
        PausaMonitorService.stop(context)
    }
}
