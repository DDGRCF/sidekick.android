package dev.ddgrcf.sidekick.data

/** Only the Bridge response can confirm what was sent. Never reconstruct a prompt from the form. */
internal class HandoverReceipt(
    val prompt: String,
    requestedContext: Boolean,
    note: String,
) {
    private val header = prompt.substringBefore("\n\n")
    private val hasSource = header.startsWith("[Sidekick Handover]\nsource_agent: ") &&
        header.contains("\nsource_session_id: ") && header.contains("\nsource_workspace: ")
    private val hasContext = if (hasSource) {
        prompt.substringAfter("\n\n", "").startsWith("[最近上下文，仅供参考]\n")
    } else {
        // Older Bridges sent just the trimmed note followed by any available conversation.
        val trimmed = note.trim()
        requestedContext && prompt.isNotBlank() &&
            (trimmed.isEmpty() || prompt.startsWith("$trimmed\n\n"))
    }

    val message = when {
        prompt.isBlank() -> "已切换会话，Bridge 未返回移交内容"
        !hasSource && requestedContext && !hasContext -> "仅发送了指令，未附带来源和近期上下文"
        !hasSource && hasContext -> "已发送近期上下文，未附带来源信息"
        !hasSource -> "已发送移交指令，未附带来源信息"
        requestedContext && !hasContext -> "已发送来源和指令，未获取到近期上下文"
        hasContext -> "已移交，附带来源和近期上下文"
        else -> "已移交，附带来源和指令"
    }
}

/** Short-lived, one-shot delivery across the navigation boundary. No transcript or saved-state writes. */
internal class HandoverInbox {
    private val pending = linkedMapOf<Pair<String, String>, Pair<Long, HandoverReceipt>>()

    @Synchronized
    fun put(bridge: String, sid: String, receipt: HandoverReceipt, now: Long = System.nanoTime()) {
        val key = bridge to sid
        pending.remove(key)
        if (pending.size >= 8) pending.remove(pending.keys.first())
        pending[key] = now to receipt
    }

    @Synchronized
    fun take(bridge: String, sid: String, now: Long = System.nanoTime()): HandoverReceipt? {
        val (created, receipt) = pending.remove(bridge to sid) ?: return null
        return receipt.takeIf { now - created < 60_000_000_000L }
    }
}
