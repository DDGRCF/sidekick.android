package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.buildSandboxedHtmlDocument
import dev.ddgrcf.sidekick.ui.isPreviewableHtmlBlock
import dev.ddgrcf.sidekick.ui.isSvgBlock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlPreviewTest {

    @Test
    fun detectsHtmlAndSvgBlocksWithoutFalsePositives() {
        assertTrue(isPreviewableHtmlBlock("html", "<div>Hello</div>"))
        assertTrue(isPreviewableHtmlBlock("HTML", "<p>Hi</p>"))
        assertTrue(isPreviewableHtmlBlock("svg", "<svg><circle r='10'/></svg>"))
        assertTrue(isPreviewableHtmlBlock("", "<!DOCTYPE html><html><body>Hi</body></html>"))
        assertTrue(isPreviewableHtmlBlock("xml", "<svg viewBox='0 0 10 10'></svg>"))

        assertFalse(isPreviewableHtmlBlock("kotlin", "fun main() = println(\"hi\")"))
        assertFalse(isPreviewableHtmlBlock("xml", "<LinearLayout></LinearLayout>"))
        assertFalse(isPreviewableHtmlBlock("html", "   "))
    }

    @Test
    fun wrapsSnippetsAndInjectsViewportForFullHtmlDocs() {
        val snippet = buildSandboxedHtmlDocument("<h1>Card</h1>", isSvg = false, isDark = true)
        assertTrue(snippet.contains("<!DOCTYPE html>"))
        assertTrue(snippet.contains("viewport"))
        assertTrue(snippet.contains("#0D1117"))
        assertTrue(snippet.contains("<h1>Card</h1>"))

        val fullDoc = buildSandboxedHtmlDocument(
            "<!DOCTYPE html><html><head><title>T</title></head><body>OK</body></html>",
            isSvg = false,
            isDark = false,
        )
        assertTrue(fullDoc.contains("name=\"viewport\""))
        assertTrue(fullDoc.contains("<title>T</title>"))

        assertTrue(isSvgBlock("svg", "<svg></svg>"))
        assertTrue(isSvgBlock("", "  <svg viewBox='0 0 24 24'></svg>"))
    }
}
