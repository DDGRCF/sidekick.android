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
        val cached = MessageEntity("b", "c", 526L, "ROLE_ASSISTANT", "pending", 100L, null)
        assertTrue(historyAnchorChanged(cached, cached.copy(createdMs = 200L)))
        assertTrue(historyAnchorChanged(cached, cached.copy(role = "ROLE_USER")))
        assertFalse(historyAnchorChanged(cached, cached.copy(partsJson = "completed")))
        assertFalse(historyAnchorChanged(cached, cached.copy(seq = 527L, createdMs = 200L)))
    }

    @Test fun offlineEntryWaitsAndSubscribesBeforeRetry() = runBlocking {
        val state = MutableStateFlow(ConnectionState.OFFLINE)
        val events = mutableListOf<String>()
        val result = async(start = CoroutineStart.UNDISPATCHED) {
            syncHistoryOnEntry(state, { true }, { events += "subscribe" }, { events += "failed" }, listOf(0L)) {
                events += "fetch"
                if (events.size == 1) error("disconnect")
                false
            }
        }
        assertTrue(events.isEmpty())
        state.value = ConnectionState.CONNECTED
        assertEquals(false, result.await())
        assertEquals(listOf("fetch", "subscribe", "failed", "fetch"), events)
    }

    @Test fun staleEntryNeverSubscribesOrRetries() = runBlocking {
        var current = true
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { current }, { fail() }, { fail() }) {
            current = false
            true
        }
        assertNull(result)
    }

    @Test fun sustainedFailureHasBoundedAttempts() = runBlocking {
        var attempts = 0
        var subscriptions = 0
        val state = MutableStateFlow(ConnectionState.CONNECTED)
        val result = syncHistoryOnEntry(state, { true }, { subscriptions++ }, {}, listOf(0L, 0L, 0L)) {
            attempts++
            error("unavailable")
        }
        assertNull(result)
        assertEquals(4, attempts)
        assertEquals(1, subscriptions)
    }
}
