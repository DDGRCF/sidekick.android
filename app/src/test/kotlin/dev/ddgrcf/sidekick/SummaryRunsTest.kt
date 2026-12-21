package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.store.SessionAiMetaEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SummaryRunsTest {
    @Test fun automaticSummaryReservesMemoryAboveSystemThreshold() {
        val mib = 1024L * 1024
        assertFalse(automaticSummaryFits(4096*mib, 512*mib, true, 0))
        assertFalse(automaticSummaryFits(2400*mib, 512*mib, false, 1400*mib))
        assertTrue(automaticSummaryFits(2400*mib, 512*mib, false, 0))
        assertTrue(automaticSummaryFits(4096*mib, 512*mib, false, 1400*mib))
    }

    private val key = SummaryKey("b", "c")
    private val saved = SummaryStreamState(smartTitle = "消息同步", markdown = "### 主题\n消息同步\n\n已完成")

    @Test fun autoTitleChatAndHistoryShareOneRunEvenIfTheFirstViewerLeaves() = runBlocking {
        val runs = SummaryRuns(this)
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val auto = runs.startOrJoin(key) { update ->
            calls++
            update(SummaryStreamState(streaming = true))
            release.await()
            saved
        }
        val observer = async(start = CoroutineStart.UNDISPATCHED) { auto.last() }
        assertTrue(auto.first().streaming)
        val chat = runs.startOrJoin(key) { error("重复生成") }
        val history = requireNotNull(runs.active(key))
        observer.cancelAndJoin()
        release.complete(Unit)
        assertEquals(saved, chat.last())
        assertEquals(saved, history.last())
        assertNull(runs.active(key))
        assertEquals(1, calls)
        val refreshed = saved.copy(smartTitle = "更新后的标题")
        assertEquals(refreshed, runs.startOrJoin(key) { refreshed }.last())
    }

    @Test fun failuresClearTheInFlightRunAndBridgesAreIsolated() = runBlocking {
        val runs = SummaryRuns(this)
        val failure = runs.startOrJoin(key) { error("失败") }
        val other = runs.startOrJoin(key.copy(bridge = "other")) { saved }
        assertEquals("失败", failure.last().error)
        assertEquals(saved, other.last())
        assertEquals(saved, runs.startOrJoin(key) { saved }.last())
    }

    @Test fun cachedPairRequiresTheSameTopicAndMessageBoundary() {
        val meta = SessionAiMetaEntity("b", "c", smartTitle = saved.smartTitle,
            summaryMarkdown = saved.markdown, titleMsgSeq = 42, coveredMsgSeq = 42)
        assertTrue(meta.isLinked())
        val untitled = meta.copy(smartTitle = "", summaryMarkdown = "### 当前状态\n已发布")
        assertTrue(untitled.isLinked())
        assertFalse(untitled.copy(titleMsgSeq = 41).isLinked())
        assertFalse(meta.copy(smartTitle = "").isLinked())
        assertFalse(meta.copy(smartTitle = "支持三种吧", summaryMarkdown = "### 主题\n支持三种吧\n已完成").isLinked())
        assertTrue(meta.copy(titleMsgSeq = 0).isLinked())
        assertFalse(meta.copy(titleMsgSeq = 43).isLinked())
        assertFalse(meta.copy(smartTitle = "另一条标题").isLinked())
        assertFalse(meta.copy(summaryMarkdown = "").isLinked())
    }

    @Test fun automaticRefreshWaitsForAnAnsweredRequestAndIgnoresToolNoise() {
        val user = CompactMessage(1, "USER", listOf("修复会话恢复"))
        val reply = CompactMessage(2, "ASSISTANT", listOf("已经修复"))
        val turns = listOf(user, reply)
        assertTrue(needsAutomaticSummary(turns, 0))
        assertFalse(needsAutomaticSummary(turns, 2))
        assertFalse(needsAutomaticSummary(turns + CompactMessage(3, "TOOL", listOf("ok")), 2))
        assertFalse(needsAutomaticSummary(turns + user.copy(seq = 3, textParts = listOf("继续")) + reply.copy(seq = 4), 2))
        assertFalse(needsAutomaticSummary(turns + user.copy(seq = 3), 2))
        assertTrue(needsAutomaticSummary(turns + user.copy(seq = 3) + reply.copy(seq = 4), 2))
    }
}
