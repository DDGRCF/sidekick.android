package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.rigMention
import dev.ddgrcf.sidekick.motion.BotMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RigMentionTest {
    private val tools = listOf("pi", "codex")
    @Test fun candidatesFollowCursorAndDoNotMatchEmails() {
        assertEquals(tools, rigMention("请＠继续", 2, tools)?.tools)
        assertEquals(listOf("codex"), rigMention("请@Co 确认", 4, tools)?.tools)
        assertNull(rigMention("me@pi", 5, tools))
        assertNull(rigMention("@pi ", 4, tools))
        assertNull(rigMention("test", 3, tools))
    }

    @Test fun portraitsFollowTheActualRunState() {
        assertEquals(0, BotMotion.sample("idle", 0).pose)
        assertEquals(1, BotMotion.sample("idle", 3060).pose)
        assertEquals(2, BotMotion.sample("thinking", 1250).pose)
        assertEquals(2, BotMotion.sample("working", 0).pose)
        assertEquals(0, BotMotion.sample("approval", 0).pose)
        assertEquals(1, BotMotion.sample("done", 0).pose)
        assertEquals(0, BotMotion.sample("independent", 0).pose)
    }
}
