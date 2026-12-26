package dev.ddgrcf.sidekick.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupTargetsTest {
    private val members = listOf("codex", "claude", "pi")

    @Test fun broadcast() {
        assertEquals(emptyList<String>(), groupTargets("Pi 和 a@codex.dev", emptySet(), members))
    }

    @Test fun composeTargets() {
        assertEquals(listOf("codex", "pi"), groupTargets("@Pi、@Codex", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("＠Pi，讨论下\n@CODEX", setOf("pi"), members))
    }

    @Test fun unknownNeverBroadcasts() {
        assertNull(groupTargets("@小王", emptySet(), members))
        assertNull(groupTargets("@other", emptySet(), members))
        assertNull(groupTargets("你好", setOf("removed"), members))
    }
}
