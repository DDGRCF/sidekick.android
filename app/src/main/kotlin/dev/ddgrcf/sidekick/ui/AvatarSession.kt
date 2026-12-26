package dev.ddgrcf.sidekick.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** 工作站由 AgentIdentities 隔离。临时进程号和正式对话 ID 使用不同命名空间。 */
internal class AvatarSession(val tool: String, convId: String, val sid: String) {
    companion object {
        const val GROUP_PREFIX = "avatar2:group:"
        fun member(group: String, tool: String): String =
            if (group.isBlank() || tool.isBlank()) "" else "$GROUP_PREFIX${group.length}:$group:${tool.trim().lowercase()}"
    }

    private val agent = tool.trim().lowercase()
    private val prefix = "avatar2:${agent.length}:$agent:"
    val conversation = convId.takeUnless { it.isBlank() || it.startsWith("_pending_") }.orEmpty()
    val pending = if (sid.isBlank() || agent.isEmpty()) "" else "${prefix}sid:$sid"
    val key = if (agent.isEmpty() || conversation.isEmpty()) pending else "${prefix}conv:$conversation"
}

/** 只在同一条路由观察到临时会话转正时迁移。历史页的 sid 可能直接等于 convId。 */
@Composable
internal fun rememberAvatarSession(
    store: AgentIdentities?, tool: String, convId: String, sid: String,
): String {
    val session = remember(tool, convId, sid) { AvatarSession(tool, convId, sid) }
    val binding = remember(store, tool, sid) { AvatarBinding() }
    LaunchedEffect(store, binding, session.key) {
        if (store != null) binding.attach(store, session)
    }
    return if (store != null && binding.promoting(session)) session.pending else session.key
}

internal class AvatarBinding {
    private var previous by mutableStateOf("")

    fun promoting(session: AvatarSession) = session.conversation.isNotEmpty() &&
        previous.isNotEmpty() && previous == session.pending

    fun attach(store: AgentIdentities, session: AvatarSession) {
        if (session.key.isBlank()) return
        if (session.conversation.isNotEmpty()) {
            store.adoptLegacy(session)
            if (promoting(session)) {
                store.promote(session)
            }
        }
        previous = session.key
    }
}
