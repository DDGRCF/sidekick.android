package dev.ddgrcf.sidekick.core.relay

import dev.ddgrcf.sidekick.core.protocol.FrameCodec
import dev.ddgrcf.sidekick.proto.v1.Frame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderedPushTest {
    @Test
    fun slowCollectorReceivesEveryEventInOrderAcrossBothBufferLimits() = runTest {
        val events = MutableSharedFlow<PeerFrameEvent>()
        val queue = IncomingFrames(this, events, { error("unexpected overflow") })
        val ids = mutableListOf<Long>()
        val consumer = launch(start = CoroutineStart.UNDISPATCHED) {
            events.take(1024).collect {
                delay(2)
                ids.add(it.frame.id)
            }
        }
        for (id in 1L..1024L) queue.offer("bridge", FrameCodec.encode(Frame(id = id))) { false }
        consumer.join()
        queue.close()
        assertEquals((1L..1024L).toList(), ids)
        assertEquals(0L, queue.queuedBytes)
    }

    @Test
    fun overflowAndDisconnectDiscardBacklogBeforeNewReplies() = runTest {
        val data = FrameCodec.encode(Frame(id = 1L))
        var overflows = 0
        var replies = 0
        val events = MutableSharedFlow<PeerFrameEvent>()
        val old = IncomingFrames(this, events, { overflows++ }, data.size.toLong())
        repeat(3) { old.offer("a", data) { replies++; true } }
        assertEquals(1, overflows)
        assertEquals(0L, old.queuedBytes)
        val next = IncomingFrames(this, events, { error("unexpected overflow") })
        next.offer("a", data) { replies++; true }
        next.remove("a")
        next.offer("a", data) { replies++; true }
        testScheduler.advanceUntilIdle()
        next.close()
        assertEquals(1, replies)
        assertEquals(0L, next.queuedBytes)
    }

    @Test
    fun disconnectCancelsSuspendedPushAndReleasesDecodedBytes() = runTest {
        val events = MutableSharedFlow<PeerFrameEvent>()
        val gate = CompletableDeferred<Unit>()
        val delivered = mutableListOf<Long>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect {
                delivered.add(it.frame.id)
                gate.await()
            }
        }
        val old = IncomingFrames(this, events, { error("unexpected overflow") })
        for (id in 1L..350L) old.offer("a", FrameCodec.encode(Frame(id = id))) { false }
        testScheduler.runCurrent()
        assertEquals(listOf(1L), delivered)
        old.close()
        testScheduler.runCurrent()
        assertEquals(0L, old.queuedBytes)
        gate.complete(Unit)
        val next = IncomingFrames(this, events, { error("unexpected overflow") })
        next.offer("a", FrameCodec.encode(Frame(id = 500L))) { false }
        testScheduler.runCurrent()
        assertEquals(listOf(1L, 500L), delivered)
        next.close()
        collector.cancel()
    }
}
