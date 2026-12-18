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
        assertEquals("已完成", task.status)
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
        assertEquals("上次运行中", tasks.history.single().status)
    }
}
