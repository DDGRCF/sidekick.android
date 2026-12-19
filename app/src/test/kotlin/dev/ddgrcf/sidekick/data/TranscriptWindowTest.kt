package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.store.MessageSize
import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptWindowTest {
    @Test
    fun capsLargeTurnsAndKeepsNewestOversizedRow() {
        val rows = (300L downTo 100L).map { MessageSize(it, 12L) }
        assertEquals(101L, pageFloor(rows))
        assertEquals(0L, pageFloor(rows.take(100)))
        assertEquals(299L, pageFloor(rows.map { it.copy(bytes = 2097152L) }))
        assertEquals(300L, pageFloor(rows.map { it.copy(bytes = 5000000L) }))
    }
}
