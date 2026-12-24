package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.data.compactionTail
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.BackgroundTaskStatus
import dev.ddgrcf.sidekick.ui.ChatQuestionPrompt
import dev.ddgrcf.sidekick.ui.ChatQuestionOption
import dev.ddgrcf.sidekick.ui.withoutPiQuestionEchoes
import dev.ddgrcf.sidekick.ui.IncrementalTurnGrouper
import dev.ddgrcf.sidekick.ui.matchingTurnKeys
import dev.ddgrcf.sidekick.data.ToolActivityKind
import dev.ddgrcf.sidekick.ui.TurnWorkStep
import dev.ddgrcf.sidekick.ui.cleanUserPromptText
import dev.ddgrcf.sidekick.ui.collectSessionAttachments
import dev.ddgrcf.sidekick.ui.groupMessagesIntoChatTurns
import dev.ddgrcf.sidekick.ui.sanitizeStreamingDraftText
import dev.ddgrcf.sidekick.ui.summarizeTurnWorkLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class ChatTurnTranslatorTest {
    @Test fun piSelectEchoOnlyHidesMatchingPrecedingUnansweredQuestion() {
        val q = ChatQuestionPrompt("tool", "选项", "怎么做？", listOf(ChatQuestionOption("跳过")))
        val a = q.copy(callId = "select", answered = true, question = "[选项] 怎么做？",
            options = listOf(ChatQuestionOption("1. 跳过 — 不做调整")))
        fun visible(vararg prompts: ChatQuestionPrompt) =
            withoutPiQuestionEchoes(prompts.map { TurnWorkStep.Question(it) })
        assertEquals(visible(a), visible(q, a))
        assertEquals(2, visible(a, q).size)
        assertEquals(2, visible(q, a.copy(answered = false)).size)
        assertEquals(2, visible(q, a.copy(options = listOf(ChatQuestionOption("1. 跳过全部")))).size)
        assertEquals(2, visible(q.copy(answered = true), a).size)
    }

    private fun row(seq: Long, role: String, body: String) =
        MessageEntity("b", "c", seq, role, body, createdMs = seq, model = null)

    @Test
    fun laterDialogueDoesNotConfirmCompactionAndSupersededStartsAreDropped() {
        val partsByKey = mapOf(
            "c_start_dup" to listOf(
                UiPart.SystemEvent(kind = "compact_started", title = "正在压缩上下文…"),
            ),
            "c_done" to listOf(
                UiPart.SystemEvent(kind = "compact_completed", title = "上下文已压缩", detail = "60k → 12k"),
            ),
            "c_start_stale" to listOf(
                UiPart.SystemEvent(kind = "compact_started", title = "正在压缩上下文…"),
            ),
            "u1" to listOf(UiPart.Text("继续修复 bug")),
            "c_start_tail" to listOf(
                UiPart.SystemEvent(kind = "compact_started", title = "正在压缩上下文…"),
            ),
        )
        val rawWithLaterDialogue = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_SYSTEM", "c_start_dup", createdMs = 10L, model = "antigravity"),
            MessageEntity("b1", "c1", 2, "ROLE_SYSTEM", "c_done", createdMs = 20L, model = "antigravity"),
            MessageEntity("b1", "c1", 3, "ROLE_SYSTEM", "c_start_stale", createdMs = 30L, model = "antigravity"),
            MessageEntity("b1", "c1", 4, "ROLE_USER", "u1", createdMs = 40L, model = null),
        )
        val turns = groupMessagesIntoChatTurns(rawWithLaterDialogue) { partsByKey[it].orEmpty() }
        // 只丢弃被后续压缩事件取代的占位符。
        assertEquals(3, turns.size)
        val first = turns[0] as ChatTurn.SystemEvent
        assertEquals("compact_completed", first.kind)
        assertEquals("60k → 12k", first.detail)
        val pending = turns[1] as ChatTurn.SystemEvent
        assertEquals("compact_started", pending.kind)
        assertEquals("正在压缩上下文…", pending.title)
        assertEquals(listOf("继续修复 bug"), (turns[2] as ChatTurn.User).textParts.map { it.text })

        // A compact_started at the very tail still renders as pending while compaction is live.
        val rawWithActiveTail = listOf(
            MessageEntity("b1", "c1", 4, "ROLE_USER", "u1", createdMs = 40L, model = null),
            MessageEntity("b1", "c1", 5, "ROLE_SYSTEM", "c_start_tail", createdMs = 50L, model = "antigravity"),
        )
        val activeTurns = groupMessagesIntoChatTurns(rawWithActiveTail) { partsByKey[it].orEmpty() }
        assertEquals(2, activeTurns.size)
        assertEquals("compact_started", (activeTurns[1] as ChatTurn.SystemEvent).kind)
    }

    @Test
    fun compactionWaitsForSameSequenceResultEvenWithInterleavedMessages() {
        for (outcome in listOf("compact_failed", "compact_completed")) {
            val grouper = IncrementalTurnGrouper { key ->
                if (key.startsWith("compact_")) listOf(UiPart.SystemEvent(key, key, isError = key == "compact_failed"))
                else listOf(UiPart.Text(key))
            }
            fun render(kind: String) = grouper.group(listOf(
                row(1, "ROLE_SYSTEM", kind),
                row(2, "ROLE_ASSISTANT", "执行中"),
                row(3, "ROLE_USER", "继续"),
            )).filterIsInstance<ChatTurn.SystemEvent>().single()
            val pending = render("compact_started")
            assertEquals("compact_started", pending.kind)
            val final = render(outcome)
            assertEquals(pending.key, final.key)
            assertEquals(outcome, final.kind)
            assertEquals(outcome == "compact_failed", final.isError)
        }
    }

    @Test
    fun legacyCodexManualCompactionHasOnlyOneProgressRow() {
        val parts = mapOf(
            "start" to UiPart.SystemEvent("compact_started", "正在压缩上下文…"),
            "end" to UiPart.SystemEvent("compact_completed", "上下文已压缩"),
            "contextCompaction" to UiPart.ToolCall("item", "contextCompaction", "{}", "RUNNING"),
            "result" to UiPart.ToolResult("item", "", false, false),
            "user" to UiPart.Text("继续修复"),
        )
        val grouper = IncrementalTurnGrouper { listOf(parts.getValue(it)) }
        val pending = row(1, "ROLE_SYSTEM", "start")
        val tool = row(2, "ROLE_ASSISTANT", "contextCompaction")
        val result = row(3, "ROLE_TOOL", "result")
        fun tail(rows: List<MessageEntity>) = compactionTail(rows) { listOf(parts.getValue(it)) }
        assertEquals(1L to "compact_started", tail(listOf(pending, tool)))
        assertEquals(1L to "compact_started", tail(listOf(pending, tool, result)))
        assertEquals(null, tail(listOf(tool)))
        assertEquals(1, grouper.group(listOf(pending)).size)
        assertEquals("compact_started", (grouper.group(listOf(pending, tool)).single() as ChatTurn.SystemEvent).kind)
        val done = pending.copy(partsJson = "end")
        val rows = listOf(done, tool, result)
        assertEquals(1L to "compact_completed", tail(rows))
        assertEquals(null, tail(rows + row(4, "ROLE_USER", "user")))
        assertEquals("compact_completed", (grouper.group(rows).single() as ChatTurn.SystemEvent).kind)
        val next = grouper.group(rows + row(4, "ROLE_USER", "user") + tool.copy(seq = 5))
        assertEquals(1, (next.last() as ChatTurn.Assistant).activities.size)
        assertEquals(1, (grouper.group(listOf(tool)).single() as ChatTurn.Assistant).activities.size)
    }

    @Test fun backgroundCommandsKeepDispatchFlagAndPiFinishesOnlyOnExecutionEnd() {
        val parts = mapOf(
            "bash" to listOf(UiPart.ToolCall("c", "bash", """{"command":"test","run_in_background":true}""", "RUNNING")),
            "dispatch" to listOf(UiPart.ToolResult("c", "started", isError = false, truncated = false)),
            "pi" to listOf(UiPart.ToolCall("p", "subagent", """{"task":"check"}""", "RUNNING")),
            "end" to listOf(UiPart.ToolResult("p", """{"sidekickExecutionEnded":true}""", isError = true, truncated = false)),
        )
        fun tasks(call: String, result: String): BackgroundTaskStatus {
            val rows = listOf(row(1, "ROLE_ASSISTANT", call), row(2, "ROLE_TOOL", result))
            val turns = groupMessagesIntoChatTurns(rows) { parts[it].orEmpty() }
            return dev.ddgrcf.sidekick.ui.taskOverview(turns, emptyList(), true).current.single().status
        }
        assertEquals(BackgroundTaskStatus.DISPATCHED, tasks("bash", "dispatch"))
        assertEquals(BackgroundTaskStatus.FAILED, tasks("pi", "end"))
    }

    @Test
    fun incrementalGroupingReusesClosedTurnsAndInvalidatesEditedHistory() {
        var calls = 0
        fun decode(body: String) = listOf(UiPart.Text(body))
        val grouper = IncrementalTurnGrouper { calls++; decode(it) }
        val history = (1L..1001L).map {
            row(it, if (it % 2 == 1L) "ROLE_USER" else "ROLE_ASSISTANT", "body-$it")
        }
        grouper.group(history)
        calls = 0
        val next = history + row(1002, "ROLE_ASSISTANT", "new")
        assertEquals(groupMessagesIntoChatTurns(next, ::decode), grouper.group(next))
        assertEquals(1, calls)
        val edited = next.toMutableList().apply { set(1, row(2, "ROLE_ASSISTANT", "fixed")) }
        for (rows in listOf(edited, listOf(row(0, "ROLE_USER", "older")) + edited, next.take(3), emptyList())) {
            assertEquals(groupMessagesIntoChatTurns(rows, ::decode), grouper.group(rows))
        }
    }

    @Test
    fun incrementalGroupingReconcilesLateResultsWithoutMutatingHistory() {
        fun decode(body: String): List<UiPart> = when (body) {
            "call" -> listOf(UiPart.ToolCall("a", "read", "{}", "TOOL_CALL_STATUS_RUNNING"))
            "result" -> listOf(UiPart.ToolResult("a", "ok", isError = false, truncated = false))
            else -> listOf(UiPart.Text(body))
        }
        val grouper = IncrementalTurnGrouper(::decode)
        val base = listOf(row(1, "ROLE_ASSISTANT", "call"), row(2, "ROLE_USER", "next"))
        for (rows in listOf(base, base + row(3, "ROLE_TOOL", "result"), base)) {
            assertEquals(groupMessagesIntoChatTurns(rows, ::decode), grouper.group(rows))
        }
    }

    @Test
    fun emptyReceiptsNeverCreateRowsWhileTheCallHistoryLoads() {
        fun decode(body: String): List<UiPart> = when (body) {
            "reply" -> listOf(UiPart.Text("已完成"))
            "call" -> listOf(UiPart.ToolCall("a", "bash", "{}", "TOOL_CALL_STATUS_COMPLETED"))
            else -> listOf(UiPart.ToolResult(body, "  \n", isError = false, truncated = false))
        }
        val receipts = listOf("a", "b", "c", "").mapIndexed { i, id -> row(i + 3L, "ROLE_TOOL", id) }
        val reply = row(2, "ROLE_ASSISTANT", "reply")
        val grouper = IncrementalTurnGrouper(::decode)
        assertTrue(grouper.group(receipts).isEmpty())
        val partial = grouper.group(listOf(reply) + receipts).single() as ChatTurn.Assistant
        assertEquals(listOf(TurnWorkStep.Prose("已完成")), partial.timeline)
        assertTrue(partial.activities.isEmpty())
        val full = listOf(row(1, "ROLE_ASSISTANT", "call"), reply) + receipts
        val restored = grouper.group(full)
        assertEquals(groupMessagesIntoChatTurns(full, ::decode), restored)
        assertTrue((restored.single() as ChatTurn.Assistant).activities.single().hasResult)
    }

    @Test
    fun emptyReceiptCanFinishAnEarlierCallWithoutHidingErrorsOrRealOutput() {
        val parts = mapOf(
            "call" to UiPart.ToolCall("a", "bash", "{}", "TOOL_CALL_STATUS_RUNNING"),
            "partial" to UiPart.ToolResult("a", "部分输出", false, false),
            "next" to UiPart.Text("继续"),
            "done" to UiPart.ToolResult("a", "", false, false),
            "error" to UiPart.ToolResult("b", "", true, false),
            "content" to UiPart.ToolResult("", "真实输出", false, false),
            "missing" to UiPart.ToolResult("c", "", false, false),
        )
        val grouper = IncrementalTurnGrouper { listOf(parts.getValue(it)) }
        val before = listOf(
            row(0, "ROLE_ASSISTANT", "call"),
            row(1, "ROLE_TOOL", "partial"),
            row(2, "ROLE_USER", "next"),
        )
        val pending = grouper.group(before).first() as ChatTurn.Assistant
        val done = before + row(3, "ROLE_TOOL", "done")
        val after = grouper.group(done)
        assertEquals(2, after.size)
        val call = (after.first() as ChatTurn.Assistant).activities.single()
        assertTrue(pending.activities.single().isRunning)
        assertFalse(call.isRunning)
        assertTrue(call.hasResult)
        assertEquals("部分输出", call.detailOutput)
        val visible = grouper.group(done + listOf(
            row(4, "ROLE_TOOL", "error"),
            row(5, "ROLE_TOOL", "content"),
            row(6, "ROLE_TOOL", "missing"),
        )).last() as ChatTurn.Assistant
        assertEquals(2, visible.activities.size)
        assertTrue(visible.activities.first().isError)
        assertEquals("真实输出", visible.activities.last().detailOutput)
    }

    @Test
    fun chatSearchMatchesOncePerTurnInOrder() {
        val turns = groupMessagesIntoChatTurns(
            listOf(row(1, "ROLE_USER", "Codex 部署"), row(2, "ROLE_ASSISTANT", "CODEX codex")),
        ) { listOf(UiPart.Text(it)) }
        assertEquals(turns.map { it.key }, matchingTurnKeys(turns, " codex "))
        assertEquals(listOf("user-1"), matchingTurnKeys(turns, "部署"))
        assertTrue(matchingTurnKeys(turns, " ").isEmpty())
    }

    @Test
    fun codexOnlyRemovesTheCompleteQuestionEchoBeforeItsCard() {
        val question = """{"questions":[{"question":"哪一种？","options":[{"label":"原始 JSON"},{"label":"重复问题"},{"label":"单独回答"}]}]}"""
        fun render(text: String): ChatTurn.Assistant {
            val raw = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "a", createdMs = 1L, model = "codex"))
            return groupMessagesIntoChatTurns(raw) {
                listOf(UiPart.Text(text), UiPart.ToolCall("q", "request_user_input", question, "TOOL_CALL_STATUS_COMPLETED"))
            }.single() as ChatTurn.Assistant
        }
        val body = "说明。\n\n哪一种？\n\n- 原始 JSON\n- 重复问题\n- 单独回答"
        val result = render(body)
        assertEquals(listOf("说明。"), result.textBlocks)
        assertTrue(result.timeline.last() is TurnWorkStep.Question)
        val different = body.replace("重复问题", "别的问题")
        assertEquals(listOf(different), render(different).textBlocks)
    }

    @Test
    fun openCodeEditKeepsItsActionAndTargetAfterFilenameUpdate() {
        for (title in listOf("edit", "Main.kt", "/src/Main.kt")) {
            val raw = listOf(MessageEntity("b", "c", 1, "ROLE_ASSISTANT", "a", createdMs = 1L, model = null))
            val turns = groupMessagesIntoChatTurns(raw) {
                listOf(UiPart.ToolCall("id", title, """{"filePath":"/src/Main.kt","oldString":"old","newString":"new"}""", "TOOL_CALL_STATUS_COMPLETED"))
            }
            val edit = (turns.single() as ChatTurn.Assistant).activities.single()
            assertEquals("修改文件", edit.verb)
            assertEquals("Main.kt", edit.target)
            assertEquals("- old\n+ new", edit.detailDiff)
        }
    }

    @Test
    fun stripsSystemAndHarnessEnvelopesAndMergesMultiStepAssistantTurn() {
        val partsByKey = mapOf(
            "sys" to listOf(UiPart.Text("You are Codex...")),
            "env" to listOf(UiPart.Text("<environment_context><cwd>/home/r</cwd></environment_context>")),
            "u1" to listOf(UiPart.Text("<system-reminder>skip</system-reminder>\n修复扫码逻辑")),
            "a1" to listOf(
                UiPart.Thinking("Inspect PairScreen"),
                UiPart.ToolCall("c1", "read_file", """{"Path":"/repo/PairScreen.kt","StartLine":1,"EndLine":80}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(UiPart.ToolResult("c1", "package dev.ddgrcf...", isError = false, truncated = false)),
            "a2" to listOf(
                UiPart.ToolCall("c2", "edit_file", """{"Path":"/repo/PairScreen.kt","Target":"old","Replacement":"new1\nnew2"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t2" to listOf(UiPart.ToolResult("c2", "ok", isError = false, truncated = false)),
            "a3" to listOf(UiPart.Text("已经升级到高清扫码管线。")),
        )

        val raw = listOf(
            MessageEntity("b1", "conv1", 1, "ROLE_SYSTEM", "sys", createdMs = 1L, model = null),
            MessageEntity("b1", "conv1", 2, "ROLE_USER", "env", createdMs = 2L, model = null),
            MessageEntity("b1", "conv1", 3, "ROLE_USER", "u1", createdMs = 3L, model = null),
            MessageEntity("b1", "conv1", 4, "ROLE_ASSISTANT", "a1", createdMs = 4L, model = "gpt-5.1-codex"),
            MessageEntity("b1", "conv1", 5, "ROLE_TOOL", "t1", createdMs = 5L, model = null),
            MessageEntity("b1", "conv1", 6, "ROLE_ASSISTANT", "a2", createdMs = 6L, model = "gpt-5.1-codex"),
            MessageEntity("b1", "conv1", 7, "ROLE_TOOL", "t2", createdMs = 7L, model = null),
            MessageEntity("b1", "conv1", 8, "ROLE_ASSISTANT", "a3", createdMs = 8L, model = "gpt-5.1-codex"),
        )

        val turns = groupMessagesIntoChatTurns(raw) { key -> partsByKey[key].orEmpty() }
        assertEquals(2, turns.size)

        val user = turns[0] as ChatTurn.User
        assertEquals("修复扫码逻辑", user.textParts.single().text)

        val asst = turns[1] as ChatTurn.Assistant
        assertEquals("gpt-5.1-codex", asst.model)
        assertEquals(1, asst.thinkingBlocks.size)
        assertEquals(2, asst.activities.size)
        assertEquals(ToolActivityKind.READ, asst.activities[0].kind)
        assertEquals("PairScreen.kt · L1-80", asst.activities[0].target)
        assertEquals(ToolActivityKind.EDIT, asst.activities[1].kind)
        assertEquals(2, asst.activities[1].addedLines)
        assertEquals(1, asst.activities[1].removedLines)
        assertEquals("已经升级到高清扫码管线。", asst.textBlocks.single())
        assertTrue(summarizeTurnWorkLog(asst.thinkingBlocks.size, asst.activities).contains("已执行 2 步"))
    }

    @Test
    fun cleanUserPromptExtractsUserRequestAndStripsMeta() {
        val raw = "<USER_REQUEST>\n实现流式输出\n</USER_REQUEST>\n<ADDITIONAL_METADATA>time=now</ADDITIONAL_METADATA>"
        assertEquals("实现流式输出", cleanUserPromptText(raw))
    }

    @Test
    fun extractsAskUserQuestionIntoInteractivePromptAndSanitizesWorkingBorders() {
        val qJson = """
            {"questions":[{"header":"意图","question":"看到「女孩」，你想让我做什么？","options":[{"label":"生成一张女孩的图片","description":"用图像模型画图"},{"label":"写一段关于女孩的文字","description":"写小说片段"}]}]}
        """.trimIndent()
        val partsByKey = mapOf(
            "a1" to listOf(
                UiPart.Text("「女孩」这个词太短，我不确定你想让我做什么。"),
                UiPart.ToolCall("q1", "ask_user_question", qJson, "TOOL_CALL_STATUS_COMPLETED"),
            ),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(MessageEntity("b1", "c1", 1, "ROLE_ASSISTANT", "a1", createdMs = 1L, model = "deepseek/deepseek-v4.1-flash")),
        ) { partsByKey[it].orEmpty() }

        val asst = turns.single() as ChatTurn.Assistant
        assertTrue(asst.activities.isEmpty())
        assertEquals(1, asst.questions.size)
        assertEquals("意图", asst.questions[0].header)
        assertEquals(2, asst.questions[0].options.size)
        assertFalse(asst.questions[0].answered)

        assertEquals("", sanitizeStreamingDraftText("----working-----\n── ⠋ Working... ────────"))
        assertEquals("你好，这是正文。", sanitizeStreamingDraftText("----working-----\n你好，这是正文。\n── ⠙ Working... ──"))
    }

    @Test
    fun translatesAllFiveAgentToolStylesIntoSemanticTurns() {
        val cases = listOf(
            Triple("pi", UiPart.ToolCall("p1", "bash", """{"command":"go test ./..."}""", "TOOL_CALL_STATUS_COMPLETED"), ToolActivityKind.COMMAND),
            Triple("codex", UiPart.ToolCall("c1", "exec_command", """{"cmd":"git status"}""", "TOOL_CALL_STATUS_COMPLETED"), ToolActivityKind.COMMAND),
            Triple("claude", UiPart.ToolCall("cl1", "Read", """{"file_path":"/repo/App.kt"}""", "TOOL_CALL_STATUS_COMPLETED"), ToolActivityKind.READ),
            Triple("antigravity", UiPart.ToolCall("a1", "edit_file", """{"Path":"/repo/Main.go","Target":"a","Replacement":"b"}""", "TOOL_CALL_STATUS_COMPLETED"), ToolActivityKind.EDIT),
            Triple("devin", UiPart.ToolCall("d1", "grep", """{"pattern":"StreamingDraft"}""", "TOOL_CALL_STATUS_COMPLETED"), ToolActivityKind.SEARCH),
        )
        for ((agent, toolCall, expectedKind) in cases) {
            val parts = mapOf(
                "u" to listOf(UiPart.Text("task for $agent")),
                "a" to listOf(UiPart.Thinking("plan"), toolCall, UiPart.Text("done for $agent")),
            )
            val turns = groupMessagesIntoChatTurns(
                listOf(
                    MessageEntity("b1", "conv-$agent", 1, "ROLE_USER", "u", createdMs = 1L, model = null),
                    MessageEntity("b1", "conv-$agent", 2, "ROLE_ASSISTANT", "a", createdMs = 2L, model = agent),
                ),
            ) { parts[it].orEmpty() }
            assertEquals("agent=$agent turn count", 2, turns.size)
            val asst = turns[1] as ChatTurn.Assistant
            assertEquals("agent=$agent kind", expectedKind, asst.activities.single().kind)
            assertEquals("done for $agent", asst.textBlocks.single())
        }
    }

    @Test
    fun unifiesContinuousMultiStepExecutionWithChronologicalTimelineAndClaudeToolResult() {
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("帮我排查并修复连续对话分裂问题")),
            "a1" to listOf(
                UiPart.Thinking("先读取 ChatTurnTranslator.kt"),
                UiPart.Text("我先查看现有消息分组逻辑。"),
                UiPart.ToolCall("c1", "Read", """{"file_path":"/repo/ChatTurnTranslator.kt"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(UiPart.ToolResult("c1", "fun groupMessagesIntoChatTurns...", isError = false, truncated = false)),
            "a2" to listOf(
                UiPart.Thinking("再修改 SessionScreen.kt 合并实时草稿"),
                UiPart.ToolCall("c2", "edit_file", """{"Path":"/repo/SessionScreen.kt","Target":"a","Replacement":"b"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t2" to listOf(UiPart.ToolResult("c2", "ok", isError = false, truncated = false)),
            "a3" to listOf(UiPart.Text("已合并连续多步执行为单一回复卡片。")),
        )
        val raw = listOf(
            MessageEntity("b1", "conv1", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "conv1", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "claude-sonnet-4"),
            MessageEntity("b1", "conv1", 3, "ROLE_TOOL", "t1", createdMs = 3L, model = null),
            MessageEntity("b1", "conv1", 4, "ROLE_ASSISTANT", "a2", createdMs = 4L, model = "claude-sonnet-4"),
            MessageEntity("b1", "conv1", 5, "ROLE_TOOL", "t2", createdMs = 5L, model = null),
            MessageEntity("b1", "conv1", 6, "ROLE_ASSISTANT", "a3", createdMs = 6L, model = "claude-sonnet-4"),
        )

        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        assertEquals(2, turns.size)
        val asst = turns[1] as ChatTurn.Assistant
        // textBlocks still carries the answer as one string for copy/quote actions.
        assertEquals(
            listOf("我先查看现有消息分组逻辑。", "已合并连续多步执行为单一回复卡片。"),
            asst.textBlocks,
        )
        // Interleaved order: prose sits between the tool steps exactly where it was emitted,
        // so the reader can tell what was said before the edit and what was said after it.
        val kinds = asst.timeline.map {
            when (it) {
                is TurnWorkStep.Thinking -> "thinking"
                is TurnWorkStep.Prose -> "prose"
                is TurnWorkStep.Note -> "note"
                is TurnWorkStep.Activity -> "activity"
                is TurnWorkStep.Question -> "question"
                is TurnWorkStep.Media -> "media"
            }
        }
        assertEquals(
            listOf("thinking", "prose", "activity", "thinking", "activity", "prose"),
            kinds,
        )
        assertEquals(
            "先读取 ChatTurnTranslator.kt",
            (asst.timeline[0] as TurnWorkStep.Thinking).text,
        )
        assertEquals("我先查看现有消息分组逻辑。", (asst.timeline[1] as TurnWorkStep.Prose).text)
        assertEquals(ToolActivityKind.READ, (asst.timeline[2] as TurnWorkStep.Activity).activity.kind)
        assertFalse((asst.timeline[2] as TurnWorkStep.Activity).activity.isRunning)
        assertEquals(ToolActivityKind.EDIT, (asst.timeline[4] as TurnWorkStep.Activity).activity.kind)
        assertEquals("已合并连续多步执行为单一回复卡片。", (asst.timeline[5] as TurnWorkStep.Prose).text)
        assertTrue(asst.timeline.none { it is TurnWorkStep.Note })
    }

    @Test
    fun keepsRunningStateAlongsideStreamingPartialToolOutput() {
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("运行测试")),
            "a1" to listOf(UiPart.ToolCall("c1", "bash", """{"command":"go test ./..."}""", "TOOL_CALL_STATUS_RUNNING")),
            "t1" to listOf(UiPart.ToolResult("c1", "=== RUN TestStreaming\n", isError = true, truncated = false)),
        )
        val raw = listOf(
            MessageEntity("b1", "conv-run", 1, "ROLE_USER", "u1", createdMs = 1L, model = null),
            MessageEntity("b1", "conv-run", 2, "ROLE_ASSISTANT", "a1", createdMs = 2L, model = "codex"),
            MessageEntity("b1", "conv-run", 3, "ROLE_TOOL", "t1", createdMs = 3L, model = null),
        )
        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        val asst = turns[1] as ChatTurn.Assistant
        val act = asst.activities.single()
        assertTrue(act.isRunning)
        assertFalse(act.isError)
        assertEquals("执行中", act.statusLabel)
        assertEquals("=== RUN TestStreaming", act.detailOutput)
    }

    @Test
    fun reattachesToolResultToItsCallWhenAUserPromptSplitsThem() {
        // The user interjects while the command is still running, so the prompt's seq lands
        // between the tool call and its result. The result must land on the original card instead
        // of rendering as a detached "工具输出" row in the next turn.
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("跑一下测试")),
            "a1" to listOf(
                UiPart.ToolCall("c1", "run_command", """{"command":"./gradlew test"}""", "TOOL_CALL_STATUS_RUNNING"),
            ),
            "u2" to listOf(UiPart.Text("顺便也看下 lint")),
            "t1" to listOf(UiPart.ToolResult("c1", "BUILD SUCCESSFUL in 42s", isError = false, truncated = false)),
            "a2" to listOf(UiPart.Text("测试通过。")),
        )
        val raw = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 10L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 20L, model = "gemini-4"),
            MessageEntity("b1", "c1", 3, "ROLE_USER", "u2", createdMs = 25L, model = null),
            MessageEntity("b1", "c1", 4, "ROLE_TOOL", "t1", createdMs = 30L, model = null),
            MessageEntity("b1", "c1", 5, "ROLE_ASSISTANT", "a2", createdMs = 40L, model = "gemini-4"),
        )

        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        // user, running tool card, interjecting prompt, closing prose -> the interjection keeps
        // the two halves of one continuous execution in separate turns, but never duplicates it.
        assertEquals(4, turns.size)

        val first = turns[1] as ChatTurn.Assistant
        val call = first.activities.single()
        assertEquals("c1", call.callId)
        assertFalse("running step must not stay spinning after its result arrives", call.isRunning)
        assertEquals("完成", call.statusLabel)
        assertTrue("result output must attach to the owning card", call.detailOutput.contains("BUILD SUCCESSFUL"))
        assertEquals("the owning card must not be duplicated into a detached row", 1, first.activities.size)

        val second = turns[3] as ChatTurn.Assistant
        assertEquals("no detached output row", 0, second.activities.size)
        assertEquals(listOf("测试通过。"), second.textBlocks)
    }

    @Test
    fun dropsTheEmptyTurnLeftBehindAfterReattachingTheResult() {
        // The result arrives as the only content of a new turn. Once it moves up to the owning
        // call, nothing is left in that turn and the chat must not show a blank assistant bubble.
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("跑测试")),
            "a1" to listOf(UiPart.ToolCall("c1", "run_command", """{"command":"./gradlew test"}""", "TOOL_CALL_STATUS_RUNNING")),
            "u2" to listOf(UiPart.Text("顺便看 lint")),
            "t1" to listOf(UiPart.ToolResult("c1", "OK", isError = false, truncated = false)),
        )
        val raw = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 10L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 20L, model = "gemini-4"),
            MessageEntity("b1", "c1", 3, "ROLE_USER", "u2", createdMs = 25L, model = null),
            MessageEntity("b1", "c1", 4, "ROLE_TOOL", "t1", createdMs = 30L, model = null),
        )
        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        assertEquals(listOf("user-1", "asst-2", "user-3"), turns.map { it.key })
        assertEquals("OK", (turns[1] as ChatTurn.Assistant).activities.single().detailOutput)
    }

    @Test
    fun keepsRunningToolCallRunningWhenOnlyAUserInterjectionSplitTheTurn() {
        // A user prompt splitting the turn proves nothing about the still-running command: the
        // agent keeps working after a steer, so the card must not flip to a fake "完成".
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("跑测试")),
            "a1" to listOf(UiPart.ToolCall("c1", "run_command", """{"command":"./gradlew test"}""", "TOOL_CALL_STATUS_RUNNING")),
            "u2" to listOf(UiPart.Text("插队说一句")),
            "a2" to listOf(UiPart.Thinking("继续等待")),
        )
        val raw = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 10L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 20L, model = "gemini-4"),
            MessageEntity("b1", "c1", 3, "ROLE_USER", "u2", createdMs = 25L, model = null),
            MessageEntity("b1", "c1", 4, "ROLE_ASSISTANT", "a2", createdMs = 30L, model = "gemini-4"),
        )
        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        val call = (turns[1] as ChatTurn.Assistant).activities.single()
        assertTrue(call.isRunning)
        assertEquals("执行中", call.statusLabel)
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class PulseAndCurrentActionTest {
    @Test
    fun activityTimestampsComeFromContainingMessages() {
        val partsByKey = mapOf(
            "a1" to listOf(UiPart.ToolCall("c1", "bash", """{"command":"./gradlew test"}""", "TOOL_CALL_STATUS_RUNNING")),
            "t1" to listOf(UiPart.ToolResult("c1", "ok", isError = false, truncated = false)),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 1000L, model = null),
                MessageEntity("b1", "conv1", 2, "ROLE_TOOL", "t1", createdMs = 46000L, model = null),
            ),
        ) { partsByKey[it].orEmpty() }

        val asst = turns.single() as ChatTurn.Assistant
        val act = asst.activities.single()
        assertEquals(1000L, act.startedMs)
        assertEquals(46000L, act.endedMs)
    }

    @Test
    fun toolRoleResultsCarryTimestamps() {
        val partsByKey = mapOf(
            "a1" to listOf(UiPart.ToolCall("c1", "bash", """{"command":"make deploy"}""", "TOOL_CALL_STATUS_COMPLETED")),
            "u1" to listOf(UiPart.ToolResult("c1", "done", isError = false, truncated = false)),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 2000L, model = null),
                MessageEntity("b1", "conv1", 2, "ROLE_TOOL", "u1", createdMs = 9000L, model = null),
            ),
        ) { partsByKey[it].orEmpty() }

        val asst = turns.single() as ChatTurn.Assistant
        assertEquals(2000L, asst.activities.single().startedMs)
        assertEquals(9000L, asst.activities.single().endedMs)
    }

    @Test
    fun currentActionLabelPrefersLastRunningActivity() {
        val running = dev.ddgrcf.sidekick.ui.TranslatedToolActivity(
            callId = "c1", kind = ToolActivityKind.COMMAND, verb = "运行命令",
            target = "./gradlew test", statusLabel = "执行中", isRunning = true, isError = false,
        )
        val done = dev.ddgrcf.sidekick.ui.TranslatedToolActivity(
            callId = "c2", kind = ToolActivityKind.READ, verb = "读取文件",
            target = "App.kt", statusLabel = "完成", isRunning = false, isError = false,
        )
        assertEquals("运行 ./gradlew test", dev.ddgrcf.sidekick.ui.currentActionLabel(listOf(done, running)))
        assertEquals(null, dev.ddgrcf.sidekick.ui.currentActionLabel(listOf(done)))
        assertEquals(null, dev.ddgrcf.sidekick.ui.currentActionLabel(emptyList()))
    }

    @Test
    fun pulseDurationFormatting() {
        assertEquals("0s", dev.ddgrcf.sidekick.ui.formatPulseDuration(-50))
        assertEquals("45s", dev.ddgrcf.sidekick.ui.formatPulseDuration(45_000))
        assertEquals("2m05s", dev.ddgrcf.sidekick.ui.formatPulseDuration(125_000))
        assertEquals("1h03m", dev.ddgrcf.sidekick.ui.formatPulseDuration(3_780_000))
    }

    @Test
    fun keepsAnsweredQuestionInChronologicalTimelinePosition() {
        val qJson = """{"questions":[{"header":"方案","question":"选择去重实现？","options":[{"label":"方案 A"},{"label":"方案 B"}]}]}"""
        val partsByKey = mapOf(
            "a1" to listOf(
                UiPart.Text("先检查现有代码。"),
                UiPart.ToolCall("q1", "ask_user_question", qJson, "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(UiPart.ToolResult("q1", "方案 A", isError = false, truncated = false)),
            "a2" to listOf(
                UiPart.ToolCall("c2", "edit_file", """{"Path":"/repo/codex.go","Target":"a","Replacement":"b"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t2" to listOf(UiPart.ToolResult("c2", "ok", isError = false, truncated = false)),
            "a3" to listOf(UiPart.Text("已按方案 A 完成修改。")),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 1L, model = "claude-sonnet-4"),
                MessageEntity("b1", "conv1", 2, "ROLE_TOOL", "t1", createdMs = 2L, model = null),
                MessageEntity("b1", "conv1", 3, "ROLE_ASSISTANT", "a2", createdMs = 3L, model = "claude-sonnet-4"),
                MessageEntity("b1", "conv1", 4, "ROLE_TOOL", "t2", createdMs = 4L, model = null),
                MessageEntity("b1", "conv1", 5, "ROLE_ASSISTANT", "a3", createdMs = 5L, model = "claude-sonnet-4"),
            ),
        ) { partsByKey[it].orEmpty() }

        val asst = turns.single() as ChatTurn.Assistant
        val kinds = asst.timeline.map {
            when (it) {
                is TurnWorkStep.Thinking -> "thinking"
                is TurnWorkStep.Prose -> "prose"
                is TurnWorkStep.Note -> "note"
                is TurnWorkStep.Activity -> "activity"
                is TurnWorkStep.Question -> "question"
                is TurnWorkStep.Media -> "media"
            }
        }
        assertEquals(listOf("prose", "question", "activity", "prose"), kinds)
        val qStep = asst.timeline[1] as TurnWorkStep.Question
        assertTrue(qStep.prompt.answered)
        assertEquals("方案 A", qStep.prompt.answerSummary)
    }

    @Test
    fun extractsDiffStatsFromFastApplyEditsArray() {
        val applyJson = """
            {
              "edits": [
                {
                  "path": "/repo/src/a.kt",
                  "hunks": [
                    {"target": "old1\nold2", "replacement": "new1\nnew2\nnew3"}
                  ]
                },
                {
                  "path": "/repo/src/b.kt",
                  "create": "line1\nline2"
                }
              ]
            }
        """.trimIndent()
        val partsByKey = mapOf(
            "a1" to listOf(
                UiPart.ToolCall("c1", "mcp_agy-fast_fast_apply_edits", applyJson, "TOOL_CALL_STATUS_RUNNING"),
            ),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "gemini-3-pro"),
            ),
        ) { partsByKey[it].orEmpty() }

        val act = (turns.single() as ChatTurn.Assistant).activities.single()
        assertEquals("a.kt, b.kt", act.target)
        assertTrue(act.isRunning)
        assertEquals(5, act.addedLines)
        assertEquals(2, act.removedLines)
        assertTrue(act.detailDiff.contains("// a.kt"))
        assertTrue(act.detailDiff.contains("- old1"))
        assertTrue(act.detailDiff.contains("+ new1"))
        assertTrue(act.detailDiff.contains("+ line1"))
    }

    @Test
    fun extractsDiffAndTargetsForPiEditClaudeMultiEditAndCodexApplyPatch() {
        val piEdit = """{"path":"/repo/src/app.ts","oldText":"const a = 1","newText":"const a = 2\nconst b = 3"}"""
        val claudeMultiEdit = """{"file_path":"/repo/src/main.kt","edits":[{"old_string":"oldA","new_string":"newA"},{"old_string":"oldB\noldC","new_string":"newB"}]}"""
        val codexPatch = """
            *** Begin Patch
            *** Update File: pkg/foo.go
            @@
            -oldLine
            +newLine1
            +newLine2
            *** End Patch
        """.trimIndent()
        val partsByKey = mapOf(
            "a1" to listOf(
                UiPart.ToolCall("c-pi", "edit", piEdit, "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("c-cl", "MultiEdit", claudeMultiEdit, "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("c-cx", "apply_patch", codexPatch, "TOOL_CALL_STATUS_COMPLETED"),
            ),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "model")),
        ) { partsByKey[it].orEmpty() }

        val acts = (turns.single() as ChatTurn.Assistant).activities
        assertEquals(3, acts.size)
        // Pi edit
        assertEquals("app.ts", acts[0].target)
        assertEquals(2, acts[0].addedLines)
        assertEquals(1, acts[0].removedLines)
        // Claude MultiEdit
        assertEquals("main.kt", acts[1].target)
        assertEquals(2, acts[1].addedLines)
        assertEquals(3, acts[1].removedLines)
        assertTrue(acts[1].detailDiff.contains("- oldA"))
        assertTrue(acts[1].detailDiff.contains("+ newB"))
        // Codex apply_patch
        assertEquals("foo.go", acts[2].target)
        assertEquals(2, acts[2].addedLines)
        assertEquals(1, acts[2].removedLines)
    }

    @Test
    fun supersededRunningToolCallsStopSpinningOnceTurnOrConversationMovesOn() {
        val partsByKey = mapOf(
            // Turn 1: stale RUNNING followed by later final prose -> must not remain running
            "a1" to listOf(
                UiPart.ToolCall("c-stale", "run_command", """{"command":"echo hi"}""", "TOOL_CALL_STATUS_RUNNING"),
                UiPart.Text("命令已完成。"),
            ),
            // Turn 2: parallel tools where c-done has result + later c-live, c-live at tail has no later step
            "u2" to listOf(UiPart.Text("继续构建")),
            "a2" to listOf(
                UiPart.ToolCall("c-done", "run_command", """{"command":"echo 1"}""", "TOOL_CALL_STATUS_RUNNING"),
                UiPart.ToolCall("c-live", "run_command", """{"command":"./gradlew test"}""", "TOOL_CALL_STATUS_RUNNING"),
            ),
            "t2" to listOf(UiPart.ToolResult("c-done", "1", isError = false, truncated = false)),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "gemini-3-pro"),
                MessageEntity("b1", "conv1", 2, "ROLE_USER", "u2", createdMs = 20L, model = null),
                MessageEntity("b1", "conv1", 3, "ROLE_ASSISTANT", "a2", createdMs = 30L, model = "gemini-3-pro"),
                MessageEntity("b1", "conv1", 4, "ROLE_TOOL", "t2", createdMs = 35L, model = null),
            ),
        ) { partsByKey[it].orEmpty() }

        val firstAsst = turns[0] as ChatTurn.Assistant
        assertFalse(firstAsst.activities.single().isRunning)
        assertEquals("完成", firstAsst.activities.single().statusLabel)

        val secondAsst = turns[2] as ChatTurn.Assistant
        assertFalse(secondAsst.activities[0].isRunning)
        assertTrue(secondAsst.activities[1].isRunning)
    }

    @Test
    fun keepsMediaInlineInTimelineAndCollectsSessionAttachmentsWithTurnIndex() {
        val uImg = UiPart.Media("m-user", "image", "image/png", "shot.png", sizeBytes = 1024L)
        val aImg = UiPart.Media("m-asst", "image", "image/png", "chart.png", sizeBytes = 2048L)
        val aVid = UiPart.Media("m-vid", "video", "video/mp4", "clip.mp4", sizeBytes = 4096L)
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("看这张截图"), uImg),
            "a1" to listOf(
                UiPart.Text("第一段解释"),
                aImg,
                UiPart.ToolCall("c1", "run_command", """{"command":"echo ok"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
            "t1" to listOf(
                UiPart.ToolResult("c1", "ok", isError = false, truncated = false),
                aVid,
            ),
            "a2" to listOf(UiPart.Text("最后总结")),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "conv1", 1, "ROLE_USER", "u1", createdMs = 10L, model = null),
                MessageEntity("b1", "conv1", 2, "ROLE_ASSISTANT", "a1", createdMs = 20L, model = "claude"),
                MessageEntity("b1", "conv1", 3, "ROLE_TOOL", "t1", createdMs = 25L, model = null),
                MessageEntity("b1", "conv1", 4, "ROLE_ASSISTANT", "a2", createdMs = 30L, model = "claude"),
            ),
        ) { partsByKey[it].orEmpty() }

        assertEquals(2, turns.size)
        val asst = turns[1] as ChatTurn.Assistant
        val stepKinds = asst.timeline.map {
            when (it) {
                is TurnWorkStep.Prose -> "prose:${it.text}"
                is TurnWorkStep.Media -> "media:${it.media.mediaId}"
                is TurnWorkStep.Activity -> "act:${it.activity.callId}"
                is TurnWorkStep.Thinking -> "think"
                is TurnWorkStep.Question -> "q"
                is TurnWorkStep.Note -> "note"
            }
        }
        assertEquals(
            listOf("prose:第一段解释", "media:m-asst", "act:c1", "media:m-vid", "prose:最后总结"),
            stepKinds,
        )

        val entries = collectSessionAttachments(turns, "Claude")
        assertEquals(3, entries.size)
        assertEquals(0, entries[0].turnIndex)
        assertEquals("m-user", entries[0].media.mediaId)
        assertEquals("我", entries[0].senderLabel)
        assertEquals(1, entries[1].turnIndex)
        assertEquals("m-asst", entries[1].media.mediaId)
        assertEquals("claude", entries[1].senderLabel)
        assertEquals(1, entries[2].turnIndex)
        assertEquals("m-vid", entries[2].media.mediaId)
    }

    @Test
    fun translatesAgyWorkflowStepsIntoReadableLabels() {
        val partsByKey = mapOf(
            "u1" to listOf(UiPart.Text("开始")),
            "a1" to listOf(
                UiPart.ToolCall(
                    "s1",
                    "update_steps",
                    """{"steps":[{"title":"读取代码","status":"done"},{"title":"修改逻辑","status":"in_progress"}]}""",
                    "TOOL_CALL_STATUS_COMPLETED",
                ),
                UiPart.ToolCall("e1", "exit_plan_mode", """{"plan":"do it"}""", "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.ToolCall("m1", "manage_task", """{"Action":"status","TaskId":"t1"}""", "TOOL_CALL_STATUS_COMPLETED"),
            ),
        )
        val turns = groupMessagesIntoChatTurns(
            listOf(
                MessageEntity("b1", "c1", 1, "ROLE_USER", "u1", createdMs = 10L, model = null),
                MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 20L, model = "gemini-4"),
            ),
        ) { partsByKey[it].orEmpty() }
        val asst = turns[1] as ChatTurn.Assistant
        assertEquals(3, asst.activities.size)
        assertEquals("推进步骤", asst.activities[0].verb)
        assertEquals("修改逻辑", asst.activities[0].target)
        assertEquals("提交计划", asst.activities[1].verb)
        assertEquals("开始执行", asst.activities[1].target)
        assertEquals("后台任务", asst.activities[2].verb)
        assertEquals("status", asst.activities[2].target)
    }

    @Test
    fun translatesRoleSystemSystemEventPartsAndSplitsAssistantTurns() {
        val partsByKey = mapOf(
            "sys_plain" to listOf(UiPart.Text("internal system instructions")),
            "a1" to listOf(UiPart.Text("压缩前回复")),
            "sys_compact" to listOf(
                UiPart.SystemEvent(
                    kind = "compact_completed",
                    title = "上下文已压缩",
                    detail = "84k → 18k",
                    isError = false,
                ),
            ),
            "a2" to listOf(UiPart.Text("压缩后继续回复")),
        )
        val raw = listOf(
            MessageEntity("b1", "c1", 1, "ROLE_SYSTEM", "sys_plain", createdMs = 5L, model = null),
            MessageEntity("b1", "c1", 2, "ROLE_ASSISTANT", "a1", createdMs = 10L, model = "codex"),
            MessageEntity("b1", "c1", 3, "ROLE_SYSTEM", "sys_compact", createdMs = 20L, model = "codex"),
            MessageEntity("b1", "c1", 4, "ROLE_ASSISTANT", "a2", createdMs = 30L, model = "codex"),
        )
        val turns = groupMessagesIntoChatTurns(raw) { partsByKey[it].orEmpty() }
        assertEquals(3, turns.size)
        val firstAsst = turns[0] as ChatTurn.Assistant
        val sys = turns[1] as ChatTurn.SystemEvent
        val secondAsst = turns[2] as ChatTurn.Assistant
        assertEquals(listOf("压缩前回复"), firstAsst.textBlocks)
        assertEquals("sys-3", sys.key)
        assertEquals("compact_completed", sys.kind)
        assertEquals("上下文已压缩", sys.title)
        assertEquals("84k → 18k", sys.detail)
        assertEquals(listOf("压缩后继续回复"), secondAsst.textBlocks)
    }

    @Test
    fun differentSequencesAreDistinctEvenWhenTextAndTimeAreClose() {
        val partsByKey = mapOf(
            "u" to listOf(UiPart.Text("帮我修一下这个 bug")),
            "u_again" to listOf(UiPart.Text("帮我修一下这个 bug")),
        )
        val messages = listOf(
            MessageEntity("b1", "c1", 10, "ROLE_USER", "u", createdMs = 10_000L, model = null),
            MessageEntity("b1", "c1", 11, "ROLE_USER", "u_again", createdMs = 11_500L, model = null),
        )
        val turns = groupMessagesIntoChatTurns(messages) { partsByKey[it].orEmpty() }
        assertEquals(listOf(10L, 11L), turns.map { (it as ChatTurn.User).seq })
    }
}
