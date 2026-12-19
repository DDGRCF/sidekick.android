package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptCompactorTest {
    @Test fun intentSkipsEmptyTurnsAndHandoverMetadata() {
        for (noise in listOf("继续吧", "好的！", "[ERROR] bad", "@.sidekick/attachments/test.jpg", "{\"sidekick_answer_v1\":\"id\"}")) {
            assertEquals("", TranscriptCompactor.extractUserIntent(noise, 120))
        }
        assertEquals("修复会话恢复", TranscriptCompactor.extractUserIntent("[Sidekick Handover]\n旧主题\n[移交指令]\n修复会话恢复", 120))
        assertFalse(TranscriptCompactor.isGroundedTitle("优化通知图标", "用户: 优化会话恢复\n助手: 通知图标"))
        assertEquals("", TranscriptCompactor.summaryBody("<think>等待下一个 token"))
        assertEquals("有效结论", TranscriptCompactor.summaryBody("<think>模型推理</think>有效结论"))
        assertEquals("主题配色", TranscriptCompactor.summaryTitle("## 主题：主题配色"))
        assertEquals("", TranscriptCompactor.summaryTitle("### 主题\n\n### 当前状态\n已完成"))
    }

    @Test fun incrementalSummaryPrioritizesLatestDecisionWithinBudget() {
        val messages = (2L..40L).map { CompactMessage(it, "ASSISTANT", listOf("旧内容".repeat(100))) } +
            CompactMessage(41, "USER", listOf("保留在线会话")) +
            CompactMessage(42, "ASSISTANT", listOf("验证未通过"))
        val result = TranscriptCompactor.compactForSummary(messages, "旧摘要".repeat(500), 1L, 500)
        assertTrue(result.userPrompt.length <= 500)
        assertTrue(result.userPrompt.contains("保留在线会话"))
        assertTrue(result.userPrompt.contains("验证未通过"))
        assertEquals(42L, result.coveredToSeq)
    }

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
    fun compactForTitleDropsToolTraceAndKeepsUserIntent() {
        val msgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_USER", textParts = listOf("排查状态栏通知图标不更新")),
            CompactMessage(
                seq = 2,
                role = "ROLE_ASSISTANT",
                textParts = listOf("已确认资源 ID 正确"),
                toolCalls = listOf("edit_file" to "app/src/main/res/drawable/ic_stat_sidekick.xml"),
                toolErrors = listOf("INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
            ),
            CompactMessage(seq = 3, role = "ROLE_USER", textParts = listOf("先别管这个，改标题生成")),
        )
        val prompt = TranscriptCompactor.compactForTitle(msgs)
        assertFalse(prompt.contains("[操作:"))
        assertFalse(prompt.contains("[报错:"))
        assertFalse(prompt.contains("ic_stat_sidekick.xml"))
        assertTrue(prompt.contains("排查状态栏通知图标不更新"))
        assertTrue(prompt.contains("改标题生成"))
        assertTrue(prompt.contains("已确认资源 ID 正确"))
    }

    @Test
    fun compactForTitleKeepsFirstGoalWhenRecentUsersRepeatIt() {
        val msgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_USER", textParts = listOf("优化标题质量")),
            CompactMessage(seq = 2, role = "ROLE_ASSISTANT", textParts = listOf("收到")),
            CompactMessage(seq = 3, role = "ROLE_USER", textParts = listOf("优化标题质量")),
        )
        val prompt = TranscriptCompactor.compactForTitle(msgs)
        assertEquals(1, prompt.lines().count { it.contains("优化标题质量") })
    }

    @Test
    fun sanitizeSmartTitleRemovesFormattingAndLimitsLength() {
        assertEquals("修复 pi 分页回退", TranscriptCompactor.sanitizeSmartTitle("标题：「修复 pi 分页回退。」\n其它说明"))
        val clipped = TranscriptCompactor.sanitizeSmartTitle("1. 全面优化手机端长对话滚动渲染帧率与通知交互体验", maxChars = 16)
        assertTrue(clipped.length <= 16)
        assertFalse(clipped.startsWith("1."))
    }

    @Test
    fun sanitizeSmartTitleStripsThinkBlocksAndSentenceOpeners() {
        assertEquals(
            "修复聊天翻页回退",
            TranscriptCompactor.sanitizeSmartTitle("<think>先看用户目标</think>\n修复聊天翻页回退"),
        )
        assertEquals("", TranscriptCompactor.sanitizeSmartTitle("<think>还在想就被截断了"))
        assertEquals(
            "优化手机端滚动渲染帧率",
            TranscriptCompactor.sanitizeSmartTitle("用户正在：优化手机端滚动渲染帧率"),
        )
    }

    @Test
    fun sanitizeSmartTitleClipsAtConnectiveInsteadOfMidPhrase() {
        val out = TranscriptCompactor.sanitizeSmartTitle("优化手机端长对话滚动渲染帧率与通知交互体验")
        assertEquals("优化手机端长对话滚动渲染帧率", out)
        assertTrue(out.length <= TranscriptCompactor.SMART_TITLE_MAX_CHARS)
    }

    @Test
    fun isUsableSmartTitleRejectsProseAndStubs() {
        assertTrue(TranscriptCompactor.isUsableSmartTitle("修复聊天翻页回退"))
        assertFalse(TranscriptCompactor.isUsableSmartTitle(""))
        assertFalse(TranscriptCompactor.isUsableSmartTitle("修"))
        assertFalse(TranscriptCompactor.isUsableSmartTitle("用户正在优化手机端长对话滚动渲染帧率"))
        assertFalse(TranscriptCompactor.isUsableSmartTitle("优化渲染，然后重测"))
        assertFalse(TranscriptCompactor.isUsableSmartTitle("标题生成优化，但需要重试一次并且限制长度"))
    }

    @Test
    fun oneGenerationYieldsMatchingTitleAndSummary() {
        val messages = listOf(CompactMessage(1, "USER", listOf("修复聊天翻页回退")))
        val prompt = TranscriptCompactor.compactForSummary(messages)
        assertTrue(prompt.systemPrompt.contains("4 到 12 个字"))
        assertTrue(prompt.systemPrompt.contains("### 当前状态"))
        val output = TranscriptCompactor.linkedSummary("### 主题：聊天翻页回退\n### 当前状态\n已修复", messages)
        assertEquals("聊天翻页回退", output.title)
        assertEquals(output.title, TranscriptCompactor.summaryTitle(output.markdown))
        val fallback = TranscriptCompactor.linkedSummary("### 主题\n通知权限异常\n### 当前状态\n等待验证", messages)
        assertEquals("修复聊天翻页回退", fallback.title)
        assertFalse(fallback.markdown.contains("通知权限"))
        assertTrue(fallback.markdown.contains("等待验证"))
        assertTrue(runCatching { TranscriptCompactor.linkedSummary("### 主题\n聊天翻页回退", messages) }.isFailure)
        assertTrue(runCatching { TranscriptCompactor.linkedSummary("<think>推理中", messages) }.isFailure)
    }

    @Test
    fun titleRequiresConversationEvidenceWithoutBanningLegitimateTopics() {
        val body = "用户: agy 启动不了"
        assertFalse(TranscriptCompactor.isGroundedTitle("端侧小模型自动标题", body))
        assertFalse(TranscriptCompactor.isGroundedTitle("通知图标不更新", body))
        assertTrue(TranscriptCompactor.isGroundedTitle("Agy 登录故障", body))
        assertTrue(TranscriptCompactor.isGroundedTitle("端侧小模型自动标题", "用户: 优化小模型的标题"))
        assertFalse(TranscriptCompactor.isGroundedTitle("PI 登录异常", "用户: API 失败"))
    }

    @Test
    fun titleKeepsLatestRequestAfterPreviousAssistant() {
        val messages = listOf(
            CompactMessage(seq = 1, role = "ROLE_ASSISTANT", textParts = listOf("完成升级")),
            CompactMessage(seq = 2, role = "ROLE_USER", textParts = listOf("agy 启动不了")),
        )
        assertTrue(TranscriptCompactor.compactForTitle(messages).endsWith("agy 启动不了"))
        assertEquals("用户: agy 启动不了", TranscriptCompactor.compactForTitle(messages, 12))
    }

    @Test
    fun compactForTitleDropsOpeningTurnOnceSessionMovesOn() {
        val msgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_USER", textParts = listOf("初始化项目骨架")),
            CompactMessage(seq = 2, role = "ROLE_ASSISTANT", textParts = listOf("已创建模块")),
            CompactMessage(seq = 3, role = "ROLE_USER", textParts = listOf("接入端侧模型")),
            CompactMessage(seq = 4, role = "ROLE_ASSISTANT", textParts = listOf("已接入")),
            CompactMessage(seq = 5, role = "ROLE_USER", textParts = listOf("标题总是跑偏")),
            CompactMessage(seq = 6, role = "ROLE_USER", textParts = listOf("改成按最近几轮生成")),
            CompactMessage(seq = 7, role = "ROLE_USER", textParts = listOf("再把日志噪声过滤掉")),
        )
        val prompt = TranscriptCompactor.compactForTitle(msgs)
        assertFalse(prompt.contains("初始化项目骨架"))
        assertTrue(prompt.contains("标题总是跑偏"))
        assertTrue(prompt.contains("改成按最近几轮生成"))
        assertTrue(prompt.contains("再把日志噪声过滤掉"))
    }

    @Test
    fun extractUserIntentDropsLogsPathsAndCodePlaceholders() {
        val raw = """
            排查一下标题为什么不对
            [代码片段 12行: fun main() { println("hi") }]
            at dev.ddgrcf.sidekick.data.LocalAiCoordinator.requestSmartTitleAsync(LocalAiCoordinator.kt:385)
            Caused by: java.lang.IllegalStateException: boom
            app/server/internal/runtime/proc.go
            2026-11-23T10:12:33 ERROR title failed
        """.trimIndent()
        val intent = TranscriptCompactor.extractUserIntent(raw, 200)
        assertTrue(intent.contains("排查一下标题为什么不对"))
        assertFalse(intent.contains("LocalAiCoordinator"))
        assertFalse(intent.contains("IllegalStateException"))
        assertFalse(intent.contains("proc.go"))
        assertFalse(intent.contains("ERROR title failed"))
        assertFalse(intent.contains("代码片段"))
    }

    @Test
    fun extractUserIntentKeepsNonChineseTurn() {
        val intent = TranscriptCompactor.extractUserIntent("fix the flaky title retry", 200)
        assertTrue(intent.contains("fix the flaky title retry"))
    }

    @Test
    fun localContextBudgetScalesAcross2k4k8k() {
        val b2k = LocalContextBudget.forMaxTokens(2048)
        val b4k = LocalContextBudget.forMaxTokens(4096)
        val b8k = LocalContextBudget.forMaxTokens(8192)

        assertEquals(2048, b2k.effectiveMaxTokens)
        assertEquals(4096, b4k.effectiveMaxTokens)
        assertEquals(8192, b8k.effectiveMaxTokens)
        assertTrue(b2k.summaryInputMaxChars < b4k.summaryInputMaxChars)
        assertTrue(b4k.summaryInputMaxChars < b8k.summaryInputMaxChars)
        assertTrue(b2k.summaryOutputTokens < b8k.summaryOutputTokens)
    }
}
