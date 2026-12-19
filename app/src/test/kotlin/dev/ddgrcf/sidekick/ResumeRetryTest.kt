package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.RESUME_RETRY_DELAY_MS
import dev.ddgrcf.sidekick.data.isRetryableResumeError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A failed `start_session` on the resume path is retried exactly once, and only
 * when the failure can clear on its own. These cases pin that split.
 */
class ResumeRetryTest {
    @Test
    fun writerLockConflictIsRetried() {
        // The bridge refuses a resume while the previous agent still holds the
        // conversation's writer lock; that lock disappears when the process exits.
        assertTrue(
            isRetryableResumeError(
                RuntimeException(
                    "conversation already has an active writer in another session; attach to it or stop it first",
                ),
            ),
        )
        assertTrue(
            isRetryableResumeError(
                RuntimeException("conversation writer state could not be confirmed; not starting a duplicate resume"),
            ),
        )
    }

    @Test
    fun providerSingleWriterIsRetried() {
        assertTrue(
            isRetryableResumeError(
                RuntimeException("native rpc runtime failed: devin session already open in another process"),
            ),
        )
    }

    @Test
    fun transientConnectionIsRetried() {
        assertTrue(isRetryableResumeError(RuntimeException("relay websocket offline")))
        assertTrue(isRetryableResumeError(RuntimeException("request timed out")))
    }

    @Test
    fun permanentFailuresAreNotRetried() {
        // Retrying these would just show the same error twice, slower.
        assertFalse(isRetryableResumeError(RuntimeException("workspace is not allowlisted")))
        assertFalse(isRetryableResumeError(RuntimeException("tool is not allowlisted")))
        assertFalse(isRetryableResumeError(RuntimeException("invalid session id")))
        assertFalse(isRetryableResumeError(null))
    }

    @Test
    fun retryWaitsLongEnoughForThePreviousWriterToExit() {
        // Too short and the retry hits the same lock; too long and the screen
        // feels dead. The agent usually exits within a couple of seconds.
        assertTrue(RESUME_RETRY_DELAY_MS in 3_000L..15_000L)
    }
}
