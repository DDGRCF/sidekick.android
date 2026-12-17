package dev.ddgrcf.sidekick

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class ToolDisclosureTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun runningCommandOnlyExpandsOnTap() {
        var disclosure by mutableStateOf(dev.ddgrcf.sidekick.ui.WorkLogDisclosure())
        var running by mutableStateOf(true)
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                val edit = dev.ddgrcf.sidekick.ui.TranslatedToolActivity(
                    "call", dev.ddgrcf.sidekick.data.ToolActivityKind.COMMAND, "执行命令", "Main.kt",
                    if (running) "执行中" else "完成", running, false, detailOutput = "edit result",
                )
                dev.ddgrcf.sidekick.ui.AssistantTimeline(
                    steps = listOf(dev.ddgrcf.sidekick.ui.TurnWorkStep.Activity(edit)),
                    liveDraft = null, lastEventMs = 0, disclosure = disclosure, onDisclosureChange = { disclosure = it },
                    onCopyText = { _, _ -> }, onLongPress = { _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("edit result").assertDoesNotExist()
        composeRule.onNodeWithTag("timeline_tool_row").performClick()
        composeRule.onNodeWithText("edit result").assertIsDisplayed()
        composeRule.runOnIdle { running = false }
        composeRule.onNodeWithText("执行命令").assertIsDisplayed()
        composeRule.onNodeWithText("edit result").assertIsDisplayed()
        composeRule.onNodeWithTag("timeline_tool_row").performClick()
        composeRule.runOnIdle { running = true }
        composeRule.onNodeWithText("edit result").assertDoesNotExist()
    }
}
