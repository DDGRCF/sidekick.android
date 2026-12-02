package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.core.store.SidekickDatabase
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.proto.v1.SubscribeRequest
import dev.ddgrcf.sidekick.proto.v1.UnsubscribeRequest
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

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
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    private val contentDemands = kotlinx.coroutines.flow.MutableStateFlow<Map<String, ContentDemand>>(emptyMap())
    private val notifyDemandsByBridge = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Set<String>>>(emptyMap())

    // Manual reconcile trigger: StateFlow-demands alone cannot express "try again"
    // when nothing changed (e.g. a bridge came back online and its subscriptions
    // failed earlier), so the discovery loop bumps this after every pass.
    private val reconcileTrigger = kotlinx.coroutines.flow.MutableStateFlow(0)

    // key = "bridgeId:sid" -> streams currently applied bridge-side. Only mutated
    // inside synchronized blocks; reconciliation itself is serialized on `mu`.
    private val mu = Any()
    private val applied = HashMap<String, List<Stream>>()
    private var wasConnected = false

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(
                socketManager.connectionState,
                contentDemands,
                notifyDemandsByBridge,
                reconcileTrigger,
            ) { conn, content, notify, _ -> Triple(conn, content, notify) }
                .collect { (conn, content, notify) ->
                    synchronized(mu) {
                        if (conn != ConnectionState.CONNECTED) {
                            // Bridge-side subscriptions are tied to the noise connection;
                            // everything must be re-applied on the next connect.
                            applied.clear()
                            wasConnected = false
                            return@collect
                        }
                        if (!wasConnected) {
                            applied.clear()
                            wasConnected = true
                        }
                    }
                    reconcile(content, notify)
                }
        }
    }

    /** Force a reconciliation pass even when no demand changed (retry after failures). */
    fun reconcileNow() {
        reconcileTrigger.value += 1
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
        }
        reconcileNow()
    }

    fun setContentDemand(bridgeId: String, sid: String, streams: List<Stream>, convId: String) {
        if (bridgeId.isBlank() || sid.isBlank()) return
        val key = key(bridgeId, sid)
        contentDemands.value = contentDemands.value + (key to ContentDemand(bridgeId, sid, streams, convId))
    }

    fun clearContentDemand(bridgeId: String, sid: String) {
        val key = key(bridgeId, sid)
        if (contentDemands.value.containsKey(key)) {
            contentDemands.value = contentDemands.value - key
        }
    }

    /** Replaces the notify-demand session set for one bridge (discovery loop output). */
    fun setNotifyDemands(bridgeId: String, sids: Set<String>) {
        if (bridgeId.isBlank()) return
        notifyDemandsByBridge.value = notifyDemandsByBridge.value + (bridgeId to sids)
    }

    private fun key(bridgeId: String, sid: String) = "$bridgeId:$sid"

    private fun splitKey(key: String): Pair<String, String> {
        val idx = key.indexOf(':')
        return if (idx >= 0) key.substring(0, idx) to key.substring(idx + 1) else key to ""
    }

    private suspend fun applySubscription(key: String, demand: ContentDemand?) {
        val desired = demand?.streams ?: listOf(Stream.STREAM_NOTIFY)
        val current = synchronized(mu) { applied[key] }
        if (current == desired) return
        val (bridgeId, sid) = splitKey(key)
        if (bridgeId.isBlank() || sid.isBlank()) return
        val convId = demand?.convId.orEmpty()
        val afterSeq = if (demand != null && convId.isNotBlank() && !convId.startsWith("_pending_")) {
            runCatching { db.messageDao().maxSeq(bridgeId, convId) }.getOrDefault(0L).coerceAtLeast(0L)
        } else {
            0L
        }
        val ok = runCatching {
            socketManager.request(bridgeId, timeoutMs = 10_000L) { id ->
                Frame(
                    id = id,
                    subscribe = SubscribeRequest(session_id = sid, streams = desired, after_seq = afterSeq),
                )
            }
        }.isSuccess
        if (ok) {
            synchronized(mu) { applied[key] = desired }
        }
    }

    private suspend fun reconcile(content: Map<String, ContentDemand>, notifyByBridge: Map<String, Set<String>>) {
        val notifyKeys = notifyByBridge.flatMap { (bid, sids) -> sids.map { key(bid, it) } }.toSet()
        val wantedKeys = content.keys + notifyKeys

        // 1. Prioritize active UI content streams so a slow background unsubscribe/notify
        //    never stalls the chat session the user is staring at.
        for (key in content.keys) {
            applySubscription(key, content[key])
        }

        // 2. Drop obsolete subscriptions quickly.
        val stale = synchronized(mu) { applied.keys.toSet() - wantedKeys }
        for (key in stale) {
            val (bridgeId, sid) = splitKey(key)
            if (sid.isBlank()) continue
            runCatching {
                socketManager.request(bridgeId, timeoutMs = 5_000L) { id ->
                    Frame(id = id, unsubscribe = UnsubscribeRequest(session_id = sid))
                }
            }
            synchronized(mu) { applied.remove(key) }
        }

        // 3. Apply remaining background notify-only listeners.
        for (key in notifyKeys - content.keys) {
            applySubscription(key, null)
        }
    }
}
