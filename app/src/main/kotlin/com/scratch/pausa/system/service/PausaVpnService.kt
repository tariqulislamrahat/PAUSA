package com.scratch.pausa.system.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import androidx.core.app.NotificationCompat
import com.scratch.pausa.MainActivity
import com.scratch.pausa.R
import com.scratch.pausa.core.common.SupportedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class VpnBlockStatus(
    val isRunning: Boolean = false,
    val blockedPackages: Set<String> = emptySet()
)

/**
 * Local, offline, per-app sinkhole VpnService (requires NO INTERNET permission).
 *
 * Only the explicitly blocked social app package names are passed to
 * [VpnService.Builder.addAllowedApplication], so every other application on the device
 * bypasses this interface completely with zero traffic interception or latency.
 * Packets arriving on the TUN interface are drained and discarded in memory without
 * forwarding, inspection, or logging.
 */
class PausaVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()

    private var tunnelFd: ParcelFileDescriptor? = null
    private var drainJob: Job? = null
    private var activePackages: Set<String> = emptySet()
    private var isInForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_STOP
        if (action == ACTION_STOP) {
            tearDownAndStop()
            return START_NOT_STICKY
        }

        val requested = intent?.getStringArrayListExtra(EXTRA_BLOCKED_PACKAGES)
            ?.filter { it in SupportedApp.allPackageNames && it != packageName }
            ?.toSet()
            .orEmpty()

        if (requested.isEmpty()) {
            tearDownAndStop()
            return START_NOT_STICKY
        }

        if (!promoteToForeground(requested.size)) {
            tearDownAndStop()
            return START_NOT_STICKY
        }

        val applied = synchronized(stateLock) {
            if (tunnelFd != null && activePackages == requested) {
                true
            } else {
                establishForPackagesLocked(requested)
            }
        }
        if (!applied) {
            tearDownAndStop()
            return START_NOT_STICKY
        }
        updateNotification(requested.size)
        return START_NOT_STICKY
    }

    override fun onRevoke() {
        tearDownAndStop()
        super.onRevoke()
    }

    override fun onDestroy() {
        isInForeground = false
        synchronized(stateLock) {
            tearDownLocked()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun establishForPackagesLocked(requestedPackages: Set<String>): Boolean {
        // Guard against Android's rule that an empty allowlist routes ALL device traffic through the VPN.
        val builder = Builder()
            .setSession("PAUSA")
            .setMtu(1500)
            .addAddress(VPN_IPV4_ADDRESS, 32)
            .addRoute("0.0.0.0", 0)
            .addDnsServer(VPN_IPV4_DNS)
            .setBlocking(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        runCatching {
            builder.addAddress(VPN_IPV6_ADDRESS, 128)
            builder.addRoute("::", 0)
        }

        val addedPackages = LinkedHashSet<String>()
        for (pkg in requestedPackages.sorted()) {
            if (pkg == packageName) continue
            val added = runCatching {
                builder.addAllowedApplication(pkg)
                true
            }.getOrDefault(false)
            if (added) {
                addedPackages.add(pkg)
            }
        }

        if (addedPackages.isEmpty()) {
            return false
        }

        val newFd = runCatching { builder.establish() }.getOrNull() ?: return false

        // Atomic swap: replace active tunnel only after the new one is established.
        val previousJob = drainJob
        val previousFd = tunnelFd
        tunnelFd = newFd
        activePackages = addedPackages
        drainJob = startDrainLoop(newFd)

        previousJob?.cancel()
        runCatching { previousFd?.close() }

        _status.value = VpnBlockStatus(
            isRunning = true,
            blockedPackages = addedPackages
        )
        return true
    }

    private fun startDrainLoop(pfd: ParcelFileDescriptor): Job = serviceScope.launch {
        val fd = pfd.fileDescriptor
        val pollFd = StructPollfd().apply {
            this.fd = fd
            this.events = OsConstants.POLLIN.toShort()
        }
        val pollArray = arrayOf(pollFd)
        val buffer = ByteArray(4096)

        while (isActive) {
            try {
                val ready = Os.poll(pollArray, POLL_TIMEOUT_MS)
                if (ready <= 0) continue
                val revents = pollFd.revents.toInt()
                if ((revents and (OsConstants.POLLERR or OsConstants.POLLHUP or OsConstants.POLLNVAL)) != 0) {
                    break
                }
                if ((revents and OsConstants.POLLIN) != 0) {
                    // Drain and immediately discard packets for blocked apps (no forwarding or logging).
                    var fatalError = false
                    while (isActive) {
                        val bytesRead = try {
                            Os.read(fd, buffer, 0, buffer.size)
                        } catch (e: ErrnoException) {
                            if (e.errno == OsConstants.EAGAIN) {
                                0
                            } else if (e.errno == OsConstants.EINTR) {
                                continue
                            } else {
                                fatalError = true
                                -1
                            }
                        }
                        if (bytesRead <= 0) break
                    }
                    if (fatalError) break
                }
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.EINTR) continue
                break
            } catch (_: Exception) {
                break
            }
        }
    }

    private fun tearDownAndStop() {
        synchronized(stateLock) {
            tearDownLocked()
        }
        if (isInForeground) {
            isInForeground = false
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        }
        stopSelf()
    }

    private fun tearDownLocked() {
        val job = drainJob
        val fd = tunnelFd
        drainJob = null
        tunnelFd = null
        activePackages = emptySet()
        job?.cancel()
        runCatching { fd?.close() }
        _status.value = VpnBlockStatus(isRunning = false, blockedPackages = emptySet())
    }

    private fun promoteToForeground(blockedCount: Int): Boolean {
        if (isInForeground) return true
        val notification = buildNotification(blockedCount)
        return runCatching {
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
            true
        }.getOrDefault(false)
    }

    private fun updateNotification(blockedCount: Int) {
        if (!isInForeground) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, buildNotification(blockedCount))
        }
    }

    private fun buildNotification(blockedCount: Int): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            2,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val label = if (blockedCount == 1) {
            "Internet paused for 1 blocked app"
        } else {
            "Internet paused for $blockedCount blocked apps"
        }
        return NotificationCompat.Builder(this, PausaMonitorService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pausa)
            .setContentTitle("PAUSA Network Guard")
            .setContentText(label)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun ensureChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            PausaMonitorService.CHANNEL_ID,
            getString(R.string.notification_channel_monitor_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_monitor_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_APPLY_RULES = "com.scratch.pausa.action.APPLY_VPN_RULES"
        const val ACTION_STOP = "com.scratch.pausa.action.STOP_VPN"
        const val EXTRA_BLOCKED_PACKAGES = "extra_blocked_packages"

        private const val NOTIFICATION_ID = 4103
        private const val POLL_TIMEOUT_MS = 250
        private const val VPN_IPV4_ADDRESS = "10.215.173.1"
        private const val VPN_IPV4_DNS = "10.215.173.2"
        private const val VPN_IPV6_ADDRESS = "fd00:1:fd00:1::1"

        private val _status = MutableStateFlow(VpnBlockStatus())
        val status: StateFlow<VpnBlockStatus> = _status.asStateFlow()

        fun applyRules(context: Context, packages: Set<String>) {
            val intent = Intent(context, PausaVpnService::class.java).apply {
                action = ACTION_APPLY_RULES
                putStringArrayListExtra(EXTRA_BLOCKED_PACKAGES, ArrayList(packages.sorted()))
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            // Use stopService so background session expiry never hits Android 12+ startService limits.
            if (!_status.value.isRunning) return
            val intent = Intent(context, PausaVpnService::class.java)
            runCatching {
                context.stopService(intent)
            }
        }
    }
}
