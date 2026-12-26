package dev.ddgrcf.sidekick.groups

import dev.ddgrcf.sidekick.proto.v1.AgentGroup
import dev.ddgrcf.sidekick.proto.v1.AgentGroupPost
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupAvatarsTest {
    @Test fun onlyInvitedMembersWhoHaveNotRepliedAreTyping() {
        val room = AgentGroup(run_id = "test", stage = "answer", members = listOf("pi", "codex", "claude"),
            posts = listOf(
                AgentGroupPost(kind = "answer", request_id = "past", author = "codex"),
                AgentGroupPost(kind = "question", request_id = "test", mentions = listOf("codex", "pi")),
                AgentGroupPost(kind = "answer", request_id = "test", author = "pi"),
            ))
        assertEquals(setOf("codex"), room.activeMembers())
        val replies = room.posts + AgentGroupPost(kind = "answer", request_id = "test", author = "codex")
        assertEquals(setOf("pi"), room.copy(stage = "review", posts = replies).activeMembers())
        assertEquals(emptySet<String>(), room.copy(run_id = "").activeMembers())
    }
}
