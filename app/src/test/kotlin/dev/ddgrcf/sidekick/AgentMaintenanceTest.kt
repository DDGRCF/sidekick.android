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
class AgentMaintenanceTest {
    @get:Rule val composeRule = createComposeRule()
    @Test
    fun onlyExplicitConfirmationChoosesTheOfferedVersion() {
        var target = ""
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.AgentVersionButton(
                    dev.ddgrcf.sidekick.vm.AgentMaintenanceUi("1.0.0", "1.1.0", true),
                    {}, { target = it },
                )
            }
        }
        composeRule.onNodeWithText("当前版本  1.0.0").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Agent 版本与更新").performClick()
        composeRule.onNodeWithText("当前版本  1.0.0").assertIsDisplayed()
        Assert.assertEquals("", target)
        composeRule.onNodeWithText("更新至 1.1.0").performClick()
        Assert.assertEquals("1.1.0", target)
    }

    @Test
    fun cannotRestartWhileRunning() {
        composeRule.setContent {
            SidekickTheme(darkTheme = false) {
                dev.ddgrcf.sidekick.ui.AgentRestartDialog("Pi", "", true, {}, {})
            }
        }
        composeRule.onNodeWithText("重启").assertIsNotEnabled()
    }
}
