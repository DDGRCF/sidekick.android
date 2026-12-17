package dev.ddgrcf.sidekick.vm

/** 在发出异步操作前读取当前路由。 */
internal data class SessionRoute(
    val bridge: String,
    val session: String,
    val tool: String,
    val conversation: String,
    val activeConversation: String,
    val cwd: String,
)
