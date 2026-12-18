package dev.ddgrcf.sidekick.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptCompactorTest {
    @Test
    fun briefingStreamsOnlyRecognizedTextAndResetsTheCurrentBatch() {
        val a = BriefingSessionDigest("b", "actual-id", "pi", "登录", "工作中", "/", "待验证", "", 8, "new")
        val b = a.copy(sid = "other", title = "列表", digest = "验证滚动")
        val old = BriefingRow(a.sid, "登录", "工作中", "过期进展", 7, 10, "old")
        val batch = BriefingBatch(listOf(a, b), mapOf(a.sid to old), 240)
        assertFalse(batch.prompt.contains("actual-id"))
        assertFalse(batch.prompt.contains("过期进展"))
        assertTrue(batch.rows("s1|").isEmpty())
        assertTrue(batch.rows("s8|未知").isEmpty())
        assertEquals("正在", batch.rows("s1|正在").getValue(a.sid).line)
        val live = batch.rows("s1|正在验证\ns2｜滚")
        assertEquals("正在验证", live.getValue(a.sid).line)
        assertEquals("滚", live.getValue(b.sid).line)
        assertTrue(batch.rows("").isEmpty())
        val committed = batch.rows("s1|验证完成", commitAt = 42)
        assertEquals("验证滚动", committed.getValue(b.sid).line)
        assertEquals(42L, committed.getValue(a.sid).updatedMs)
        val next = BriefingBatch(listOf(b), emptyMap(), 240)
        fun preview(text: String) = TranscriptCompactor.mergeBriefingRows(
            listOf(a, b), committed.values.toList(), next.rows(text),
        ).map { it.line }
        assertEquals(listOf("验证完成", "新进展"), preview("s1|新进展"))
        assertEquals(listOf("验证完成", "验证滚动"), preview(""))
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
    fun titlePromptAvoidsExampleLeakage() {
        val prompt = TranscriptCompactor.buildTitleUserPrompt("用户: 修复聊天翻页回退")
        assertTrue(prompt.contains("用户: 修复聊天翻页回退"))
        assertTrue(prompt.contains("只输出标题"))
        assertTrue(TranscriptCompactor.TITLE_SYSTEM_PROMPT.contains("4 到 12 个字"))
        assertFalse(TranscriptCompactor.TITLE_SYSTEM_PROMPT.contains("示例"))
        assertFalse(TranscriptCompactor.TITLE_RETRY_SYSTEM_PROMPT.contains("示例"))
        assertTrue(TranscriptCompactor.TITLE_RETRY_SYSTEM_PROMPT.contains("4 到 10 个字"))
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
        // Snapshot names sessions cleanly by title and tool while keeping raw sids out.
        assertTrue(out.contains("- 修复分页 (pi)"))
        assertTrue(out.contains("- 空闲会话 (codex)"))
        assertFalse(out.contains("s-1"))
        assertFalse(out.contains("s-2"))
        assertTrue(out.contains("(3 分钟前)"))
        assertTrue(out.contains("卡在权限确认"))
        // Only the non-idle entry carries a digest line, and entries are pre-grouped by urgency.
        assertEquals(1, out.lines().count { it.trim().startsWith("摘要:") })
        assertTrue(out.contains("[待优先处理]"))
        assertTrue(out.contains("[近期空闲]"))
    }

    @Test
    fun compactForWorkstationBriefingWeightsUrgentDigestsAndDeduplicatesSharedRepo() {
        val urgentLongDigest = "卡在审批命令 git push --force，需要确认是否覆盖远端历史提交并同步更新子模块指针。".repeat(3)
        val entries = listOf(
            BriefingSessionDigest("b1", "s-1", "claude", "发布审批", "等待审批", "/home/r/sidekick.nvim", urgentLongDigest, "刚刚"),
            BriefingSessionDigest("b1", "s-2", "pi", "空闲一", "空闲", "/home/r/sidekick.nvim", "", "2 天前"),
            BriefingSessionDigest("b1", "s-3", "pi", "空闲二", "空闲", "/home/r/sidekick.nvim", "", "3 天前"),
            BriefingSessionDigest("b1", "s-4", "pi", "空闲三", "空闲", "/home/r/sidekick.nvim", "", "4 天前"),
        )
        val out = TranscriptCompactor.compactForWorkstationBriefing(entries, maxChars = 1200)
        // Shared workspace directory is factored out once instead of repeated on every line.
        assertTrue(out.contains("共享工作目录: sidekick.nvim"))
        assertFalse(out.contains("目录=sidekick.nvim"))
        // Idle rows with empty digests do not starve the urgent session's digest budget.
        val digestLine = out.lines().first { it.trim().startsWith("摘要:") }
        assertTrue("Expected >120 chars for urgent digest, got ${digestLine.length}", digestLine.length > 120)
    }

    @Test
    fun extractBriefingDigestSurfacesToolErrorsAndFreshUserIntent() {
        val errorMsgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_ASSISTANT", textParts = listOf("准备执行构建")),
            CompactMessage(seq = 2, role = "ROLE_TOOL", toolErrors = listOf("exit status 1: undefined reference to foo")),
        )
        val errDigest = TranscriptCompactor.extractBriefingDigest(errorMsgs, "异常中断")
        assertTrue(errDigest.contains("undefined reference to foo"))

        val workingMsgs = listOf(
            CompactMessage(seq = 1, role = "ROLE_ASSISTANT", textParts = listOf("上轮旧回复已完成")),
            CompactMessage(seq = 2, role = "ROLE_USER", textParts = listOf("现在帮我优化思考强度拉杆视觉")),
        )
        val workDigest = TranscriptCompactor.extractBriefingDigest(workingMsgs, "工作中")
        assertTrue(workDigest.contains("优化思考强度拉杆视觉"))
        assertFalse(workDigest.contains("上轮旧回复"))
    }



    @Test
    fun localContextBudgetScalesAcross2k4k8k() {
        val b2k = LocalContextBudget.forMaxTokens(2048)
        val b4k = LocalContextBudget.forMaxTokens(4096)
        val b8k = LocalContextBudget.forMaxTokens(8192)

        assertEquals(2048, b2k.effectiveMaxTokens)
        assertEquals(4096, b4k.effectiveMaxTokens)
        assertEquals(8192, b8k.effectiveMaxTokens)
        assertTrue(b4k.briefingMaxSessions >= 30)
        assertTrue(b4k.briefingInputMaxChars >= 3000)
        assertTrue(b2k.briefingInputMaxChars < b4k.briefingInputMaxChars)
        assertTrue(b4k.briefingInputMaxChars < b8k.briefingInputMaxChars)
        assertTrue(b2k.briefingOutputTokens < b4k.briefingOutputTokens)
        assertTrue(b4k.briefingOutputTokens < b8k.briefingOutputTokens)
        assertTrue(b2k.followUpContextMaxChars < b4k.followUpContextMaxChars)
        assertTrue(b4k.followUpContextMaxChars < b8k.followUpContextMaxChars)
    }

    @Test
    fun partitionForWorkstationBriefingKeepsSmallSetsSingleBatchAndSplitsLargeSets() {
        val small = (1..3).map { i ->
            BriefingSessionDigest("b1", "s-$i", "codex", "会话$i", "工作中", "/home/r/repo", "进度说明$i")
        }
        val smallBatches = TranscriptCompactor.partitionForWorkstationBriefing(
            entries = small,
            maxCharsPerBatch = 3400,
            maxSessionsPerBatch = 10,
            maxBatches = 4,
        )
        assertEquals(1, smallBatches.size)
        assertEquals(3, smallBatches.first().size)

        val large = (1..15).map { i ->
            BriefingSessionDigest("b1", "s-$i", "pi", "重构模块$i", "工作中", "/home/r/repo$i", "第 $i 项详细进度".repeat(4))
        }
        val largeBatches = TranscriptCompactor.partitionForWorkstationBriefing(
            entries = large,
            maxCharsPerBatch = 1200,
            maxSessionsPerBatch = 4,
            maxBatches = 3,
        )
        assertEquals(3, largeBatches.size)
        assertTrue(largeBatches.all { it.size in 1..4 })
    }

    @Test
    fun compactForWorkstationBriefingReduceFitsWithinBudget() {
        val out = TranscriptCompactor.compactForWorkstationBriefingReduce(
            batchSummaries = listOf(
                "### 需优先处理\n- 发布审批等待确认" + "详情".repeat(300),
                "### 进行中\n- 终端适配持续推进" + "细节".repeat(300),
            ),
            totalSessions = 14,
            maxChars = 700,
        )
        assertTrue(out.length <= 700)
        assertTrue(out.contains("## 第 1/2 批工作站要点"))
        assertTrue(out.contains("## 第 2/2 批工作站要点"))
        assertTrue(out.contains("发布审批等待确认"))
    }

    @Test
    fun briefingRowsRoundTripKeepsCursorAndLine() {
        val rows = listOf(
            BriefingRow("s-1", "修复分页", "工作中", "在改分页查询", 42L, 1000L),
            BriefingRow("s-2", "部署脚本", "空闲", "", 7L, 2000L),
        )
        val decoded = TranscriptCompactor.decodeBriefingRows(TranscriptCompactor.encodeBriefingRows(rows))
        assertEquals(rows, decoded)
    }

    @Test
    fun renderBriefingRowsGroupsByUrgencyAndNeverDropsRows() {
        val rows = listOf(
            BriefingRow("s-1", "普通会话", "空闲", "已合并", 5L, 0L),
            BriefingRow("s-2", "等审批", "等待审批", "等确认删除", 9L, 0L),
            BriefingRow("s-3", "在做的", "工作中", "在跑测试", 12L, 0L),
        )
        val md = TranscriptCompactor.renderBriefingRows(rows)
        assertTrue(md.indexOf("需优先处理") < md.indexOf("进行中"))
        assertTrue(md.indexOf("进行中") < md.indexOf("空闲会话"))
        rows.forEach { assertTrue(md.contains(it.title)) }
        assertTrue(md.contains("等确认删除"))
        // 空行：只写标题，不留冒号尾巴
        assertTrue(md.lines().none { it.trim() == "- ：" })
    }

    @Test
    fun needsBriefingRewriteUsesCursorAndState() {
        val entry = BriefingSessionDigest("b1", "s-1", "pi", "标题", "工作中", "/r", "进展", "", 30L)
        val previous = BriefingRow("s-1", "标题", "工作中", "旧进展", 20L, 0L)
        assertTrue(TranscriptCompactor.needsBriefingRewrite(entry, null))
        assertTrue(TranscriptCompactor.needsBriefingRewrite(entry, previous))
        assertFalse(TranscriptCompactor.needsBriefingRewrite(entry.copy(lastSeq = 20L), previous))
        assertTrue(TranscriptCompactor.needsBriefingRewrite(entry.copy(lastSeq = 20L, stateLabel = "空闲"), previous))
    }

    @Test
    fun briefingCannotReuseReboundConversationOrRewoundCursor() {
        val old = BriefingRow("sid", "旧标题", "工作中", "旧内容", 20L, 10L, "old")
        val fresh = BriefingSessionDigest("b", "sid", "pi", "新标题", "工作中", "/", "", "", 20L, "new")
        assertEquals(listOf(old), TranscriptCompactor.decodeBriefingRows(TranscriptCompactor.encodeBriefingRows(listOf(old))))
        assertTrue(TranscriptCompactor.needsBriefingRewrite(fresh, old))
        assertTrue(TranscriptCompactor.needsBriefingRewrite(fresh.copy(conversation = "old", lastSeq = 2L), old))
        assertTrue(TranscriptCompactor.mergeBriefingRows(listOf(fresh), listOf(old), emptyMap()).isEmpty())
    }

    @Test
    fun mergeBriefingRowsKeepsUnchangedDropsVanishedAndFollowsCurrentOrder() {
        val previous = listOf(
            BriefingRow("s-1", "旧标题A", "工作中", "旧进展A", 20L, 0L),
            BriefingRow("s-2", "旧标题B", "空闲", "旧进展B", 11L, 0L),
            BriefingRow("s-gone", "已结束", "空闲", "旧行", 3L, 0L),
        )
        val current = listOf(
            BriefingSessionDigest("b1", "s-2", "pi", "新自动标题B", "空闲", "/r", "", "", 11L),
            BriefingSessionDigest("b1", "s-1", "pi", "旧标题A", "工作中", "/r", "新内容", "", 40L),
            BriefingSessionDigest("b1", "s-new", "pi", "新会话", "工作中", "/r", "刚开工", "", 2L),
        )
        val rewritten = mapOf("s-1" to BriefingRow("s-1", "旧标题A", "工作中", "新进展A", 40L, 1L))
        val merged = TranscriptCompactor.mergeBriefingRows(current, previous, rewritten)
        assertEquals(listOf("s-2", "s-1"), merged.map { it.sid })
        assertEquals("新自动标题B", merged[0].title)
        assertEquals("旧进展B", merged[0].line)
        assertEquals("新进展A", merged[1].line)
    }

    @Test
    fun parseBriefingLineResponseTakesKnownSidsOnly() {
        val raw = """
            s-1|在改分页查询
            - s-2 | 等用户确认
            胡说八道没有分隔符
            s-unknown|不该出现
        """.trimIndent()
        val parsed = TranscriptCompactor.parseBriefingLineResponse(raw, setOf("s-1", "s-2"))
        assertEquals(mapOf("s-1" to "在改分页查询", "s-2" to "等用户确认"), parsed)
    }

    @Test
    fun buildBriefingLinePromptCarriesSidTitleDigestAndPreviousLine() {
        val longDigest = "关键报错堆栈：" + "x".repeat(360) + "TAIL_MARKER"
        val entry = BriefingSessionDigest("b1", "s-1", "pi", "修复分页", "工作中", "/r", longDigest, "", 9L)
        val prompt = TranscriptCompactor.buildBriefingLinePrompt(
            entries = listOf(entry),
            previousLines = mapOf("s-1" to "上一版进展"),
            digestMaxChars = 500,
        )
        assertTrue(prompt.contains("sid=s-1"))
        assertTrue(prompt.contains("修复分页"))
        assertTrue(prompt.contains("上一版进展"))
        assertTrue(prompt.contains("TAIL_MARKER"))
        assertTrue(prompt.contains("sid|一句话进展"))
    }
}
