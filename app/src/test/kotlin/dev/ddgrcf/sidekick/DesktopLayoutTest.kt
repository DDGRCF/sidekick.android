package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class DesktopLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun boundsFollowKeyboardAndSmallWindows() {
        val layout = DesktopLayout()
        for (area in listOf(IntSize(1080, 1600), IntSize(1080, 520), IntSize(810, 120), IntSize.Zero)) {
            for (factor in listOf(.1f, 2f, 1f)) {
                layout.move(area, 3f, Offset(9000f, -12000f), factor)
                val window = layout.window(area, 3f)
                assertTrue(window.left >= 0 && window.top >= 0)
                assertTrue(window.right <= area.width && window.bottom <= area.height)
                assertTrue(layout.splitHeight(area.height, 3f) <= area.height * .72f + 1)
            }
        }
    }

    @Test fun waitingShowsOnlyCloseAndLiveControlsReturnOnTap() {
        val layout = DesktopLayout()
        var live by mutableStateOf(false)
        compose.setContent {
            DesktopHost(layout, preview = {
                DesktopPane(it, live, {}) { toggle ->
                    Box(Modifier.fillMaxSize().testTag("frame").clickable(onClick = toggle))
                }
            }) { canvas -> Box(Modifier.fillMaxSize().then(canvas)) }
        }
        val close = compose.onNodeWithContentDescription("结束预览")
        val full = compose.onNodeWithContentDescription("全屏预览")
        compose.mainClock.advanceTimeBy(4000)
        close.assertIsDisplayed().assertWidthIsEqualTo(48.dp)
        full.assertDoesNotExist()
        compose.onNodeWithContentDescription("悬浮小窗").assertDoesNotExist()
        compose.runOnIdle { live = true }
        full.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(4000)
        close.assertDoesNotExist()
        compose.onNodeWithTag("frame").performClick()
        full.assertIsDisplayed()
        compose.runOnIdle { live = false }
        full.assertDoesNotExist()
        close.assertIsDisplayed()
    }

    @Test fun switchingKeepsOneVideoAndChatDraft() {
        val layout = DesktopLayout()
        var created = 0
        var released = 0
        var open by mutableStateOf(true)
        compose.setContent {
            DesktopHost(if (open) layout else null, preview = {
                DesktopPane(it, true, { open = false }) {
                    DisposableEffect(Unit) {
                        created++
                        onDispose { released++ }
                    }
                    Box(Modifier.fillMaxSize().testTag("video"))
                }
            }) { canvas ->
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().then(canvas)) { Text("聊天记录") }
                    var draft by remember { mutableStateOf("") }
                    TextField(draft, { draft = it }, Modifier.testTag("draft"))
                }
            }
        }
        fun tap(label: String) = compose.onNodeWithContentDescription(label).performClick()
        compose.onNodeWithTag("draft").performTextInput("草稿")
        val video = compose.onNodeWithTag("video")
        video.assertIsDisplayed()
        val initial = video.fetchSemanticsNode().boundsInRoot.height
        compose.onNodeWithContentDescription("调整分屏高度").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress,
        ) { it(.65f) }
        assertTrue(video.fetchSemanticsNode().boundsInRoot.height > initial)
        tap("悬浮小窗")
        compose.onNodeWithTag("draft").performTextInput("保留")
        tap("全屏预览")
        compose.runOnIdle { layout.exitFull() }
        compose.runOnIdle { assertEquals(DesktopMode.Floating, layout.mode) }
        tap("上下分屏")
        compose.onNodeWithTag("draft").assertTextContains("草稿保留")
        compose.runOnIdle { assertEquals(1, created); assertEquals(0, released) }
        tap("结束预览")
        compose.onNodeWithTag("video").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, released) }
    }
}
