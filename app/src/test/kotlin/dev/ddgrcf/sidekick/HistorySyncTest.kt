package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.core.relay.ConnectionState
import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.historyAnchorChanged
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistorySyncTest {
    @Test fun reusedSequenceRejectsTheOldTimelineButAllowsToolUpdates() {
        val cached = MessageEntity("b", "c", 526L, "ROLE_ASSISTANT", "pending", createdMs = 100L, model = null)
        assertTrue(historyAnchorChanged(cached, cached.copy(createdMs = 200L)))
        assertTrue(historyAnchorChanged(cached, cached.copy(role = "ROLE_USER")))
        assertFalse(historyAnchorChanged(cached, cached.copy(partsJson = "completed")))
        assertFalse(historyAnchorChanged(cached, cached.copy(seq = 527L, createdMs = 200L)))
    }

    @Test fun offlineEntryWaitsAndRetries() = runBlocking {
        val state = MutableStateFlow(ConnectionState.OFFLINE)
        val events = mutableListOf<String>()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            syncHistoryOnEntry(state, { true }, { events += "failed" }, listOf(0L)) {
                events += "fetch"
                if (events.size == 1) error("disconnect")
                false
            }
        }
        assertTrue(events.isEmpty())
        state.value = ConnectionState.CONNECTED
        assertEquals(false, result.await())
        assertEquals(listOf("fetch", "failed", "fetch"), events)
    }

    @Test fun staleEntryNeverRetries() = runBlocking {
        var current = true
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { current }, { fail() }) {
            current = false
            true
        }
        assertNull(result)
    }

    @Test fun sustainedFailureHasBoundedAttempts() = runBlocking {
        var attempts = 0
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { true }, {}, listOf(0L, 0L, 0L)) {
            attempts++
            error("unavailable")
        }
        assertNull(result)
        assertEquals(4, attempts)
    }
    @Test fun initialSequenceIsNotAGap() {
        assertFalse(hasSessionEventGap(0, 57))
        assertFalse(hasSessionEventGap(57, 58))
        assertTrue(hasSessionEventGap(57, 59))
    }

    @Test fun firstContentAndElapsedTimeControlDraftDelay() {
        assertEquals(0L, draftDelayMs(2L, true))
        assertEquals(8L, draftDelayMs(8L, false))
        assertEquals(0L, draftDelayMs(16L, false))
        assertEquals(0L, draftDelayMs(42L, false))
    }
}
