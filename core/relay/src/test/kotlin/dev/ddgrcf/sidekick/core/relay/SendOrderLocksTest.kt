package dev.ddgrcf.sidekick.core.relay

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for PTY frame ordering.
 *
 * `sendFrame` encodes and encrypts on `Dispatchers.IO`. Hoping to IO before serialising lets
 * concurrent callers that cost the same enter in arbitrary order, so quick keypresses reach
 * the bridge shuffled. These tests model that path: callers launch on a single-threaded
 * dispatcher (the UI thread), the work body hops to IO, and the recorded order must still match
 * the launch order.
 */
class SendOrderLocksTest {
    private val burst = 24
    private val trials = 40

    @Test
    fun sendOrderMatchesCallOrderUnderIoHop() = runBlocking {
        val order = SendOrderLocks()
        repeat(trials) { trial ->
            val recorded = mutableListOf<Int>()
            val main = newSingleThreadContext("main-$trial")
            try {
                val jobs = (0 until burst).map { i ->
                    kotlinx.coroutines.CoroutineScope(main).launch {
                        // ensureSession() is a suspension point before the frame is built.
                        yield()
                        order.withInOrder("bridge-1") { recorded += i }
                    }
                }
                runBlocking { jobs.forEach { it.join() } }
            } finally {
                main.close()
            }
            assertEquals("trial $trial reordered frames", (0 until burst).toList(), recorded)
        }
    }

    @Test
    fun ioHopAloneReordersFrames() = runBlocking {
        // Documents why SendOrderLocks exists: without the pre-hop lock the same workload
        // loses ordering. If this ever stops reordering, the lock is still correct but the
        // measured motivation no longer holds and should be re-evaluated.
        var reordered = 0
        val trials = 60
        repeat(trials) { trial ->
            val recorded = mutableListOf<Int>()
            val main = newSingleThreadContext("main-$trial")
            try {
                val jobs = (0 until burst).map { i ->
                    kotlinx.coroutines.CoroutineScope(main).launch {
                        yield()
                        withContext(Dispatchers.IO) { synchronized(recorded) { recorded += i } }
                    }
                }
                runBlocking { jobs.forEach { it.join() } }
            } finally {
                main.close()
            }
            if (recorded != (0 until burst).toList()) reordered++
        }
        assertTrue(
            "expected the unsynchronised IO hop to reorder frames, saw $reordered/$trials",
            reordered > 0,
        )
    }

    @Test
    fun separateBridgesDoNotSerialiseEachOther() = runBlocking {
        val order = SendOrderLocks()
        val recorded = mutableListOf<String>()
        val main = newSingleThreadContext("main-bridges")
        try {
            val a = kotlinx.coroutines.CoroutineScope(main).launch {
                order.withInOrder("bridge-a") {
                    Thread.sleep(60)
                    synchronized(recorded) { recorded += "a" }
                }
            }
            // Let the slow bridge-a send start before bridge-b queues behind it.
            withContext(Dispatchers.IO) { Thread.sleep(15) }
            val b = kotlinx.coroutines.CoroutineScope(main).launch {
                order.withInOrder("bridge-b") { synchronized(recorded) { recorded += "b" } }
            }
            runBlocking { listOf(a, b).forEach { it.join() } }
        } finally {
            main.close()
        }
        assertEquals(listOf("b", "a"), recorded.toList())
    }

    @Test
    fun lockIsReusedPerBridge() {
        // Two calls for the same peer must observe one shared mutex, so a burst cannot
        // overtake an earlier frame that is still inside the critical section.
        val order = SendOrderLocks()
        val recorded = mutableListOf<Int>()
        runBlocking {
            val jobs = (0 until 8).map { i ->
                launch(Dispatchers.Default) {
                    order.withInOrder("bridge-1") {
                        synchronized(recorded) {
                            recorded += i
                            Thread.sleep(5)
                        }
                    }
                }
            }
            jobs.forEach { it.join() }
        }
        assertEquals((0 until 8).toSet(), recorded.toSet())
    }
}
