package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.SubscribeRequest
import dev.ddgrcf.sidekick.proto.v1.UnsubscribeRequest
import dev.ddgrcf.sidekick.util.ChatTrace
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/**
 * Single owner of all bridge session subscriptions.
 *
 * The bridge keeps exactly one subscription per (peer, session): a new subscribe
 * replaces the previous one. Before this coordinator existed the foreground UI
 * and the background notification listener would have clobbered each other —
 * e.g. a periodic background re-subscribe with STREAM_NOTIFY would have silently
 * cut off the message stream of the session the user was watching.
 *
 * Demands come from two independent sources and are unioned here:
 * - content demand: the session screen currently being viewed (messages/screen)
 * - notify demand: the background service watching live RPC sessions
 *
 * Reconciliation is idempotent and re-runs on every reconnect, because bridge-side
 * subscriptions die with the noise connection.
 */
@Singleton
class SessionSubscriptionCoordinator @Inject constructor(
    private val socketManager: RelaySocketManager,
    private val db: SidekickDatabase,
) {
    data class ContentDemand(
        val bridgeId: String,
        val sid: String,
        val streams: List<Stream>,
        val convId: String,
        val generation: Long = 0L,
    )

    /** Emitted after a subscribe round trip succeeded, i.e. a new subscription generation. */
    data class SubscriptionEstablished(
        val bridgeId: String,
        val sid: String,
        val convId: String,
        val streams: List<Stream>,
    )

    internal data class Applied(
        val streams: List<Stream>,
        val convId: String,
        val generation: Long = 0L,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)
    private val nextContentGen = AtomicLong(0L)

    private val contentDemands = kotlinx.coroutines.flow.MutableStateFlow<Map<String, ContentDemand>>(emptyMap())
    private val notifyDemandsByBridge = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    // Manual reconcile trigger: StateFlow-demands alone cannot express "try again"
    // when nothing changed (e.g. a bridge came back online and its subscriptions
    // failed earlier), so the discovery loop bumps this after every pass.
    private val reconcileTrigger = kotlinx.coroutines.flow.MutableStateFlow(0)

    // key = "bridgeId:sid" -> streams currently applied bridge-side. Only mutated
    // inside synchronized blocks; reconciliation itself is serialized on `mu`.
    private val mu = Any()
    private val applied = HashMap<String, Applied>()
    private val _established =
        kotlinx.coroutines.flow.MutableSharedFlow<SubscriptionEstablished>(extraBufferCapacity = 32)

    /**
     * A successful subscribe starts a new generation on the bridge: `event_seq` and draft
     * revisions restart, so listeners must drop their baselines and resync. Without this signal a
     * reconnect left the old baselines in place and every event of the new generation was
     * discarded as stale until its counter passed the old high-water mark.
     */
    val established: kotlinx.coroutines.flow.SharedFlow<SubscriptionEstablished> =
        _established.asSharedFlow()
    private val offlineBridges = HashSet<String>()
    private val helloDone = HashSet<String>()
    private val helloLocks = ConcurrentHashMap<String, Mutex>()
    private val sessionLocks = ConcurrentHashMap<String, Mutex>()
    private var wasConnected = false
    private val retrying = ConcurrentHashMap.newKeySet<ContentDemand>()

    // 前台订阅失败时独立重试，避免等待设备发现周期。切换会话后原任务自行失效。
    private fun retryForeground(demand: ContentDemand?) {
        if (demand == null || !retrying.add(demand)) return
        scope.launch {
            val k = key(demand.bridgeId, demand.sid)
            try {
                for (wait in listOf(500L, 1500L, 4000L)) {
                    kotlinx.coroutines.delay(wait)
                    if (contentDemands.value[k] != demand || socketManager.connectionState.value != ConnectionState.CONNECTED) break
                    if (synchronized(mu) { demand.bridgeId in offlineBridges ||
                            !shouldApplySubscription(applied[k], demand.streams, demand.convId, demand.generation) }) break
                    applySubscription(k, demand)
                }
            } finally {
                retrying.remove(demand)
            }
        }
    }

    private fun lockFor(key: String): Mutex = sessionLocks.getOrPut(key) { Mutex() }

    private fun helloLockFor(bridgeId: String): Mutex = helloLocks.getOrPut(bridgeId) { Mutex() }

    /** Records that Hello was already exchanged on the current connection (e.g. via BridgeViewModel). */
    fun markHelloDone(bridgeId: String) {
        if (bridgeId.isBlank()) return
        synchronized(mu) {
            if (wasConnected || socketManager.connectionState.value == ConnectionState.CONNECTED) {
                helloDone.add(bridgeId)
            }
        }
    }

    fun start() {
        if (!started.compareAndSet(false, true)) return
        // High-priority lane: foreground content subscriptions run immediately on their own
        // collector so background discovery / notify batches never head-of-line block them.
        scope.launch {
            combine(
                socketManager.connectionState,
                contentDemands,
                reconcileTrigger,
            ) { conn, content, _ -> conn to content }
                .collect { (conn, content) ->
                    if (!handleConnectionState(conn)) return@collect
                    reconcileContent(content)
                }
        }
        // Background lane: live-session notify subscriptions and stale cleanup run concurrently
        // with bounded parallelism per bridge.
        scope.launch {
            combine(
                socketManager.connectionState,
                notifyDemandsByBridge,
                reconcileTrigger,
            ) { conn, notify, _ -> conn to notify }
                .collect { (conn, notify) ->
                    if (!handleConnectionState(conn)) return@collect
                    reconcileNotifyAndStale(contentDemands.value, notify)
                }
        }
    }

    private fun handleConnectionState(conn: ConnectionState): Boolean = synchronized(mu) {
        if (conn != ConnectionState.CONNECTED) {
            // Bridge-side subscriptions are tied to the noise connection;
            // everything must be re-applied on the next connect.
            applied.clear()
            offlineBridges.clear()
            helloDone.clear()
            wasConnected = false
            return@synchronized false
        }
        if (!wasConnected) {
            applied.clear()
            wasConnected = true
        }
        true
    }

    /**
     * Announces this client's capabilities on a bridge connection, once per connection.
     * Returns false when the bridge does not support chat identity — the caller must then
     * skip subscribing rather than fall back to an unsequenced stream.
     */
    private suspend fun ensureHello(bridgeId: String): Boolean {
        if (synchronized(mu) { helloDone.contains(bridgeId) }) return true
        return helloLockFor(bridgeId).withLock {
            if (synchronized(mu) { helloDone.contains(bridgeId) }) return@withLock true
            val resp = runCatching {
                socketManager.request(bridgeId, timeoutMs = 10_000L) { id ->
                    Frame(
                        id = id,
                        hello = dev.ddgrcf.sidekick.proto.v1.Hello(
                            agent = "sidekick-android/0.1.0",
                            capabilities = listOf("terminal", "history", CHAT_IDENTITY_CAP, NATIVE_PTY_CAP),
                        ),
                    )
                }
            }.getOrElse {
                ChatTrace.w("sub", "hello request failed bridge=${bridgeId.take(8)}: ${it.message}")
                return@withLock false
            }
            val hello = resp.hello
            if (hello == null || CHAT_IDENTITY_CAP !in hello.capabilities) {
                ChatTrace.e(
                    "sub",
                    "bridge=${bridgeId.take(8)} does not announce $CHAT_IDENTITY_CAP " +
                        "(agent='${hello?.agent}' caps=${hello?.capabilities}); refusing to subscribe",
                )
                return@withLock false
            }
            synchronized(mu) { helloDone.add(bridgeId) }
            ChatTrace.i("sub", "hello ok bridge=${bridgeId.take(8)} agent='${hello.agent}'")
            true
        }
    }

    /** Force a reconciliation pass even when no demand changed (retry after failures). */
    fun reconcileNow() {
        reconcileTrigger.update { it + 1 }
    }

    /**
     * Bridge online/offline transitions from the relay: offline kills every
     * server-side subscription for that bridge (noise sessions are dropped), so
     * the applied records must go with them — otherwise reconciliation would
     * skip re-subscribing forever and background notifications silently die.
     * Online triggers an immediate reconcile so subscriptions return without
     * waiting for the next discovery tick.
     */
    fun onPeerStatus(bridgeId: String, online: Boolean) {
        if (bridgeId.isBlank()) return
        synchronized(mu) {
            val prefix = "$bridgeId:"
            applied.keys.filter { it.startsWith(prefix) }.forEach { applied.remove(it) }
            // The bridge drops its `peerHello` entry together with the peer, so a cached "already
            // announced" flag here makes every later subscribe get refused until the tunnel itself
            // drops — and a tunnel drop is exactly what does not happen on a bridge restart.
            helloDone.remove(bridgeId)
            if (online) {
                offlineBridges.remove(bridgeId)
            } else {
                offlineBridges.add(bridgeId)
            }
        }
        if (online) {
            reconcileNow()
        }
    }

    fun setContentDemand(bridgeId: String, sid: String, streams: List<Stream>, convId: String) {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val key = key(bridgeId, sid)
        var prev: ContentDemand? = null
        var next: ContentDemand? = null
        contentDemands.update { cur ->
            prev = cur[key]
            // Entering a session screen (prev == null) starts a fresh UI lifecycle whose local
            // StreamingDraft / pending requests were reset. Bumping generation forces a fresh
            // Subscribe so the bridge replays the active draft/config/request snapshot even when
            // the background lane had not yet downgraded the previous foreground subscription.
            val gen = prev?.generation ?: nextContentGen.incrementAndGet()
            val demand = ContentDemand(bridgeId, sid, streams, convId, generation = gen)
            next = demand
            cur + (key to demand)
        }
        val p = prev
        val n = next
        if (p == null || p.convId != convId || p.streams != streams) {
            ChatTrace.i(
                "sub",
                "demand bridge=${bridgeId.take(8)} sid=$sid conv=$convId streams=$streams gen=${n?.generation} " +
                    "(prev conv=${p?.convId} streams=${p?.streams} gen=${p?.generation})",
            )
        }
    }

    fun clearContentDemand(bridgeId: String, sid: String) {
        val key = key(bridgeId, sid)
        var had = false
        contentDemands.update { cur ->
            if (cur.containsKey(key)) {
                had = true
                cur - key
            } else {
                cur
            }
        }
        if (had) {
            ChatTrace.i("sub", "clear demand bridge=${bridgeId.take(8)} sid=$sid")
            // Let the background lane promptly downgrade this session to STREAM_NOTIFY
            // (or unsubscribe it) rather than waiting for the next discovery tick.
            reconcileNow()
        }
    }

    /** Replaces the notify-demand session set for one bridge (discovery loop output). */
    fun setNotifyDemands(bridgeId: String, sids: Set<String>) {
        if (bridgeId.isBlank()) return
        notifyDemandsByBridge.update { it + (bridgeId to sids) }
    }

    fun clearBridge(bridgeId: String) {
        if (bridgeId.isBlank()) return
        val prefix = "$bridgeId:"
        notifyDemandsByBridge.update { cur -> if (cur.containsKey(bridgeId)) cur - bridgeId else cur }
        contentDemands.update { cur ->
            val filtered = cur.filterKeys { !it.startsWith(prefix) }
            if (filtered.size == cur.size) cur else filtered
        }
        synchronized(mu) {
            applied.keys.filter { it.startsWith(prefix) }.forEach { applied.remove(it) }
            offlineBridges.remove(bridgeId)
            helloDone.remove(bridgeId)
        }
    }

    fun clearAll() {
        notifyDemandsByBridge.value = emptyMap()
        contentDemands.value = emptyMap()
        synchronized(mu) {
            applied.clear()
            offlineBridges.clear()
            helloDone.clear()
        }
    }

    private fun key(bridgeId: String, sid: String) = "$bridgeId:$sid"

    private fun splitKey(key: String): Pair<String, String> {
        val idx = key.indexOf(':')
        return if (idx >= 0) key.substring(0, idx) to key.substring(idx + 1) else key to ""
    }

    private suspend fun applySubscription(key: String, demand: ContentDemand?, isBackgroundNotify: Boolean = false) {
        lockFor(key).withLock {
            if (demand != null && contentDemands.value[key] != demand) return
            if (isBackgroundNotify && contentDemands.value.containsKey(key)) {
                return
            }
            val desired = demand?.streams ?: listOf(Stream.STREAM_NOTIFY)
            val convId = demand?.convId.orEmpty()
            val generation = demand?.generation ?: 0L
            val current = synchronized(mu) { applied[key] }
            // Both conversation and foreground generation belong to the applied state: convId
            // decides the replay cursor, while a new generation means the user re-entered the
            // session screen and needs a fresh snapshot replay (active draft / config / requests).
            if (!shouldApplySubscription(current, desired, convId, generation)) return
            val (bridgeId, sid) = splitKey(key)
            if (bridgeId.isBlank() || sid.isBlank()) return
            // The bridge forgets a peer's capabilities when the connection drops, and it
            // refuses to stream to a peer that has not announced chat identity. Re-announce
            // before every (re)subscribe; if the handshake fails there is no subscription,
            // by design — a stream without identity fields mixes conversations.
            if (!ensureHello(bridgeId)) {
                retryForeground(demand)
                ChatTrace.w("sub", "hello failed for bridge=${bridgeId.take(8)}; not subscribing sid=$sid")
                return
            }
            var initialTail = 0
            val afterSeq = if (demand != null && convId.isNotBlank() && !convId.startsWith("_pending_")) {
                val cached = runCatching { db.messageDao().maxSeq(bridgeId, convId) }.getOrNull()
                val maxSeq = cached ?: 0L
                if (cached == 0L && Stream.STREAM_MESSAGES in desired) {
                    initialTail = SessionRepository.FIRST_PAGE_LIMIT
                }
                if (maxSeq == 0L) 0L else {
                    val gap = runCatching { db.messageDao().firstTailGap(bridgeId, convId, maxSeq) }.getOrNull()
                    val cursor = gap ?: maxSeq
                    val pendingCompact = runCatching { db.messageDao().earliestPendingCompactSeq(bridgeId, convId) }.getOrNull()
                    if (pendingCompact != null && maxSeq > 0L && maxSeq - pendingCompact < 500L) {
                        minOf(cursor, (pendingCompact - 1L).coerceAtLeast(0L))
                    } else {
                        cursor
                    }
                }
            } else {
                0L
            }
            val ok = runCatching {
                socketManager.request(bridgeId, timeoutMs = 10_000L) { id ->
                    Frame(
                        id = id,
                        subscribe = SubscribeRequest(session_id = sid, streams = desired, after_seq = afterSeq, initial_tail_limit = initialTail),
                    )
                }
            }.isSuccess
            ChatTrace.i(
                "sub",
                "subscribe bridge=${bridgeId.take(8)} sid=$sid conv=${demand?.convId.orEmpty()} " +
                    "streams=$desired afterSeq=$afterSeq ok=$ok (was $current) background=$isBackgroundNotify",
            )
            if (!ok) {
                retryForeground(demand)
                ChatTrace.w("sub", "subscribe failed sid=$sid streams=$desired afterSeq=$afterSeq")
            }
            if (ok) {
                synchronized(mu) { applied[key] = Applied(desired, convId, generation) }
                _established.emit(SubscriptionEstablished(bridgeId, sid, convId, desired))
            }
        }
    }

    private suspend fun reconcileContent(content: Map<String, ContentDemand>) {
        if (content.isEmpty()) {
            // Re-evaluate notify lane so a session leaving foreground returns to STREAM_NOTIFY if still live.
            return
        }
        val offlineSnapshot = synchronized(mu) { offlineBridges.toSet() }
        coroutineScope {
            for ((k, demand) in content) {
                if (demand.bridgeId.isBlank() || demand.bridgeId in offlineSnapshot) continue
                launch { applySubscription(k, demand, isBackgroundNotify = false) }
            }
        }
    }

    private suspend fun reconcileNotifyAndStale(content: Map<String, ContentDemand>, notifyByBridge: Map<String, Set<String>>) {
        val notifyKeys = notifyByBridge.flatMap { (bid, sids) -> sids.map { key(bid, it) } }.toSet()
        val wantedKeys = content.keys + notifyKeys
        val stale = synchronized(mu) { applied.keys.toSet() - wantedKeys }
        val offlineSnapshot = synchronized(mu) { offlineBridges.toSet() }

        val bridges = buildSet {
            stale.forEach { add(splitKey(it).first) }
            notifyKeys.forEach { add(splitKey(it).first) }
        }.filter { it.isNotBlank() && it !in offlineSnapshot }

        coroutineScope {
            bridges.forEach { bid ->
                launch {
                    val sem = Semaphore(6)
                    val prefix = "$bid:"
                    coroutineScope {
                        for (key in stale) {
                            if (!key.startsWith(prefix)) continue
                            launch {
                                sem.withPermit {
                                    lockFor(key).withLock {
                                        if (contentDemands.value.containsKey(key)) return@withLock
                                        val (_, sid) = splitKey(key)
                                        if (sid.isBlank()) return@withLock
                                        runCatching {
                                            socketManager.request(bid, timeoutMs = 5_000L) { id ->
                                                Frame(id = id, unsubscribe = UnsubscribeRequest(session_id = sid))
                                            }
                                        }
                                        synchronized(mu) { applied.remove(key) }
                                    }
                                }
                            }
                        }
                        for (key in notifyKeys - content.keys) {
                            if (!key.startsWith(prefix)) continue
                            launch {
                                sem.withPermit {
                                    applySubscription(key, null, isBackgroundNotify = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun shouldApplySubscription(
    current: SessionSubscriptionCoordinator.Applied?,
    desired: List<Stream>,
    convId: String,
    generation: Long,
): Boolean {
    if (current == null) return true
    return current.streams != desired ||
        current.convId != convId ||
        current.generation != generation
}
