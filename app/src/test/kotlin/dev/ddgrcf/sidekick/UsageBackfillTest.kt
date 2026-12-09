package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.vm.ContextUsageUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.shouldBackfillUsage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * After a terminal round trip the usage badge stayed blank: the bridge refreshes
 * usage on a goroutine and pushes `config_updated`, and that push has no replay,
 * so one racing the subscription is lost. The app re-reads the config a bounded
 * number of times — but only for sessions that really answered nothing.
 */
class UsageBackfillTest {
    @Test
    fun attachedSessionWithNoConfigIsBackfilled() {
        assertTrue(shouldBackfillUsage(null))
        assertTrue(shouldBackfillUsage(SessionConfigUi()))
    }

    @Test
    fun sessionWhoseUsageAlreadyArrivedIsNotPolled() {
        assertFalse(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(percent = 42))))
        assertFalse(shouldBackfillUsage(SessionConfigUi(model = "claude-sonnet-4-6")))
    }

    @Test
    fun snapshotBackedSessionIsNotPolled() {
        // A mux/terminal session answers from the transcript snapshot: it has a model
        // but will never produce runtime context usage, so polling only burns RPCs.
        assertFalse(shouldBackfillUsage(SessionConfigUi(model = "gpt-5", contextUsage = null)))
    }
}
