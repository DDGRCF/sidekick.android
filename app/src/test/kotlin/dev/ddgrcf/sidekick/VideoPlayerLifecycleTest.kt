package dev.ddgrcf.sidekick.ui

import android.view.View
import android.view.ViewGroup
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.ddgrcf.sidekick.data.UiPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowVideoView

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = android.app.Application::class)
class VideoPlayerLifecycleTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun video(view: View): VideoView? = when (view) {
        is VideoView -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { video(view.getChildAt(it)) }
        else -> null
    }

    private fun player(): VideoView = compose.runOnIdle {
        requireNotNull(video(requireNotNull(ShadowDialog.getLatestDialog().window).decorView))
    }

    @Test fun recomposeKeepsPlayerAndReleasesOnlyReplacedViews() {
        val path = mutableStateOf("/cache/one.mp4")
        val loading = mutableStateOf(true)
        val visible = mutableStateOf(true)
        Robolectric.buildActivity(ComponentActivity::class.java).setup().use { activity ->
            activity.get().setContent {
                if (visible.value) VideoPlayerDialog(
                    media = UiPart.Media("video", "video", "video/mp4", "one.mp4"),
                    resolvedPath = path.value,
                    isLoading = loading.value,
                    isDemo = false,
                    progress = null,
                    downloadError = null,
                    onRetryDownload = {},
                    onDismiss = { visible.value = false },
                )
            }
            val first = player()
            compose.runOnIdle { loading.value = false }
            assertSame(first, player())
            assertNotEquals(ShadowVideoView.STOP, shadowOf(first).currentVideoState)
            compose.runOnIdle { path.value = "/cache/two.mp4" }
            val second = player()
            assertNotSame(first, second)
            assertEquals(ShadowVideoView.STOP, shadowOf(first).currentVideoState)
            assertNotEquals(ShadowVideoView.STOP, shadowOf(second).currentVideoState)
            compose.mainClock.advanceTimeBy(VIDEO_PREPARE_TIMEOUT_MS + 100)
            compose.onNodeWithText("重试").performClick()
            val third = player()
            assertNotSame(second, third)
            assertEquals(ShadowVideoView.STOP, shadowOf(second).currentVideoState)
            compose.runOnIdle { visible.value = false }
            compose.waitForIdle()
            assertEquals(ShadowVideoView.STOP, shadowOf(third).currentVideoState)
        }
    }
}
