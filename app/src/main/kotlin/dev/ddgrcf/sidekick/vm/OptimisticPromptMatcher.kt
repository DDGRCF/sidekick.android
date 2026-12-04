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
): OptimisticMatchResult {
    if (optimistic.isEmpty()) {
        return OptimisticMatchResult(emptyList(), emptyList(), committed)
    }
    val claimed = HashSet<Int>()
    val matched = ArrayList<Pair<OptimisticUserMessage, CommittedUserPrompt>>()
    val remaining = ArrayList<OptimisticUserMessage>()
    for (opt in optimistic) {
        val candidates = committed.indices.filter { it !in claimed && committed[it].seq > opt.afterSeq }
        if (candidates.isEmpty()) {
            remaining += opt
            continue
        }
        val idx = candidates.firstOrNull { normalize(committed[it].text) == normalize(opt.text) }
            ?: candidates.firstOrNull { looseMatch(committed[it].text, opt.text) }
            ?: candidates.firstOrNull { nowMs - opt.createdMs >= staleAfterMs }
        if (idx == null) {
            remaining += opt
        } else {
            claimed += idx
            matched += opt to committed[idx]
        }
    }
    val unclaimed = committed.indices.filter { it !in claimed }.map { committed[it] }
    return OptimisticMatchResult(remaining, matched, unclaimed)
}
