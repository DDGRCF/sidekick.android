package dev.ddgrcf.sidekick

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.ui.*
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AvatarInspectorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun badgeUsesCurrentToolAndDoesNotResizeTheAvatar() {
        val identity = AgentIdentity("pi", 27, "Bot")
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    AgentAvatar(identity, 34.dp, badgeTool = "codex",
                        modifier = Modifier.testTag("list_avatar"))
                    AgentAvatar(identity, 44.dp, badgeTool = "claude")
                    AgentAvatar(identity, 26.dp)
                }
            }
        }
        compose.onNodeWithTag("list_avatar").assertWidthIsEqualTo(34.dp)
        compose.onNodeWithContentDescription("codex").assertWidthIsEqualTo(14.dp)
        compose.onNodeWithContentDescription("claude").assertHeightIsEqualTo(14.dp)
        compose.onNodeWithContentDescription("pi").assertDoesNotExist()
    }

    @Test fun draggingAnAntennaUpdatesTheActorWithoutATap() {
        val controller = AgentAvatarController()
        controller.director.enqueue(listOf(AvatarReactionStep("still", 60000L)), AvatarPriority.USER)
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    AvatarInspector(AgentIdentity("pi", 27, "Bot"), "still", controller)
                }
            }
        }
        val preview = compose.onNodeWithTag("avatar_inspector")
        val before = compose.runOnIdle { controller.wakeTick }
        preview.performTouchInput {
            swipe(Offset(width * 0.40f, height * 0.23f), Offset(width * 0.26f, height * 0.27f),
                durationMillis = 220)
        }
        compose.runOnIdle { assertTrue(controller.wakeTick >= before + 2) }
    }

    @Test fun zoomAndDoubleTapReset() {
        val controller = AgentAvatarController()
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                androidx.compose.foundation.layout.Column {
                    AvatarInspector(AgentIdentity("pi", 36, "Leaf"), "idle", controller)
                }
            }
        }
        val preview = compose.onNodeWithTag("avatar_inspector")
        val actions = preview.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        compose.runOnIdle {
            val before = controller.wakeTick
            assertTrue(actions.single { it.label == tr(R.string.avatar_signature) }.action())
            assertTrue(controller.wakeTick > before)
            actions.single { it.label == tr(R.string.avatar_zoom_in) }.action()
        }
        compose.onNodeWithContentDescription(tr(R.string.avatar_camera_reset, 125)).assertExists()
        preview.performTouchInput {
            swipe(center, center + Offset(width * 0.2f, height * 0.1f), durationMillis = 180)
        }
        preview.performTouchInput { doubleClick(center) }
        compose.onNodeWithContentDescription(tr(R.string.avatar_camera_reset, 125)).assertDoesNotExist()
    }
}
