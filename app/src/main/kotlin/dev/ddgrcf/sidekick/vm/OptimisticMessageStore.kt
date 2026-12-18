package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.core.store.MessageEntity
import dev.ddgrcf.sidekick.util.ChatTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class OptimisticMessageStore(
    private val route: () -> SessionRoute,
    private val extractPlainText: (String) -> String,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val convId get() = route().conversation
    private val OPTIMISTIC_MAX_AGE_MS = 10 * 60_000L

    private val _optimisticUserMessages = MutableStateFlow<List<OptimisticUserMessage>>(emptyList())
    val optimisticUserMessages: StateFlow<List<OptimisticUserMessage>> = _optimisticUserMessages.asStateFlow()

    fun setOptimisticUserMessages(list: List<OptimisticUserMessage>) {
        _optimisticUserMessages.value = list
        OptimisticPromptCache.put(bridgeId, convId, sid, list)
    }

    fun restoreOptimisticUserMessages(targetConvId: String = convId) {
        val cached = OptimisticPromptCache.get(bridgeId, targetConvId, sid)
        val current = _optimisticUserMessages.value
        if (current.isEmpty()) {
            _optimisticUserMessages.value = cached
            return
        }
        if (cached.isEmpty()) return
        val merged = LinkedHashMap<String, OptimisticUserMessage>(cached.size + current.size)
        for (item in cached) merged[item.id] = item
        for (item in current) merged[item.id] = item
        _optimisticUserMessages.value = merged.values.sortedBy { it.createdMs }
    }

    fun clearOptimisticUserMessages() {
        _optimisticUserMessages.value = emptyList()
        OptimisticPromptCache.clear(bridgeId, convId, sid)
    }

    fun bind(historyOnly: Boolean) {
        _optimisticUserMessages.value = if (historyOnly) emptyList() else OptimisticPromptCache.get(bridgeId, convId, sid)
    }

    suspend fun reconcile(msgs: List<MessageEntity>) {
        val optimistic = _optimisticUserMessages.value
        if (optimistic.isNotEmpty()) {
            val committed = withContext(Dispatchers.Default) {
                msgs.filter { it.role.contains("USER", ignoreCase = true) }
                    .map { CommittedUserPrompt(it.seq, extractPlainText(it.partsJson)) }
                    .sortedBy { it.seq }
            }
            // One-to-one pairing, newest-anchor scoped: a prompt the user repeats ("继续", "ok")
            // also exists further up the transcript, and matching all history used to delete the
            // bubble instantly while the real message was still in flight — leaving the agent's
            // tail rendering above an empty gap. Clearing every bubble on any newer commit did the
            // same to prompts queued behind the one that just committed.
            val latestTranscriptSeq = msgs.maxOfOrNull { it.seq } ?: 0L
            val result = matchOptimisticPrompts(
                optimistic = optimistic,
                committed = committed,
                maxAgeMs = OPTIMISTIC_MAX_AGE_MS,
                latestTranscriptSeq = latestTranscriptSeq,
            )
            if (result.matched.isNotEmpty() || result.remaining.size != optimistic.size) {
                ChatTrace.i(
                    "vm.optimistic",
                    "reconcile pending=${optimistic.size} matched=${result.matched.size} " +
                        "remaining=${result.remaining.size} " +
                        "pairs=${result.matched.map { (o, c) -> "${o.id}@${o.afterSeq}->seq${c.seq}" }}",
                )
            }
            if (result.unclaimed.isNotEmpty()) {
                ChatTrace.d(
                    "vm.optimistic",
                    "unclaimed committed user msgs seqs=${result.unclaimed.map { it.seq }} " +
                        "lengths=${result.unclaimed.map { it.text.length }}",
                )
            }
            // A send or rollback can occur while decoding the transcript.
            // Remove only acknowledged ids, never restore a stale snapshot.
            val pendingIds = result.remaining.mapTo(hashSetOf()) { it.id }
            val resolved = optimistic.filterNot { it.id in pendingIds }.mapTo(hashSetOf()) { it.id }
            if (resolved.isNotEmpty()) {
                val remaining = result.remaining.associateBy { it.id }
                setOptimisticUserMessages(_optimisticUserMessages.value.mapNotNull { current ->
                    val updated = remaining[current.id]
                    when {
                        current.id in resolved -> null
                        updated != null && updated.afterSeq > current.afterSeq -> updated
                        else -> current
                    }
                })
            }
        }
    }
}
