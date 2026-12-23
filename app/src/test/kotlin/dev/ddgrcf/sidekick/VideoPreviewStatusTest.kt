package dev.ddgrcf.sidekick.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class VideoPreviewStatusTest {
    @Test fun sourceBeatsPendingTransferUpdates() {
        val preparing = videoPreviewStatus(true, false, null, true, 80L to 100L, null, false)
        assertEquals(VideoPreviewStatus("正在准备播放…", busy = true), preparing)
        assertNull(videoPreviewStatus(true, true, null, true, null, "旧错误", false))
    }

    @Test fun transfersShowProgressThenVerification() {
        fun downloading(done: Long, total: Long) = videoPreviewStatus(
            false, false, null, true, done to total, null, false,
        )
        assertEquals("正在下载视频…", downloading(10, 0)?.label)
        assertEquals("正在下载视频 50%", downloading(20, 40)?.label)
        assertEquals("正在校验视频…", downloading(40, 40)?.label)
    }

    @Test fun failuresEndBusyStateAndAllowRetry() {
        val expected = VideoPreviewStatus("失败", retry = true)
        assertEquals(expected, videoPreviewStatus(true, false, "失败", false, null, null, false))
        assertEquals(expected, videoPreviewStatus(false, false, null, false, null, "失败", false))
        assertTrue(videoPreviewStatus(false, false, null, false, null, null, false)?.retry == true)
    }
}
