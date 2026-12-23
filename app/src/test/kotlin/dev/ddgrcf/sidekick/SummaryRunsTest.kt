// 2026-12-22 补足历史重置后缺失的标题依据，复用已生成的概要。
package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.llm.CompactMessage
import dev.ddgrcf.sidekick.core.llm.TranscriptCompactor
import dev.ddgrcf.sidekick.util.ChatTrace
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

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class SummaryRunsTest {
    /** 复现历史重置后的四十条非用户消息，补页后只取已覆盖的主题。 */
    @Test fun resetTailRecoversTitleWithoutAnotherInference() = runBlocking {
        val tail = (224L..263L).map { CompactMessage(it, "ASSISTANT", listOf("正在检查")) }
        val request = CompactMessage(223, "ROLE_USER", listOf("修复远程控制闪退"))
        val newRequest = CompactMessage(264, "ROLE_USER", listOf("调整通知栏布局"))
        var pages = 0
        val rows = summaryWithRequests(tail, { 224L }, { pages++; true }, { listOf(request) + tail })
        assertEquals(1, pages)
        val old = SessionAiMetaEntity("b", "c", summaryMarkdown = "### 当前状态\n正在检查",
            coveredMsgSeq = 263, titleMsgSeq = 263)
        assertEquals("修复远程控制闪退", old.recoveredTitle(rows + newRequest))
        assertEquals("", old.recoveredTitle(tail + newRequest))
        assertEquals(rows, summaryWithRequests(rows, { error("无需补页") }, { false }, { emptyList() }))
    }

    /** 工具密集历史有页数上限，锚点重置后重新读取当前窗口。 */
    @Test fun requestLookupIsBoundedAndStopsOnReset() = runBlocking {
        val tail = listOf(CompactMessage(800, "ASSISTANT", listOf("检查中")))
        var pages = 0
        summaryWithRequests(tail, { 800L - pages }, { pages++; true }, { tail })
        assertEquals(3, pages)
        assertTrue(summaryWithRequests(tail, { 800L }, { false }, { emptyList() }).isEmpty())
    }

    @Test fun rejectedIncrementalTitleKeepsLastGoodTitleAndAdvancesProgress() {
        val old = "优化通知栏布局"
        val previous = SessionAiMetaEntity("b", "c", smartTitle = old,
            summaryMarkdown = "### 主题\n$old\n旧进展", modelId = "a", coveredMsgSeq = 1004)
        val rows = listOf(CompactMessage(1005, "USER", listOf("为什么这里还是不对呀？")),
            CompactMessage(1021, "ASSISTANT", listOf("正在检查")))
        val generated = TranscriptCompactor.linkedSummary(
            "### 主题\n修复键盘遮挡问题\n### 当前状态\n正在检查", rows, old, 1004,
        )
        assertEquals("", generated.title)
        val kept = requireNotNull(generated.forPublication(previous, AiRefreshMode.INCREMENTAL))
        assertEquals(old, kept.title)
        assertEquals("### 主题\n$old\n\n### 当前状态\n正在检查", kept.markdown)
        assertTrue(previous.copy(smartTitle = kept.title, summaryMarkdown = kept.markdown,
            coveredMsgSeq = 1021, titleMsgSeq = 1021).isLinked())
        assertNull(generated.forPublication(previous, AiRefreshMode.FULL))
        assertEquals(generated, generated.forPublication(null, AiRefreshMode.INCREMENTAL))
        val next = TranscriptCompactor.SessionSummary("修复键盘遮挡", "### 主题\n修复键盘遮挡\n已处理")
        assertEquals(next, next.forPublication(previous, AiRefreshMode.INCREMENTAL))
        assertEquals(next, next.forPublication(previous, AiRefreshMode.FULL))
    }

    @Test fun summaryDiagnosticsExplainTheDecisionWithoutExportingTextOrIdentifiers() {
        ChatTrace.clear()
        try {
            val privateKey = SummaryKey("private-bridge", "private-session")
            val trace = SummaryTrace(privateKey, AiRefreshMode.FULL)
            val title = "优化通知栏计时布局"
            val input = listOf(CompactMessage(1, "USER", listOf(title)))
            val raw = "### 主题\n可以帮忙修改\n### 当前状态\n内部进展"
            val meta = SessionAiMetaEntity(privateKey.bridge, privateKey.session, smartTitle = title,
                summaryMarkdown = "### 主题\n$title\n内部进展", modelId = "private-model")
            trace.request(meta, "private-selected", active = false, cache = false, byConversation = true)
            val result = TranscriptCompactor.linkedSummary(raw, input, title, onDecision = trace::decision)
            assertEquals(TranscriptCompactor.linkedSummary(raw, input, title), result)
            SummaryTrace.display(privateKey, true, false, saved)
            val log = ChatTrace.snapshot()
            assertTrue(log.contains("[ai.summary]"))
            assertTrue(log.contains("mode=FULL"))
            assertTrue(log.contains("source=REQUEST firstReject=VAGUE"))
            assertTrue(log.contains("list=conversation"))
            listOf("private-", title, "可以帮忙修改", "内部进展", saved.smartTitle).forEach {
                assertFalse(log.contains(it))
            }
        } finally {
            ChatTrace.clear()
        }
    }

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
        val auto = runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) { update ->
            calls++
            update(SummaryStreamState(streaming = true))
            release.await()
            saved
        }
        val observer = async(start = CoroutineStart.UNDISPATCHED) { auto.last() }
        assertTrue(auto.first().streaming)
        val chat = runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) { error("重复生成") }
        val history = requireNotNull(runs.active(key, "a", AiRefreshMode.OPEN))
        observer.cancelAndJoin()
        release.complete(Unit)
        assertEquals(saved, chat.last())
        assertEquals(saved, history.last())
        assertNull(runs.active(key, "a", AiRefreshMode.OPEN))
        assertEquals(1, calls)
        val refreshed = saved.copy(smartTitle = "更新后的标题")
        assertEquals(refreshed, runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) { refreshed }.last())
    }

    @Test fun fullRefreshAndModelChangeWaitWithoutTakingThePreviousResult() = runBlocking {
        val runs = SummaryRuns(this)
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val auto = runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) {
            gate.await()
            order += "auto"
            saved
        }
        assertNull(runs.active(key, "a", AiRefreshMode.FULL))
        val full = runs.startOrJoin(key, "a", AiRefreshMode.FULL) {
            order += "full"
            saved.copy(updatedMs = 2)
        }
        val duplicate = runs.startOrJoin(key, "a", AiRefreshMode.FULL) { error("重复全量推理") }
        assertNull(runs.active(key, "b", AiRefreshMode.OPEN))
        val switched = runs.startOrJoin(key, "b", AiRefreshMode.OPEN) {
            order += "switched"
            saved.copy(modelId = "b")
        }
        gate.complete(Unit)
        assertEquals("b", switched.last().modelId)
        assertEquals(listOf("auto", "full", "switched"), order)
        assertEquals(saved, auto.last())
        assertEquals(2L, full.last().updatedMs)
        assertEquals(full.last(), duplicate.last())
    }

    @Test fun failuresClearTheInFlightRunAndBridgesAreIsolated() = runBlocking {
        val runs = SummaryRuns(this)
        val failure = runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) { error("失败") }
        val other = runs.startOrJoin(key.copy(bridge = "other"), "a", AiRefreshMode.OPEN) { saved }
        assertEquals("失败", failure.last().error)
        assertEquals(saved, other.last())
        assertEquals(saved, runs.startOrJoin(key, "a", AiRefreshMode.INCREMENTAL) { saved }.last())
    }

    @Test fun cachedPairRequiresTheSameTopicAndMessageBoundary() {
        val meta = SessionAiMetaEntity("b", "c", smartTitle = saved.smartTitle,
            summaryMarkdown = saved.markdown, titleMsgSeq = 42, coveredMsgSeq = 42)
        assertTrue(meta.isLinked())
        assertTrue(meta.copy(modelId = "a").matchesModel("a"))
        assertFalse(meta.copy(modelId = "a").matchesModel("b"))
        assertFalse(meta.matchesModel("b"))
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
