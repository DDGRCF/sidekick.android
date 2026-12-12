package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import dev.ddgrcf.sidekick.vm.QuotaWindowUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BindingWindowTest {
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
