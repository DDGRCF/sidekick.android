// 2026-12-23 验证长按菜单、拖放确认及取消。
// 2026-12-22 用合成会话验证工程面板和历史返回位置。
package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.core.store.HistoryEntity
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.ui.BridgeContent
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 只访问隔离的测试数据。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "w411dp-h880dp")
class ConversationProjectUiTest {
    @get:Rule val ui = createComposeRule()

    /** 长按空白不建组、工具栏新建、展开、历史标记、删除分组后会话仍在。 */
    @Test fun folderLifecycle() {
        val live = SessionEntity("b", "s", "codex", "/", "Alpha", "c", true, 1, 1)
        val past = HistoryEntity("b", "c", "codex", "/", "Alpha", null, 1L, null)
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = listOf(live), history = listOf(past),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> })
            }
        }
        ui.onNode(hasScrollToIndexAction()).performTouchInput { longClick(center) }
        ui.onNodeWithText("新建工程").assertDoesNotExist()
        ui.onNodeWithContentDescription("工程管理").performClick()
        ui.onNodeWithText("新建工程").performClick()
        ui.onNodeWithText("工程名称").performTextInput("Group A")
        ui.onAllNodesWithText("Alpha").onLast().performClick()
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("Alpha").assertDoesNotExist()
        ui.onNodeWithText("Group A").performClick()
        ui.onNodeWithText("Alpha").assertIsDisplayed()
        ui.onNodeWithText("全部历史 (1)").performClick()
        ui.onNodeWithText("Group A").assertIsDisplayed()
        ui.onNodeWithText("会话 (1)").performClick()
        ui.onNodeWithContentDescription("编辑工程 Group A").performClick()
        ui.onNodeWithContentDescription("删除工程").performClick()
        ui.onNodeWithText("删除工程").performClick()
        ui.onNodeWithText("Alpha").assertIsDisplayed()
        ui.onNodeWithText("Group A").assertDoesNotExist()
    }

    /** 模拟导航移除页面后从保存状态恢复。 */
    @Test fun restoreHistory() {
        val past = List(40) { HistoryEntity("b", "id$it", "codex", "/", "Past $it", null, 1L, null) }
        val restore = StateRestorationTester(ui)
        restore.setContent {
            SidekickTheme(darkTheme = true) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = emptyList(), history = past,
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> })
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
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> })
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
        ui.onNodeWithContentDescription("编辑工程 Task 0").assertIsDisplayed()
        ui.onNodeWithText("Task 1").assertDoesNotExist()
        ui.onNodeWithText("Task 0").performClick()
        drag("Task 1", "", true, pullBack = true)
        ui.onNodeWithContentDescription("编辑工程 Task 0").assertIsDisplayed()
        drag("Task 1", "", true)
        ui.onNodeWithContentDescription("编辑工程 Task 0").assertDoesNotExist()
        ui.onNodeWithText("Task 1").assertIsDisplayed()
        drag("Task 0", "Task 1", true)
        ui.onNodeWithText("Task 0").performTouchInput { longClick() }
        ui.onNodeWithText("管理对话").assertIsDisplayed()
        ui.onNodeWithText("删除工程").assertIsDisplayed()
        ui.onNodeWithText("更改颜色").performClick()
        ui.onNodeWithText("紫藤").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("Task 0").performTouchInput { longClick() }
        ui.onNodeWithText("紫藤").assertIsDisplayed()
        ui.onNodeWithText("重命名").performClick()
        ui.onNodeWithText("工程名称").performTextReplacement("Team")
        ui.onNodeWithText("保存").performClick()
        drag("Task 2", "Team", true)
        ui.onNodeWithText("Task 2").assertDoesNotExist()
        ui.onNodeWithText("Team").performClick()
        ui.onNodeWithText("Task 2").assertIsDisplayed()
        drag("Task 2", "", true)
        drag("Task 1", "", true)
        ui.onNodeWithContentDescription("编辑工程 Team").assertIsDisplayed()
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
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _ -> })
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
        ui.onNodeWithContentDescription("编辑工程 Item 0").assertDoesNotExist()
        restore.emulateSavedInstanceStateRestore()
        checkOrder(1, 0, 2, 3)
    }
}
