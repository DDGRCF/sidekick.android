package dev.ddgrcf.sidekick.service

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.android.AndroidEntryPoint
import dev.ddgrcf.sidekick.MainActivity
import dev.ddgrcf.sidekick.SidekickApp
import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SecretPrefs
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun needsWorkLock(connection: ConnectionState, working: Int): Boolean =
    connection == ConnectionState.CONNECTED && working > 0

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
    lateinit var ntfySubscriber: NtfySubscriber

    @Inject
    lateinit var secretStore: SecretStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val callbackRegistered = AtomicBoolean(false)
    @Volatile
    private var activeDefaultNetwork: Network? = null
    private val initialNetworkSeen = AtomicBoolean(false)
    private val foregroundStarted = AtomicBoolean(false)
    private val discoveryStarted = AtomicBoolean(false)
    private val liveUpdaterStarted = AtomicBoolean(false)
    @Volatile
    private var lastForegroundSig: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (foregroundStarted.compareAndSet(false, true)) {
            startForeground(FOREGROUND_NOTIF_ID, buildStaticTunnelNotification(starting = true))
            startWorkLock()
        }
        coordinator.start()
        notifier.start()
        startSessionDiscovery()
        startForegroundLiveUpdater()

        registerNetworkObserver()
        socketManager.start(scope)
        ntfySubscriber.start(scope)
        return START_STICKY
    }

    private fun startWorkLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        scope.launch {
            val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sidekick:relay").apply {
                setReferenceCounted(false)
            }
            try {
                combine(socketManager.connectionState, notifier.liveActivities) { conn, activities ->
                    needsWorkLock(conn, activities.values.count { it.state == SessionActivityState.WORKING })
                }.distinctUntilChanged().collect { needed ->
                    if (needed) lock.acquire(WAKE_LOCK_TIMEOUT_MS)
                    else if (lock.isHeld) lock.release()
                }
            } finally {
                if (lock.isHeld) lock.release()
            }
        }
    }

    // Android 15+ gives timed foreground service types (dataSync, mediaProcessing) a runtime
    // quota; when it runs out the system requires the service to stop itself and kills the
    // process with ForegroundServiceDidNotStopInTimeException otherwise. The tunnel declares
    // `specialUse`, which has no quota, but the callbacks stay so a future type change degrades
    // to a clean stop (onDestroy tears the socket, wake lock and observers down) instead of a
    // crash. `ReconnectWorker` brings the tunnel back on its next 15-minute pass.
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int) = stopAfterTimeout(startId)

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    override fun onTimeout(startId: Int, fgsType: Int) = stopAfterTimeout(startId)

    private fun stopAfterTimeout(startId: Int) {
        Log.w(TAG, "foreground service timeout (startId=$startId); stopping the relay tunnel")
        stopSelf()
    }

    private fun openMainPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            FOREGROUND_NOTIF_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildStaticTunnelNotification(subText: String = "", starting: Boolean = false): Notification {
        return connectionNotification(
            this, openMainPendingIntent(),
            if (starting) tr(R.string.docklet_connecting) else tr(R.string.docklet_connected),
            if (starting) tr(R.string.docklet_checking_connection) else tr(R.string.docklet_encrypted_connection_active),
            subText,
        )
    }

    private fun startForegroundLiveUpdater() {
        if (!liveUpdaterStarted.compareAndSet(false, true)) return
        scope.launch {
            LivePromotion.refresh(this@RelayForegroundService)
            combine(
                socketManager.connectionState,
                notifier.liveActivities,
                secretStore.prefs,
            ) { connState, _, prefs ->
                Triple(connState, prefs, if (prefs.notifyLiveStatus) notifier.liveWorkSummary() else LiveWorkSummary())
            }
                .combine(LivePromotion.allowed) { state, allowed -> state to allowed }
                .distinctUntilChanged()
                .conflate()
                .collect { (state, allowed) ->
                    val (connState, prefs, summary) = state
                    val (sig, notif) = buildLiveForegroundNotification(connState, prefs, summary, allowed)
                    if (sig != lastForegroundSig) {
                        runCatching {
                            getSystemService(NotificationManager::class.java)?.notify(FOREGROUND_NOTIF_ID, notif)
                        }.onSuccess { lastForegroundSig = sig }
                            .onFailure { Log.w(TAG, tr(R.string.docklet_could_not_update_the_persistent_notification), it) }
                    }
                    delay(400L)
                }
        }
    }

    private fun buildLiveForegroundNotification(
        connState: ConnectionState,
        prefs: SecretPrefs,
        summary: LiveWorkSummary,
        allowed: Boolean,
    ): Pair<String, Notification> {
        val hostLabel = if (prefs.bridgeNames.size > 1) tr(R.string.docklet_computers, prefs.bridgeNames.size) else ""

        if (connState != ConnectionState.CONNECTED) {
            val statusLabel = when (connState) {
                ConnectionState.CONNECTING -> tr(R.string.docklet_reconnecting_to_relay)
                ConnectionState.OFFLINE -> tr(R.string.docklet_relay_disconnected_waiting_for_network)
                else -> tr(R.string.docklet_waiting_for_encrypted_connection)
            }
            val sig = "conn:${connState.name}:$hostLabel"
            val notif = connectionNotification(
                this, openMainPendingIntent(),
                if (connState == ConnectionState.OFFLINE) tr(R.string.docklet_offline) else tr(R.string.docklet_connecting),
                statusLabel, hostLabel, connecting = connState == ConnectionState.CONNECTING,
            )
            return sig to notif
        }

        if (!prefs.notifyLiveStatus) {
            val sig = "static:$hostLabel"
            return sig to buildStaticTunnelNotification(subText = hostLabel)
        }

        val primary = summary.primarySession
        if (primary == null) {
            val idleCount = summary.idleCount
            val body = if (idleCount > 0) tr(R.string.docklet_idle_online_sessions, idleCount) else tr(R.string.docklet_encrypted_connection_ready)
            val sig = "idle:$hostLabel:$idleCount"
            val notif = connectionNotification(this, openMainPendingIntent(), tr(R.string.docklet_connected), body, hostLabel)
            return sig to notif
        }

        val targetIntent = if (primary.bridgeId.isNotBlank() && primary.sid.isNotBlank()) {
            notifier.buildDeepLinkPendingIntent(primary.bridgeId, primary.sid)
        } else {
            openMainPendingIntent()
        }

        val card = summary.liveCard(prefs.notifyPreview, prefs.bridgeNames.notificationHost(primary.bridgeId))
        val sig = "${primary.key}|$allowed|$card"
        return sig to card.notification(this, targetIntent, allowed)
    }

    private fun registerNetworkObserver() {
        if (!callbackRegistered.compareAndSet(false, true)) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val prev = activeDefaultNetwork
                activeDefaultNetwork = network
                (application as? SidekickApp)?.snapshot?.network(if (prev == null) "up" else "switch")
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
                    (application as? SidekickApp)?.snapshot?.network("lost")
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
            socketManager.connectionState.collectLatest { state ->
                if (state != ConnectionState.CONNECTED) return@collectLatest
                while (isActive) {
                    discoverSessions()
                    delay(DISCOVERY_INTERVAL_MS)
                }
            }
        }
        scope.launch {
            socketManager.peerStatus.collect { (bridgeId, online) ->
                coordinator.onPeerStatus(bridgeId, online)
                if (online && socketManager.connectionState.value == ConnectionState.CONNECTED) {
                    launch { discoverSessions(bridgeId) }
                }
            }
        }
    }

    private val discovering = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private suspend fun discoverSessions(only: String? = null) {
        val bridgeIds = secretStore.current().peerPins.keys
        coroutineScope {
            for (bridgeId in bridgeIds) {
                if (only != null && only != bridgeId) continue
                launch {
                    if (!discovering.add(bridgeId)) return@launch
                    try {
                        val sessions = withTimeoutOrNull(10_000L) {
                            runCatching { repository.refreshSessions(bridgeId) }.getOrNull()
                        } ?: return@launch
                        coordinator.setNotifyDemands(bridgeId, sessions.filter { it.live }.map { it.id }.toSet())
                    } finally {
                        discovering.remove(bridgeId)
                    }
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
        ntfySubscriber.stop()
        socketManager.stop()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "SidekickForeground"

        internal const val FOREGROUND_NOTIF_ID = 101

        // Each continuous working period has a hard cap. Idle and offline release immediately.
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
