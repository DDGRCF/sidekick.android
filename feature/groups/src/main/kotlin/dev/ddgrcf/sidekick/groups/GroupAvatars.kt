package dev.ddgrcf.sidekick.groups

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import dev.ddgrcf.sidekick.proto.v1.AgentGroup

/** 头像和伙伴状态由宿主在本机维护。群组协议只使用原始工具 ID。 */
interface GroupAvatars {
    @Composable fun MemberEditor(room: AgentGroup, active: Set<String>)
    @Composable fun Portrait(group: String, tool: String, size: Dp, edit: Boolean = false)
    fun name(group: String, tool: String): String
    fun typing(group: String, tools: List<String>, delta: Int, text: String, cursor: Int)
    fun sent(group: String, tools: List<String>, text: String)
    fun forget(group: String, tools: List<String>)
}

/** 只标记实际在回答的成员。最先回复的人可以看完其他发言再接话。 */
fun AgentGroup.activeMembers(): Set<String> {
    if (run_id.isBlank()) return emptySet()
    if (speakers.isNotEmpty()) return speakers.filterTo(linkedSetOf()) { it in members }
    val turn = posts.filter { it.request_id == run_id }
    val question = turn.firstOrNull { it.kind == "question" } ?: return emptySet()
    val invited = question.mentions.ifEmpty { members }
    val answered = invited.filter { tool -> turn.any { it.author == tool && it.kind == "answer" } }
    val speakers = when (stage) {
        "answer" -> invited
        "review" -> turn.firstOrNull { it.kind == "answer" }?.let { listOf(it.author) }.orEmpty()
        "summary" -> answered.take(1)
        else -> return emptySet()
    }
    return speakers.filterNot { tool ->
        turn.any { it.author == tool && (it.kind == stage || (stage != "summary" && it.kind == "error")) }
    }.toSet()
}
