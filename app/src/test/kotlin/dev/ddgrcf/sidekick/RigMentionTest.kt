package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.ui.rigMention
import dev.ddgrcf.sidekick.ui.rigPose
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
        assertEquals(0, rigPose("idle", 0))
        assertEquals(1, rigPose("idle", 32))
        assertEquals(2, rigPose("thinking", 20))
        assertEquals(2, rigPose("working", 0))
        assertEquals(0, rigPose("approval", 0))
        assertEquals(1, rigPose("done", 0))
        assertEquals(0, rigPose("independent", 0))
    }
}
