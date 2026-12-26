package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.vm.ContextUsageUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.forDisplay
import dev.ddgrcf.sidekick.vm.shouldBackfillUsage
import dev.ddgrcf.sidekick.data.catalogOnly
import dev.ddgrcf.sidekick.data.forCache
import dev.ddgrcf.sidekick.data.withMetadataFrom
import dev.ddgrcf.sidekick.proto.v1.SessionConfig
import dev.ddgrcf.sidekick.proto.v1.ContextUsage
import dev.ddgrcf.sidekick.proto.v1.QuotaInfo
import dev.ddgrcf.sidekick.proto.v1.ModelOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private val snapshot = SessionConfig(
        session_id = "one", model = "alpha", is_running = true, turn_started_unix_ms = 123,
        supports_steer = true, available_models = listOf(ModelOption(id = "alpha", current = true)),
        context_usage = ContextUsage(used_tokens = 300, max_tokens = 1000, percent = 30),
        quota = QuotaInfo(plan = "test", updated_unix_ms = 20),
    )

    @Test
    fun cachedAcpChoicesNeedConfirmationFromThisConnection() {
        val cached = snapshot.forCache()
        val partial = SessionConfig(session_id = "one", model = "alpha")
        val merged = partial.withMetadataFrom(cached, "agy")
        assertTrue(cached.forDisplay("antigravity", null).cachedModelOptions)
        assertTrue(merged.forDisplay("agy", partial).cachedModelOptions)
        assertEquals("alpha", merged.forDisplay("agy", partial).availableModels.single().id)
        assertFalse(snapshot.forDisplay("agy", snapshot).cachedModelOptions)
        assertFalse(cached.forDisplay("codex", null).cachedModelOptions)
    }

    @Test
    fun partialSnapshotsPreserveSameModelObservationsButNotActivity() {
        val cached = snapshot.forCache()
        assertFalse(cached.is_running || cached.supports_steer)
        assertEquals(0L, cached.turn_started_unix_ms)
        val partial = SessionConfig(session_id = "one").withMetadataFrom(cached, "antigravity")
        assertEquals("alpha", partial.model)
        assertEquals(30, partial.context_usage?.percent)
        assertEquals("test", partial.quota?.plan)
        val resized = SessionConfig(context_usage = ContextUsage(max_tokens = 2000, percent = -1))
            .withMetadataFrom(partial, "antigravity")
        assertEquals(15, resized.context_usage?.percent)
        val newer = SessionConfig(context_usage = ContextUsage(used_tokens = 400, percent = -1))
            .withMetadataFrom(resized, "antigravity")
        assertEquals(20, newer.context_usage?.percent)
        val zero = SessionConfig(context_usage = ContextUsage(max_tokens = 1000, percent = 0))
        assertEquals(0, zero.withMetadataFrom(cached, "pi").context_usage?.percent)
        assertEquals(30, zero.withMetadataFrom(cached, "opencode").context_usage?.percent)
    }

    @Test
    fun modelAndConversationBoundariesDiscardPrivateState() {
        val changed = SessionConfig(model = "beta").withMetadataFrom(snapshot, "omp")
        assertNull(changed.context_usage)
        assertNull(changed.quota)
        val other = snapshot.catalogOnly("two")
        assertEquals("two", other.session_id)
        assertEquals("", other.model)
        assertFalse(other.available_models.single().current)
        assertNull(other.context_usage)
        assertNull(other.quota)
    }
}
