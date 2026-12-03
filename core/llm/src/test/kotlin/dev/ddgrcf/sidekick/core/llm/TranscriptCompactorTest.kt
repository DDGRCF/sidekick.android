package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptCompactorTest {
    @Test
    fun cleanTextL0StripsSystemBlocksAndCollapsesLargeCodeBlocks() {
        val raw = """
            <CONTEXT_SUMMARY>internal noise to ignore</CONTEXT_SUMMARY>
            <USER_REQUEST>
            修复通知栏跳转并压缩测试输出
            </USER_REQUEST>
            ```kotlin
            fun a() = 1
            fun b() = 2
            fun c() = 3
            fun d() = 4
            ```
        """.trimIndent()
        val cleaned = TranscriptCompactor.cleanTextL0(raw)
        assertFalse(cleaned.contains("internal noise"))
        assertTrue(cleaned.contains("修复通知栏跳转并压缩测试输出"))
        assertTrue(cleaned.contains("[代码片段 4行:"))
    }

    @Test
    fun compactForTitleStaysWithinBudgetAndPreservesFirstGoal() {
        val msgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_USER", textParts = listOf("帮我优化 pi 的 chat 页面回退问题")),
            CompactMessage(seq = 2, role = "ROLE_ASSISTANT", textParts = listOf("已定位到 runtime.Messages 顺序分页 bug")),
            CompactMessage(seq = 3, role = "ROLE_USER", textParts = listOf("顺便加上端侧小模型概要")),
            CompactMessage(seq = 4, role = "ROLE_ASSISTANT", textParts = listOf("已增加 MessagesPage 与端侧概要支持")),
        )
        val prompt = TranscriptCompactor.compactForTitle(msgs, maxChars = 600)
        assertTrue(prompt.length <= 600)
        assertTrue(prompt.contains("优化 pi 的 chat 页面回退问题"))
        assertTrue(prompt.contains("MessagesPage"))
    }

    @Test
    fun compactForSummaryUsesIncrementalModeWhenExistingSummaryPresent() {
        val msgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_USER", textParts = listOf("初始化项目")),
            CompactMessage(seq = 2, role = "ROLE_ASSISTANT", textParts = listOf("完成底座")),
            CompactMessage(
                seq = 3,
                role = "ROLE_ASSISTANT",
                textParts = listOf("已修复 app/server/internal/runtime/proc.go 的分页逻辑"),
                toolCalls = listOf("edit_file" to "app/server/internal/runtime/proc.go"),
            ),
        )
        val inc = TranscriptCompactor.compactForSummary(
            messages = msgs,
            existingSummary = "### 主题\n搭建端侧引擎底座",
            coveredSeq = 2L,
            maxChars = 3000,
        )
        assertTrue(inc.isIncremental)
        assertEquals(3L, inc.coveredToSeq)
        assertTrue(inc.userPrompt.contains("搭建端侧引擎底座"))
        assertTrue(inc.userPrompt.contains("proc.go"))
        assertTrue(inc.touchedFiles.contains("proc.go"))
    }

    @Test
    fun sanitizeSmartTitleRemovesFormattingAndLimitsLength() {
        assertEquals("修复 pi 分页回退", TranscriptCompactor.sanitizeSmartTitle("标题：「修复 pi 分页回退。」\n其它说明"))
        val clipped = TranscriptCompactor.sanitizeSmartTitle("1. 全面优化手机端长对话滚动渲染帧率与通知交互体验", maxChars = 16)
        assertTrue(clipped.length <= 16)
        assertFalse(clipped.startsWith("1."))
    }

    @Test
    fun compactForWorkstationBriefingIncrementalPreservesHistoryWithinBudget() {
        val digests = listOf(
            BriefingSessionDigest(
                bridgeId = "b1",
                sid = "s-pi-1",
                tool = "pi",
                title = "修复简报缓存",
                stateLabel = "工作中",
                cwd = "/home/r/repo",
                digest = "正在添加增量更新和三档 GPU/CPU 开关",
            ),
        )
        val out = TranscriptCompactor.compactForWorkstationBriefingIncremental(
            existingBriefing = "### 进行中\n- [s-pi-1] 之前已完成模型接入",
            entries = digests,
            maxChars = 1600,
        )
        assertTrue(out.length <= 1600)
        assertTrue(out.contains("上次工作站简报"))
        assertTrue(out.contains("之前已完成模型接入"))
        assertTrue(out.contains("当前最新会话快照"))
        assertTrue(out.contains("s-pi-1"))
    }
}
