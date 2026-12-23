package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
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
        prompt.isBlank() -> tr(R.string.docklet_session_switched_bridge_returned_no_handoff)
        !hasSource && requestedContext && !hasContext -> tr(R.string.docklet_sent_instructions_only_without_the_source)
        !hasSource && hasContext -> tr(R.string.docklet_sent_recent_context_without_the_source)
        !hasSource -> tr(R.string.docklet_sent_handoff_instructions_without_the_source)
        requestedContext && !hasContext -> tr(R.string.docklet_sent_the_source_and_instructions_recent)
        hasContext -> tr(R.string.docklet_handed_off_with_the_source_and)
        else -> tr(R.string.docklet_handed_off_with_the_source_and_2)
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
