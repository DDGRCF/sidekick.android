package dev.ddgrcf.sidekick.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import dev.ddgrcf.sidekick.R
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
        assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
        assertNotNull(n.contentView)
        assertNotNull(n.bigContentView)
        assertNull(n.shortCriticalText)
        assertTrue(single.build(allowed = true).hasPromotableCharacteristics())
    }

    @Test fun ordinaryTimerHasASeparateColumnEvenWithLongNames() {
        val context = RuntimeEnvironment.getApplication()
        val start = System.currentTimeMillis() - 9000
        val current = row.copy(title = "Codex · " + "sidekick.nvim".repeat(5), tool = "codex", sinceMs = start)
        val n = single.copy(sessions = listOf(current)).build(allowed = false)
        assertNotNull(n.getLargeIcon())
        for (views in listOf(n.contentView, n.bigContentView)) {
            val root = views.apply(context, FrameLayout(context))
            val width = (220 * context.resources.displayMetrics.density).toInt()
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            root.layout(0, 0, width, root.measuredHeight)
            val title = root.findViewById<TextView>(R.id.running_title)
            val clock = root.findViewById<Chronometer>(R.id.running_elapsed)
            assertFalse(title.text.startsWith("Codex"))
            assertTrue(title.width > 0 && clock.width > 0)
            assertTrue(title.right < clock.left)
            assertEquals(width, clock.right)
            assertTrue(kotlin.math.abs(title.top + title.bottom - clock.top - clock.bottom) <= 2)
            assertTrue(SystemClock.elapsedRealtime() - clock.base in 9000L..11000L)
        }
    }

    @Test fun projectAppearsOnceAndIsHiddenWhenPreviewIsDisabled() {
        val summary = single.copy(sessions = listOf(row.copy(title = "codex · sidekick.nvim", tool = "codex", cwd = "/src/sidekick.nvim")))
        val card = summary.liveCard(true, "电脑")
        assertEquals("sidekick.nvim", card.title)
        assertEquals("电脑", card.source)
        val hidden = summary.liveCard(false, "电脑")
        assertEquals("运行中", hidden.title)
        assertEquals("", hidden.source)
        assertNull(hidden.tool)
        assertNull(summary.copy(workingCount = 2).build(allowed = false).contentView)
    }

    @Test fun singleUsesNativeStateChipAndAgentIcon() {
        val n = single.build()
        assertNull(n.contentView)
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
        assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
        assertNotNull(n.contentView)
        assertNotNull(n.bigContentView)
        assertEquals(123L, n.`when`)
    }
}
