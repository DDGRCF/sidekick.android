package dev.ddgrcf.sidekick.groups

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupTargetsTest {
    private val members = listOf("codex", "claude", "pi")

    @Test fun publicAliasesResolveToMemberIdsWithoutChangingTheBody() {
        val aliases = mapOf("小林" to "pi", "小林哥" to "codex")
        assertEquals(listOf("codex", "pi"), groupTargets("请@小林看看，@小林哥验收", emptySet(), members, aliases))
        assertNull(groupTargets("@小李", emptySet(), members, aliases))
    }

    @Test fun broadcast() {
        assertEquals(emptyList<String>(), groupTargets("Pi 和 a@codex.dev", emptySet(), members))
    }

    @Test fun composeTargets() {
        assertEquals(listOf("pi"), groupTargets("请@Pi看看", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("1.@Pi\n-@Codex", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("（＠Pi@Codex）", emptySet(), members))
        assertEquals(listOf("pi"), groupTargets("发给a.b+q@codex.dev，请@pi看看", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("@Pi、@Codex", emptySet(), members))
        assertEquals(listOf("codex", "pi"), groupTargets("＠Pi，讨论下\n@CODEX", setOf("pi"), members))
    }

    @Test fun unknownNeverBroadcasts() {
        assertNull(groupTargets("请@不存在", emptySet(), members))
        assertNull(groupTargets("@小王", emptySet(), members))
        assertNull(groupTargets("@other", emptySet(), members))
        assertNull(groupTargets("你好", setOf("removed"), members))
    }
}
