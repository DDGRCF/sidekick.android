package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.SessionSubscriptionCoordinator
import dev.ddgrcf.sidekick.data.shouldApplySubscription
import dev.ddgrcf.sidekick.proto.v1.Stream
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.reconcileDraftWithRunningConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
