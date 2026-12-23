// 2026-12-23 验证长按菜单、拖放确认及取消。
// 2026-12-22 用合成会话验证工程面板和历史返回位置。
package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.data.SessionActivityState
import dev.ddgrcf.sidekick.data.SessionLiveActivity
import dev.ddgrcf.sidekick.ui.BridgeContent
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 只访问隔离的测试数据。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class ConversationProjectUiTest {
    @get:Rule val ui = createComposeRule()

    private fun createProject(name: String, member: String) {
        ui.onNodeWithText(member).performTouchInput { longClick() }
        ui.onNodeWithText("移入工程").performClick()
        ui.onNodeWithText("新建工程").performClick()
        ui.onNodeWithText("查找会话或历史").assertDoesNotExist()
        ui.onNodeWithText("创建").assertIsNotEnabled()
        ui.onNodeWithText("工程名称").performTextInput(name)
        ui.onNodeWithText("创建").performClick()
        ui.onNodeWithText("工程").assertDoesNotExist()
    }

    @Test fun assignProjectOnlyAfterStart() {
        var started: ((String, String?) -> Unit)? = null
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "assign", bridgeName = "Demo", sessions = emptyList(), history = emptyList(),
                    tools = listOf(dev.ddgrcf.sidekick.proto.v1.ToolInfo(name = "codex", installed = true)),
                    workspaces = listOf(dev.ddgrcf.sidekick.proto.v1.Workspace(cwd = "/", name = "Root")),
                    error = null, onBack = {}, onRefresh = {}, onClickSession = {}, onClickHistory = {},
                    onStartNew = { _, _, success -> started = success })
            }
        }
        ui.onNodeWithContentDescription("新建会话").performClick()
        ui.onNodeWithText("新建工程").assertDoesNotExist()
        ui.onNodeWithText("不加入工程").performClick()
        ui.onNodeWithText("新建工程").performClick()
        ui.onNodeWithText("启动会话").assertIsNotEnabled()
        ui.onNodeWithText("工程名称").performTextInput("Work")
        ui.onNodeWithText("启动会话").performClick()
        ui.onNodeWithText("Work").assertDoesNotExist()
        ui.runOnIdle { requireNotNull(started)("agent", "conv") }
        ui.onNodeWithContentDescription("0 个当前会话 · 共 1 个对话", useUnmergedTree = true).assertIsDisplayed()
        fun start(button: String) {
            ui.onNodeWithContentDescription("新建会话").performClick()
            ui.onNodeWithText("新建工程").assertDoesNotExist()
            ui.onNodeWithText("不加入工程").performClick()
            ui.onNode(hasText("Work") and hasAnyAncestor(isPopup())).performClick()
            ui.onNodeWithText(button).performClick()
        }
        start("启动会话")
        ui.onNodeWithContentDescription("0 个当前会话 · 共 1 个对话", useUnmergedTree = true).assertIsDisplayed()
        start("终端")
        ui.runOnIdle { requireNotNull(started)("shell", null) }
        ui.onNodeWithContentDescription("0 个当前会话 · 共 2 个对话", useUnmergedTree = true).assertIsDisplayed()
    }

    /** 长按空白不建组、移入时新建、展开、历史标记、删除分组后会话仍在。 */
    @Test fun folderLifecycle() {
        val live = SessionEntity("b", "s", "codex", "/", "Alpha", "c", true, 1, 1)
        val past = HistoryEntity("b", "c", "codex", "/", "Alpha", null, 1L, null)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = listOf(live), history = listOf(past),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        ui.onNode(hasScrollToIndexAction()).performTouchInput { longClick(center) }
        ui.onNodeWithText("新建工程").assertDoesNotExist()
        createProject("Group A", "Alpha")
        ui.onNodeWithText("Alpha").assertDoesNotExist()
        ui.onNodeWithText("Group A").performClick()
        ui.onNodeWithText("Alpha").assertIsDisplayed()
        ui.onNodeWithText("全部历史 (1)").performClick()
        ui.onNodeWithText("Group A").assertIsDisplayed()
        ui.onNodeWithText("会话 (1)").performClick()
        ui.onNodeWithContentDescription("工程操作 Group A").performClick()
        ui.onNodeWithText("重命名").assertIsDisplayed()
        ui.onNodeWithText("图标与颜色").assertIsDisplayed()
        ui.onNodeWithText("管理对话").performClick()
        ui.onNodeWithText("工程名称").assertDoesNotExist()
        ui.onNodeWithText("已选 1 个对话").assertIsDisplayed()
        ui.onAllNodesWithText("Alpha").onLast().performClick()
        ui.onNodeWithText("已选 0 个对话").assertIsDisplayed()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithContentDescription("工程操作 Group A").performClick()
        ui.onNodeWithText("删除工程").performClick()
        ui.onNodeWithText("删除工程").performClick()
        ui.onNodeWithText("Alpha").assertIsDisplayed()
        ui.onNodeWithText("Group A").assertDoesNotExist()
        ui.onNodeWithText("未分组").assertDoesNotExist()
        ui.onNodeWithText("工程分组").assertDoesNotExist()
    }

    @Test fun adjacentProjectsExpandIndependently() {
        val rows = List(2) { SessionEntity("b", "s$it", "codex", "/", "Row $it", "c$it", true, 1, 1) }
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "adjacent", bridgeName = "Demo", sessions = rows, history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        createProject("First", "Row 0")
        createProject("Second", "Row 1")
        ui.onNodeWithText("工程分组").assertDoesNotExist()
        ui.onAllNodesWithContentDescription("1 个当前会话 · 共 1 个对话", useUnmergedTree = true).assertCountEquals(2)
        ui.onNodeWithText("未分组").assertDoesNotExist()
        fun bounds(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().boundsInRoot
        val ordered = listOf("First", "Second").sortedBy { bounds(it).top }
        org.junit.Assert.assertEquals(bounds(ordered.first()).bottom, bounds(ordered.last()).top, 1f)
        ui.onNodeWithText("First").performClick()
        ui.onNodeWithText("Second").performClick()
        ui.onNodeWithText("Row 0").assertIsDisplayed()
        ui.onNodeWithText("Row 1").assertIsDisplayed()
        ui.onNodeWithText("Second").performClick()
        ui.onNodeWithText("Row 1").assertDoesNotExist()
        ui.onNodeWithText("Row 0").assertIsDisplayed()
    }

    /** 重新打开页面时先读到工程，再读到会话。第一帧就应位于普通会话下方。 */
    @Test fun projectPositionAndActivityOnEntry() {
        val rows = List(3) { SessionEntity("b", "s$it", "codex", "/", "Row $it", "c$it", true, 1, 1, activity = "WORKING") }
        val visible = androidx.compose.runtime.mutableStateOf(true)
        val ready = androidx.compose.runtime.mutableStateOf(true)
        val activities = androidx.compose.runtime.mutableStateOf(emptyMap<String, SessionLiveActivity>())
        val restore = StateRestorationTester(ui)
        restore.setContent {
            if (visible.value) SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "entry", bridgeName = "Demo", sessions = if (ready.value) rows else emptyList(),
                    sessionsReady = ready.value, sessionActivities = activities.value, history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        ui.onNodeWithText("未分组").assertDoesNotExist()
        ui.onNodeWithText("工程分组").assertDoesNotExist()
        createProject("Work", "Row 1")
        ui.onNodeWithContentDescription("工程操作 Work").performClick()
        ui.onNodeWithText("管理对话").performClick()
        ui.onAllNodesWithText("Row 2").onLast().performClick()
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("未分组").assertIsDisplayed()
        ui.onNodeWithText("工程分组").assertDoesNotExist()
        ui.onNodeWithContentDescription("2 个当前会话 · 共 2 个对话", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("2 个运行中").assertIsDisplayed()
        fun top(name: String) = ui.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.top
        val y = top("Work")
        org.junit.Assert.assertTrue(y > top("Row 0"))
        ui.runOnIdle { visible.value = false }
        ui.runOnIdle { ready.value = false; visible.value = true }
        ui.onNodeWithText("Work").assertDoesNotExist()
        ui.mainClock.autoAdvance = false
        ui.runOnIdle { ready.value = true }
        // 逐帧找到首个有工程行的布局，包含整个 350ms 排序动画窗口。
        ui.waitForIdle()
        for (frame in 1..12) {
            ui.mainClock.advanceTimeByFrame()
            if (ui.onAllNodesWithText("Work").fetchSemanticsNodes().isNotEmpty()) break
        }
        repeat(25) {
            org.junit.Assert.assertEquals("第 $it 帧", y, top("Work"), 1f)
            ui.mainClock.advanceTimeByFrame()
        }
        ui.mainClock.autoAdvance = true
        ui.onNodeWithText("Work").performClick()
        ui.onNodeWithText("Row 1").assertIsDisplayed()
        fun left(name: String) = ui.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left

        org.junit.Assert.assertEquals("工程标题与会话标题对齐", left("Row 0"), left("Work"), 1f)
        org.junit.Assert.assertEquals("工程内外标题对齐", left("Row 0"), left("Row 1"), 1f)
        val icons = ui.onAllNodesWithContentDescription("codex", useUnmergedTree = true)
            .fetchSemanticsNodes().sortedBy { it.boundsInRoot.top }
        org.junit.Assert.assertEquals(3, icons.size)
        for (icon in icons.drop(1)) {
            org.junit.Assert.assertEquals("工程内外图标对齐", icons.first().boundsInRoot.center.x,
                icon.boundsInRoot.center.x, 1f)
        }
        ui.onNodeWithText("运行中").assertDoesNotExist()
        val working = ui.onAllNodesWithContentDescription("工作中", useUnmergedTree = true)
            .assertCountEquals(3).fetchSemanticsNodes()
        val statusX = working.first().boundsInRoot.center.x
        fun checkStatus(label: String, count: Int) {
            val badges = ui.onAllNodesWithContentDescription(label, useUnmergedTree = true).assertCountEquals(count)
            for (badge in badges.fetchSemanticsNodes()) {
                org.junit.Assert.assertEquals("状态图标水平对齐", statusX, badge.boundsInRoot.center.x, 1f)
                org.junit.Assert.assertEquals("状态图标固定宽度", with(ui.density) { 22.dp.toPx() },
                    badge.boundsInRoot.width, 1f)
            }
        }
        checkStatus("工作中", 3)
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Row 1").assertIsDisplayed()
        org.junit.Assert.assertEquals(y, top("Work"), 1f)
        ui.runOnIdle { activities.value = mapOf("s1" to SessionLiveActivity(SessionActivityState.APPROVAL)) }
        ui.onNodeWithText("1 个运行中").assertIsDisplayed()
        ui.runOnIdle { activities.value = activities.value + ("s2" to SessionLiveActivity(SessionActivityState.IDLE)) }
        ui.onNodeWithText("个运行中", substring = true).assertDoesNotExist()
        ui.onNodeWithText("空闲").assertDoesNotExist()
        checkStatus("空闲", 1)
        checkStatus("等待审批", 1)
        checkStatus("工作中", 1)
        ui.runOnIdle { activities.value = activities.value + ("s0" to SessionLiveActivity(SessionActivityState.IDLE)) }
        checkStatus("空闲", 2)
        org.junit.Assert.assertEquals(y, top("Work"), 1f)
    }

    /** 单条移动保留预选的会话，历史也可加入同一工程。 */
    @Test fun moveFromSessionAndHistory() {
        val live = SessionEntity("move", "s", "codex", "/", "Live", "c", true, 1, 1)
        val past = HistoryEntity("move", "other", "codex", "/", "Past", null, 1L, null)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "move", bridgeName = "Demo", sessions = listOf(live), history = listOf(past),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        ui.onNodeWithText("Live").performTouchInput { longClick() }
        ui.onNodeWithText("移入工程").performClick()
        ui.onNodeWithText("新建工程").performClick()
        ui.onNodeWithText("查找会话或历史").assertDoesNotExist()
        ui.onNodeWithText("工程名称").performTextInput("Shared")
        ui.onNodeWithText("创建").performClick()
        ui.onNodeWithText("Live").assertDoesNotExist()
        ui.onNodeWithText("全部历史 (1)").performClick()
        ui.onNodeWithText("Past").performTouchInput { longClick() }
        ui.onNodeWithText("移入工程").performClick()
        ui.onAllNodesWithText("Shared").onLast().performClick()
        ui.onNodeWithText("会话 (1)").performClick()
        ui.onNodeWithContentDescription("1 个当前会话 · 共 2 个对话", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Shared").performClick()
        ui.onNodeWithText("Live").performTouchInput { longClick() }
        ui.onNodeWithText("更改工程 · Shared").performClick()
        ui.onNodeWithText("移出工程").performClick()
        ui.onNodeWithContentDescription("0 个当前会话 · 共 1 个对话", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Live").assertIsDisplayed()
    }

    /** 模拟导航移除页面后从保存状态恢复。 */
    @Test fun restoreHistory() {
        val past = List(40) { HistoryEntity("b", "id$it", "codex", "/", "Past $it", null, 1L, null) }
        val restore = StateRestorationTester(ui)
        restore.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = emptyList(), history = past,
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        ui.onNodeWithText("全部历史 (40)").performClick()
        ui.onNode(hasScrollToIndexAction()).performScrollToIndex(23)
        ui.onNodeWithText("Past 24").performClick()
        restore.emulateSavedInstanceStateRestore()
        ui.onNodeWithText("Past 24").assertIsDisplayed()
        ui.onNodeWithText("Past 0").assertDoesNotExist()
    }

    /** 短暂掠过不提交，停留才合并，菜单允许重命名。 */
    @Test fun dragAndRename() {
        val live = List(3) { SessionEntity("b", "s$it", "codex", "/", "Task $it", "c$it", true, 1, 1) }
        ui.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(bridgeId = "drag", bridgeName = "Demo", sessions = live, history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        fun drag(from: String, to: String, hold: Boolean, pullBack: Boolean = false) {
            val root = ui.onNode(hasScrollToIndexAction())
            val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
            val start = ui.onNodeWithText(from).fetchSemanticsNode().boundsInRoot.center - origin
            val end = if (to.isEmpty()) start + androidx.compose.ui.geometry.Offset(110f, 0f)
                else ui.onNodeWithText(to).fetchSemanticsNode().boundsInRoot.center - origin
            root.performTouchInput { down(start); advanceEventTime(700); moveTo(start) }
            ui.mainClock.advanceTimeBy(64)
            root.performTouchInput { moveTo(end); if (!hold) up() }
            if (hold) {
                ui.waitForIdle()
                ui.mainClock.advanceTimeBy(360)
                ui.onNodeWithText("松手", substring = true).assertExists()
            }
            if (pullBack) {
                ui.mainClock.advanceTimeBy(530)
                root.performTouchInput { moveTo(start) }
                ui.waitForIdle()
                ui.mainClock.advanceTimeBy(540)
                ui.onNodeWithText("松手移出工程").assertDoesNotExist()
            }
            if (hold) root.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(600)
        }
        drag("Task 0", "Task 1", false)
        ui.onNodeWithText("Task 1").assertExists()
        ui.onNodeWithText("Task 1").assertIsDisplayed()
        drag("Task 0", "Task 1", true)
        ui.onNodeWithContentDescription("工程操作 Task 0").assertIsDisplayed()
        ui.onNodeWithText("Task 1").assertDoesNotExist()
        ui.onNodeWithText("Task 0").performClick()
        drag("Task 1", "", true, pullBack = true)
        ui.onNodeWithContentDescription("工程操作 Task 0").assertIsDisplayed()
        drag("Task 1", "", true)
        ui.onNodeWithContentDescription("工程操作 Task 0").assertDoesNotExist()
        ui.onNodeWithText("Task 1").assertIsDisplayed()
        drag("Task 0", "Task 1", true)
        ui.onNodeWithText("Task 0").performTouchInput { longClick() }
        ui.onNodeWithText("管理对话").assertIsDisplayed()
        ui.onNodeWithText("删除工程").assertIsDisplayed()
        ui.onNodeWithText("图标与颜色").performClick()
        ui.onNodeWithContentDescription("终端").performClick().assertIsSelected()
        ui.onNodeWithText("紫藤").performScrollTo().performClick()
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("Task 0").performTouchInput { longClick() }
        ui.onNodeWithText("终端 · 紫藤").assertIsDisplayed()
        ui.onNodeWithText("图标与颜色").performClick()
        ui.onNodeWithText("恢复默认").performScrollTo().performClick()
        ui.onNodeWithContentDescription("文件夹").assertIsSelected()
        ui.onNodeWithText("默认").assertIsSelected()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithText("Task 0").performTouchInput { longClick() }
        ui.onNodeWithText("终端 · 紫藤").assertIsDisplayed()
        ui.onNodeWithText("重命名").performClick()
        ui.onNodeWithText("工程名称").performTextReplacement("Team")
        ui.onNodeWithText("保存").performClick()
        drag("Task 2", "Team", true)
        ui.onNodeWithText("Task 2").assertDoesNotExist()
        ui.onNodeWithText("Team").performClick()
        ui.onNodeWithText("Task 2").assertIsDisplayed()
        drag("Task 2", "", true)
        drag("Task 2", "Task 1", true)
        ui.onNodeWithContentDescription("3 个当前会话 · 共 3 个对话", useUnmergedTree = true).assertIsDisplayed()
        drag("Task 2", "", true)
        drag("Task 1", "", true)
        ui.onNodeWithContentDescription("工程操作 Team").assertIsDisplayed()
        ui.onNodeWithText("Task 1").assertExists()
        ui.onNodeWithText("Task 1").assertIsDisplayed()
    }

    /** 最新会话先移到第二位，再从工程拖回第二位，刷新和重新进入都不回顶。 */
    @Test fun secondSlotSurvivesRefreshAndDetach() {
        val initial = List(4) { SessionEntity("b", "s$it", "codex", "/", "Item $it", "c$it", true, 1, 10L - it) }
        val live = androidx.compose.runtime.mutableStateOf(initial)
        val restore = StateRestorationTester(ui)
        restore.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "order", bridgeName = "Demo", sessions = live.value, history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> })
            }
        }
        fun bounds(i: Int) = ui.onAllNodesWithText("Item $i").onLast().fetchSemanticsNode().boundsInRoot
        fun checkOrder(vararg expected: Int) {
            ui.waitForIdle()
            org.junit.Assert.assertEquals(expected.toList(), expected.sortedBy { bounds(it).top })
        }
        fun move(i: Int, j: Int, edge: Boolean, detach: Boolean = false) {
            val root = ui.onNode(hasScrollToIndexAction())
            val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
            val start = bounds(i).center - origin
            val target = bounds(j)
            val end = androidx.compose.ui.geometry.Offset(target.center.x + if (detach) 100f else 0f,
                if (edge) target.bottom - 5f else target.center.y) - origin
            root.performTouchInput { down(start); advanceEventTime(700); moveTo(start) }
            ui.mainClock.advanceTimeBy(80)
            root.performTouchInput { moveTo(end) }
            ui.waitForIdle()
            ui.mainClock.advanceTimeBy(560)
            ui.onNodeWithText("松手", substring = true).assertExists()
            root.performTouchInput { up() }
            ui.mainClock.advanceTimeBy(900)
        }
        move(0, 1, true)
        checkOrder(1, 0, 2, 3)
        ui.runOnIdle { live.value = initial.reversed() }
        restore.emulateSavedInstanceStateRestore()
        checkOrder(1, 0, 2, 3)
        move(0, 1, false)
        // 检查中间帧，确保下方行随展开与收起连续移动。
        val closed = bounds(2).top
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription("打开工程").performClick()
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(130)
        val opening = bounds(2).top
        ui.mainClock.advanceTimeBy(520)
        val opened = bounds(2).top
        org.junit.Assert.assertTrue("展开 $closed < $opening < $opened", closed < opening && opening < opened)
        ui.onNodeWithContentDescription("收起工程").performClick()
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(130)
        val closing = bounds(2).top
        org.junit.Assert.assertTrue("收起 $opened > $closing > $closed", opened > closing && closing > closed)
        ui.onNodeWithContentDescription("打开工程").performClick()
        ui.mainClock.autoAdvance = true
        ui.mainClock.advanceTimeBy(550)
        move(0, 1, true, detach = true)
        ui.onNodeWithContentDescription("工程操作 Item 0").assertDoesNotExist()
        ui.onNodeWithText("未分组").assertDoesNotExist()
        ui.onNodeWithText("工程分组").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        checkOrder(1, 0, 2, 3)
    }
}
