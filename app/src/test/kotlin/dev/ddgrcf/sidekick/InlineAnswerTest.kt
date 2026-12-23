package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.TurnWorkStep
import dev.ddgrcf.sidekick.ui.groupMessagesIntoChatTurns
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class InlineAnswerTest {
    @Test fun answersFollowQuestionIdsAcrossInterleavedTurns() {
        val questions = """{"questions":[{"id":"q1","question":"颜色？"},{"id":"q2","question":"尺寸？"}]}"""
        val result = """{"answers":{"q2":{"answers":["大"]},"q1":{"answers":["蓝"]}}}"""
        val rows = listOf(
            "ROLE_ASSISTANT" to listOf(
                UiPart.Text("之前"),
                UiPart.ToolCall("call", "request_user_input", questions, "TOOL_CALL_STATUS_COMPLETED"),
                UiPart.Text("之后"),
            ),
            "ROLE_USER" to listOf(UiPart.Text("我的回答：这是普通发言")),
            "ROLE_TOOL" to listOf(UiPart.ToolResult("call", result, false, false)),
        )
        val turns = groupMessagesIntoChatTurns(rows.mapIndexed { i, row ->
            MessageEntity("b", "c", i + 1L, row.first, i.toString(), createdMs = 1L, model = null)
        }) { rows[it.toInt()].second }
        assertEquals(2, turns.size)
        val first = turns.first() as ChatTurn.Assistant
        assertEquals(listOf("蓝", "大"), first.questions.map { it.answerSummary })
        assertEquals(first.questions, first.timeline.filterIsInstance<TurnWorkStep.Question>().map { it.prompt })
        assertTrue(first.timeline.first() is TurnWorkStep.Prose)
        assertTrue(first.timeline.last() is TurnWorkStep.Prose)
        assertEquals("我的回答：这是普通发言", (turns.last() as ChatTurn.User).textParts.single().text)
    }
}
