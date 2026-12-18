package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.ChatItem
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.buildChatItems
import dev.ddgrcf.sidekick.vm.OptimisticUserMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatItemOrderTest {
    private fun user(key: String, seq: Long, text: String) =
        ChatTurn.User(key = key, seq = seq, textParts = listOf(UiPart.Text(text)), mediaParts = emptyList())

    private fun assistant(key: String, seq: Long, lastSeq: Long = seq) = ChatTurn.Assistant(
        key = key,
        seq = seq,
        model = "gemini-4",
        thinkingBlocks = emptyList(),
        activities = emptyList(),
        textBlocks = emptyList(),
        mediaParts = emptyList(),
        lastSeq = lastSeq,
    )

    private fun keys(items: List<ChatItem>) = items.map { it.key }

    @Test
    fun optimisticPromptStaysBelowTurnsThatExistedAtSendTime() {
        val turns = listOf(user("user-1", 1, "a"), assistant("asst-2", 2))
        val opt = OptimisticUserMessage(id = "o1", text = "插队", afterSeq = 2)

        assertEquals(listOf("user-1", "asst-2", "opt-o1"), keys(buildChatItems(turns, listOf(opt))))
    }

    @Test
    fun contentCommittedAfterTheAnchorRendersBelowThePendingPrompt() {
        // The bridge keeps appending the tail of the interjected turn after SendPrompt. Those
        // records carry a seq above the anchor, so they belong under the user's new bubble.
        val turns = listOf(
            user("user-1", 1, "a"),
            assistant("asst-2", 2),
            assistant("asst-3", 3),
        )
        val opt = OptimisticUserMessage(id = "o1", text = "插队", afterSeq = 2)

        assertEquals(
            listOf("user-1", "asst-2", "opt-o1", "asst-3"),
            keys(buildChatItems(turns, listOf(opt))),
        )
    }

    @Test
    fun growingTurnCannotPullPendingPromptAboveEarlierSteps() {
        val turns = listOf(
            user("user-1", 1, "a"),
            assistant("asst-2", seq = 2, lastSeq = 9),
        )
        val opt = OptimisticUserMessage(id = "o1", text = "插队", afterSeq = 5)

        assertEquals(
            listOf("user-1", "asst-2", "opt-o1"),
            keys(buildChatItems(turns, listOf(opt))),
        )
    }

    @Test
    fun promptStaysBelowARunningTurnThatHasNotProducedNewStepsYet() {
        val turns = listOf(
            user("user-1", 1, "a"),
            assistant("asst-2", seq = 2, lastSeq = 5),
        )
        val opt = OptimisticUserMessage(id = "o1", text = "插队", afterSeq = 5)

        assertEquals(
            listOf("user-1", "asst-2", "opt-o1"),
            keys(buildChatItems(turns, listOf(opt))),
        )
    }

    @Test
    fun multiplePendingPromptsKeepSendOrder() {
        val turns = listOf(user("user-1", 1, "a"), assistant("asst-2", 2))
        val opts = listOf(
            OptimisticUserMessage(id = "o1", text = "一", afterSeq = 2),
            OptimisticUserMessage(id = "o2", text = "二", afterSeq = 2),
        )
        assertEquals(
            listOf("user-1", "asst-2", "opt-o1", "opt-o2"),
            keys(buildChatItems(turns, opts)),
        )
    }

    @Test
    fun promptQueuedBeforeTheCacheLoadedStaysAtTheTail() {
        // afterSeq == 0 means the send happened before any message was cached. Once history loads,
        // the pending prompt must stay at the bottom instead of jumping above the transcript.
        val turns = listOf(user("user-1", 1, "a"), assistant("asst-2", 2), user("user-3", 3, "b"))
        val opt = OptimisticUserMessage(id = "o1", text = "刚发的", afterSeq = 0L)

        assertEquals(
            listOf("user-1", "asst-2", "user-3", "opt-o1"),
            keys(buildChatItems(turns, listOf(opt))),
        )
    }

    @Test
    fun serialQueueFollowsLiveDraftAndCommittedToolSteps() {
        val pending = listOf("a", "b").map { OptimisticUserMessage(it, it, 1L, queued = true) }
        val first = listOf(user("u", 1, "start"))
        assertEquals(listOf("u", ChatItem.Live.key, "opt-a", "opt-b"),
            keys(buildChatItems(first, pending, standalone = true)))
        val committed = first + assistant("work", 2, 4)
        assertEquals(listOf("u", "work", "opt-a", "opt-b"), keys(buildChatItems(committed, pending)))
        assertEquals(listOf("u", "work", "next", ChatItem.Live.key, "opt-b"),
            keys(buildChatItems(committed + user("next", 5, "a"), pending.drop(1), standalone = true)))
    }

    @Test
    fun firstPromptStillPrecedesDraftWhenSecondIsQueued() {
        val pending = listOf(OptimisticUserMessage("a", "start", 0L),
            OptimisticUserMessage("b", "next", 0L, queued = true))
        assertEquals(listOf("opt-a", ChatItem.Live.key, "opt-b"),
            keys(buildChatItems(emptyList(), pending, standalone = true)))
    }
}
