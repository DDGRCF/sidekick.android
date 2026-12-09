package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.parseQuotedUserPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuotedPromptParseTest {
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
}
