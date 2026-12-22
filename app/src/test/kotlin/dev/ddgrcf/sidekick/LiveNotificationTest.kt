package dev.ddgrcf.sidekick.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import dev.ddgrcf.sidekick.data.SessionActivityState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class LiveNotificationTest {
    private val row = LiveSessionHeadline("b:s", "b", "s", "pi", "/repo", "优化投屏", "运行测试", SessionActivityState.WORKING, 123)
    private val single = LiveWorkSummary(workingCount = 1, sessions = listOf(row))

    private fun LiveWorkSummary.build(preview: Boolean = true, allowed: Boolean = true): Notification {
        val context = RuntimeEnvironment.getApplication()
        val target = PendingIntent.getActivity(context, 0, Intent("open"), PendingIntent.FLAG_IMMUTABLE)
        return liveCard(preview, "电脑").notification(context, target, allowed)
    }

    @Test fun idleAfterLiveReturnsToSystemTitleAndBackground() {
        val context = RuntimeEnvironment.getApplication()
        val target = PendingIntent.getActivity(context, 0, Intent("open"), PendingIntent.FLAG_IMMUTABLE)
        val n = connectionNotification(context, target, "已连接", "2 个在线会话空闲")
        assertEquals(Notification.COLOR_DEFAULT, n.color)
        assertEquals(false, n.extras.get(Notification.EXTRA_COLORIZED))
        assertEquals("已连接", n.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertNull(n.shortCriticalText)
        assertFalse(n.extras.getBoolean("android.requestPromotedOngoing"))
    }

    @Test fun deniedPromotionKeepsOrdinaryCardAndTimer() {
        val n = single.build(allowed = false)
        assertEquals(Notification.COLOR_DEFAULT, n.color)
        assertFalse(n.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertFalse(n.extras.getBoolean("android.requestPromotedOngoing"))
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertNull(n.shortCriticalText)
        assertTrue(single.build(allowed = true).hasPromotableCharacteristics())
    }

    @Test fun singleUsesNativeStateChipAndAgentIcon() {
        val n = single.build()
        assertEquals("运行中", n.shortCriticalText)
        assertTrue(n.extras.getBoolean("android.requestPromotedOngoing"))
        assertTrue(n.hasPromotableCharacteristics())
        assertNotNull(n.getLargeIcon())
        assertNotNull(n.contentIntent)
        assertEquals("优化投屏", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("运行测试", n.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test fun multiCountsOnlyPriorityStateAndKeepsDetailsPrivate() {
        val approval = row.copy(state = SessionActivityState.APPROVAL, title = "数据库迁移")
        val summary = LiveWorkSummary(approvalCount = 2, workingCount = 7, sessions = listOf(approval, row))
        val n = summary.build()
        assertTrue(n.hasPromotableCharacteristics())
        assertEquals("2 待审批", n.shortCriticalText)
        assertEquals("9 个任务", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("待审批 · 数据库迁移 · Pi\n运行中 · 优化投屏 · Pi", n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        val hidden = summary.build(false)
        assertEquals("2 待审批 · 7 运行中", hidden.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertNull(hidden.extras.getString(Notification.EXTRA_SUB_TEXT))
        assertNull(hidden.getLargeIcon())
        assertNull(single.build(false).getLargeIcon())
    }

    @Test fun onlyPendingOrRunningTasksRequestPromotion() {
        val input = row.copy(state = SessionActivityState.INPUT)
        assertEquals("待回答", LiveWorkSummary(inputCount = 1, sessions = listOf(input)).build().shortCriticalText)
        assertEquals("99+运行中", single.copy(workingCount = 120, sessions = listOf(row, row)).build().shortCriticalText)
        val error = LiveWorkSummary(errorCount = 1, sessions = listOf(row.copy(state = SessionActivityState.ERROR))).build()
        assertFalse(error.extras.getBoolean("android.requestPromotedOngoing"))
        assertNull(error.shortCriticalText)
    }

    @Test @Config(sdk = [37]) fun modernSystemUsesStandardBackground() {
        val n = single.build()
        assertTrue(n.hasPromotableCharacteristics())
        assertTrue(n.isRequestPromotedOngoing)
        assertFalse(n.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertEquals("运行中", n.shortCriticalText)
    }

    @Test @Config(sdk = [30]) fun olderSystemsKeepNativeTimer() {
        val n = single.build()
        assertFalse(n.extras.getBoolean("android.requestPromotedOngoing"))
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertEquals(123L, n.`when`)
    }
}
