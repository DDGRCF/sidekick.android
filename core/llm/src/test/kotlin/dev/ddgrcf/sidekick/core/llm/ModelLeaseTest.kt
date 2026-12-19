package dev.ddgrcf.sidekick.core.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelLeaseTest {
    @Test
    fun cleanupRunsBeforeUnlockOnAllExits() = runTest {
        val mutex = Mutex()
        var releases = 0
        for (failure in listOf(null, CancellationException(), IllegalStateException())) {
            val result = runCatching {
                withModelLease(mutex, { assertTrue(mutex.isLocked); releases++ }) {
                    if (failure != null) throw failure
                }
            }
            assertEquals(failure, result.exceptionOrNull())
        }
        assertEquals(3, releases)
    }
}
