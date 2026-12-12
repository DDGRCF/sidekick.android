package dev.ddgrcf.sidekick.core.relay

import dev.ddgrcf.sidekick.proto.v1.Frame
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
        val events = MutableSharedFlow<PeerFrameEvent>(extraBufferCapacity = 64)
        val queue = orderedPushQueue(events)
        val ids = mutableListOf<Long>()
        val consumer = launch(start = CoroutineStart.UNDISPATCHED) {
            events.take(1024).collect {
                delay(2)
                ids.add(it.frame.id)
            }
        }
        for (id in 1L..1024L) queue.send(PeerFrameEvent("bridge", Frame(id = id)))
        queue.close()
        consumer.join()
        assertEquals((1L..1024L).toList(), ids)
    }
}
