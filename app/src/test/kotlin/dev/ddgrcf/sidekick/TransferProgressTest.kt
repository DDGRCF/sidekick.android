package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.fileDownloadMatchesTurn
import dev.ddgrcf.sidekick.ui.humanizeTransferError
import dev.ddgrcf.sidekick.ui.shouldConfirmTransferCancel
import dev.ddgrcf.sidekick.ui.transferProgressLabel
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferProgressTest {

    private fun download(
        active: Boolean = true,
        name: String = "report.pdf",
        relPath: String = "docs/report.pdf",
        error: String? = null,
    ) = FileDownloadUi(active = active, name = name, bytes = 5, total = 10, relPath = relPath, error = error)

    @Test
    fun `matches by relPath in the turn text`() {
        val text = "see file:///home/r/repo/docs/report.pdf for details"
        assertTrue(fileDownloadMatchesTurn(download(), text, emptyList()))
    }

    @Test
    fun `matches by media name when the path is not in the text`() {
        assertTrue(fileDownloadMatchesTurn(download(), "no path here", listOf("report.pdf")))
    }

    @Test
    fun `bare filename in text does not match when relPath is known`() {
        // The old name-contains rule rendered under any turn merely mentioning the name.
        assertFalse(fileDownloadMatchesTurn(download(), "the report.pdf is mentioned", emptyList()))
    }

    @Test
    fun `legacy fallback uses the name when no relPath was recorded`() {
        assertTrue(fileDownloadMatchesTurn(download(relPath = ""), "the report.pdf is mentioned", emptyList()))
        assertFalse(fileDownloadMatchesTurn(download(relPath = ""), "unrelated text", emptyList()))
    }

    @Test
    fun `inactive without error never matches and failed state does match`() {
        assertFalse(
            fileDownloadMatchesTurn(
                download(active = false),
                "see file:///home/r/repo/docs/report.pdf",
                emptyList(),
            ),
        )
        assertTrue(
            fileDownloadMatchesTurn(
                download(active = false, error = "connection reset"),
                "see file:///home/r/repo/docs/report.pdf",
                emptyList(),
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
    fun `label shows percent only when the total is known`() {
        val determinate = transferProgressLabel(bytes = 512, total = 1024)
        assertTrue(determinate.contains("/"))
        assertTrue(determinate.contains("%"))
        val indeterminate = transferProgressLabel(bytes = 512, total = 0)
        assertFalse(indeterminate.contains("%"))
        assertFalse(indeterminate.contains("/"))
    }
}
