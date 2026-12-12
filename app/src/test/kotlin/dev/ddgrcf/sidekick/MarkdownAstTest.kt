package dev.ddgrcf.sidekick.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression cover for the Markdown adapter.
 *
 * Every case here is a shape that the previous hand-written line parser rendered as literal
 * markup on the phone: `####`/`1)`/`+` branches, `___`/`~~~` rules, CRLF input, tables whose
 * separator row disagrees with the header, escapes inside cells, and half-streamed text.
 */
class MarkdownAstTest {

    private fun blocks(md: String) = parseMarkdownBlocks(md)

    private fun text(md: String) = blocks(md).joinToString("\n") { it.plainText() }

    @Test
    fun atxHeadingsCoverAllSixLevels() {
        for (level in 1..6) {
            val md = "${"#".repeat(level)} 标题$level"
            val block = blocks(md).single()
            assertTrue("level $level => $block", block is MdBlock.Heading)
            assertEquals(level, (block as MdBlock.Heading).level)
            assertEquals("标题$level", block.plainText())
        }
    }

    @Test
    fun plusBulletsRenderAsBullets() {
        val block = blocks("+ 第一项\n+ 第二项").single()
        assertTrue("$block", block is MdBlock.Bullets)
        val items = (block as MdBlock.Bullets).items
        assertEquals(2, items.size)
        assertEquals("•", items[0].marker)
        assertEquals("第一项", items[0].plainText())
    }

    @Test
    fun parenOrderedListKeepsLiteralMarker() {
        val block = blocks("1) 括号\n2) 编号").single()
        val items = (block as MdBlock.Bullets).items
        assertEquals("1)", items[0].marker)
        assertEquals("2)", items[1].marker)
        assertTrue(items[0].ordered)
    }

    @Test
    fun taskListExposesCheckboxes() {
        val block = blocks("- [ ] 待办\n- [x] 完成").single()
        val items = (block as MdBlock.Bullets).items
        assertEquals(false, items[0].checkbox)
        assertEquals(true, items[1].checkbox)
        assertEquals("待办", items[0].plainText())
    }

    @Test
    fun nestedListsCarryDepth() {
        val block = blocks("- 一级\n  - 二级\n    - 三级").single()
        val items = (block as MdBlock.Bullets).items
        assertEquals(listOf(0, 1, 2), items.map { it.depth })
        assertEquals(listOf("一级", "二级", "三级"), items.map { it.plainText() })
    }

    @Test
    fun allThematicBreakStylesBecomeDividers() {
        for (md in listOf("---", "***", "___", "- - -", "*****")) {
            val parsed = blocks("前文\n\n$md\n\n后文")
            assertTrue("$md => $parsed", parsed.any { it is MdBlock.Divider })
        }
    }

    @Test
    fun tildeFenceProducesCodeBlock() {
        val block = blocks("~~~go\nfunc main() {}\n~~~").single()
        assertTrue("$block", block is MdBlock.Code)
        assertEquals("go", (block as MdBlock.Code).lang)
        assertEquals("func main() {}", block.code)
    }

    @Test
    fun indentedCodeBlockProducesCode() {
        val block = blocks("    val x = 1\n    val y = 2").single()
        assertTrue("$block", block is MdBlock.Code)
        assertTrue((block as MdBlock.Code).code.contains("val y = 2"))
    }

    @Test
    fun fenceWithCodeOnLanguageLineKeepsTheCode() {
        val block = blocks("```kotlin val x = 1\n```").single()
        assertTrue("$block", block is MdBlock.Code)
        assertEquals("kotlin", (block as MdBlock.Code).lang)
        assertEquals("val x = 1", block.code)
    }

    @Test
    fun unclosedFenceStillRendersItsContent() {
        val block = blocks("```py\nprint(1)").single()
        assertTrue("$block", block is MdBlock.Code)
        assertEquals("py", (block as MdBlock.Code).lang)
        assertTrue((block as MdBlock.Code).code.contains("print(1)"))
    }

    @Test
    fun crlfInputKeepsStructure() {
        val md = "## 标题\r\n\r\n---\r\n\r\n| a | b |\r\n|---|---|\r\n| 1 | 2 |"
        val parsed = blocks(md)
        assertTrue("$parsed", parsed.any { it is MdBlock.Heading })
        assertTrue("$parsed", parsed.any { it is MdBlock.Divider })
        assertTrue("$parsed", parsed.any { it is MdBlock.Table })
    }

    @Test
    fun tableRendersCellsWithoutPipes() {
        val block = blocks("| a | b |\n|---|---|\n| 1 | 2 |").single()
        assertTrue("$block", block is MdBlock.Table)
        val table = block as MdBlock.Table
        assertEquals(2, table.header.size)
        assertEquals("a", table.header[0].joinToString("") { it.text })
        assertEquals("2", table.rows[0][1].joinToString("") { it.text })
    }

    @Test
    fun tableWithMismatchedSeparatorStillBecomesTable() {
        val block = blocks("| a | b | c |\n|---|---|\n| 1 | 2 | 3 |").single()
        assertTrue("$block", block is MdBlock.Table)
        val table = block as MdBlock.Table
        assertEquals(3, table.header.size)
        assertEquals(3, table.rows[0].size)
    }

    @Test
    fun escapedPipeInCellLosesItsBackslash() {
        val table = blocks("| x | y |\n|:--|--:|\n| \\| 竖线 | 2 |").first { it is MdBlock.Table } as MdBlock.Table
        val firstCell = table.rows[0][0].joinToString("") { it.text }
        assertEquals("| 竖线", firstCell)
    }

    @Test
    fun relativeLinkIsClickable() {
        val paragraph = blocks("[文档](./docs/a.md)").single() as MdBlock.Paragraph
        val span = paragraph.spans.first { it.text == "文档" }
        assertEquals("./docs/a.md", span.linkUrl)
    }

    @Test
    fun autolinkGetsUrl() {
        val paragraph = blocks("<https://example.com>").single() as MdBlock.Paragraph
        assertEquals("https://example.com", paragraph.spans.first().linkUrl)
    }

    @Test
    fun unclosedEmphasisDropsMarkers() {
        assertEquals("未闭合 加粗", text("未闭合 **加粗"))
    }

    @Test
    fun inlineStylesAreFlaggedNotLiteral() {
        val paragraph = blocks("**粗** *斜* ~~删~~ ==高亮== `code`").single() as MdBlock.Paragraph
        assertTrue(paragraph.spans.any { it.bold && it.text == "粗" })
        assertTrue(paragraph.spans.any { it.italic && it.text == "斜" })
        assertTrue(paragraph.spans.any { it.strike && it.text == "删" })
        assertTrue(paragraph.spans.any { it.highlight && it.text == "高亮" })
        assertTrue(paragraph.spans.any { it.code && it.text == "code" })
    }

    @Test
    fun nestedEmphasisKeepsBothFlags() {
        val paragraph = blocks("**粗*斜***").single() as MdBlock.Paragraph
        assertTrue(paragraph.spans.any { it.bold && it.italic && it.text.contains("斜") })
    }

    @Test
    fun blockQuoteKeepsInnerBlocks() {
        val quote = blocks("> 引用 **重点**\n> 第二行").single()
        assertTrue("$quote", quote is MdBlock.Quote)
        val inner = (quote as MdBlock.Quote).blocks
        assertTrue(inner.first() is MdBlock.Paragraph)
        assertTrue(inner.joinToString("") { it.plainText() }.contains("重点"))
    }

    @Test
    fun plainTextStaysUntouched() {
        val paragraph = blocks("就是一句普通的话").single() as MdBlock.Paragraph
        assertEquals("就是一句普通的话", paragraph.plainText())
    }

    @Test
    fun malformedInputNeverThrows() {
        val messy = listOf(
            "```unclosed\ncode",
            "| broken |",
            "**",
            "> ",
            "#",
            "[link](",
            "***bold",
            "~~~\n",
            "",
        )
        for (md in messy) {
            assertNotNull(parseMarkdownBlocks(md))
        }
    }

    @Test
    fun attachmentMarkerOnlyDisappearsWithMatchingCard() {
        val source = "![](file:///tmp/app-release.apk)"
        val targets = mapOf("app-release.apk" to "id")
        val ordinary = blocks("[点此下载](file:///tmp/app-release.apk)").withoutAttachmentMarkers(targets)
        val link = (ordinary.single() as MdBlock.Paragraph).spans.single()
        assertEquals("点此下载", link.text)
        assertEquals("file:///tmp/app-release.apk", link.linkUrl)
        assertEquals("app-release.apk", text(source))
        assertTrue(blocks(source).withoutAttachmentMarkers(targets).isEmpty())
        assertEquals(blocks(source), blocks(source).withoutAttachmentMarkers(mapOf("other.apk" to "id")))
        assertEquals("请安装", blocks("请安装$source").withoutAttachmentMarkers(targets).single().plainText())
        assertEquals("[示例]", text("![示例](https://example.org/demo.png)"))
        assertEquals(source, blocks("`$source`").withoutAttachmentMarkers(targets).single().plainText())
    }
}
