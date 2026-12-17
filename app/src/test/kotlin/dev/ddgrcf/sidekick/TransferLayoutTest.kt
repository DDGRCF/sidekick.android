package dev.ddgrcf.sidekick

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.ui.TransferProgressRow
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class TransferLayoutTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun narrowScreenLargeFontKeepsProgressAndCancelVisible() {
        var cancelled = false
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                Box(Modifier.width(200.dp)) {
                    TransferProgressRow(
                        bytes = 512, total = 1024,
                        title = "很长的文件名".repeat(20),
                        onCancel = { cancelled = true },
                    )
                }
            }
        }
        composeRule.onNodeWithText("50%").assertIsDisplayed()
        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f)))
            .assertWidthIsAtLeast(140.dp)
        composeRule.onNodeWithContentDescription("取消下载").assertIsDisplayed().performClick()
        Assert.assertTrue(cancelled)
    }

    @Test
    fun unknownSizeDoesNotClaimAPercentage() {
        composeRule.setContent {
            Box(Modifier.width(200.dp)) {
                TransferProgressRow(bytes = 0, total = 0, onCancel = {})
            }
        }
        composeRule.onNodeWithText("下载中").assertIsDisplayed()
        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
            .assertWidthIsAtLeast(140.dp)
    }
}
