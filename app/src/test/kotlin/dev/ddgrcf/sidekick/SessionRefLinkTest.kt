package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.core.store.SessionEntity
import dev.ddgrcf.sidekick.ui.linkifySessionRefs
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionRefLinkTest {
    private fun session(sid: String, title: String?, convId: String? = null) = SessionEntity(
        bridgeId = "b1",
        sid = sid,
        tool = "claude",
        cwd = "/repo",
        title = title,
        convId = convId,
        live = true,
        lastActivityMs = 0L,
        updatedMs = 0L,
    )

    @Test
    fun `a citation of a unique title becomes a link to that session`() {
        val out = linkifySessionRefs(
            md = "- [修复登录跳转] 等待审批",
            sessions = listOf(session("sess-0001", "修复登录跳转"), session("sess-0002", "重构同步")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("- [修复登录跳转](sidekick://session/sess-0001) 等待审批", out)
    }

    @Test
    fun `a smart title wins over the raw session title`() {
        val out = linkifySessionRefs(
            md = "见 [登录修复]",
            sessions = listOf(session("sess-0001", "sidekick", convId = "c1")),
            aiTitlesByKey = mapOf("c1" to "登录修复"),
        )
        assertEquals("见 [登录修复](sidekick://session/sess-0001)", out)
    }

    @Test
    fun `a copied sid becomes a link to its title`() {
        val out = linkifySessionRefs(
            md = "见 s-1234567 的进度",
            sessions = listOf(session("s-1234567", "修复登录跳转")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("见 [修复登录跳转](sidekick://session/s-1234567) 的进度", out)
    }

    @Test
    fun `an inserted link is not rewritten again`() {
        val out = linkifySessionRefs(
            md = "[s-1234567] 在等审批",
            sessions = listOf(session("s-1234567", "修复登录跳转")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("[修复登录跳转](sidekick://session/s-1234567) 在等审批", out)
    }

    @Test
    fun `a bare title the model wrote without brackets becomes a link`() {
        val out = linkifySessionRefs(
            md = "会话链接问题 pi 状态工作中 目录sidekick.nvim",
            sessions = listOf(session("sess-0001", "会话链接问题"), session("sess-0002", "重构同步")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals(
            "[会话链接问题](sidekick://session/sess-0001) pi 状态工作中 目录sidekick.nvim",
            out,
        )
    }

    @Test
    fun `a title inside a link is not linked twice`() {
        val out = linkifySessionRefs(
            md = "[会话链接问题] 等待审批",
            sessions = listOf(session("sess-0001", "会话链接问题")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("[会话链接问题](sidekick://session/sess-0001) 等待审批", out)
    }

    @Test
    fun `an ambiguous title becomes a label-only link the tap can resolve`() {
        val out = linkifySessionRefs(
            md = "见 [sidekick]",
            sessions = listOf(session("sess-0001", "sidekick"), session("sess-0002", "sidekick")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("见 [sidekick](sidekick://session/?label=sidekick)", out)
    }

    @Test
    fun `a full-width bracket citation becomes a link`() {
        val out = linkifySessionRefs(
            md = "见【修复登录跳转】",
            sessions = listOf(session("sess-0001", "修复登录跳转")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("见[修复登录跳转](sidekick://session/sess-0001)", out)
    }

    @Test
    fun `a bracketed row number links to that row of the briefing order`() {
        val out = linkifySessionRefs(
            md = "[2] 在等审批",
            sessions = listOf(session("sess-0001", "修复登录跳转"), session("sess-0002", "重构同步")),
            aiTitlesByKey = emptyMap(),
            // The briefing's own order, which is what the model's "[n]" refers to.
            ordered = listOf(session("sess-0002", "重构同步"), session("sess-0001", "修复登录跳转")),
        )
        assertEquals("[修复登录跳转](sidekick://session/sess-0001) 在等审批", out)
    }

    @Test
    fun `a bracketed short sid becomes a link`() {
        val out = linkifySessionRefs(
            md = "见 [s1]",
            sessions = listOf(session("s1", "修复登录跳转")),
            aiTitlesByKey = emptyMap(),
        )
        assertEquals("见 [修复登录跳转](sidekick://session/s1)", out)
    }

    @Test
    fun `an unknown citation and a bare short sid stay plain text`() {
        val md = "见 [未命名] 以及 s1"
        val out = linkifySessionRefs(md, listOf(session("s1", "修复登录跳转")), emptyMap())
        assertEquals(md, out)
    }
}
