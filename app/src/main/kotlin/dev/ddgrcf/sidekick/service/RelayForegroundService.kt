package dev.ddgrcf.sidekick.service

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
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
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@AndroidEntryPoint
class RelayForegroundService : Service() {
    @Inject
    lateinit var socketManager: RelaySocketManager

    @Inject
    lateinit var repository: SessionRepository

    @Inject
    lateinit var coordinator: SessionSubscriptionCoordinator

    @Inject
    lateinit var notifier: AgentEventNotifier

    @Inject
    lateinit var secretStore: SecretStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val callbackRegistered = AtomicBoolean(false)
    @Volatile
    private var activeDefaultNetwork: Network? = null
    private val initialNetworkSeen = AtomicBoolean(false)
    private var wakeLock: PowerManager.WakeLock? = null
    private val discoveryStarted = AtomicBoolean(false)

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
            .setContentTitle("Sidekick Remote")
            .setContentText("Encrypted bridge tunnel active")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setOngoing(true)
            .build()
        startForeground(101, notification)
        coordinator.start()
        notifier.start()
        startSessionDiscovery()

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
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val prev = activeDefaultNetwork
                activeDefaultNetwork = network
                if (!initialNetworkSeen.compareAndSet(false, true)) {
                    if (prev == null) {
                        socketManager.reconnectNow(resetActiveSocket = false)
                    } else if (prev != network) {
                        socketManager.reconnectNow(resetActiveSocket = true)
                    }
                }
            }

            override fun onLost(network: Network) {
                if (activeDefaultNetwork == network) {
                    activeDefaultNetwork = null
                    socketManager.reconnectNow(resetActiveSocket = true)
                }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(cb)
            connectivityManager = cm
            networkCallback = cb
        }
    }

    /**
     * Background session discovery: without it the phone only learns about sessions
     * while the user browses the bridge screen, so agents started from the terminal
     * could finish without ever reaching the notifier. Every live session gets a
     * lightweight STREAM_NOTIFY subscription through the coordinator (RPC sessions
     * stream runtime lifecycle events; mux sessions only watch metadata/hooks
     * without PTY or message traffic).
     */
    private fun startSessionDiscovery() {
        if (!discoveryStarted.compareAndSet(false, true)) return
        scope.launch {
            // Re-discover immediately on every (re)connect: bridge state may have
            // changed while the tunnel was down, and subscriptions died with it.
            socketManager.connectionState.collect { state ->
                if (state == ConnectionState.CONNECTED) {
                    discoverSessions()
                }
            }
        }
        scope.launch {
            // Bridge offline/online transitions invalidate server-side subscription
            // state independently of the tunnel; online also accelerates discovery
            // of whatever sessions started while the bridge was away.
            socketManager.peerStatus.collect { (bridgeId, online) ->
                coordinator.onPeerStatus(bridgeId, online)
                if (online && socketManager.connectionState.value == ConnectionState.CONNECTED) {
                    discoverSessions()
                }
            }
        }
        scope.launch {
            while (isActive) {
                delay(DISCOVERY_INTERVAL_MS)
                if (socketManager.connectionState.value == ConnectionState.CONNECTED) {
                    discoverSessions()
                }
            }
        }
    }

    private suspend fun discoverSessions() {
        val bridgeIds = secretStore.current().peerPins.keys
        coroutineScope {
            for (bridgeId in bridgeIds) {
                launch {
                    val sessions = withTimeoutOrNull(10_000L) {
                        runCatching { repository.refreshSessions(bridgeId) }.getOrNull()
                    } ?: return@launch
                    val liveIds = sessions
                        .filter { it.live }
                        .map { it.id }
                        .toSet()
                    coordinator.setNotifyDemands(bridgeId, liveIds)
                }
            }
        }
        // A bridge that was offline during an earlier pass yields no demand-set
        // change once it returns, so StateFlow alone would never retry its
        // subscriptions — force a reconcile after every discovery round.
        coordinator.reconcileNow()
    }

    override fun onDestroy() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            runCatching { cm.unregisterNetworkCallback(cb) }
        }
        connectivityManager = null
        networkCallback = null
        activeDefaultNetwork = null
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

        // How often live sessions are rediscovered in the background. Sessions
        // started from the terminal surface to the notifier with at most this much
        // latency; phone-started sessions are effectively immediate because the
        // user is looking at the session screen anyway.
        private const val DISCOVERY_INTERVAL_MS = 3L * 60L * 1000L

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
