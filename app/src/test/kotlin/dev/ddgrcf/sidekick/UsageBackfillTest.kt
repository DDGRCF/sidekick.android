package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.vm.ContextUsageUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.shouldBackfillUsage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageBackfillTest {
    @Test
    fun attachedSessionWithNoConfigIsBackfilled() {
        assertTrue(shouldBackfillUsage(null))
        assertTrue(shouldBackfillUsage(SessionConfigUi()))
    }

    @Test
    fun sessionWhoseUsageAlreadyArrivedIsNotPolled() {
        assertFalse(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(percent = 42))))
    }

    @Test
    fun partialUsageStillGetsBoundedWindowRecovery() {
        assertTrue(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(usedTokens = 50))))
        assertFalse(shouldBackfillUsage(SessionConfigUi(contextUsage = ContextUsageUi(maxTokens = 1000, percent = 0))))
    }

    @Test
    fun independentMetadataCannotSuppressContextRecovery() {
        assertTrue(shouldBackfillUsage(SessionConfigUi(model = "gpt-5",
            quota = dev.ddgrcf.sidekick.vm.QuotaInfoUi(plan = "plus"))))
    }
}
