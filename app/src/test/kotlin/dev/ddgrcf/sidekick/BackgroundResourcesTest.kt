package dev.ddgrcf.sidekick

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.ui.RenderCaches
import dev.ddgrcf.sidekick.ui.cancelTransferNotification
import dev.ddgrcf.sidekick.ui.notifyTransferProgress
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class BackgroundResourcesTest {
    @Test
    fun transferNotificationThrottlesAndRoutesToSession() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(NotificationManager::class.java)!!
        notifyTransferProgress(context, "test", "测试文件", 10, 100, 0, "bridge", "s1")
        notifyTransferProgress(context, "test", "测试文件", 90, 100, 0, "bridge", "s1")
        val notification = manager.activeNotifications.single().notification
        assertEquals(10, notification.extras.getInt(Notification.EXTRA_PROGRESS))
        val target = shadowOf(notification.contentIntent).savedIntent
        assertEquals("bridge", target.getStringExtra(MainActivity.EXTRA_NAV_BRIDGE_ID))
        assertEquals("s1", target.getStringExtra(MainActivity.EXTRA_NAV_SESSION_ID))
        cancelTransferNotification(context, "test")
        assertEquals(0, manager.activeNotifications.size)
    }

    @Test
    fun cacheShrinksWhenHiddenAndClearsUnderPressure() {
        var calls = 0
        fun read(key: String) = RenderCaches.getOrDecodeParts(key) { calls++; emptyList() }
        RenderCaches.trim(false)
        repeat(12) { read("$it" + "x".repeat(20000)) }
        read("0" + "x".repeat(20000))
        assertEquals(12, calls)
        RenderCaches.trim(true)
        read("1" + "x".repeat(20000))
        assertEquals(13, calls)
        RenderCaches.trim(false)
        read("1" + "x".repeat(20000))
        assertEquals(14, calls)
        RenderCaches.trim(false)
    }
}
