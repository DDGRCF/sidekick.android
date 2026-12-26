package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AgentIdentity
import dev.ddgrcf.sidekick.ui.AvatarSession
import dev.ddgrcf.sidekick.ui.WorkstationGroups
import dev.ddgrcf.sidekick.ui.WorkstationGroupAvatars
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
        var room = AgentGroup(id = "synthetic-001", name = "周末计划", members = listOf("codex", "claude", "pi"),
            revision = 3, stage = "idle", posts = listOf(
                AgentGroupPost(seq = 1, kind = "question", author = "human", text = "周末想出去走走，又怕下雨，有想法吗？"),
                AgentGroupPost(seq = 2, kind = "answer", author = "codex", text = "去江边骑车怎么样？上午人少，骑完刚好去吃午饭。"),
                AgentGroupPost(seq = 3, kind = "answer", author = "claude", text = "江边那家书店也不错，下雨就进去坐坐。开窗能看到江景。"),
                AgentGroupPost(seq = 4, kind = "answer", author = "pi", text = "书店附近有共享单车，到了再看天气决定就行。"),
                AgentGroupPost(seq = 5, kind = "review", author = "codex", text = "那就约在书店门口吧，晴天骑车，雨天看书。"),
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
        compose.onNodeWithText("周末计划").performClick()
        compose.onNodeWithTag("group_member_pi").assertExists()
        compose.onNodeWithText("汇总与分工").assertDoesNotExist()
    }

    @Test fun chooseMemberAndSendToOnlyThatMember() {
        openRoom(false)
        compose.onNodeWithText("@Pi").assertDoesNotExist()
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        compose.onNodeWithContentDescription("发送到群聊").assertIsNotEnabled()
        // 伙伴的入场动作使用系统单调时钟，Compose 的测试时钟只驱动重绘。
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(3))
        compose.mainClock.advanceTimeBy(200)
        preview("idle")
        val lastMessage = compose.onNodeWithText("那就约在书店", substring = true)
        val originalHeight = lastMessage.fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithContentDescription("选择发言成员").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("附近有好吃的吗？")
        compose.onNodeWithText("群内可见").assertExists()
        compose.onNodeWithText("允许接话").assertDoesNotExist()
        assertEquals(originalHeight, lastMessage.fetchSemanticsNode().boundsInRoot.height, 1f)
        preview("mention")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals("synthetic-001", sent.single().group_id)
            assertEquals(3L, sent.single().revision)
            assertEquals("附近有好吃的吗？", sent.single().text)
        }
        compose.onNodeWithContentDescription("停止讨论").performClick()
        compose.runOnIdle {
            assertEquals("stop", sent.last().action)
            assertEquals(sent.first().request_id, sent.last().request_id)
        }
    }

    @Test fun compactComposerExpandsWithoutLosingTheDraft() {
        openRoom(true)
        compose.onNode(hasSetTextAction()).performClick().performTextInput("十点见怎么样？")
        compose.onNodeWithText("最多 4 次调用").assertExists()
        preview("expanded")
        compose.onNodeWithText("允许接话").performClick()
        compose.onNodeWithText("最多 3 次调用").assertExists()
        compose.onNode(hasSetTextAction()).assertTextContains("十点见怎么样？")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertTrue(sent.single().brief)
            assertEquals(emptyList<String>(), sent.single().mentions)
        }
    }

    @Test fun roomIncludesGroupCompanionsWithoutSending() {
        val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
        val privateKey = AvatarSession("pi", "synthetic-001", "").key
        store.save(privateKey, AgentIdentity("pi", 1, "Private"))
        openRoom(false)
        compose.onNodeWithContentDescription("小屋").performClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText("Private").assertDoesNotExist()
        compose.onNodeWithText("切磋").assertIsEnabled().performClick()
        preview("room")
        compose.onNodeWithText("返回编辑").performClick()
        compose.onNodeWithText("养成").performClick()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            assertTrue(sent.isEmpty())
            assertTrue(store.getOrNull(AvatarSession.member("synthetic-001", "codex")) != null)
            assertEquals("Private", store.getOrNull(privateKey)?.name)
            assertTrue(store.neighbors(privateKey).isEmpty())
        }
    }

    @Test fun headerGesturesCanEditOnlyTheChosenCompanion() {
        openRoom(false)
        val member = compose.onNodeWithTag("group_member_pi")
        member.performTouchInput { doubleClick() }
        compose.onNodeWithTag("avatar_inspector").assertDoesNotExist()
        member.performTouchInput { longClick() }
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.onNodeWithText("保存").performClick()
        compose.runOnIdle {
            val store = AgentIdentities(ApplicationProvider.getApplicationContext(), "test")
            assertEquals("Pi", store.getOrNull(AvatarSession.member("synthetic-001", "pi"))?.name)
            assertEquals(null, store.getOrNull(AvatarSession.member("synthetic-001", "claude")))
            assertTrue(sent.isEmpty())
        }
    }

    @Test fun nicknamesAreScopedToOneMemberAndWorkspace() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = AgentIdentities(context, "test")
        val member = AvatarSession.member("synthetic-001", "pi")
        store.save(member, AgentIdentity("pi", 1, "Sunny"))
        openRoom(false)
        compose.onNodeWithText("Sunny").assertExists()
        compose.onNodeWithText("Claude").assertExists()
        compose.onNodeWithTag("group_profile_pi").performClick()
        compose.onNodeWithTag("avatar_inspector").assertExists()
        compose.runOnIdle {
            val avatars = WorkstationGroupAvatars("test", store)
            assertTrue(avatars.name("elsewhere", "pi") != "Sunny")
            assertTrue(avatars.name("synthetic-001", "codex") != "Sunny")
            assertTrue(AgentIdentities(context, "other").getOrNull(member) == null)
            assertTrue(sent.isEmpty())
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
