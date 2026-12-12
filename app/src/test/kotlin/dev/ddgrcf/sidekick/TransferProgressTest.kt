package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.fileDownloadMatchesTurn
import dev.ddgrcf.sidekick.ui.transferProgressLabel
import dev.ddgrcf.sidekick.vm.FileDownloadUi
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
    fun `label shows percent only when the total is known`() {
        val determinate = transferProgressLabel(bytes = 512, total = 1024)
        assertTrue(determinate.contains("/"))
        assertTrue(determinate.contains("%"))
        val indeterminate = transferProgressLabel(bytes = 512, total = 0)
        assertFalse(indeterminate.contains("%"))
        assertFalse(indeterminate.contains("/"))
    }
}
