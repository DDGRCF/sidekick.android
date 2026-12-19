package dev.ddgrcf.sidekick.core.relay

import dev.ddgrcf.sidekick.core.protocol.FrameCodec
import dev.ddgrcf.sidekick.proto.v1.Frame
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** One socket owns all workers. Charge both compressed input and decoded pushes until delivery. */
internal class IncomingFrames(
    private val scope: CoroutineScope,
    private val events: MutableSharedFlow<PeerFrameEvent>,
    private val onOverflow: (Long) -> Unit,
    private val limit: Long = 24L * 1024 * 1024,
    private val onPeak: (Long) -> Unit = {},
) {
    private val bytes = AtomicLong()
    private val highWater = AtomicLong()
    val queuedBytes get() = bytes.get()
    private val peers = mutableMapOf<String, Peer>()
    private var closed = false

    private class Input(val data: ByteArray, val reply: (Frame) -> Boolean)
    private class Push(val event: PeerFrameEvent, val size: Int)

    private inner class Peer(val id: String) {
        val job = Job(scope.coroutineContext[Job])
        val workers = CoroutineScope(scope.coroutineContext + job)
        val input = Channel<Input>(1024, onUndeliveredElement = { bytes.addAndGet(-it.data.size.toLong()) })
        val pushes = Channel<Push>(256, onUndeliveredElement = { bytes.addAndGet(-it.size.toLong()) })

        init {
            workers.launch {
                for (push in pushes) {
                    try {
                        events.emit(push.event)
                    } finally {
                        bytes.addAndGet(-push.size.toLong())
                    }
                }
            }
            workers.launch {
                for (item in input) {
                    try {
                        val frame = FrameCodec.decode(item.data) ?: continue
                        ensureActive()
                        if (item.reply(frame)) continue
                        val size = Frame.ADAPTER.encodedSize(frame)
                        if (!reserve(size)) return@launch
                        pushes.send(Push(PeerFrameEvent(id, frame), size))
                    } finally {
                        bytes.addAndGet(-item.data.size.toLong())
                    }
                }
            }
        }

        fun cancel() {
            job.cancel()
            input.cancel()
            pushes.cancel()
        }
    }

    private fun reserve(size: Int): Boolean {
        val used = bytes.addAndGet(size.toLong())
        if (used <= limit) {
            val previous = highWater.get()
            if (used > previous && highWater.compareAndSet(previous, used) &&
                (previous == 0L || used / 262144 > previous / 262144)
            ) onPeak(used)
            return true
        }
        bytes.addAndGet(-size.toLong())
        overflow(used)
        return false
    }

    @Synchronized
    private fun overflow(used: Long) {
        if (closed) return
        close()
        onOverflow(used)
    }

    @Synchronized
    fun offer(id: String, data: ByteArray, reply: (Frame) -> Boolean) {
        if (closed || !reserve(data.size)) return
        val peer = peers.getOrPut(id) { Peer(id) }
        if (!peer.input.trySend(Input(data, reply)).isSuccess) {
            bytes.addAndGet(-data.size.toLong())
            overflow(bytes.get())
        }
    }

    @Synchronized
    fun remove(id: String) {
        peers.remove(id)?.cancel()
    }

    @Synchronized
    fun close() {
        closed = true
        peers.values.forEach { it.cancel() }
        peers.clear()
    }
}
