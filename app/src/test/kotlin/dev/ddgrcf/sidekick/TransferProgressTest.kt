package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.fileDownloadMatchesTurn
import dev.ddgrcf.sidekick.ui.humanizeTransferError
import dev.ddgrcf.sidekick.ui.shouldConfirmTransferCancel
import dev.ddgrcf.sidekick.ui.transferRatePerSec
import dev.ddgrcf.sidekick.ui.transferProgressLabel
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class TransferProgressTest {

    private fun download(
        active: Boolean = true,
        name: String = "report.pdf",
        relPath: String = "docs/report.pdf",
        error: String? = null,
    ) = FileDownloadUi(active = active, name = name, bytes = 5, total = 10, relPath = relPath, error = error)

    @Test
    fun `matches by relPath in the turn text`() {
        val text = "see file:///repo/docs/report.pdf for details"
        assertTrue(fileDownloadMatchesTurn(download(), text, emptyList(), "/repo"))
        assertTrue(fileDownloadMatchesTurn(download(), "[下载](./docs/report.pdf)", emptyList(), "/repo"))
        assertFalse(fileDownloadMatchesTurn(download(), "[在线](https://example.org/docs/report.pdf)", emptyList(), "/repo"))
    }

    @Test
    fun `matches by media path when the path is not in the text`() {
        assertTrue(fileDownloadMatchesTurn(download(), "no path here", listOf("/repo/docs/report.pdf"), "/repo"))
        assertFalse(fileDownloadMatchesTurn(download(), "no path here", listOf("/repo/other/report.pdf"), "/repo"))
    }

    @Test
    fun `requires the full link including the workspace and decodes spaces`() {
        assertFalse(fileDownloadMatchesTurn(download(), "file:///else/docs/report.pdf", emptyList(), "/repo"))
        assertFalse(fileDownloadMatchesTurn(download(), "file:///repo/docs/report.pdf.old", emptyList(), "/repo"))
        assertTrue(fileDownloadMatchesTurn(download(relPath = "a b"), "[link](file:///repo/a%20b)", emptyList(), "/repo"))
    }

    @Test
    fun `bare filename in text does not match when relPath is known`() {
        // The old name-contains rule rendered under any turn merely mentioning the name.
        assertFalse(fileDownloadMatchesTurn(download(), "the report.pdf is mentioned", emptyList(), "/repo"))
    }

    @Test
    fun `does not guess by name when no relPath was recorded`() {
        assertFalse(fileDownloadMatchesTurn(download(relPath = ""), "the report.pdf is mentioned", emptyList(), "/repo"))
        assertFalse(fileDownloadMatchesTurn(download(relPath = ""), "unrelated text", emptyList(), "/repo"))
    }

    @Test
    fun `inactive without error never matches and failed state does match`() {
        assertFalse(
            fileDownloadMatchesTurn(
                download(active = false),
                "see file:///repo/docs/report.pdf",
                emptyList(), "/repo",
            ),
        )
        assertTrue(
            fileDownloadMatchesTurn(
                download(active = false, error = "connection reset"),
                "see file:///repo/docs/report.pdf",
                emptyList(), "/repo",
            ),
        )
    }

    @Test
    fun `error messages are translated to plain wording`() {
        assertEquals("连接中断", humanizeTransferError("java.io.EOFException: unexpected end of stream"))
        assertEquals("连接超时，请重试", humanizeTransferError("context deadline exceeded"))
        assertEquals("无法连接电脑端，请检查网络", humanizeTransferError("Unable to resolve host \"relay\""))
        assertEquals("文件不存在或已被删除", humanizeTransferError("HTTP 404 Not Found"))
        assertEquals("文件过大，请在电脑上下载", humanizeTransferError("file too large: 51 MiB limit 48 MiB"))
        assertEquals("网络或服务端错误，请重试", humanizeTransferError("some very long underlying transport failure that nobody can read at a glance in the UI"))
        assertEquals("下载失败，请重试", humanizeTransferError("  "))
    }

    @Test
    fun `already human messages pass through unchanged`() {
        assertEquals("服务端只返回了 3 / 10 字节，请重启后重试", humanizeTransferError("服务端只返回了 3 / 10 字节，请重启后重试"))
        assertEquals("连接已断开，正在重连", humanizeTransferError("连接已断开，正在重连"))
    }

    @Test
    fun `cancel confirmation gates on size and progress`() {
        val mib = 1024L * 1024
        assertFalse(shouldConfirmTransferCancel(bytes = 3 * mib, total = 4 * mib))
        assertTrue(shouldConfirmTransferCancel(bytes = 6 * mib, total = 10 * mib))
        assertTrue(shouldConfirmTransferCancel(bytes = 11 * mib, total = 100 * mib))
        assertTrue(shouldConfirmTransferCancel(bytes = 11 * mib, total = 0))
        assertFalse(shouldConfirmTransferCancel(bytes = 1 * mib, total = 0))
    }

    @Test
    fun `rate is computed over the trailing two second window`() {
        assertEquals(0L, transferRatePerSec(emptyList(), nowMs = 10_000))
        assertEquals(0L, transferRatePerSec(listOf(10_000L to 500L), nowMs = 10_000))
        // 1000 bytes in 1s inside the window; the older sample is pruned.
        val samples = listOf(0L to 0L, 8_500L to 1_000L, 9_500L to 2_000L)
        assertEquals(1_000L, transferRatePerSec(samples, nowMs = 9_500))
        assertEquals(0L, transferRatePerSec(listOf(9_000L to 100L, 9_500L to 100L), nowMs = 9_500))
        // Sub-second windows are too jumpy to quote a rate from.
        assertEquals(0L, transferRatePerSec(listOf(9_200L to 100L, 9_500L to 900L), nowMs = 9_500))
    }

    @Test
    fun `label appends speed and eta when known`() {
        val withEta = transferProgressLabel(bytes = 512, total = 1024, speedPerSec = 256)
        assertTrue(withEta.contains("/s"))
        assertTrue(withEta.contains("约 2秒"))
        val minutes = transferProgressLabel(bytes = 0, total = 120_000_000, speedPerSec = 1_000_000)
        assertTrue(minutes.contains("约 2分"))
        val unknown = transferProgressLabel(bytes = 512, total = 0, speedPerSec = 256)
        assertTrue(unknown.contains("/s"))
        assertFalse(unknown.contains("%"))
    }

    @Test
    fun `label shows percent only when the total is known`() {
        val determinate = transferProgressLabel(bytes = 512, total = 1024)
        assertTrue(determinate.contains("/"))
        assertTrue(determinate.contains("%"))
        val indeterminate = transferProgressLabel(bytes = 512, total = 0)
        assertFalse(indeterminate.contains("%"))
        assertFalse(indeterminate.contains("/"))
    }
}
