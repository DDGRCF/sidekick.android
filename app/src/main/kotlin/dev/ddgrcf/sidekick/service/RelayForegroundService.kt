package dev.ddgrcf.sidekick.service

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
import dev.ddgrcf.sidekick.R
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

internal fun LiveWorkSummary.countLabel(): String = buildList {
    if (approvalCount > 0) add("$approvalCount 待审批")
    if (inputCount > 0) add("$inputCount 待回答")
    if (errorCount > 0) add("$errorCount 异常")
    if (workingCount > 0) add("$workingCount 运行中")
}.joinToString(" · ")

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
        val builder = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
            .setContentTitle("Sidekick 远程工作台")
            .setContentText(if (starting) "正在检查连接…" else "加密通道运行中")
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setColor(NotificationVisuals.COLOR_NEUTRAL_SLATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openMainPendingIntent())
        if (subText.isNotBlank()) {
            builder.setSubText(subText)
        }
        return builder.build()
    }

    private fun startForegroundLiveUpdater() {
        if (!liveUpdaterStarted.compareAndSet(false, true)) return
        scope.launch {
            combine(
                socketManager.connectionState,
                notifier.liveActivities,
                secretStore.prefs,
            ) { connState, _, prefs ->
                Triple(connState, prefs, if (prefs.notifyLiveStatus) notifier.liveWorkSummary() else LiveWorkSummary())
            }
                .distinctUntilChanged()
                .conflate()
                .collect { (connState, prefs, summary) ->
                    val (sig, notif) = buildLiveForegroundNotification(connState, prefs, summary)
                    if (sig != lastForegroundSig) {
                        if (lastForegroundSig.isEmpty()) logPromotionDiagnostics()
                        runCatching {
                            getSystemService(NotificationManager::class.java)?.notify(FOREGROUND_NOTIF_ID, notif)
                        }.onSuccess { lastForegroundSig = sig }
                            .onFailure { Log.w(TAG, "常驻通知更新失败", it) }
                    }
                    delay(400L)
                }
        }
    }

    /** `Notification.Builder.setRequestPromotedOngoing` — added in API 36.1. */
    private val requestPromotedOngoingMethod: java.lang.reflect.Method? by lazy {
        runCatching {
            Notification.Builder::class.java
                .getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
        }.getOrNull()
    }

    /** Returns true when the promotion request was actually applied. */
    private fun requestPromotedOngoing(builder: Notification.Builder): Boolean {
        val method = requestPromotedOngoingMethod
        if (method == null) {
            // API 36: the platform decides on its own; nothing to request.
            return false
        }
        return runCatching { method.invoke(builder, true) }
            .onFailure { Log.w(TAG, "setRequestPromotedOngoing 调用失败", it) }
            .isSuccess
    }

    /**
     * Logs once per notification-signature change why a live update may not show up.
     * OEM Android builds (notably vivo OriginOS) report `canPostPromotedNotifications()`
     * as false and drop promoted requests silently, so without this there is no way
     * to tell "our bug" from "the ROM refuses".
     */
    private fun logPromotionDiagnostics() {
        if (Build.VERSION.SDK_INT < 36) return
        runCatching {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            Log.i(
                TAG,
                "LiveUpdate 诊断: canPost=${nm.canPostPromotedNotifications()} " +
                    "sdk=${Build.VERSION.SDK_INT} manufacturer=${Build.MANUFACTURER}",
            )
        }
    }

    private fun buildLiveForegroundNotification(
        connState: ConnectionState,
        prefs: SecretPrefs,
        summary: LiveWorkSummary,
    ): Pair<String, Notification> {
        val hostNames = prefs.bridgeNames.values.filter { it.isNotBlank() }.distinct()
        val hostLabel = if (hostNames.size == 1) hostNames.first() else ""

        if (connState != ConnectionState.CONNECTED) {
            val statusLabel = when (connState) {
                ConnectionState.CONNECTING -> "正在重连中继服务器…"
                ConnectionState.OFFLINE -> "中继未连接 · 等待网络恢复"
                else -> "加密通道等待中"
            }
            val sig = "conn:${connState.name}:$hostLabel"
            val notif = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
                .setContentTitle(if (connState == ConnectionState.OFFLINE) "Sidekick · 离线" else "Sidekick · 连接中")
                .setContentText(statusLabel)
                .setSmallIcon(R.drawable.ic_stat_sidekick)
                .setColor(NotificationVisuals.COLOR_NEUTRAL_SLATE)
                .apply { if (connState == ConnectionState.CONNECTING) setProgress(0, 0, true) }
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openMainPendingIntent())
                .apply {
                    if (hostLabel.isNotBlank()) setSubText(hostLabel)
                }
                .build()
            return sig to notif
        }

        if (!prefs.notifyLiveStatus) {
            val sig = "static:$hostLabel"
            return sig to buildStaticTunnelNotification(subText = hostLabel)
        }

        val primary = summary.primarySession
        if (primary == null || (primary.state == SessionActivityState.IDLE && summary.errorCount == 0)) {
            val idleCount = summary.idleCount
            val body = if (idleCount > 0) "$idleCount 个在线会话空闲" else "加密通道已就绪"
            val sig = "idle:$hostLabel:$idleCount"
            val notif = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
                .setContentTitle("Sidekick 已连接")
                .setContentText(body)
                .setSmallIcon(R.drawable.ic_stat_sidekick)
                .setColor(NotificationVisuals.COLOR_NEUTRAL_SLATE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openMainPendingIntent())
                .apply {
                    if (hostLabel.isNotBlank()) setSubText(hostLabel)
                }
                .build()
            return sig to notif
        }

        val toolDisplay = NotificationVisuals.displayToolName(primary.tool)
        val bridgeName = prefs.bridgeNames[primary.bridgeId].orEmpty()
        val subText = NotificationVisuals.formatNotificationSubText(bridgeName, primary.cwd.takeIf { prefs.notifyPreview }.orEmpty())
        val (headline, detail, colorInt, chipText, promoteLive) = when (primary.state) {
            SessionActivityState.APPROVAL -> Quintuple(
                "等待审批 · $toolDisplay",
                primary.statusText.ifBlank { "需要确认工具执行权限" },
                NotificationVisuals.COLOR_APPROVAL_AMBER,
                "待审批",
                true,
            )
            SessionActivityState.INPUT -> Quintuple(
                "等你回答 · $toolDisplay",
                primary.statusText.ifBlank { "等待你的选择" },
                NotificationVisuals.COLOR_INPUT_INDIGO,
                "等你回",
                true,
            )
            SessionActivityState.WORKING -> Quintuple(
                "$toolDisplay 工作中",
                primary.statusText.ifBlank { primary.title.ifBlank { "正在处理…" } },
                NotificationVisuals.COLOR_WORKING_BLUE,
                "工作中",
                true,
            )
            SessionActivityState.ERROR -> Quintuple(
                "$toolDisplay 异常中断",
                primary.statusText.ifBlank { "点击查看会话异常详情" },
                NotificationVisuals.COLOR_ERROR_CORAL,
                "异常",
                false,
            )
            SessionActivityState.IDLE -> Quintuple(
                "Sidekick 已连接",
                "加密通道运行中",
                NotificationVisuals.COLOR_NEUTRAL_SLATE,
                "",
                false,
            )
        }

        val counts = summary.countLabel()
        val multiple = summary.approvalCount + summary.inputCount + summary.errorCount + summary.workingCount > 1
        val title = if (multiple) counts else headline
        val text = if (prefs.notifyPreview) {
            listOfNotNull(headline.takeIf { multiple }, primary.title, detail)
                .filter { it.isNotBlank() }.distinct().joinToString(" · ").take(240)
        } else if (multiple) headline else "点按查看会话"

        val targetIntent = if (primary.bridgeId.isNotBlank() && primary.sid.isNotBlank()) {
            notifier.buildDeepLinkPendingIntent(primary.bridgeId, primary.sid)
        } else {
            openMainPendingIntent()
        }

        val builder = Notification.Builder(this, SidekickApp.CHANNEL_RELAY)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_sidekick)
            .setLargeIcon(NotificationVisuals.agentIcon(this@RelayForegroundService, primary.tool))
            .setColor(colorInt)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(targetIntent)
        if (Build.VERSION.SDK_INT < 36 || !promoteLive) {
            builder.setStyle(Notification.BigTextStyle().bigText(text))
        }

        if (subText.isNotBlank()) {
            builder.setSubText(subText)
        }
        if (promoteLive && primary.sinceMs > 0L) {
            builder.setWhen(primary.sinceMs)
            builder.setShowWhen(true)
            builder.setUsesChronometer(true)
        }
        if (promoteLive && Build.VERSION.SDK_INT >= 36) {
            // The style and the status-bar chip exist on API 36 itself, so they must
            // not share a try-block with the promotion request: one failure used to
            // silently drop the chip text too.
            runCatching {
                builder.setStyle(
                    Notification.ProgressStyle()
                        .setProgressIndeterminate(true)
                        .setStyledByProgress(true)
                        .setProgressTrackerIcon(NotificationVisuals.agentIcon(this@RelayForegroundService, primary.tool)),
                )
                if (chipText.isNotBlank()) {
                    builder.setShortCriticalText(chipText)
                }
            }.onFailure { Log.w(TAG, "ProgressStyle 设置失败，退回普通通知", it) }

            // `setRequestPromotedOngoing` only exists from API 36.1. Calling it
            // directly on an API 36 device throws NoSuchMethodError; reflect so the
            // request is skipped there instead of killing the whole builder chain.
            requestPromotedOngoing(builder)
        }

        val sig = "${primary.key}|${primary.tool}|${primary.state}|$title|$text|$subText|${primary.sinceMs}|${Build.VERSION.SDK_INT >= 36}"
        return sig to builder.build()
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )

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

        private const val FOREGROUND_NOTIF_ID = 101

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
