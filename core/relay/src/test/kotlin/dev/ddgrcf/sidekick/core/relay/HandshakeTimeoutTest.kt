package dev.ddgrcf.sidekick.core.relay

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.Test

class HandshakeTimeoutTest {
    @Test fun onlyTheLocalDeadlineBecomesARetryableDisconnect() = runTest {
        val shared = CompletableDeferred<Unit>()
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(100) { awaitHandshake(shared) }
        }
        assertFailsWith<RelayTransientDisconnectException> { awaitHandshake(shared) }
        assertTrue(shared.complete(Unit))
        awaitHandshake(shared)
    }
}
