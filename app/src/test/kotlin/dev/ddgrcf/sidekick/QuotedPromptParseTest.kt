package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.ChatItem
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.ParsedQuotedPrompt
import dev.ddgrcf.sidekick.ui.findQuotedSourceIndex
import dev.ddgrcf.sidekick.ui.parseQuotedUserPrompt
import dev.ddgrcf.sidekick.ui.splitUploadedPrompt
import dev.ddgrcf.sidekick.ui.summarizeExcerpt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class QuotedPromptParseTest {
    @Test
    fun uploadBlockKeepsProseAndIgnoresInlineExamples() {
        val first = "@.docklet/attachments/0123456789abcdef01234567_截图 1.jpg"
        val second = "@.docklet/attachments/0123456789ab_report_final.pdf"
        val parsed = splitUploadedPrompt("看看\n\n$first\n$second")
        assertEquals("看看", parsed.body)
        assertEquals(listOf(first.drop(1), second.drop(1)), parsed.paths)
        assertEquals("", splitUploadedPrompt(first).body)
        for (text in listOf(first.replace(".docklet", ".sidekick"), "例子 $first", "$first\n正文", "$first/../x", "```\n$first\n```")) {
            assertEquals(text, splitUploadedPrompt(text).body)
        }
    }

    @Test
    fun splitsQuoteFromBody() {
        val parsed = parseQuotedUserPrompt("> [你]: 之前那条消息\n\n看看这个")
        assertEquals("你", parsed?.author)
        assertEquals("之前那条消息", parsed?.excerpt)
        assertEquals("看看这个", parsed?.body)
    }

    @Test
    fun quoteOnlyLeavesEmptyBody() {
        val parsed = parseQuotedUserPrompt("> [Agent]: Agent 提问的片段")
        assertEquals("Agent", parsed?.author)
        assertEquals("Agent 提问的片段", parsed?.excerpt)
        assertEquals("", parsed?.body)
    }

    @Test
    fun multilineBodyIsPreserved() {
        val parsed = parseQuotedUserPrompt("> [你]: 引用\n\n第一行\n第二行")
        assertEquals("第一行\n第二行", parsed?.body)
    }

    @Test
    fun handWrittenMarkdownQuoteIsNotMistakenForReply() {
        // No blank line after the quote line: this is the user typing a blockquote.
        assertNull(parseQuotedUserPrompt("> [你]: 引用\n紧跟着的正文"))
        assertNull(parseQuotedUserPrompt("> 普通引用\n\n正文"))
    }

    @Test
    fun plainPromptIsUntouched() {
        assertNull(parseQuotedUserPrompt("帮我看看这个问题"))
    }

    @Test
    fun summarizeExcerptStripsMarkdownSyntax() {
        val raw = """
            ## 修复方案
            - 修改 **ChatComposer.kt** 中的 `QuotedMessageBanner`
            - 参考 [设计文档](https://example.com/spec) 和 *斜体说明*
            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        assertEquals(
            "修复方案 修改 ChatComposer.kt 中的 QuotedMessageBanner 参考 设计文档 和 斜体说明 [代码块]",
            summarizeExcerpt(raw),
        )
    }

    @Test
    fun summarizeExcerptTruncatesLongText() {
        val long = "a".repeat(200)
        val out = summarizeExcerpt(long, maxChars = 20)
        assertEquals(20, out.length)
        assertEquals("a".repeat(19) + "…", out)
    }

    @Test
    fun findQuotedSourceIndexResolvesAssistantAndUserTurns() {
        val items = listOf(
            ChatItem.Turn(
                ChatTurn.User(
                    key = "u1",
                    seq = 1L,
                    textParts = listOf(UiPart.Text("先帮我检查 **SessionScreen.kt** 的状态")),
                    mediaParts = emptyList(),
                ),
            ),
            ChatItem.Turn(
                ChatTurn.Assistant(
                    key = "a1",
                    seq = 2L,
                    model = "gemini-4-neon",
                    thinkingBlocks = emptyList(),
                    activities = emptyList(),
                    textBlocks = listOf("## 结论\n已经修复 `quotedMessage` 跨会话串台问题，并补充了单测。"),
                    mediaParts = emptyList(),
                ),
            ),
            ChatItem.Turn(
                ChatTurn.User(
                    key = "u2",
                    seq = 3L,
                    textParts = listOf(UiPart.Text("> [gemini-4-neon]: 结论 已经修复 quotedMessage 跨会话串台…\n\n五可以做")),
                    mediaParts = emptyList(),
                ),
            ),
        )

        val assistantQuote = ParsedQuotedPrompt(
            author = "gemini-4-neon",
            excerpt = "结论 已经修复 quotedMessage 跨会话串台…",
            body = "五可以做",
        )
        assertEquals(1, findQuotedSourceIndex(items, currentItemIndex = 2, quote = assistantQuote))

        val userQuote = ParsedQuotedPrompt(
            author = "你",
            excerpt = "先帮我检查 SessionScreen.kt 的状态",
            body = "补充一下",
        )
        assertEquals(0, findQuotedSourceIndex(items, currentItemIndex = 2, quote = userQuote))

        val missingQuote = ParsedQuotedPrompt(
            author = "gemini-4-neon",
            excerpt = "不存在的历史消息内容",
            body = "看看",
        )
        assertNull(findQuotedSourceIndex(items, currentItemIndex = 2, quote = missingQuote))
    }
}
