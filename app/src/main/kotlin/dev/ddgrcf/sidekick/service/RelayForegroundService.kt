package dev.ddgrcf.sidekick.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.IBinder
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.android.AndroidEntryPoint
import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@AndroidEntryPoint
class RelayForegroundService : Service() {
    @Inject
    lateinit var socketManager: RelaySocketManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val callbackRegistered = AtomicBoolean(false)
    private val initialNetworkSeen = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
            .setContentTitle("Sidekick Remote")
            .setContentText("Encrypted bridge tunnel active")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
        startForeground(101, notification)

        // Partial wake lock with a timeout, re-acquired on every service (re)start.
        // Without it the CPU can sleep with the screen off even though the foreground
        // service keeps the process alive, and the WSS connection silently stalls —
        // which reads exactly like "connection keeps dropping" on the phone.
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && wakeLock?.isHeld != true) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sidekick:relay").apply {
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }

        registerNetworkObserver()
        socketManager.start(scope)
        return START_STICKY
    }

    private fun registerNetworkObserver() {
        if (!callbackRegistered.compareAndSet(false, true)) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (initialNetworkSeen.compareAndSet(false, true)) return
                socketManager.reconnectNow(resetActiveSocket = true)
            }

            override fun onLost(network: Network) {
                socketManager.reconnectNow(resetActiveSocket = true)
            }
        }
        runCatching {
            cm.registerNetworkCallback(req, cb)
            connectivityManager = cm
            networkCallback = cb
        }
    }

    override fun onDestroy() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        connectivityManager = null
        networkCallback = null
        callbackRegistered.set(false)
        socketManager.stop()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        // Timed release per remote-sync-android.md §8; the periodic ReconnectWorker
        // and foreground usage re-acquire it through onStartCommand.
        private const val WAKE_LOCK_TIMEOUT_MS = 30L * 60L * 1000L

        fun start(context: Context) {
            val intent = Intent(context, RelayForegroundService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RelayForegroundService::class.java))
        }

        fun scheduleReconnectWorker(context: Context) {
            val req = PeriodicWorkRequestBuilder<ReconnectWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "sidekick_reconnect",
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }
    }
}

class ReconnectWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        runCatching { RelayForegroundService.start(applicationContext) }
        return Result.success()
    }
}
