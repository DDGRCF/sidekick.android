package dev.ddgrcf.sidekick.ui

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class HistoryPresentationTest {
    @Test fun localCalendarDaysAcrossYearBoundary() {
        val today = LocalDate.of(2027, 1, 1)
        val zone = ZoneId.of("Asia/Hong_Kong")
        val now = today.atTime(0, 1).atZone(zone).toInstant().toEpochMilli()
        assertEquals("00:01", historyTime(now, today, zone))
        assertEquals("昨天", historyTime(now - 120000, today, zone))
        assertEquals("12-30", historyTime(now - 172800000, today, zone))
        assertEquals("", historyTime(0L, today, zone))
    }

    @Test fun previewKeepsReadableLabelsAndRemovesTruncatedAddresses() {
        mapOf(
            "下载 [文件](https://example.org/a(b)) 完成" to "下载 文件 完成",
            "已发布\n![安装包](file:///home/user/si…" to "已发布 安装包",
            "访问 https://example.org 后查看 /home/path/file.kt" to "访问 后查看",
            "a/b 1/2" to "a/b 1/2",
            "file:///private/test" to "",
        ).forEach { (raw, expected) -> assertEquals(expected, historyPreview(raw)) }
    }
}
