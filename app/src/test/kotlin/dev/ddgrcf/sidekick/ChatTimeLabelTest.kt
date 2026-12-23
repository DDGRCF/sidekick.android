package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.chatTimeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class ChatTimeLabelTest {
    @Test
    fun timeLabelsUseLocalDayAndThirtyMinuteGaps() {
        val zone = java.time.ZoneId.of("Asia/Hong_Kong")
        val day = java.time.LocalDate.of(2026, 12, 17)
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        fun label(previous: Long?, now: Long) = chatTimeLabel(previous, now, zone, day)
        assertEquals("00:00", label(null, start))
        assertEquals("00:00", label(start - 1, start))
        assertNull(label(start, start + 1_799_999))
        assertEquals("00:30", label(start, start + 1_800_000))
        assertEquals("昨天 23:59", label(null, start - 1))
        assertEquals("12月15日 00:00", label(null, start - 2 * 86_400_000L))
        assertEquals("2025年12月17日 00:00", label(null, start - 365 * 86_400_000L))
        assertNull(label(null, 0L))
        assertNull(label(start, start - 1))
    }
}
