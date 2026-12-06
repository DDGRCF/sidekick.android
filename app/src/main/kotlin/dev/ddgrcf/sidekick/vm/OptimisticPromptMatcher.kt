package dev.ddgrcf.sidekick.vm

/**
 * A user message that the bridge already committed, reduced to what prompt matching needs.
 */
data class CommittedUserPrompt(val seq: Long, val text: String)

/** Outcome of pairing pending optimistic bubbles with committed user messages. */
data class OptimisticMatchResult(
    /** Bubbles that still have no committed counterpart and must keep rendering. */
    val remaining: List<OptimisticUserMessage>,
    /** Bubble -> committed message it was paired with. */
    val matched: List<Pair<OptimisticUserMessage, CommittedUserPrompt>>,
    /** Committed messages newer than an anchor that no bubble claimed (possible cross-talk). */
    val unclaimed: List<CommittedUserPrompt>,
)

private val WS = Regex("\\s+")

private fun normalize(text: String): String = text.replace(WS, " ").trim().lowercase()

/**
 * True when two prompt texts plausibly describe the same submission: the bridge may wrap the
 * prompt in harness envelopes, append attachment references, or re-wrap whitespace, so an exact
 * comparison drops the bubble and leaves a duplicate or a gap.
 */
private fun looseMatch(committed: String, optimistic: String): Boolean {
    val a = normalize(committed)
    val b = normalize(optimistic)
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val shorter = if (a.length <= b.length) a else b
    val longer = if (a.length <= b.length) b else a
    // The bridge appends to the prompt it received (attachment refs, injected context), so an
    // edge-anchored containment is the normal shape and stays trusted even for short prompts.
    if (shorter.length >= 2 && (longer.startsWith(shorter) || longer.endsWith(shorter))) return true
    // Containment in the middle is also produced by harness envelopes, but short prompts ("ok",
    // "继续") repeat constantly and a substring test on them pairs unrelated messages.
    return shorter.length >= 6 && longer.contains(shorter)
}

/**
 * Pairs each pending bubble with the committed message that acknowledges it.
 *
 * The previous rule was "any committed user message newer than the anchor clears every pending
 * bubble". With two prompts queued back to back the first commit therefore deleted the second
 * bubble while it was still in flight, so the transcript jumped: the second prompt disappeared
 * and reappeared below the agent's reply to the first one.
 *
 * Pairing is one-to-one and ordered: exact match first, then a loose match, then — only once the
 * bubble is older than [staleAfterMs] — the oldest unclaimed commit, which covers prompts the
 * bridge rewrote beyond recognition (attachment payloads, injected context).
 */
fun matchOptimisticPrompts(
    optimistic: List<OptimisticUserMessage>,
    committed: List<CommittedUserPrompt>,
    nowMs: Long = System.currentTimeMillis(),
    staleAfterMs: Long = 4_000L,
    maxAgeMs: Long = 30_000L,
    latestTranscriptSeq: Long? = null,
): OptimisticMatchResult {
    if (optimistic.isEmpty()) {
        return OptimisticMatchResult(emptyList(), emptyList(), committed)
    }
    val claimed = HashSet<Int>()
    val matched = ArrayList<Pair<OptimisticUserMessage, CommittedUserPrompt>>()
    val remaining = ArrayList<OptimisticUserMessage>()
    for (opt in optimistic) {
        val candidates = committed.indices.filter { it !in claimed && committed[it].seq > opt.afterSeq }
        var idx = if (candidates.isNotEmpty()) {
            candidates.firstOrNull { normalize(committed[it].text) == normalize(opt.text) }
                ?: candidates.firstOrNull { looseMatch(committed[it].text, opt.text) }
                ?: candidates.firstOrNull { nowMs - opt.createdMs >= staleAfterMs }
        } else {
            null
        }
        // Sequence rollback / backend restart fallback: when the server restarted or switched
        // from live memory seqs back to disk history, the entire transcript's max seq drops
        // below opt.afterSeq. Check the newest few unclaimed user commits by text so the
        // optimistic bubble does not stay stuck alongside the real committed message.
        val seqRolledBack = latestTranscriptSeq != null && latestTranscriptSeq in 1 until opt.afterSeq
        if (idx == null && committed.isNotEmpty() && seqRolledBack) {
            val tailWindowStart = (committed.size - 3).coerceAtLeast(0)
            val tailCandidates = (tailWindowStart until committed.size).filter { it !in claimed }
            idx = tailCandidates.firstOrNull { normalize(committed[it].text) == normalize(opt.text) }
                ?: tailCandidates.firstOrNull { looseMatch(committed[it].text, opt.text) }
        }
        if (idx == null) {
            // Drop orphaned bubbles older than maxAgeMs when a transcript already exists so a
            // crashed send never leaves a permanent ghost duplicate at the bottom of the chat.
            if (committed.isNotEmpty() && nowMs - opt.createdMs >= maxAgeMs) {
                continue
            }
            remaining += opt
        } else {
            claimed += idx
            matched += opt to committed[idx]
        }
    }
    val unclaimed = committed.indices.filter { it !in claimed }.map { committed[it] }
    return OptimisticMatchResult(remaining, matched, unclaimed)
}
