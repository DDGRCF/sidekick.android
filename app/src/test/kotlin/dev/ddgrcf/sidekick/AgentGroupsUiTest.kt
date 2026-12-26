package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.ui.WorkstationGroups
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class AgentGroupsUiTest {
    @get:Rule val compose = createComposeRule()
    private val sent = mutableListOf<AgentGroupRequest>()

    private fun openRoom(dark: Boolean) {
        var room = AgentGroup(id = "synthetic-001", name = "方案评审", members = listOf("codex", "claude", "pi"),
            revision = 3, stage = "idle", posts = listOf(
                AgentGroupPost(seq = 1, kind = "question", author = "human", text = "离线草稿怎么在两台设备之间同步？"),
                AgentGroupPost(seq = 2, kind = "answer", author = "codex", text = "每条草稿带一个**版本号**。重新联网时，先核对另一台设备有没有编辑过。"),
                AgentGroupPost(seq = 3, kind = "review", author = "claude", text = "补充 Codex 的 #2。两边都修改过时，保留两个版本，让用户决定怎么合并。"),
                AgentGroupPost(seq = 4, kind = "summary", author = "pi", text = "先保存本地草稿，再按版本同步。发生冲突时，展示差异，保留两份原文。"),
            ))
        compose.setContent {
            SidekickTheme(darkTheme = dark) {
                WorkstationGroups(bridge = "test", request = { command ->
                    when (command.action) {
                        "list" -> AgentGroupResponse(groups = listOf(room))
                        "get" -> AgentGroupResponse(group = room)
                        "send", "stop" -> {
                            sent += command
                            room = if (command.action == "send") {
                                room.copy(revision = 4, stage = "answer", run_id = command.request_id)
                            } else room.copy(revision = 5, stage = "stopped", run_id = "")
                            AgentGroupResponse(group = room)
                        }
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithText("方案评审").performClick()
        compose.onNodeWithText("汇总与分工").assertExists()
    }

    @Test fun chooseMemberAndSendToOnlyThatMember() {
        openRoom(false)
        compose.onNodeWithText("@Pi").assertDoesNotExist()
        compose.onNodeWithText("评议与汇总").assertDoesNotExist()
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        preview("idle")
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("检查方案")
        compose.onNodeWithText("群内可见").assertExists()
        compose.onNodeWithText("评议与汇总").assertDoesNotExist()
        preview("mention")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals("synthetic-001", sent.single().group_id)
            assertEquals(3L, sent.single().revision)
            assertEquals("检查方案", sent.single().text)
        }
        compose.onNodeWithContentDescription("停止讨论").performClick()
        compose.runOnIdle {
            assertEquals("stop", sent.last().action)
            assertEquals(sent.first().request_id, sent.last().request_id)
        }
    }

    @Test fun compactComposerExpandsWithoutLosingTheDraft() {
        openRoom(true)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("请给出具体的验收标准")
        compose.onNodeWithText("最多 7 次调用").assertExists()
        preview("expanded")
        compose.onNodeWithText("评议与汇总").performClick()
        compose.onNodeWithText("最多 3 次调用").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("请给出具体的验收标准")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertTrue(sent.single().brief)
            assertEquals(emptyList<String>(), sent.single().mentions)
        }
    }

    // 可选的本地预览仅渲染本测试构造的群消息。
    private fun preview(name: String) {
        val destination = System.getenv("DOCKLET_GROUP_PREVIEW_DIR") ?: return
        compose.runOnIdle {
            val root = checkNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog().window).decorView
            val bitmap = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            java.io.File(destination, "$name.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
