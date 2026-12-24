package dev.ddgrcf.sidekick.core.protocol

import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.ProtocolVersion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dev.ddgrcf.sidekick.proto.v1.Hello
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class RpcTimeoutException(val requestId: Long) : RuntimeException("RPC request $requestId timed out")
class RpcRemoteException(val codeName: String, override val message: String) : RuntimeException("$codeName: $message")

/**
 * Correlates monotonically increasing request Frame ids with incoming reply_to Frames.
 */
class RpcClient(
    private val timeoutMs: Long = 60_000L,
    private val send: suspend (Frame) -> Unit,
) {
    private val sendLock = Mutex()
    private val helloLock = Mutex()
    private var helloReply: Frame? = null

    suspend fun hello(): Frame = helloLock.withLock {
        helloReply ?: request(10_000L) { id ->
            Frame(id = id, hello = Hello(
                agent = "oms-rust/3",
                capabilities = listOf("terminal", "history", "chat_identity_v2", "native_pty_v1", "rig_alerts_v1"),
            ))
        }.also {
            check(it.hello?.capabilities?.contains("chat_identity_v2") == true) { (if (java.util.Locale.getDefault().language == "zh") "Bridge 握手失败" else "Bridge handshake failed") }
            helloReply = it
        }
    }

    private val nextId = AtomicLong(0L)
    private val inflight = ConcurrentHashMap<Long, CompletableDeferred<Frame>>()

    suspend fun request(timeoutMs: Long = this.timeoutMs, build: (Long) -> Frame): Frame {
        var id = 0L
        val deferred = CompletableDeferred<Frame>()
        try {
            sendLock.withLock {
                id = nextId.incrementAndGet()
                val frame = build(id).copy(version = ProtocolVersion.PROTOCOL_VERSION_3, id = id)
                inflight[id] = deferred
                send(frame)
            }
            val resp = withTimeout(timeoutMs) { deferred.await() }
            resp.error?.let { err ->
                throw RpcRemoteException(err.code.name, err.message)
            }
            return resp
        } catch (t: TimeoutCancellationException) {
            throw RpcTimeoutException(id).initCause(t)
        } finally {
            inflight.remove(id)
        }
    }

    fun onFrame(frame: Frame): Boolean {
        val replyTo = frame.reply_to
        if (replyTo <= 0L) return false
        val waiter = inflight.remove(replyTo) ?: return false
        waiter.complete(frame)
        return true
    }

    fun failAll(cause: Throwable) {
        val keys = inflight.keys.toList()
        for (k in keys) {
            inflight.remove(k)?.completeExceptionally(cause)
        }
    }
}
