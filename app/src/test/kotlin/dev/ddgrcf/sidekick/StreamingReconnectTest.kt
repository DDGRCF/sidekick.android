package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator
import dev.ddgrcf.sidekick.data.shouldApplySubscription
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.vm.OPTIMISTIC_SEND_GUARD_MS
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.reconcileDraftWithRunningConfig
import dev.ddgrcf.sidekick.vm.shouldClearDraftOnIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class StreamingReconnectTest {
    @Test
    fun runningConfigRestoresThinkingDraftWhenReenteringSession() {
        val restored = reconcileDraftWithRunningConfig(
            current = StreamingMessageState(),
            config = SessionConfigUi(model = "claude-sonnet-4-6", isRunning = true),
            fallbackModel = "older-model",
        )
        assertTrue(restored.active)
        assertEquals("思考中…", restored.status)
        assertEquals("claude-sonnet-4-6", restored.model)
        assertEquals("", restored.text)
    }

    @Test
    fun runningConfigPreservesExistingActiveStreamingDraft() {
        val live = StreamingMessageState(
            active = true,
            text = "正在生成回复",
            thinking = "先检查依赖",
            status = "正在运行 bash…",
            model = "gpt-5",
        )
        val result = reconcileDraftWithRunningConfig(
            current = live,
            config = SessionConfigUi(model = "gpt-5", isRunning = true),
        )
        assertEquals(live, result)
    }

    @Test
    fun idleConfigDoesNotActivateThinkingDraft() {
        val result = reconcileDraftWithRunningConfig(
            current = StreamingMessageState(),
            config = SessionConfigUi(model = "gpt-5", isRunning = false),
        )
        assertFalse(result.active)
    }

    @Test
    fun foregroundReentryGenerationForcesFreshSubscribe() {
        val applied = SessionSubscriptionCoordinator.Applied(
            streams = listOf(Stream.STREAM_MESSAGES),
            convId = "conv-1",
            generation = 1L,
        )
        // Same foreground lifecycle: no redundant subscribe.
        assertFalse(
            shouldApplySubscription(
                current = applied,
                desired = listOf(Stream.STREAM_MESSAGES),
                convId = "conv-1",
                generation = 1L,
            ),
        )
        // User left and re-entered: new generation forces bridge snapshot replay.
        assertTrue(
            shouldApplySubscription(
                current = applied,
                desired = listOf(Stream.STREAM_MESSAGES),
                convId = "conv-1",
                generation = 2L,
            ),
        )
    }

    @Test
    fun idleConfigClearsDraftWhoseTerminalEventWasLost() {
        val draft = StreamingMessageState(active = true, text = "partial", status = "正在运行 bash…")
        assertTrue(shouldClearDraftOnIdle(draft, emptyList(), nowMs = 1_000_000L))
    }

    @Test
    fun inactiveDraftNeedsNoClearing() {
        assertFalse(shouldClearDraftOnIdle(StreamingMessageState(), emptyList(), nowMs = 1_000_000L))
    }

    @Test
    fun freshOptimisticPromptHoldsDraftOpenDuringIdleRace() {
        val draft = StreamingMessageState(active = true)
        val optimistic = listOf(OptimisticUserMessage(id = "o1", text = "继续", afterSeq = 9, createdMs = 1_000_000L))
        assertFalse(shouldClearDraftOnIdle(draft, optimistic, nowMs = 1_000_000L + 5_000L))
    }

    @Test
    fun staleOptimisticPromptStopsBlockingIdle() {
        val draft = StreamingMessageState(active = true)
        val optimistic = listOf(OptimisticUserMessage(id = "o1", text = "继续", afterSeq = 9, createdMs = 1_000_000L))
        assertTrue(shouldClearDraftOnIdle(draft, optimistic, nowMs = 1_000_000L + OPTIMISTIC_SEND_GUARD_MS + 1))
    }

    @Test
    fun runningConfigCarriesTheBridgeTurnStart() {
        val cfg = SessionConfigUi(model = "gpt-5", isRunning = true, turnStartedUnixMs = 1_700_000_000_000L)
        assertEquals(1_700_000_000_000L, cfg.turnStartedUnixMs)
    }
}
