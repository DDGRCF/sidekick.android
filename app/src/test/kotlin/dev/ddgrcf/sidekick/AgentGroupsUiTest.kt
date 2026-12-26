package dev.ddgrcf.sidekick

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.groups.AgentGroups
import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupRequest
import dev.ddgrcf.sidekick.proto.v1.AgentGroupResponse
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AgentGroupsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h720dp")
    fun chooseMemberAndSendToOnlyThatMember() {
        val room = AgentGroup(id = "synthetic-001", name = "评审组", members = listOf("pi", "codex"),
            revision = 3, stage = "idle")
        val sent = mutableListOf<AgentGroupRequest>()
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                AgentGroups(bridge = "test", icon = {}, request = { command ->
                    when (command.action) {
                        "list" -> AgentGroupResponse(groups = listOf(room))
                        "get" -> AgentGroupResponse(group = room)
                        "send" -> {
                            sent += command
                            AgentGroupResponse(group = room.copy(revision = 4, stage = "answer", run_id = command.request_id))
                        }
                        else -> error("Unexpected request")
                    }
                }) {}
            }
        }
        compose.onNodeWithText("评审组").performClick()
        compose.onNodeWithText("@Pi").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("检查方案")
        compose.onNodeWithContentDescription("发送到群聊").performClick()
        compose.runOnIdle {
            assertEquals(listOf("pi"), sent.single().mentions)
            assertEquals(room.id, sent.single().group_id)
            assertEquals(3L, sent.single().revision)
            assertEquals("检查方案", sent.single().text)
        }
    }
}
