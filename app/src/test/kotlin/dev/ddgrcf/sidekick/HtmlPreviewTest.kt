package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.buildSandboxedHtmlDocument
import dev.ddgrcf.sidekick.ui.isPreviewableHtmlBlock
import dev.ddgrcf.sidekick.ui.isSvgBlock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import dev.ddgrcf.sidekick.ui.documentType
import dev.ddgrcf.sidekick.ui.offlineDocument
import org.junit.Assert.assertEquals

class HtmlPreviewTest {
    @Test
    fun gradientUsesBodyLayerWithoutOverridingAuthorStyles() {
        val css = "<style>body{background:linear-gradient(#123,#456);color:white}</style>"
        val doc = offlineDocument("<!doctype html><html><head>$css</head><body>ok</body></html>")
        assertTrue(doc.indexOf("connect-src") < doc.indexOf(":where(html)"))
        assertTrue(doc.indexOf(":where(html)") in 0 until doc.indexOf(css))
        assertFalse(offlineDocument("<body>plain</body>").contains(":where(html)"))
    }

    @Test
    fun documentDetectionAndOfflinePolicy() {
        assertEquals("md", documentType("README.MD"))
        assertEquals("svg", documentType("drawing", "image/svg+xml; charset=utf-8"))
        assertEquals("html", documentType("page.xhtml"))
        assertEquals(null, documentType("plain.kt"))
        val html = offlineDocument("<!DOCTYPE html><script>example()</script>")
        assertTrue(html.startsWith("<!DOCTYPE html>"))
        assertTrue(html.contains("connect-src 'none'"))
        assertTrue(html.indexOf("connect-src") < html.indexOf("<script>"))
    }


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
