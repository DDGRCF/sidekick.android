package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.vm.CommittedUserPrompt
import dev.ddgrcf.sidekick.vm.OptimisticPromptCache
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import dev.ddgrcf.sidekick.vm.formatUserFacingError
import dev.ddgrcf.sidekick.vm.matchOptimisticPrompts
import dev.ddgrcf.sidekick.vm.runCatchingNonCancel
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class OptimisticPromptMatcherTest {
    @Test
    fun queuedInputsNeverShareAnEarlierAcknowledgement() {
        val pending = listOf(opt("a", "continue please", 1), opt("b", "continue", 1).copy(queued = true))
        val result = matchOptimisticPrompts(pending, listOf(CommittedUserPrompt(2, "continue please")), nowMs = 5000)
        assertEquals(listOf("b"), ids(result.remaining))
        assertEquals(2L, result.remaining.single().afterSeq)
        val later = matchOptimisticPrompts(result.remaining,
            listOf(CommittedUserPrompt(2, "continue please"), CommittedUserPrompt(3, "other")), nowMs = 30000, maxAgeMs = 10 * 60_000L)
        assertEquals(listOf("b"), ids(later.remaining))
    }

    @Test
    fun identicalQueuedMessagesNeedSeparateConfirmations() {
        val pending = listOf("a", "b").map { opt(it, "继续", 1).copy(queued = true) }
        val first = listOf(CommittedUserPrompt(2, "继续"))
        val result = matchOptimisticPrompts(pending, first, nowMs = 1000)
        assertEquals(listOf("b"), ids(result.remaining))
        val repeated = matchOptimisticPrompts(result.remaining, first, nowMs = 2000)
        assertEquals(listOf("b"), ids(repeated.remaining))
        val both = matchOptimisticPrompts(repeated.remaining, first + CommittedUserPrompt(4, "继续"), nowMs = 3000)
        assertTrue(both.remaining.isEmpty())
        assertEquals(4L, both.matched.single().second.seq)
    }

    @Test
    fun steerOvertakesIdenticalExplicitQueueEntry() {
        val pending = listOf(opt("later", "继续", 1).copy(queued = true), opt("now", "继续", 1))
        val result = matchOptimisticPrompts(pending, listOf(CommittedUserPrompt(2, "继续")), nowMs = 1000)
        assertEquals(listOf("later"), ids(result.remaining))
        assertEquals(2L, result.remaining.single().afterSeq)
        assertTrue(dev.ddgrcf.sidekick.vm.isSerialFollowup("codex", true, "queue"))
        assertTrue(!dev.ddgrcf.sidekick.vm.isSerialFollowup("agy", true, "steer"))
    }

    private fun opt(id: String, text: String, afterSeq: Long, createdMs: Long = 0L) =
        OptimisticUserMessage(id = id, text = text, afterSeq = afterSeq, createdMs = createdMs)

    private fun ids(list: List<OptimisticUserMessage>) = list.map { it.id }

    @Test
    fun firstCommitKeepsTheSecondPendingBubble() {
        // Regression: any commit newer than the anchor used to clear every pending bubble, so the
        // second prompt vanished and reappeared under the answer to the first one.
        val pending = listOf(opt("o1", "第一问", 2), opt("o2", "第二问", 2))
        val committed = listOf(CommittedUserPrompt(3, "第一问"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 1_000L)

        assertEquals(listOf("o2"), ids(result.remaining))
        assertEquals(listOf("o1"), result.matched.map { it.first.id })
    }

    @Test
    fun exactMatchClaimsInSendOrder() {
        val pending = listOf(opt("o1", "A", 0), opt("o2", "A", 0))
        val committed = listOf(CommittedUserPrompt(1, "A"), CommittedUserPrompt(2, "A"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 1_000L)

        assertEquals(emptyList<String>(), ids(result.remaining))
        assertEquals(listOf(1L, 2L), result.matched.map { it.second.seq })
    }

    @Test
    fun repeatedPromptAboveTheAnchorIsNotClaimed() {
        // "继续" exists further up the transcript; only commits newer than the anchor count.
        val pending = listOf(opt("o1", "继续", 5))
        val committed = listOf(CommittedUserPrompt(2, "继续"), CommittedUserPrompt(4, "继续"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 10_000L)

        assertEquals(listOf("o1"), ids(result.remaining))
        assertEquals(emptyList<Long>(), result.matched.map { it.second.seq })
    }

    @Test
    fun attachmentPayloadStillMatchesThePrompt() {
        val pending = listOf(opt("o1", "看这个图", 2))
        val committed = listOf(CommittedUserPrompt(3, "看这个图\n@uploads/a.png"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 1_000L)

        assertEquals(emptyList<String>(), ids(result.remaining))
    }

    @Test
    fun rewrittenPromptWaitsUntilTheBubbleIsStale() {
        val pending = listOf(opt("o1", "原文本", 2, createdMs = 0L))
        val committed = listOf(CommittedUserPrompt(3, "<USER_REQUEST>完全不同的包装</USER_REQUEST>"))

        val fresh = matchOptimisticPrompts(pending, committed, nowMs = 500L)
        assertEquals(listOf("o1"), ids(fresh.remaining))

        val stale = matchOptimisticPrompts(pending, committed, nowMs = 5_000L)
        assertEquals(emptyList<String>(), ids(stale.remaining))
    }

    @Test
    fun unclaimedCommitsAreReported() {
        val pending = listOf(opt("o1", "A", 2))
        val committed = listOf(CommittedUserPrompt(3, "A"), CommittedUserPrompt(4, "别的会话串过来的"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 1_000L)

        assertEquals(listOf("o1"), result.matched.map { it.first.id })
        assertEquals(listOf(4L), result.unclaimed.map { it.seq })
    }

    @Test
    fun sequenceRollbackAfterBackendRestartStillDeduplicatesOptimisticBubble() {
        // Backend restarted with a lower seq space (latestTranscriptSeq=12 < afterSeq=20).
        val pending = listOf(opt("o1", "重新运行测试", afterSeq = 20, createdMs = 1_000L))
        val committed = listOf(
            CommittedUserPrompt(10, "旧问题"),
            CommittedUserPrompt(12, "重新运行测试"),
        )

        val result = matchOptimisticPrompts(
            optimistic = pending,
            committed = committed,
            nowMs = 2_000L,
            latestTranscriptSeq = 12L,
        )

        assertEquals(emptyList<String>(), ids(result.remaining))
        assertEquals(listOf(12L), result.matched.map { it.second.seq })
    }

    @Test
    fun orphanedOptimisticBubbleExpiresAfterMaxAge() {
        val pending = listOf(opt("o1", "孤立气泡", afterSeq = 10, createdMs = 1_000L))
        val committed = listOf(CommittedUserPrompt(8, "更早的消息"))

        val result = matchOptimisticPrompts(
            optimistic = pending,
            committed = committed,
            nowMs = 35_000L,
            latestTranscriptSeq = 10L,
        )

        assertEquals(emptyList<String>(), ids(result.remaining))
    }

    @Test
    fun runCatchingNonCancelRethrowsCancellationAndFormatsErrors() {
        var rethrown = false
        try {
            runCatchingNonCancel<Unit> { throw CancellationException("Job was cancelled") }
        } catch (_: CancellationException) {
            rethrown = true
        }
        assertTrue(rethrown)
        assertEquals(
            "连接正在重连，请稍候",
            formatUserFacingError(IllegalStateException("Job was cancelled"), "连接失败"),
        )
        assertEquals(
            "连接暂时中断，正在自动重连…",
            formatUserFacingError(IllegalStateException("relay websocket offline"), "连接失败"),
        )
    }

    @Test
    fun mergedMultiPromptCommitClearsAllIncludedOptimisticBubbles() {
        val pending = listOf(
            opt("o1", "检查 APK 为什么切换这么慢", afterSeq = 10, createdMs = 1_000L),
            opt("o2", "ok", afterSeq = 10, createdMs = 2_000L),
            opt("o3", "顺便修一下界面优化", afterSeq = 10, createdMs = 3_000L),
        )
        val committed = listOf(
            CommittedUserPrompt(
                11,
                "检查 APK 为什么切换这么慢\nok\n顺便修一下界面优化",
            ),
        )

        val result = matchOptimisticPrompts(pending, committed, nowMs = 5_000L)

        assertEquals(emptyList<String>(), ids(result.remaining))
        assertEquals(listOf("o1", "o2", "o3"), result.matched.map { it.first.id })
        assertEquals(listOf(11L, 11L, 11L), result.matched.map { it.second.seq })
    }

    @Test
    fun identicalPromptsDoNotOverClaimSingleUnmergedCommit() {
        val pending = listOf(
            opt("o1", "A", afterSeq = 0, createdMs = 1_000L),
            opt("o2", "A", afterSeq = 0, createdMs = 2_000L),
        )
        val committed = listOf(CommittedUserPrompt(1, "A"))

        val result = matchOptimisticPrompts(pending, committed, nowMs = 3_000L)

        assertEquals(listOf("o1"), result.matched.map { it.first.id })
        assertEquals(listOf("o2"), ids(result.remaining))
    }

    @Test
    fun longRunningTurnKeepsOptimisticBubbleWithinCustomMaxAge() {
        val pending = listOf(opt("o1", "继续编译发布包", afterSeq = 10, createdMs = 1_000L))
        val committed = listOf(CommittedUserPrompt(8, "更早的消息"))

        val stillActive = matchOptimisticPrompts(
            optimistic = pending,
            committed = committed,
            nowMs = 120_000L,
            maxAgeMs = 10 * 60_000L,
            latestTranscriptSeq = 10L,
        )
        assertEquals(listOf("o1"), ids(stillActive.remaining))

        val expired = matchOptimisticPrompts(
            optimistic = pending,
            committed = committed,
            nowMs = 11 * 60_000L,
            maxAgeMs = 10 * 60_000L,
            latestTranscriptSeq = 10L,
        )
        assertEquals(emptyList<String>(), ids(expired.remaining))
    }

    @Test
    fun optimisticPromptCachePersistsMigratesAndClears() {
        OptimisticPromptCache.clearAll()
        try {
            val now = 100_000L
            val msg1 = opt("o1", "排队消息一", afterSeq = 5, createdMs = now - 5_000L)
            val msg2 = opt("o2", "排队消息二", afterSeq = 5, createdMs = now - 2_000L)

            OptimisticPromptCache.put("b1", "", "sid-1", listOf(msg1))
            assertEquals(listOf("o1"), ids(OptimisticPromptCache.get("b1", "", "sid-1", nowMs = now)))

            OptimisticPromptCache.migrate("b1", "sid-1", "conv-1", nowMs = now)
            assertEquals(listOf("o1"), ids(OptimisticPromptCache.get("b1", "conv-1", "sid-new", nowMs = now)))

            OptimisticPromptCache.put("b1", "conv-1", "sid-new", listOf(msg1, msg2))
            assertEquals(
                listOf("o1", "o2"),
                ids(OptimisticPromptCache.get("b1", "conv-1", "sid-another", nowMs = now)),
            )

            OptimisticPromptCache.clear("b1", "conv-1", "sid-another")
            assertEquals(emptyList<String>(), ids(OptimisticPromptCache.get("b1", "conv-1", "sid-another", nowMs = now)))
        } finally {
            OptimisticPromptCache.clearAll()
        }
    }
}
