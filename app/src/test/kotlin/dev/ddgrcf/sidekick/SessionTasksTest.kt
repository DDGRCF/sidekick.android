package dev.ddgrcf.sidekick

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.proto.v1.Conversation
import dev.ddgrcf.sidekick.proto.v1.Session
import dev.ddgrcf.sidekick.proto.v1.SessionActivity
import dev.ddgrcf.sidekick.proto.v1.SessionTask
import dev.ddgrcf.sidekick.service.LiveSessionActivityRegistry
import dev.ddgrcf.sidekick.ui.BridgeContent
import dev.ddgrcf.sidekick.ui.sessionRelations
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class SessionTasksTest {
    @get:Rule val ui = createComposeRule()
    private val live = SessionEntity("b", "sid", "codex", "/", "主会话", "parent", true, 1, 1)
    private val running = Session(id = "sid", tool = "codex", live = true,
        conversation = Conversation(id = "parent"), activity = SessionActivity.SESSION_ACTIVITY_WORKING,
        tasks = listOf(SessionTask(id = "kid", state = "running")))
    private val child = HistoryEntity("b", "kid", "codex", "/", "子会话", null, 1, null,
        parentId = "parent", relation = "subagent")
    private val registry = LiveSessionActivityRegistry()
    private fun activities() = mapOf("sid" to registry.liveActivities.value.getValue("b:sid"))

    @Test fun taskWithoutHistoryAppearsAndUpdatesInOpenSheet() {
        registry.seedFromSessions("b", listOf(running.copy(tasks = emptyList())))
        val updates = mutableStateOf(activities())
        val online = mutableStateOf(true)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = listOf(live), history = emptyList(),
                    sessionActivities = updates.value, online = online.value,
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = { error("任务没有历史，不能跳转") }, onStartNew = { _, _, _ -> })
            }
        }
        fun update(snapshot: Session) = ui.runOnIdle {
            registry.onSessionUpdated("b:sid", snapshot)
            updates.value = activities()
        }
        ui.onNodeWithText("1/1").assertDoesNotExist()
        update(running)
        ui.onNodeWithText("1/1").assertIsDisplayed()
        ui.runOnIdle { online.value = false }
        ui.onNodeWithText("1/1").assertDoesNotExist()
        ui.runOnIdle { online.value = true }
        ui.onNodeWithText("1/1").performClick()
        ui.onNodeWithText("子任务 kid").assertIsDisplayed()
        ui.onNodeWithText("进行中").assertIsDisplayed()
        update(running.copy(tasks = listOf(SessionTask(id = "kid", state = "completed"))))
        ui.onNodeWithText("1/1").assertDoesNotExist()
        ui.onNodeWithText("已完成").assertIsDisplayed()
        update(running.copy(tasks = emptyList()))
        ui.onNodeWithText("子任务 kid").assertDoesNotExist()
    }

    @Test fun linkedTaskIsCountedOnceAndDoesNotFollowReusedSid() {
        registry.seedFromSessions("b", listOf(running))
        val fork = child.copy(convId = "fork", relation = "fork")
        val group = sessionRelations(listOf(child, fork), listOf(live), activities()).values.single()
        assertEquals(2, group.count)
        assertEquals(1, group.running { true })
        assertEquals(child, group.tasks.single().history)
        assertEquals(0, sessionRelations(emptyList(), listOf(live.copy(convId = "new")), activities()).size)
        assertEquals(0, sessionRelations(emptyList(), listOf(live.copy(tool = "pi")), activities()).size)
        assertEquals(0, sessionRelations(emptyList(), listOf(live), activities(), setOf("b:kid")).size)
        registry.onClosed("b:sid")
        assertEquals(null, registry.liveActivities.value["b:sid"])
    }

    @Test fun claudeNativeTaskMatchesReadOnlyChildEvenAfterParentGoesIdle() {
        registry.seedFromSessions("b", listOf(running.copy(tool = "claude", activity = SessionActivity.SESSION_ACTIVITY_IDLE)))
        val entry = child.copy(tool = "claude", convId = "parent:agent-kid")
        val group = sessionRelations(listOf(entry), listOf(live.copy(tool = "claude")), activities()).values.single()
        assertEquals(1, group.count)
        assertEquals(1, group.running { false })
        assertEquals(entry, group.tasks.single().history)
    }
}
