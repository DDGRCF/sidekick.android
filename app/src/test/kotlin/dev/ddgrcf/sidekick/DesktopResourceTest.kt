package dev.ddgrcf.sidekick.ui

import kotlinx.coroutines.test.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopResourceTest {
    @Test fun expiredSlotDoesNotDisposeReusedOrReplacementResource() = runTest {
        val released = mutableListOf<String>()
        val slot = DesktopIdleSlot<String>(this) { released.add(it) }
        slot.put("one")
        advanceTimeBy(19_999)
        assertEquals("one", slot.take())
        slot.put("two")
        advanceTimeBy(2)
        assertTrue(released.isEmpty())
        slot.put("three")
        runCurrent()
        assertEquals(listOf("two"), released)
        advanceTimeBy(20_001)
        assertEquals(listOf("two", "three"), released)
        slot.put("four")
        slot.trim()
        advanceUntilIdle()
        assertNull(slot.take())
        assertEquals(listOf("two", "three", "four"), released)
    }

    @Test fun trickleIceIsBoundedDeduplicatedAndRejectsControlCharacters() {
        val queue = DesktopCandidates()
        val sample = "candidate:1 1 UDP 1 192.0.2.1 1234 typ host"
        assertFalse(queue.add(sample + "\nA"))
        assertFalse(queue.add("x".repeat(1025)))
        assertTrue(queue.add(sample))
        assertEquals(listOf(sample), queue.drain())
        assertFalse(queue.add(sample))
        assertTrue(queue.drain().isEmpty())
        repeat(50) { queue.add("$sample generation $it") }
        assertEquals(31, queue.drain().size)
    }
}
