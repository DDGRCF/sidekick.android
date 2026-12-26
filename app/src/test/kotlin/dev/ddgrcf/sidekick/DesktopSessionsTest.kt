package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.proto.v1.*
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], qualifiers = "zh-rCN-w411dp-h880dp")
class DesktopSessionsTest {
    @get:Rule val ui = createComposeRule()

    private val entry = HistoryEntry(tool = "codex", title = "桌面项目", cwd = "/work/Example",
        conversation = Conversation(id = "id", resumable = true))
    private val calls = mutableListOf<String>()
    private var opened = ""
    private fun render(mode: String, supported: Boolean = true) {
        val actions = DesktopActions(
            request = { action, token ->
                calls += action
                if (action == "claim") {
                    check(token == "selected")
                    DesktopSessionsResponse(session = Session(id = "desktop:link", tool = entry.tool))
                } else {
                    DesktopSessionsResponse(candidates = listOf(DesktopCandidate(
                        token = "selected", entry = entry, mode = if (action == "status") "resume" else mode)))
                }
            },
            page = { item, _, _ ->
                check(item == entry)
                GetMessagesResponse(messages = listOf(Message(seq = 1, role = Role.ROLE_USER,
                    parts = listOf(Part(text = TextPart(text = "只读内容"))))))
            },
            open = { opened = it.id },
        )
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "bridge", bridgeName = "Demo", sessions = emptyList(), history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> },
                    desktop = actions.takeIf { supported })
            }
        }
        ui.onNodeWithContentDescription("新建会话").performClick()
        ui.runOnIdle { assertEquals(emptyList<String>(), calls) }
    }

    @Test fun menuKeepsPinFirstAndDetachesWithoutStop() {
        val link = SessionEntity("b", "desktop:link", "codex", "/work", "桌面项目", null, true, 1, 1)
        var detached = false
        ui.setContent {
            SidekickTheme(darkTheme = false) {
                BridgeContent(bridgeId = "b", bridgeName = "Demo", sessions = listOf(link), history = emptyList(),
                    tools = emptyList(), workspaces = emptyList(), error = null, onBack = {}, onRefresh = {},
                    onClickSession = {}, onClickHistory = {}, onStartNew = { _, _, _ -> },
                    onDeleteSession = { detached = it == link })
            }
        }
        ui.onNodeWithText("桌面项目").performTouchInput { longClick() }
        val order = listOf("置顶会话", "移入工程", "复制会话 ID", "解除接管")
            .map { ui.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals(order.sorted(), order)
        ui.onNodeWithText("停止并移除会话").assertDoesNotExist()
        ui.onNodeWithText("解除接管").performClick()
        ui.onNodeWithText("桌面 Agent 会继续运行", substring = true).assertIsDisplayed()
        ui.onNode(hasText("解除接管") and hasClickAction()).performClick()
        ui.runOnIdle { assertEquals(true, detached) }
    }

    @Test fun oldBridgeHasNoDesktopDiscovery() {
        render("view", supported = false)
        ui.onNodeWithText("桌面会话").assertDoesNotExist()
    }

    @Test fun previewIsReadOnlyAndScanIsExplicit() {
        render("attach")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("查看完整对话（只读）").performClick()
        ui.onNodeWithText("只读内容").assertIsDisplayed()
        ui.onNodeWithTag("desktop_detail_back").assertContentDescriptionEquals("返回").performClick()
        ui.runOnIdle { assertEquals(listOf("scan"), calls) }
        ui.onNodeWithText("接管会话").performClick()
        ui.runOnIdle {
            assertEquals("desktop:link", opened)
            assertEquals(listOf("scan", "claim"), calls)
        }
    }

    @Test fun waitingDoesNotAutomaticallyResume() {
        render("wait")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("等待接管").performClick()
        ui.onNodeWithText("恢复会话").assertIsDisplayed()
        ui.runOnIdle {
            assertEquals("", opened)
            assertEquals(listOf("scan", "status"), calls)
        }
    }

    @Test fun viewOnlyAndSearch() {
        val rows = listOf(DesktopCandidate(entry = entry))
        assertEquals(rows, rows.matchingDesktop("example"))
        assertEquals(rows, rows.matchingDesktop(" CoDeX "))
        assertEquals(emptyList<DesktopCandidate>(), rows.matchingDesktop("id"))
        render("view")
        ui.onNodeWithText("桌面会话").performClick()
        ui.onNodeWithText("桌面项目").performClick()
        ui.onNodeWithText("接管会话").assertDoesNotExist()
        ui.onNodeWithText("恢复会话").assertDoesNotExist()
    }
}
