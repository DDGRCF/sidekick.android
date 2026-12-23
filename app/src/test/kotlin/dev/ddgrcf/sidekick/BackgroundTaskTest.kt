package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.data.ToolActivityKind
import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundTaskTest {
    private val spawn = TranslatedToolActivity("spawn", ToolActivityKind.AGENT, "", "", "", false, false,
        rawToolName = "subagent_call", detailInput = """{"prompt":"检查日志"}""",
        detailOutput = """{"states":{"kid":"running"},"receiverThreadIds":["kid"]}""")

    @Test fun completionReplacesSpawnAndKeepsHistoryLink() {
        val child = HistoryEntity("b", "kid", "codex", "/", "检查日志", null, 1L, null)
        val done = spawn.copy(rawToolName = "subagent_activity",
            detailInput = """{"kind":"completed","agentThreadId":"kid"}""", detailOutput = "")
        val task = backgroundTasks(sequenceOf(spawn, done), listOf(child), true).single()
        assertEquals(child, task.history)
        assertEquals(BackgroundTaskStatus.COMPLETED, task.status)
    }

    @Test fun replayWithoutRunningParentDoesNotShowLiveSpinner() {
        assertEquals(true, backgroundTasks(sequenceOf(spawn), emptyList(), true).single().running)
        assertEquals(false, backgroundTasks(sequenceOf(spawn), emptyList(), false).single().running)
    }

    @Test fun newRoundDoesNotRestartOldAgentsOrCountHistory() {
        fun assistant(id: String, seq: Long) = ChatTurn.Assistant(
            id, seq, null, emptyList(), listOf(spawn.copy(
                detailOutput = """{"states":{"$id":"running"}}""", startedMs = 1234L,
            )), textBlocks = emptyList(), mediaParts = emptyList(),
        )
        val turns = listOf(assistant("old", 1L), ChatTurn.User("q", 2L, emptyList(), emptyList()))
        val child = HistoryEntity("b", "kid", "codex", "/", "检查日志", null, 1L, null)
        assertEquals(0, taskOverview(turns, listOf(child), true).active)
        val tasks = taskOverview(turns + assistant("kid", 3L), listOf(child), true)
        assertEquals(1, tasks.active)
        assertEquals(1234L, tasks.start)
        assertEquals(child, tasks.current.single().history)
        assertEquals(BackgroundTaskStatus.PREVIOUSLY_RUNNING, tasks.history.single().status)
    }

    @Test fun claudeLifecycleOutlivesParentAndPreservesHistoryAndStart() {
        val child = HistoryEntity("b", "p:agent-a1", "claude", "/", "检查", null, 1L, null)
        val call = spawn.copy(callId = "bash1", kind = ToolActivityKind.COMMAND, rawToolName = "bash",
            detached = true, detailInput = "check", detailOutput = "", startedMs = 100)
        fun signal(state: String) = spawn.copy(rawToolName = "background_task_state", detailOutput = "",
            detailInput = """{"taskId":"a1","callId":"bash1","state":"$state"}""", startedMs = 500)
        val events = listOf(call, signal("running"), signal("running"))
        val task = backgroundTasks(events.asSequence(), listOf(child), false, events.size, true).single()
        assertEquals(true, task.running)
        assertEquals(100L, task.startedMs)
        assertEquals(child, task.history)
        assertEquals(false, backgroundTasks(events.asSequence(), listOf(child), false).single().running)
        for ((state, expected) in mapOf("completed" to BackgroundTaskStatus.COMPLETED, "failed" to BackgroundTaskStatus.FAILED, "stopped" to BackgroundTaskStatus.STOPPED)) {
            val finished = events + signal(state) + signal("running")
            assertEquals(expected, backgroundTasks(finished.asSequence(), listOf(child), true).single().status)
        }
    }

    @Test fun acpSessionAndPollingUseStableIds() {
        val child = HistoryEntity("b", "s1", "opencode", "/", "审查", null, 1L, null)
        val call = spawn.copy(rawToolName = "subagent", detailOutput = """{"sessionId":"s1"}""")
        assertEquals(child, backgroundTasks(sequenceOf(call), listOf(child), true).single().history)
        val poll = spawn.copy(rawToolName = "manage_task", detailInput = """{"TaskId":"t1","Action":"status"}""",
            detailOutput = """{"Status":"in_progress"}""")
        val done = poll.copy(callId = "second", detailOutput = """{"Status":"completed"}""")
        assertEquals(true, backgroundTasks(sequenceOf(poll), emptyList(), true).single().running)
        assertEquals(BackgroundTaskStatus.COMPLETED, backgroundTasks(sequenceOf(poll, done), emptyList(), true).single().status)
        val unknown = call.copy(rawToolName = "delegate_task", detached = true, detailOutput = "")
        assertEquals(BackgroundTaskStatus.DISPATCHED, backgroundTasks(sequenceOf(unknown), emptyList(), true).single().status)
    }
}
