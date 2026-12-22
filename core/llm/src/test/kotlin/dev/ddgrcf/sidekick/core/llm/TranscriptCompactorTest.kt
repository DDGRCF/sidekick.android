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
        assertEquals("### 当前状态\n待验证", TranscriptCompactor.streamingContent("### 主题\n错误的草稿\n### 当前状态\n待验证"))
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
        assertFalse(inc.userPrompt.contains("搭建端侧引擎底座"))
        assertFalse(inc.userPrompt.contains("已有概要"))
        assertTrue(inc.userPrompt.contains("proc.go"))
        assertTrue(inc.touchedFiles.contains("proc.go"))
    }

    @Test fun previousTitleNeverEntersIncrementalPrompt() {
        val body = "### 已完成进展\n已调低码率\n### 当前状态\n等待复测\n### 涉及关键文件\nPreview.kt"
        val messages = listOf(
            CompactMessage(1, "USER", listOf("修复投屏掉帧")),
            CompactMessage(2, "ASSISTANT", listOf("复测通过")),
        )
        for (topic in listOf("### 主题\nrelease 一下", "### 主题：修复投屏掉帧旧版", "## 主题\n\n旧版标题")) {
            val result = TranscriptCompactor.compactForSummary(messages, "$topic\n\n$body", 1)
            assertTrue(result.isIncremental)
            assertEquals("## 已有概要\n$body\n\n## 新增进展\n助手: 复测通过\n\n主题依据：修复投屏掉帧", result.userPrompt)
        }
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
        val out = TranscriptCompactor.sanitizeSmartTitle("优化手机端长对话滚动渲染帧率与通知交互体验", maxChars = 18)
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
        assertTrue(prompt.systemPrompt.contains("8 到 24 字"))
        assertTrue(prompt.systemPrompt.contains("### 当前状态"))
        val output = TranscriptCompactor.linkedSummary("### 主题：聊天翻页回退\n### 当前状态\n已修复", messages)
        assertEquals("修复聊天翻页回退", output.title)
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
        assertFalse(TranscriptCompactor.isGroundedTitle("Agy 登录故障", body))
        assertTrue(TranscriptCompactor.isGroundedTitle("Agy 启动故障", body))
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
        val recent = (8L..12L).map { CompactMessage(it, "USER", listOf("标题生成回归用例 $it")) }
        val prompt = TranscriptCompactor.compactForTitle(msgs + recent)
        assertEquals(8, prompt.lines().count { it.startsWith("用户: ") })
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

    @Test fun preserveProductNamesAndAvoidHalfAnEnglishWord() {
        val title = "Android WebRTC 屏幕预览初始化闪退修复"
        assertEquals(title, TranscriptCompactor.sanitizeSmartTitle(title))
        assertEquals("Android WebRTC", TranscriptCompactor.sanitizeSmartTitle("Android WebRTC video preview", 18))
        assertEquals("", TranscriptCompactor.sanitizeSmartTitle(title, 0))
        assertFalse(TranscriptCompactor.isGroundedTitle("Claude 额度重置时间", "用户: Gemini 额度重置时间"))
        assertFalse(TranscriptCompactor.isGroundedTitle("Android 支付异常", "用户: iOS 支付异常"))
        assertFalse(TranscriptCompactor.isGroundedTitle("Android 支付异常", "用户: Android 屏幕预览闪退"))
        assertFalse(TranscriptCompactor.isGroundedTitle("聊天消息搜索", "用户: 聊天页面支持电脑屏幕预览"))
    }

    @Test fun fullRefreshIgnoresOldTitleAndVagueFollowUps() {
        val task = "优化通知栏计时布局"
        val raw = "### 主题\n可以帮忙修改\n### 当前状态\n正在处理"
        for (command in listOf("可以帮忙修改", "处理 release 一下", "麻烦帮忙修改一下", "可以先改动")) {
            val messages = listOf(CompactMessage(1, "USER", listOf(task)), CompactMessage(2, "USER", listOf(command)))
            assertFalse(command, TranscriptCompactor.isUsableSmartTitle(command))
            assertTrue(command, TranscriptCompactor.compactForSummary(messages).userPrompt.endsWith(task))
            assertEquals(task, TranscriptCompactor.linkedSummary(raw, messages, command, 1).title)
            assertEquals(task, TranscriptCompactor.linkedSummary(raw, messages, "调整通知栏计时布局").title)
        }
        val changed = listOf(CompactMessage(1, "USER", listOf("请修复 release 签名失败")))
        assertTrue(TranscriptCompactor.compactForSummary(changed).userPrompt.endsWith("签名失败"))
    }

    @Test fun englishTaskKeepsItsVerbAndSummaryStopsAfterFiles() {
        val title = "Fix Android WebRTC video preview startup crash"
        val messages = listOf(CompactMessage(1, "USER", listOf(title)))
        val raw = "### 主题\n$title\n### 当前状态\n已检查\n### 涉及关键文件\n虚构文档\n### 用户需求\n回显"
        val result = TranscriptCompactor.linkedSummary(raw, messages)
        assertEquals(title, result.title)
        assertEquals("### 主题\n$title\n\n### 当前状态\n已检查", result.markdown)
        assertFalse(TranscriptCompactor.streamingContent(raw).contains("回显"))
    }

    @Test fun longPromptKeepsRecentTaskAndDropsOldOpening() {
        val messages = (1L..50L).map { CompactMessage(it, "USER", listOf("任务编号$it " + "背景".repeat(100))) } +
            CompactMessage(51, "USER", listOf("修复投屏横屏黑边"))
        val prompt = TranscriptCompactor.compactForSummary(messages, maxChars = 6800)
        assertTrue(prompt.userPrompt.length <= 2400)
        assertFalse(prompt.userPrompt.contains("任务编号1 "))
        assertTrue(prompt.userPrompt.endsWith("修复投屏横屏黑边"))
    }

    @Test fun followUpsCanUpdateProgressWithoutBecomingTitles() {
        val title = "Android 旁白追问界面优化"
        val result = "### 主题\n发布新版\n### 当前状态\n已发布"
        val first = CompactMessage(1, "USER", listOf("帮我优化旁白追问界面"))
        for (command in listOf("release", "release 一下", "Release一下吧", "打包", "好了没？", "开始", "支持三种吧", "继续吧", "提交修改",
            "为啥没反应啊", "Can you test it?", "发布吧")) {
            val messages = listOf(first, CompactMessage(2, "USER", listOf(command)))
            val linked = TranscriptCompactor.linkedSummary(result, messages, title, 1)
            assertEquals(command, title, linked.title)
            assertEquals(title, TranscriptCompactor.summaryTitle(linked.markdown))
            assertTrue(linked.markdown.contains("已发布"))
            assertEquals("优化旁白追问界面", TranscriptCompactor.linkedSummary(result, messages).title)
        }
        val untitled = TranscriptCompactor.linkedSummary(result, listOf(CompactMessage(1, "USER", listOf("release"))))
        assertEquals("", untitled.title)
        assertEquals("### 当前状态\n已发布", untitled.markdown)
    }

    @Test fun rejectedTitleDoesNotLoseProgressOrCarryOverAnotherTopic() {
        val turns = listOf(CompactMessage(8, "USER", listOf("这个会话的标题为什么总是不准确？")))
        val raw = "### 主题\n屏幕预览布局\n### 当前状态\n正在排查生成逻辑"
        val summary = TranscriptCompactor.linkedSummary(raw, turns, "屏幕预览布局", 7)
        assertEquals("", summary.title)
        assertEquals("### 当前状态\n正在排查生成逻辑", summary.markdown)
        val retry = TranscriptCompactor.linkedSummary(raw, turns, "会话标题不准确")
        assertEquals("", retry.title)
        assertEquals(retry.title, TranscriptCompactor.summaryTitle(retry.markdown))
    }

    @Test fun newTopicRejectsAnOldTitleEvenIfBothMentionAndroid() {
        val old = "Android 聊天重连"
        val current = "Android 键盘遮挡输入框"
        val messages = listOf(CompactMessage(1, "USER", listOf(old)), CompactMessage(2, "USER", listOf(current)))
        val previous = "### 主题\n$old\n### 当前状态\n重连已修复"
        val prompt = TranscriptCompactor.compactForSummary(messages, previous, 1)
        assertFalse(prompt.userPrompt.contains(old))
        assertTrue(prompt.userPrompt.contains("重连已修复"))
        assertTrue(prompt.userPrompt.endsWith(current))
        val linked = TranscriptCompactor.linkedSummary("### 主题\n$old\n### 当前状态\n已处理", messages, old, 1)
        assertEquals("排查 $current", linked.title)
    }

    @Test fun shortSelectionKeepsContextAndRepeatedSummaryEndsOnce() {
        val turns = listOf("聊天页面支持电脑屏幕预览", "上下分屏吧", "支持三种吧", "打包", "开始")
            .mapIndexed { i, s -> CompactMessage(i.toLong(), "USER", listOf(s)) }
        val text = "### 主题\n电脑屏幕预览\n### 当前状态\n已支持三种布局"
        for (suffix in listOf("\n【结束】\n多余输出", "\n### 当前状态\n旧状态", "\n$text")) {
            val result = TranscriptCompactor.linkedSummary(text + suffix, turns)
            assertEquals("支持电脑屏幕预览", result.title)
            assertEquals("### 主题\n支持电脑屏幕预览\n\n### 当前状态\n已支持三种布局", result.markdown)
        }
    }

    @Test fun correctionsStayVisibleAndInventedFilesAreDiscarded() {
        val turns = listOf(
            CompactMessage(1, "USER", listOf("登录页验证码倒计时改成一分钟")),
            CompactMessage(2, "USER", listOf("不对，应该是 90 秒")),
            CompactMessage(3, "ASSISTANT", listOf("已更正 Login.kt 的倒计时")),
        )
        val prompt = TranscriptCompactor.compactForSummary(turns)
        assertTrue(prompt.userPrompt.endsWith("最新更正：不对，应该是 90 秒"))
        val raw = "### 主题\n登录页验证码倒计时\n### 当前状态\n已更正\n### 涉及关键文件\n- Login.kt\n- guess.sql"
        val summary = TranscriptCompactor.linkedSummary(raw, turns)
        val stale = "修改登录页验证码倒计时至 1 分钟（60 秒）"
        val corrected = TranscriptCompactor.linkedSummary("### 主题\n$stale\n### 当前状态\n已改为 90 秒", turns, stale, 1)
        assertEquals("修改登录页验证码倒计时", corrected.title)
        assertTrue(corrected.markdown.contains("90 秒"))
        assertTrue(summary.markdown.contains("Login.kt"))
        assertFalse(summary.markdown.contains("guess.sql"))
        assertFalse(TranscriptCompactor.isUsableSmartTitle("验证码倒计时（原 60 秒"))
    }

    @Test fun taskSentenceFollowsClarificationAndExplicitScope() {
        fun title(raw: String, vararg turns: String): String {
            val messages = turns.mapIndexed { i, text -> CompactMessage(i.toLong(), "USER", listOf(text)) }
            val result = TranscriptCompactor.linkedSummary("【结束】\n### 主题\n$raw\n### 当前状态\n待验证", messages)
            assertEquals(result.title, TranscriptCompactor.summaryTitle(result.markdown))
            assertTrue(result.markdown.endsWith("待验证"))
            return result.title
        }
        assertEquals("检查 Gemini 额度重置时间", title("检查 Gemini 额度重置时间",
            "Gemini 额度重置时间显示错了", "我说的是模型选择页里的那个"))
        assertEquals("实现鼠标控制", title("实现鼠标控制和键盘输入",
            "支持键盘和鼠标控制", "不要键盘，只需要鼠标控制"))
        assertEquals("检查键盘遮挡输入框", title("修复聊天重连并检查键盘遮挡输入框",
            "修复聊天重连", "另外检查键盘遮挡输入框"))
        assertEquals("调整验证码倒计时", title("已调整验证码倒计时至 1 分钟（实际 90 秒）", "调整验证码倒计时"))
        assertEquals("排查投屏掉帧", title("正在排查投屏掉帧", "投屏掉帧", "可以的可以的，开始做吧"))
        assertEquals("修复登录超时", title("修复登录超时" + "旧任务".repeat(8), "修复登录超时"))
    }

    @Test fun responseCanClarifyButCannotReplaceUsersSubject() {
        val messages = listOf(
            CompactMessage(1, "USER", listOf("我感觉小模型总结标题有点鸡肋，总结很不准")),
            CompactMessage(2, "ASSISTANT", listOf("排查端侧会话标题生成准确性。另有通知权限异常。")),
        )
        fun title(raw: String) = TranscriptCompactor.linkedSummary("### 主题\n$raw\n### 当前状态\n排查中", messages).title
        assertEquals("排查端侧会话标题生成准确性", title("排查端侧会话标题生成准确性"))
        assertEquals("", title("排查通知权限异常"))
    }

    @Test fun outputScalesWithContextAndWorkload() {
        for (context in listOf(2048, 4096, 8192)) {
            val budget = LocalContextBudget.forMaxTokens(context)
            val limits = listOf(50, 1200, 3000).map(budget::outputLimit)
            assertEquals(limits.sorted(), limits)
            assertTrue(limits.all { it <= budget.summaryOutputTokens })
        }
        assertTrue(LocalContextBudget.forMaxTokens(4096).outputLimit(3000) > 560)
    }
}
