package dev.ddgrcf.sidekick.core.relay

import dev.ddgrcf.sidekick.core.protocol.FrameCodec
import dev.ddgrcf.sidekick.core.noise.NoisePackets
import dev.ddgrcf.sidekick.core.noise.NoiseSession
import dev.ddgrcf.sidekick.core.protocol.RpcClient
import dev.ddgrcf.sidekick.core.store.SecretStore
import dev.ddgrcf.sidekick.proto.v1.Frame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.nio.ByteBuffer
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random

enum class ConnectionState {
    OFFLINE,
    CONNECTING,
    CONNECTED,
}

data class PeerFrameEvent(
    val bridgeId: String,
    val frame: Frame,
)

class PinMismatchException(val bridgeId: String) : SecurityException((if (java.util.Locale.getDefault().language == "zh") "设备密钥已变更 (bridge=$bridgeId)" else "Device key has changed (bridge=$bridgeId)"))

/**
 * Raised when an in-flight Noise handshake or RPC is interrupted by a transient
 * tunnel reconnect (e.g. waking from screen-off / background). Distinct from
 * [kotlinx.coroutines.CancellationException] so callers never surface raw
 * "Job was cancelled" messages and can retry once the tunnel reconnects.
 */
class RelayTransientDisconnectException(message: String = (if (java.util.Locale.getDefault().language == "zh") "连接已断开，正在重连" else "Connection lost; reconnecting")) : IllegalStateException(message)

// 只有本次握手自己的截止时间算断线，调用者离开页面仍按原来的取消路径退出。
internal suspend fun awaitHandshake(ready: CompletableDeferred<Unit>) {
    withTimeoutOrNull(15_000L) { ready.await() } ?: throw RelayTransientDisconnectException()
}

class RelaySocketManager(
    private val client: OkHttpClient,
    private val tokenManager: TokenManager,
    private val secretStore: SecretStore,
    private val recordState: (String, Long) -> Unit = { _, _ -> },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val wsClient: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val _connectionState = MutableStateFlow(ConnectionState.OFFLINE)

    /**
     * Every tunnel transition is logged once. A screen that stopped updating is otherwise
     * indistinguishable from an idle one when the report is read back later.
     */
    private fun setState(next: ConnectionState, reason: String) {
        val prev = _connectionState.value
        if (prev == next) return
        _connectionState.value = next
        recordState(next.name, queuedBytes)
        android.util.Log.i("SidekickRelay", "state ${prev.name} -> ${next.name} ($reason)")
    }
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _bridges = MutableStateFlow<List<RelayDevice>>(emptyList())
    val bridges: StateFlow<List<RelayDevice>> = _bridges.asStateFlow()

    private val _events = MutableSharedFlow<PeerFrameEvent>()
    val events: SharedFlow<PeerFrameEvent> = _events.asSharedFlow()

    private val _pinMismatches = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val pinMismatches: SharedFlow<String> = _pinMismatches.asSharedFlow()

    // Per-bridge online/offline transitions reported by the relay. Subscriptions
    // and noise sessions die with the peer connection, so subscription managers
    // must re-apply their state when a bridge comes back — the tunnel-level
    // connection state cannot express this.
    private val _peerStatus = MutableSharedFlow<Pair<String, Boolean>>(extraBufferCapacity = 16)
    val peerStatus: SharedFlow<Pair<String, Boolean>> = _peerStatus.asSharedFlow()

    private val reconnectSignal = Channel<Unit>(Channel.CONFLATED)
    private val prewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val noiseSessions = ConcurrentHashMap<String, NoiseSession>()
    private val pendingHandshakes = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val handshakeLocks = ConcurrentHashMap<String, Mutex>()
    private val expectedBridgePub = ConcurrentHashMap<String, ByteArray>()
    private val rpcs = ConcurrentHashMap<String, RpcClient>()
    private val lastRxMs = AtomicLong(0L)
    private val pongWaiter = AtomicReference<CompletableDeferred<Unit>?>(null)

    // Per-bridge monitor serializing Noise encryption + ws.send so nonce allocation
    // matches wire order without blocking sends to other bridges.
    private val noiseWriteLocks = ConcurrentHashMap<String, Any>()
    private val sendOrder = SendOrderLocks()
    @Volatile private var incoming: IncomingFrames? = null
    val queuedBytes: Long get() = incoming?.queuedBytes ?: 0L

    @Volatile
    private var activeSocket: WebSocket? = null
    @Volatile
    private var forceTokenRefresh = false
    private var loopJob: Job? = null

    fun reconnectNow(resetActiveSocket: Boolean = false) {
        if (resetActiveSocket) {
            activeSocket?.cancel()
        }
        reconnectSignal.trySend(Unit)
    }

    internal fun expireLastRxForTest(ageMs: Long = 20_000L) {
        lastRxMs.set(System.currentTimeMillis() - ageMs)
    }

    fun onAppForeground() {
        if (_connectionState.value != ConnectionState.CONNECTED) {
            reconnectNow(resetActiveSocket = false)
            return
        }
        val ws = activeSocket ?: return
        val rxBefore = lastRxMs.get()
        if (rxBefore > 0L && System.currentTimeMillis() - rxBefore < 15_000L) {
            return
        }
        val waiter = CompletableDeferred<Unit>()
        pongWaiter.getAndSet(waiter)?.cancel()
        val sent = runCatching { ws.send("""{"ping":true}""") }.getOrDefault(false)
        if (!sent) {
            pongWaiter.compareAndSet(waiter, null)
            reconnectNow(resetActiveSocket = true)
            return
        }
        prewarmScope.launch {
            val got = withTimeoutOrNull(1_000L) { waiter.await() }
            pongWaiter.compareAndSet(waiter, null)
            if (got == null && activeSocket === ws && lastRxMs.get() == rxBefore) {
                reconnectNow(resetActiveSocket = true)
            }
        }
    }

    fun start(scope: CoroutineScope) {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch(Dispatchers.IO) {
            var backoffMs = 500L
            var attempt = 0
            while (true) {
                attempt++
                val prefs = secretStore.current()
                if (prefs.relayUrl.isBlank() || prefs.deviceId.isBlank() || prefs.refreshToken.isBlank()) {
                    setState(ConnectionState.OFFLINE, "missing credentials")
                    withTimeoutOrNull(1_000L) { reconnectSignal.receive() }
                    continue
                }
                setState(ConnectionState.CONNECTING, "attempt $attempt")
                val startAt = System.currentTimeMillis()
                runCatching {
                    val token = if (forceTokenRefresh) {
                        forceTokenRefresh = false
                        tokenManager.forceRefresh()
                    } else {
                        tokenManager.validAccessToken()
                    }
                    connectOnce(prefs.relayUrl, prefs.deviceId, token)
                }.onFailure { err ->
                    android.util.Log.w(
                        "SidekickRelay",
                        "connect failed attempt $attempt after ${System.currentTimeMillis() - startAt}ms: ${err.message}",
                        err,
                    )
                }
                setState(ConnectionState.OFFLINE, "attempt $attempt ended after ${System.currentTimeMillis() - startAt}ms")
                clearSessions()
                if (System.currentTimeMillis() - startAt > 5_000L) {
                    backoffMs = 500L
                }
                val jitter = 0.8 + Random.nextDouble() * 0.4
                val sleepMs = (backoffMs * jitter).toLong()
                android.util.Log.i("SidekickRelay", "reconnect in ${sleepMs}ms (backoff=${backoffMs}ms)")
                val woken = withTimeoutOrNull(sleepMs) { reconnectSignal.receive() } != null
                backoffMs = if (woken) 500L else minOf(backoffMs * 2L, 12_000L)
            }
        }
    }

    fun stop() {
        loopJob?.cancel()
        loopJob = null
        incoming?.close()
        incoming = null
        activeSocket?.close(1000, "stopped")
        activeSocket = null
        clearSessions()
        setState(ConnectionState.OFFLINE, "stopped")
    }

    private fun clearSessions() {
        val pending = pendingHandshakes.size
        val noise = noiseSessions.size
        if (pending > 0 || noise > 0) {
            android.util.Log.w(
                "SidekickRelay",
                "disconnect drops $pending pending request(s) and $noise noise session(s)",
            )
        }
        pongWaiter.getAndSet(null)?.cancel()
        noiseSessions.values.forEach { it.close() }
        noiseSessions.clear()
        val disconnectErr = RelayTransientDisconnectException((if (java.util.Locale.getDefault().language == "zh") "连接已断开，正在重连" else "Connection lost; reconnecting"))
        pendingHandshakes.values.forEach { it.completeExceptionally(disconnectErr) }
        pendingHandshakes.clear()
        rpcs.values.forEach { it.failAll(disconnectErr) }
        rpcs.clear()
    }

    private suspend fun connectOnce(relayUrl: String, deviceId: String, accessToken: String) {
        val done = CompletableDeferred<Unit>()
        val wsUrl = RelayApi.normalizeWs(relayUrl) + "/ws/device"
        val req = Request.Builder()
            .url(wsUrl)
            .header("X-OMS-Protocol", "3")
            .header("Authorization", "Bearer $accessToken")
            .build()

        val frames = IncomingFrames(prewarmScope, _events, onOverflow = { used ->
            recordState("OVERFLOW", used)
            done.complete(Unit)
        }, onPeak = { recordState("QUEUE", it) })
        incoming = frames
        val ws = wsClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (incoming !== frames || done.isCompleted) return
                lastRxMs.set(System.currentTimeMillis())
                val hs = json.encodeToString(L1Handshake(device_id = deviceId, kind = "phone", protocol_version = 1))
                webSocket.send(hs)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (incoming !== frames || done.isCompleted) return
                lastRxMs.set(System.currentTimeMillis())
                handleControlText(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (incoming !== frames || done.isCompleted) return
                lastRxMs.set(System.currentTimeMillis())
                handleBinary(bytes.toByteArray(), frames)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
                done.complete(Unit)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                done.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (response?.code == 401) {
                    forceTokenRefresh = true
                }
                done.complete(Unit)
            }
        })
        activeSocket = ws
        try {
            done.await()
        } finally {
            frames.close()
            if (incoming === frames) incoming = null
            if (activeSocket === ws) activeSocket = null
            ws.cancel()
        }
    }

    private fun handleControlText(text: String) {
        runCatching {
            val msg = json.decodeFromString<ControlTextMsg>(text)
            if (msg.pong) {
                pongWaiter.getAndSet(null)?.complete(Unit)
                return
            }
            if (msg.ok) {
                setState(
                    ConnectionState.CONNECTED,
                    "${msg.paired_devices.count { it.online }} bridge(s) online",
                )
                val bridgeList = msg.paired_devices.filter { it.kind == "bridge" }
                _bridges.value = bridgeList
                prewarmBridges(bridgeList.filter { it.online }.map { it.id })
                return
            }
            if (msg.event == "updated" && msg.device_id.isNotEmpty() && msg.kind == "bridge") {
                _bridges.value = _bridges.value.map {
                    if (it.id == msg.device_id) it.copy(online = msg.online) else it
                }
                _peerStatus.tryEmit(msg.device_id to msg.online)
                if (msg.online) {
                    prewarmBridges(listOf(msg.device_id))
                } else {
                    failPeer(msg.device_id, "bridge offline")
                }
            }
            // The relay answers every frame routed to an offline peer with a
            // peer_offline control message. Failing the peer's inflight RPCs and
            // pending handshakes immediately here is what keeps the phone from
            // pointlessly waiting out the 15s/60s timeouts for requests that
            // can never complete.
            if (msg.error == "peer_offline" && msg.to_device_id.isNotEmpty()) {
                _bridges.value = _bridges.value.map {
                    if (it.id == msg.to_device_id) it.copy(online = false) else it
                }
                _peerStatus.tryEmit(msg.to_device_id to false)
                failPeer(msg.to_device_id, "peer offline")
            }
        }
    }

    private fun prewarmBridges(bridgeIds: List<String>) {
        if (bridgeIds.isEmpty()) return
        for (bid in bridgeIds) {
            if (bid.isBlank()) continue
            prewarmScope.launch {
                runCatching {
                    if (secretStore.getPeerPin(bid) != null) {
                        ensureSession(bid)
                    }
                }
            }
        }
    }

    private fun failPeer(bridgeId: String, reason: String) {
        incoming?.remove(bridgeId)
        noiseSessions.remove(bridgeId)?.close()
        pendingHandshakes.remove(bridgeId)?.completeExceptionally(IllegalStateException(reason))
        rpcs.remove(bridgeId)?.failAll(IllegalStateException(reason))
    }

    fun disconnectPeer(bridgeId: String) {
        failPeer(bridgeId, "bridge unpaired")
        expectedBridgePub.remove(bridgeId)
    }

    fun removeBridge(bridgeId: String) {
        failPeer(bridgeId, "bridge removed")
        expectedBridgePub.remove(bridgeId)
        _bridges.value = _bridges.value.filterNot { it.id == bridgeId }
    }

    private fun handleBinary(raw: ByteArray, frames: IncomingFrames) {
        if (raw.size < 17) return
        val bb = ByteBuffer.wrap(raw, 0, 16)
        val bridgeId = UUID(bb.long, bb.long).toString()
        val pkt = raw.copyOfRange(16, raw.size)
        val sess = noiseSessions[bridgeId] ?: return

        when (pkt[0]) {
            NoisePackets.TYPE_XX_PSK3, NoisePackets.TYPE_KK -> {
                try {
                    val (_, finished) = sess.readHandshake(pkt)
                    if (!finished) {
                        val (reply, done) = sess.writeHandshake()
                        sendBinary(bridgeId, reply)
                        if (done) onHandshakeComplete(bridgeId, sess, pkt[0] == NoisePackets.TYPE_XX_PSK3)
                    } else {
                        onHandshakeComplete(bridgeId, sess, pkt[0] == NoisePackets.TYPE_XX_PSK3)
                    }
                } catch (e: Throwable) {
                    if (noiseSessions.remove(bridgeId, sess)) {
                        sess.close()
                    }
                    pendingHandshakes.remove(bridgeId)?.completeExceptionally(e)
                }
            }
            NoisePackets.TYPE_TRANSPORT -> {
                // Noise transport is an ordered AEAD stream: one lost or corrupted
                // ciphertext permanently desynchronizes the nonce counter, so every
                // subsequent frame would fail too. Never swallow decrypt errors —
                // drop the session and force a full reconnect so both peers
                // re-handshake fresh Noise keys instead of turning the tunnel into
                // a zombie that looks connected but delivers nothing.
                val frameBytes = try {
                    sess.decryptChunk(pkt)
                } catch (e: Throwable) {
                    noiseSessions.remove(bridgeId)?.close()
                    rpcs.remove(bridgeId)?.failAll(IllegalStateException("noise desync"))
                    reconnectNow(resetActiveSocket = true)
                    return
                } ?: return // partial chunk reassembly; wait for the rest
                // Bind replies to this generation. Request IDs may be reused after reconnect.
                val rpc = rpcs[bridgeId]
                frames.offer(bridgeId, frameBytes) { frame -> rpc?.onFrame(frame) == true }
            }
        }
    }

    private fun onHandshakeComplete(bridgeId: String, sess: NoiseSession, isXX: Boolean) {
        val remoteStatic = sess.remoteStatic ?: ByteArray(0)
        val expected = expectedBridgePub.remove(bridgeId)
        if (expected != null && !remoteStatic.contentEquals(expected)) {
            if (noiseSessions.remove(bridgeId, sess)) {
                sess.close()
            }
            _pinMismatches.tryEmit(bridgeId)
            pendingHandshakes.remove(bridgeId)?.completeExceptionally(PinMismatchException(bridgeId))
            return
        }
        if (!isXX && expected != null) {
            // Pin was already validated against SecretStore before sending m1.
            // Complete synchronously on the WebSocket reader thread to avoid an
            // extra dispatch race before queued RPCs start sending.
            pendingHandshakes.remove(bridgeId)?.complete(Unit)
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            if (isXX && remoteStatic.size == 32) {
                secretStore.pinPeer(bridgeId, remoteStatic)
            } else {
                val pinned = secretStore.getPeerPin(bridgeId)
                if (pinned == null || !pinned.contentEquals(remoteStatic)) {
                    if (noiseSessions.remove(bridgeId, sess)) {
                        sess.close()
                    }
                    _pinMismatches.tryEmit(bridgeId)
                    pendingHandshakes.remove(bridgeId)?.completeExceptionally(PinMismatchException(bridgeId))
                    return@launch
                }
            }
            pendingHandshakes.remove(bridgeId)?.complete(Unit)
        }
    }

    /**
     * Initiates a first-time Noise XXpsk3 pairing handshake. Refuses if psk is invalid.
     */
    suspend fun pairWithBridge(bridgeId: String, pskB64: String, expectedBridgePubB64: String?) {
        val psk = runCatching { Base64.getDecoder().decode(pskB64.trim()) }.getOrNull()
            ?: throw IllegalArgumentException((if (java.util.Locale.getDefault().language == "zh") "无效的 PSK，拒绝建立连接" else "Invalid PSK; connection refused"))
        require(psk.size == 32) { (if (java.util.Locale.getDefault().language == "zh") "PSK 必须为 32 字节，禁止无 PSK 降级" else "PSK must be 32 bytes; downgrade to a connection without a PSK is prohibited") }

        val kp = secretStore.ensureNoiseKeyPair()
        val lock = handshakeLocks.computeIfAbsent(bridgeId) { Mutex() }
        val (sess, ready) = lock.withLock {
            pendingHandshakes.remove(bridgeId)?.completeExceptionally(
                RelayTransientDisconnectException((if (java.util.Locale.getDefault().language == "zh") "重新配对，已重置旧握手" else "Re-pairing; old handshake reset")),
            )
            noiseSessions.remove(bridgeId)?.close()
            if (!expectedBridgePubB64.isNullOrBlank()) {
                expectedBridgePub[bridgeId] = Base64.getDecoder().decode(expectedBridgePubB64.trim())
            } else {
                expectedBridgePub.remove(bridgeId)
            }
            val newSess = NoiseSession.xxPsk3(initiator = true, staticKey = kp, psk = psk)
            val newReady = CompletableDeferred<Unit>()
            rpcs.remove(bridgeId)?.failAll(RelayTransientDisconnectException((if (java.util.Locale.getDefault().language == "zh") "连接已更新" else "Connection updated")))
            noiseSessions[bridgeId] = newSess
            pendingHandshakes[bridgeId] = newReady
            newSess to newReady
        }
        try {
            val (m1, _) = sess.writeHandshake()
            sendBinary(bridgeId, m1)
            awaitHandshake(ready)
        } catch (t: Throwable) {
            pendingHandshakes.remove(bridgeId, ready)
            if (noiseSessions.remove(bridgeId, sess)) {
                sess.close()
            }
            expectedBridgePub.remove(bridgeId)
            throw t
        }
    }

    private suspend fun awaitConnectedIfLoopActive(timeoutMs: Long = 8_000L): Boolean {
        if (activeSocket != null && _connectionState.value == ConnectionState.CONNECTED) return true
        if (loopJob?.isActive != true) return false
        reconnectNow(resetActiveSocket = false)
        val ok = withTimeoutOrNull(timeoutMs) {
            _connectionState.first { it == ConnectionState.CONNECTED && activeSocket != null }
        } != null
        return ok && activeSocket != null
    }

    suspend fun ensureSession(bridgeId: String) {
        val existing = noiseSessions[bridgeId]
        if (existing != null && existing.isReady && !pendingHandshakes.containsKey(bridgeId)) return

        var attempt = 0
        while (true) {
            if (activeSocket == null && loopJob?.isActive == true) {
                if (!awaitConnectedIfLoopActive()) {
                    throw RelayTransientDisconnectException((if (java.util.Locale.getDefault().language == "zh") "连接正在恢复，请稍候重试" else "Connection is recovering. Try again shortly."))
                }
            }

            val lock = handshakeLocks.computeIfAbsent(bridgeId) { Mutex() }
            var initiatedSess: NoiseSession? = null
            val ready = lock.withLock {
                val cur = noiseSessions[bridgeId]
                if (cur != null && cur.isReady && !pendingHandshakes.containsKey(bridgeId)) {
                    return
                }
                pendingHandshakes[bridgeId]?.let { return@withLock it }

                if (activeSocket == null) {
                    error("relay websocket offline")
                }
                val pinned = secretStore.getPeerPin(bridgeId)
                    ?: throw IllegalStateException("Bridge $bridgeId is not paired yet")
                expectedBridgePub[bridgeId] = pinned
                val kp = secretStore.ensureNoiseKeyPair()
                val sess = NoiseSession.kk(initiator = true, staticKey = kp, peerStatic = pinned)
                val createdReady = CompletableDeferred<Unit>()
                rpcs.remove(bridgeId)?.failAll(RelayTransientDisconnectException((if (java.util.Locale.getDefault().language == "zh") "连接已更新" else "Connection updated")))
            noiseSessions[bridgeId] = sess
                pendingHandshakes[bridgeId] = createdReady
                try {
                    val (m1, _) = sess.writeHandshake()
                    sendBinary(bridgeId, m1)
                } catch (t: Throwable) {
                    pendingHandshakes.remove(bridgeId, createdReady)
                    if (noiseSessions.remove(bridgeId, sess)) {
                        sess.close()
                    }
                    throw t
                }
                initiatedSess = sess
                createdReady
            }

            try {
                awaitHandshake(ready)
                return
            } catch (t: Throwable) {
                if (initiatedSess != null) {
                    pendingHandshakes.remove(bridgeId, ready)
                    if (noiseSessions.remove(bridgeId, initiatedSess)) {
                        initiatedSess.close()
                    }
                }
                // A single silent retry absorbs the common wake-from-background race where the
                // stale socket dies mid-handshake right as the user re-enters a session screen.
                if (attempt == 0 && t is RelayTransientDisconnectException && loopJob?.isActive == true) {
                    attempt++
                    if (awaitConnectedIfLoopActive()) {
                        continue
                    }
                }
                throw t
            }
        }
    }

    private suspend fun readyRpc(bridgeId: String): RpcClient {
        ensureSession(bridgeId)
        val session = noiseSessions[bridgeId] ?: error((if (java.util.Locale.getDefault().language == "zh") "Bridge 已断开" else "Bridge disconnected"))
        val rpc = rpcs.computeIfAbsent(bridgeId) {
            RpcClient(60_000L) { frame ->
                sendOrder.withInOrder(bridgeId) {
                    check(noiseSessions[bridgeId] === session) { (if (java.util.Locale.getDefault().language == "zh") "Bridge 连接已替换" else "Bridge connection replaced") }
                    writeFrame(bridgeId, frame)
                }
            }
        }
        rpc.hello()
        return rpc
    }

    suspend fun hello(bridgeId: String): Frame = readyRpc(bridgeId).hello()

    suspend fun request(bridgeId: String, timeoutMs: Long = 60_000L, build: (Long) -> Frame): Frame =
        readyRpc(bridgeId).request(timeoutMs, build)

    suspend fun sendFrame(bridgeId: String, frame: Frame) {
        require(frame.presence != null && frame.id == 0L)
        val rpc = readyRpc(bridgeId)
        sendOrder.withInOrder(bridgeId) {
            check(rpcs[bridgeId] === rpc)
            writeFrame(bridgeId, frame)
        }
    }

    private fun writeFrame(bridgeId: String, frame: Frame) {
        val sess = noiseSessions[bridgeId] ?: error("no active session for $bridgeId")
        // Fail before encrypting when the socket is already gone: encryption advances
        // the sender-side Noise nonce, so encrypting chunks we never transmit would
        // desynchronize the stream even though the receiver state stays clean.
        if (activeSocket == null) error("relay websocket offline")
        val bytes = FrameCodec.encode(frame)
        // Encrypt and write atomically: the receiver decrypts in wire order, so
        // ciphertext chunks must be transmitted in the exact order the sender
        // nonce counter produced them. See noiseWriteLock.
        synchronized(noiseWriteLocks.getOrPut(bridgeId) { Any() }) {
            val pkts = sess.encryptFrame(bytes)
            for (p in pkts) {
                sendBinary(bridgeId, p)
            }
        }
    }

    private fun sendBinary(bridgeId: String, payload: ByteArray) {
        val ws = activeSocket ?: error("relay websocket offline")
        val uuid = UUID.fromString(bridgeId)
        val out = ByteArray(16 + payload.size)
        val bb = ByteBuffer.wrap(out, 0, 16)
        bb.putLong(uuid.mostSignificantBits)
        bb.putLong(uuid.leastSignificantBits)
        System.arraycopy(payload, 0, out, 16, payload.size)
        if (!ws.send(out.toByteString())) {
            // OkHttp returns false when the outgoing queue is full or the socket is
            // closing: the frame was NOT transmitted but the sender-side Noise nonce
            // already advanced during encryption, so the stream is desynchronized.
            // Tear the session down and reconnect instead of silently corrupting it.
            noiseSessions.remove(bridgeId)?.close()
            rpcs.remove(bridgeId)?.failAll(IllegalStateException("noise send failure"))
            reconnectNow(resetActiveSocket = true)
            error("relay websocket send failed (queue full or closing)")
        }
    }

    @Serializable
    private data class L1Handshake(
        val device_id: String,
        val kind: String,
        val protocol_version: Int,
    )

    @Serializable
    private data class ControlTextMsg(
        val ok: Boolean = false,
        val pong: Boolean = false,
        val paired_devices: List<RelayDevice> = emptyList(),
        val event: String = "",
        val device_id: String = "",
        val kind: String = "",
        val online: Boolean = false,
        val error: String = "",
        val to_device_id: String = "",
    )
}
