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

    @Test fun retryKeepsTheRequestedAccessUnlessViewOnlyIsExplicit() {
        val attempts = mutableListOf<Boolean>()
        var control by mutableStateOf(true)
        compose.setContent { DesktopRetryActions(control) { attempts += it } }
        compose.onNodeWithText("重新连接").performClick()
        compose.onNodeWithText("仅查看").performClick()
        compose.runOnIdle { control = false }
        compose.onNodeWithText("仅查看").assertDoesNotExist()
        compose.onNodeWithText("重新连接").performClick()
        compose.runOnIdle { assertEquals(listOf(true, false, false), attempts) }
    }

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

    @Test fun splitFitsVideoAndRespectsManualOverride() {
        val layout = DesktopLayout()
        layout.canvas = androidx.compose.ui.unit.IntRect(0, 0, 1280, 2000)
        assertEquals(744, layout.splitHeight(2000, 1f))
        layout.aspect = 9f / 16
        assertEquals(1200, layout.splitHeight(2000, 1f))
        layout.resize(.5f)
        assertEquals(1000, layout.splitHeight(2000, 1f))
        layout.aspect = 32f / 9
        assertEquals(1000, layout.splitHeight(2000, 1f))
    }

    @Test fun dividerSnapsFromEitherSideAndSmallDeltasCanEscape() {
        val layout = DesktopLayout()
        layout.canvas = androidx.compose.ui.unit.IntRect(0, 0, 1280, 2000)
        layout.resize(.5f)
        layout.startDrag(1f)
        layout.dragBy(-245f, 1f)
        assertEquals(744, layout.splitHeight(2000, 1f))
        repeat(15) { layout.dragBy(1f, 1f) }
        assertEquals(744, layout.splitHeight(2000, 1f))
        layout.dragBy(1f, 1f)
        assertEquals(771, layout.splitHeight(2000, 1f))
        layout.resize(.3f)
        layout.startDrag(1f)
        layout.dragBy(135f, 1f)
        assertEquals(744, layout.splitHeight(2000, 1f))
        layout.aspect = 2f
        assertEquals(664, layout.splitHeight(2000, 1f))
        layout.aspect = 9f / 16
        layout.startDrag(2f)
        layout.dragBy(4000f, 2f)
        assertEquals(1440, layout.splitHeight(2000, 2f))
    }

    @Test fun trackpadSeparatesClicksScrollAndCancelledDrag() {
        val events = mutableListOf<String>()
        fun pad() = Trackpad(2.5f, 8f, 500) { events += it }
        pad().finish(20)
        pad().finish(600)
        pad().finish(null)
        pad().apply { pan(Offset(10f, 3f), 1, 100); finish(120) }
        pad().apply { pan(Offset(0f, -120f), 2, 50); finish(120) }
        pad().apply { pan(Offset(0f, 20f), 1, 600); finish(null) }
        assertEquals(listOf("l", "r", "m 10 3", "s 2", "d", "m 0 20", "u"), events)
    }

    @Test fun sourcesStayInOneMenuAndSwitchWithoutRecreatingVideo() {
        val layout = DesktopLayout()
        var selected: PreviewAction? = null
        var created = 0
        compose.setContent {
            DesktopHost(layout, preview = {
                DesktopPane(it, true, {}, PreviewSources(2, 1, true), { action -> selected = action }) {
                    DisposableEffect(Unit) { created++; onDispose {} }
                }
            }) { canvas -> Box(Modifier.fillMaxSize().then(canvas)) }
        }
        compose.onNodeWithContentDescription("开启鼠标控制").performClick()
        compose.runOnIdle { assertEquals(PreviewAction.TogglePointer, selected) }
        compose.onNodeWithContentDescription("共享来源").performClick()
        compose.onNodeWithText("忘记授权并结束").assertIsDisplayed()
        compose.onNodeWithText("显示性能数据").assertIsDisplayed()
        compose.onNodeWithText("屏幕 2").performClick()
        compose.runOnIdle {
            assertEquals(PreviewAction.Switch(2), selected)
            assertEquals(1, created)
        }
    }

    @Test fun remoteInputOverlaysVideoWithoutResizingIt() {
        val layout = DesktopLayout()
        var inset by mutableStateOf(0.dp)
        compose.setContent {
            DesktopHost(layout, preview = {
                DesktopPane(it, true, {}, PreviewSources(1, inputs = 3),
                    inputBar = { Box(Modifier.fillMaxWidth().height(44.dp).testTag("shortcuts")) }) {
                    Box(Modifier.fillMaxSize().testTag("picture"))
                }
            }) { canvas ->
                Box(Modifier.fillMaxSize().padding(bottom = inset).then(canvas))
            }
        }
        fun bounds() = compose.onNodeWithTag("picture").fetchSemanticsNode().boundsInRoot
        for (mode in DesktopMode.entries) {
            compose.runOnIdle { layout.select(mode) }
            val before = bounds()
            compose.runOnIdle { layout.keyboard = true }
            compose.onNodeWithTag("shortcuts").assertIsDisplayed()
            compose.runOnIdle { inset = 180.dp }
            assertEquals(mode.name, before, bounds())
            compose.runOnIdle { inset = 0.dp }
            compose.runOnIdle { layout.keyboard = false }
            assertEquals(mode.name, before, bounds())
        }
    }

    @Test fun remoteKeyboardKeepsVideoModeAndChatDraftWithoutCallingSourceActions() {
        val layout = DesktopLayout()
        layout.select(DesktopMode.Floating)
        var created = 0
        compose.setContent {
            DesktopHost(layout, preview = {
                DesktopPane(it, true, {}, PreviewSources(1, inputs = 3), { error("unexpected reconnect") },
                    inputBar = { Text("远程快捷键") }) {
                    DisposableEffect(Unit) { created++; onDispose {} }
                }
            }) { canvas ->
                var draft by remember { mutableStateOf("未发送") }
                Box(Modifier.fillMaxSize().then(canvas)) {
                    TextField(draft, { draft = it }, Modifier.testTag("chatDraft"))
                }
            }
        }
        compose.onNodeWithContentDescription("电脑键盘").performClick()
        compose.onNodeWithText("远程快捷键").assertIsDisplayed()
        compose.onNodeWithContentDescription("收起电脑键盘").performClick()
        compose.onNodeWithText("远程快捷键").assertDoesNotExist()
        compose.onNodeWithTag("chatDraft").assertTextContains("未发送")
        compose.runOnIdle {
            assertEquals(DesktopMode.Floating, layout.mode)
            assertEquals(1, created)
        }
    }

    @Test fun imeCompositionDoesNotSendIntermediatePinyinOrDuplicateCommits() {
        val sent = mutableListOf<String>()
        val editor = DesktopEditor(androidx.test.core.app.ApplicationProvider.getApplicationContext(), RemoteKeys { sent += it })
        val ime = editor.onCreateInputConnection(android.view.inputmethod.EditorInfo())
        ime.setComposingText("ni", 1)
        ime.setComposingText("nihao", 1)
        assertTrue(sent.isEmpty())
        ime.commitText("你好", 1)
        ime.finishComposingText()
        ime.deleteSurroundingText(1, 0)
        ime.performEditorAction(0)
        assertEquals(listOf("t 你好", "k 0 65288", "k 0 65293"), sent)
    }

    @Test fun modifiersApplyOnceUnlessLockedAndChunksPreserveUnicode() {
        val sent = mutableListOf<String>()
        val keys = RemoteKeys { sent += it }
        keys.modifier(1)
        keys.commit("c")
        keys.commit("a")
        keys.modifier(4, true)
        keys.tap(0xff51)
        keys.tap(0xff53)
        keys.modifier(4)
        assertEquals(listOf("k 1 99", "t a", "k 4 65361", "k 4 65363"), sent)
        sent.clear()
        val text = "👋".repeat(130)
        keys.commit(text)
        assertEquals(3, sent.size)
        assertEquals(text, sent.joinToString("") { it.removePrefix("t ") })
        assertTrue(sent.all { it.removePrefix("t ").toByteArray().size <= 256 })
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
        tap("切换竖屏")
        compose.onNodeWithContentDescription("切换横屏").assertIsDisplayed()
        compose.runOnIdle { layout.exitFull() }
        compose.onNodeWithContentDescription("切换横屏").assertDoesNotExist()
        compose.runOnIdle { assertEquals(DesktopMode.Floating, layout.mode) }
        tap("上下分屏")
        compose.onNodeWithTag("draft").assertTextContains("草稿保留")
        compose.runOnIdle { assertEquals(1, created); assertEquals(0, released) }
        tap("结束预览")
        compose.onNodeWithTag("video").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, released) }
    }
}
