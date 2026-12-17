package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.RuntimeRequestKindUi
import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeRequestsTest {
    private val request = RuntimeRequestUi("question", RuntimeRequestKindUi.USER_INPUT)

    @Test fun resolutionWinsOverLateTransportFailure() = runTest {
        val state = RuntimeRequests(this)
        state.receive(request)
        val submission = checkNotNull(state.begin(request, true))
        state.receive(request)
        assertNull(state.begin(request, true))
        assertEquals(setOf(request.requestId), state.answeredIds.value)
        state.resolve(request.requestId)
        assertFalse(state.finish(submission, false))
        assertTrue(state.answeredIds.value.isEmpty())
        assertTrue(state.pending.value.isEmpty())
    }

    @Test fun retryAndSessionSwitchDoNotShareSubmissions() = runTest {
        val state = RuntimeRequests(this)
        state.receive(request)
        val first = checkNotNull(state.begin(request, true))
        assertTrue(state.finish(first, false))
        assertEquals(listOf(request), state.pending.value)
        val retry = checkNotNull(state.begin(request, true))
        state.reset()
        state.receive(request)
        val next = checkNotNull(state.begin(request, true))
        assertFalse(state.finish(retry, false))
        assertTrue(state.finish(next, true))
        state.receive(request)
        assertTrue(state.pending.value.isEmpty())
        state.resolve(request.requestId)
    }
}
