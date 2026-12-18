package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.proto.v1.Message
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MessageWriterTest {
    private val key = MessageTarget("bridge", "agent", "first")

    @Test fun inFlightWriterIsABarrierEvenWithEmptyBuffer() = runTest {
        val gate = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()
        val writer = MessageWriter(this, { target, batch ->
            gate.await()
            saved += target.conversation + batch.single().seq
        }, { _, e -> throw e })
        writer.append(key, Message(seq = 1))
        advanceTimeBy(33)
        val barrier = launch { writer.flush() }
        runCurrent()
        assertFalse(barrier.isCompleted)
        writer.append(key.copy(conversation = "second"), Message(seq = 2))
        writer.drain()
        gate.complete(Unit)
        writer.flush()
        assertEquals(listOf("first1", "second2"), saved)
    }

    @Test fun closingScreenDrainsAcceptedMessagesEvenWithBlockedWrite() = runTest {
        val owner = Job()
        val gate = CompletableDeferred<Unit>()
        val saved = mutableListOf<String>()
        val writer = MessageWriter(CoroutineScope(coroutineContext + owner), { target, batch ->
            gate.await()
            saved += target.conversation + batch.single().seq
        }, { _, e -> throw e })
        writer.append(key, Message(seq = 1))
        val switch = launch {
            writer.append(key.copy(conversation = "second"), Message(seq = 2))
        }
        runCurrent()
        assertFalse(switch.isCompleted)
        switch.cancel()
        owner.cancel()
        writer.drain()
        gate.complete(Unit)
        writer.flush()
        assertEquals(listOf("first1", "second2"), saved)
    }

    @Test fun batchesAreBoundedAndFailuresRetriedInOrder() = runTest {
        val saves = mutableListOf<Int>()
        var attempts = 0
        val writer = MessageWriter(this, { _, batch ->
            if (++attempts == 1) error("transient")
            saves += batch.size
        }, { _, e -> throw e })
        repeat(130) { writer.append(key, Message(seq = it.toLong() + 1)) }
        writer.flush()
        assertEquals(listOf(64, 64, 2), saves)
    }

    @Test fun endingTurnDropsDelayedDraft() = runTest {
        var current = StreamingMessageState()
        val seen = mutableListOf<String>()
        val stream = StreamingCoordinator(this, { testScheduler.currentTime }, { current }) { active, text, _, _, _ ->
            seen += text
            current = StreamingMessageState(active = active, text = text)
        }
        stream.submit(true, "first", "", "", "")
        stream.submit(true, "pending", "", "", "")
        stream.submit(false, "", "", "", "")
        advanceTimeBy(50)
        assertEquals(listOf("first", ""), seen)
    }

    @Test fun staleDraftDoesNotResetAcceptedRevision() {
        val cursor = SubscriptionCursor()
        assertEquals(SubscriptionCursor.Event.ACCEPT, cursor.event(48))
        assertEquals(SubscriptionCursor.Event.STALE, cursor.event(47))
        assertEquals(SubscriptionCursor.Event.GAP, cursor.event(51))
        assertEquals(true, cursor.draft("13", 8, 13))
        assertFalse(cursor.draft("12", 10, 13))
        assertFalse(cursor.draft("13", 7, 13))
        assertEquals(8L, cursor.revision)
        cursor.reset()
        assertEquals(SubscriptionCursor.Event.ACCEPT, cursor.event(1))
        assertEquals(true, cursor.draft("13", 1, 13))
    }

    @Test fun firstLiveWriteDoesNotWaitForBatchTimer() = runTest {
        val saved = mutableListOf<Long>()
        val writer = MessageWriter(this, { _, batch -> saved.addAll(batch.map { it.seq }) }, { _, e -> throw e })
        writer.append(key, Message(seq = 1), urgent = true)
        runCurrent()
        assertEquals(listOf(1L), saved)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test fun firstOutputRejectsOldTurnsAndSamplesOneFrame() {
        var now = 100L
        val probe = FirstOutput { now }
        probe.start("a", 10)
        assertFalse(probe.user(10))
        assertEquals(null, probe.receive("10"))
        assertEquals(true, probe.user(11))
        assertEquals(null, probe.receive("10"))
        now += 60
        val timing = checkNotNull(probe.receive("11"))
        assertEquals(60L, timing.waitMs)
        assertEquals(12L, timing.frameDelay(172))
        assertEquals(null, timing.frameDelay(190))
        assertEquals(null, probe.receive("11"))
    }
}
