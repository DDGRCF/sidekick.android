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
    fun titlePromptCarriesFewShotRules() {
        val prompt = TranscriptCompactor.buildTitleUserPrompt("用户: 修复聊天翻页回退")
        assertTrue(prompt.contains("用户: 修复聊天翻页回退"))
        assertTrue(prompt.contains("只输出标题"))
        assertTrue(TranscriptCompactor.TITLE_SYSTEM_PROMPT.contains("4 到 12 个字"))
        assertTrue(TranscriptCompactor.TITLE_SYSTEM_PROMPT.contains("标题：修复聊天翻页回退"))
        assertTrue(TranscriptCompactor.TITLE_RETRY_SYSTEM_PROMPT.contains("4 到 10 个字"))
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
    fun buildFollowUpPromptCapsQuestionAndKeepsBriefing() {
        val huge = "为什么".repeat(2000)
        val out = TranscriptCompactor.buildFollowUpPrompt(
            briefingMarkdown = "### 进行中\n- [s-1] 正在部署",
            priorTurns = emptyList(),
            question = huge,
        )
        assertTrue(out.truncatedQuestion)
        assertTrue(out.userPrompt.length <= TranscriptCompactor.FOLLOW_UP_CONTEXT_MAX_CHARS)
        assertTrue(out.userPrompt.contains("当前工作站简报"))
        assertTrue(out.userPrompt.contains("正在部署"))
        assertTrue(out.userPrompt.contains("当前问题"))
    }

    @Test
    fun buildFollowUpPromptPacksAllShortTurnsWhenTheyFit() {
        val turns = (1..6).map { "问题$it" to "回答$it" }
        val out = TranscriptCompactor.buildFollowUpPrompt(
            briefingMarkdown = "### 进行中",
            priorTurns = turns,
            question = "现在呢",
        )
        assertTrue(out.userPrompt.length <= TranscriptCompactor.FOLLOW_UP_CONTEXT_MAX_CHARS)
        assertTrue(out.userPrompt.contains("回答1"))
        assertTrue(out.userPrompt.contains("回答6"))
        assertEquals(0, out.droppedTurns)
    }

    @Test
    fun buildFollowUpPromptDropsOldestTurnsWhenBudgetOverflows() {
        val turns = (1..6).map { "问题$it" to "答".repeat(400) + "$it" }
        val out = TranscriptCompactor.buildFollowUpPrompt(
            briefingMarkdown = "### 进行中",
            priorTurns = turns,
            question = "追问".repeat(300),
        )
        assertTrue(out.userPrompt.length <= TranscriptCompactor.FOLLOW_UP_CONTEXT_MAX_CHARS)
        assertTrue(out.userPrompt.contains("问题6"))
        assertTrue(out.userPrompt.contains("问题5"))
        assertFalse(out.userPrompt.contains("问题1\n"))
        assertTrue(out.droppedTurns > 0)
    }

    @Test
    fun buildFollowUpPromptKeepsAtLeastOnePriorTurnUnderTightBudget() {
        val out = TranscriptCompactor.buildFollowUpPrompt(
            briefingMarkdown = "长简报".repeat(400),
            priorTurns = listOf("上一问" to "上一答"),
            question = "继续",
            maxChars = 1200,
        )
        assertTrue(out.userPrompt.length <= 1200)
        assertTrue(out.userPrompt.contains("上一问"))
        assertTrue(out.userPrompt.contains("上一答"))
    }

    @Test
    fun formatAgeLabelBucketsRecentActivity() {
        val now = 1_000_000_000L
        assertEquals("", TranscriptCompactor.formatAgeLabel(now, 0L))
        assertEquals("刚刚", TranscriptCompactor.formatAgeLabel(now, now - 30_000L))
        assertEquals("5 分钟前", TranscriptCompactor.formatAgeLabel(now, now - 5 * 60_000L))
        assertEquals("3 小时前", TranscriptCompactor.formatAgeLabel(now, now - 3 * 3_600_000L))
        assertEquals("2 天前", TranscriptCompactor.formatAgeLabel(now, now - 2 * 86_400_000L))
        assertEquals("刚刚", TranscriptCompactor.formatAgeLabel(now, now + 60_000L))
    }

    @Test
    fun extractProgressLineDropsToolMarkers() {
        val msg = CompactMessage(
            seq = 2,
            role = "ROLE_ASSISTANT",
            textParts = listOf("已修复分页回退并补上测试"),
            toolCalls = listOf("edit_file" to "app/server/internal/runtime/proc.go"),
            toolErrors = listOf("INSTALL_FAILED_UPDATE_INCOMPATIBLE"),
        )
        val line = TranscriptCompactor.extractProgressLine(msg, 180)
        assertTrue(line.contains("已修复分页回退并补上测试"))
        assertFalse(line.contains("[操作:"))
        assertFalse(line.contains("proc.go"))
        assertFalse(line.contains("INSTALL_FAILED"))
    }

    @Test
    fun extractProgressLineFallsBackWhenThereIsNoProse() {
        val msg = CompactMessage(
            seq = 2,
            role = "ROLE_ASSISTANT",
            toolCalls = listOf("edit_file" to "proc.go"),
        )
        assertTrue(TranscriptCompactor.extractProgressLine(msg, 180).contains("edit_file"))
    }

    @Test
    fun compactForWorkstationBriefingCitesTitlesAndKeepsSidsOut() {
        val out = TranscriptCompactor.compactForWorkstationBriefing(
            listOf(
                BriefingSessionDigest("b1", "s-1", "pi", "修复分页", "等待审批", "/home/r/repo", "卡在权限确认", "3 分钟前"),
                BriefingSessionDigest("b1", "s-2", "codex", "空闲会话", "空闲", "/home/r/other", "", "2 天前"),
            ),
        )
        // The model cited sids verbatim into the briefing, where the user cannot tell which
        // conversation they mean, so the snapshot names sessions by title only.
        assertTrue(out.contains("- [修复分页] pi"))
        assertTrue(out.contains("- [空闲会话] codex"))
        assertFalse(out.contains("s-1"))
        assertFalse(out.contains("s-2"))
        assertTrue(out.contains("(3 分钟前)"))
        assertTrue(out.contains("卡在权限确认"))
        // Only the non-idle entry carries a digest line.
        assertEquals(1, out.lines().count { it.trim().startsWith("摘要:") })
    }

    @Test
    fun compactForWorkstationBriefingIncrementalOnlyDigestsChangedSessions() {
        val unchanged = BriefingSessionDigest("b1", "s-1", "pi", "修复分页", "工作中", "/home/r/repo", "已定位分页 bug")
        val changed = BriefingSessionDigest("b1", "s-2", "pi", "标题跑偏", "等待审批", "/home/r/repo", "等用户确认")
        val previous = mapOf(
            "s-1" to TranscriptCompactor.briefingEntryFingerprint(unchanged),
            "s-2" to "deadbeef",
            "s-3" to "cafebabe",
        )
        val out = TranscriptCompactor.compactForWorkstationBriefingIncremental(
            existingBriefing = "### 进行中\n- [1] 修复分页",
            entries = listOf(unchanged, changed),
            previousFingerprints = previous,
            maxChars = 2000,
        )
        assertTrue(out.contains("## 未变化的会话"))
        assertTrue(out.contains("## 变化或新增的会话"))
        assertTrue(out.contains("等用户确认"))
        assertTrue(out.contains("## 已结束的会话"))
        assertTrue(out.contains("sid=s-3"))
        // The unchanged row keeps its number but carries no digest to re-merge.
        assertFalse(out.contains("已定位分页 bug"))
    }

    @Test
    fun briefingFingerprintsRoundTrip() {
        val map = mapOf("s-1" to "aa", "s-2" to "bb")
        assertEquals(map, TranscriptCompactor.decodeBriefingFingerprints(TranscriptCompactor.encodeBriefingFingerprints(map)))
        assertEquals(emptyMap<String, String>(), TranscriptCompactor.decodeBriefingFingerprints(""))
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
