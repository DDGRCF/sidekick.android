package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.pickerQuotaText
import dev.ddgrcf.sidekick.ui.quotaLifetimeMs
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import dev.ddgrcf.sidekick.vm.SessionConfigUi
import dev.ddgrcf.sidekick.vm.withLatestQuota
import dev.ddgrcf.sidekick.vm.resolveQuota
import dev.ddgrcf.sidekick.vm.QuotaWindowUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class BindingWindowTest {
    @Test
    fun modelQuotaNeverInheritsThePickerOrAnotherSession() {
        val other = QuotaInfoUi(updatedUnixMs = 20, plan = "other")
        val current = QuotaInfoUi(updatedUnixMs = 10, plan = "current")
        for (tool in listOf("pi", "OMP")) {
            assertNull(SessionConfigUi().resolveQuota(tool, other, other).quota)
            assertEquals(current, SessionConfigUi(quota = current).resolveQuota(tool, null, other).quota)
        }
        assertEquals(other, SessionConfigUi().resolveQuota("codex", current, other).quota)
    }

    @Test
    fun quotaResetsUsePhoneCalendarAndDoNotPresentExpiredTimesAsUpcoming() {
        val now = java.time.Instant.parse("2026-12-19T15:30:00Z")
        val zone = java.time.ZoneId.of("Asia/Hong_Kong")
        fun label(after: Long) = dev.ddgrcf.sidekick.ui.formatQuotaResetTime(now.epochSecond + after, now, zone)
        assertEquals("今天 23:40 重置", label(600))
        assertEquals("明天 00:30 重置", label(3600))
        assertEquals("12-21 23:30 重置", label(172800))
        assertEquals("等待刷新", label(0))
        assertEquals("", label(-now.epochSecond))
    }

    @Test
    fun quotaPollCanFillMissingQuotaAndCannotRegressLivePush() {
        val cfg = SessionConfigUi(model = "demo", isRunning = true)
        val old = QuotaInfoUi(updatedUnixMs = 10)
        val fresh = QuotaInfoUi(updatedUnixMs = 20)
        assertEquals(cfg.copy(quota = fresh), cfg.withLatestQuota(old).withLatestQuota(fresh))
        assertEquals(cfg.copy(quota = fresh), cfg.withLatestQuota(fresh).withLatestQuota(old))
    }

    @Test
    fun pickerDistinguishesNoSubscriptionFromMissingData() {
        assertEquals("未订阅", QuotaInfoUi(plan = "none").planLabel)
        assertEquals("FREE", QuotaInfoUi(plan = "free").planLabel)
        assertEquals("未安装", pickerQuotaText(false, null))
        assertNull(pickerQuotaText(true, null))
        assertNull(pickerQuotaText(true, QuotaInfoUi()))
        assertEquals("", pickerQuotaText(true, QuotaInfoUi(plan = "none")))
        assertEquals("5h 剩 0%", pickerQuotaText(true, QuotaInfoUi(windows = listOf(w("5h", 100)))))
        val q = QuotaInfoUi(windows = listOf(w("5h", 20), w("7d", 88)), summary = "余量")
        assertEquals("7d 剩 12% · 5h 剩 80% · 余量", pickerQuotaText(true, q))
    }

    @Test
    fun subscriptionChangesReplaceOldPlansWithoutStaleReplays() {
        val none = QuotaInfoUi(plan = "none", updatedUnixMs = 1000)
        val paid = QuotaInfoUi(plan = "pro", updatedUnixMs = 62000, windows = listOf(w("7d", 50)))
        val first = SessionConfigUi().withLatestQuota(none)
        assertEquals("未订阅", first.quota?.planLabel)
        val second = first.withLatestQuota(paid).withLatestQuota(none)
        assertEquals("PRO", second.quota?.planLabel)
        assertEquals(50, second.quota?.bindingWindow?.remainingPercent)
        assertEquals(60000L, quotaLifetimeMs(paid.updatedUnixMs, 182000L))
        assertEquals(0L, quotaLifetimeMs(paid.updatedUnixMs, 242000L))
        val cancelled = second.withLatestQuota(none.copy(updatedUnixMs = 243000))
        assertEquals("未订阅", cancelled.quota?.planLabel)
        assertNull(cancelled.quota?.bindingWindow)
        assertEquals("PRO", cancelled.withLatestQuota(paid.copy(updatedUnixMs = 300000)).quota?.planLabel)
    }

    private fun w(label: String, used: Int) = QuotaWindowUi(label = label, usedPercent = used)

    @Test
    fun picksMostConsumedWindowNotTheFirst() {
        val q = QuotaInfoUi(windows = listOf(w("5h", 0), w("7d", 88)))
        assertEquals("7d", q.bindingWindow?.label)
    }

    @Test
    fun tiesKeepTheEarlierWindow() {
        val q = QuotaInfoUi(windows = listOf(w("5h", 70), w("7d", 70)))
        assertEquals("5h", q.bindingWindow?.label)
    }

    @Test
    fun exhaustedLongWindowLeads() {
        val q = QuotaInfoUi(windows = listOf(w("5h", 3), w("7d", 85), w("30d", 100)))
        assertEquals(100, q.bindingWindow?.usedPercent)
        assertEquals(0, q.bindingWindow?.remainingPercent)
    }

    @Test
    fun emptyWindowsHaveNoBindingWindow() {
        assertNull(QuotaInfoUi().bindingWindow)
    }
}
