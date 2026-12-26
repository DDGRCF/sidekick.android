package dev.ddgrcf.sidekick.vm

import java.util.concurrent.ConcurrentHashMap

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

internal fun isSerialFollowup(tool: String, running: Boolean, delivery: String = ""): Boolean =
    running && delivery != "steer" && (delivery == "queue" || when (tool.trim().lowercase()) {
        "antigravity", "agy", "opencode", "devin", "grok" -> true
        else -> false
    })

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
 * True when a larger committed user turn subsumes an additional queued prompt — for instance,
 * when a CLI running in tmux buffers multiple user turns while busy and writes them into one
 * combined ROLE_USER transcript entry when the active turn finishes.
 */
private fun mergedMatch(committed: String, optimistic: String): Boolean {
    val normCommitted = normalize(committed)
    val normOpt = normalize(optimistic)
    if (normCommitted.isEmpty() || normOpt.isEmpty() || normCommitted.length <= normOpt.length) {
        return false
    }
    if (looseMatch(committed, optimistic)) return true
    return committed.lineSequence().any { normalize(it) == normOpt }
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
    var confirmedThrough = 0L
    for (original in optimistic.sortedBy { it.queued }) {
        // 同一批输入可能连续发送相同文字。下一次 Room 更新不能复用刚确认的序号。
        val opt = if (original.queued && confirmedThrough > original.afterSeq) {
            original.copy(afterSeq = confirmedThrough)
        } else original
        val candidates = committed.indices.filter { it !in claimed && committed[it].seq > opt.afterSeq }
        var idx = if (candidates.isNotEmpty()) {
            candidates.firstOrNull { normalize(committed[it].text) == normalize(opt.text) }
                ?: candidates.firstOrNull { looseMatch(committed[it].text, opt.text) }
                ?: candidates.firstOrNull { !opt.queued && nowMs - opt.createdMs >= staleAfterMs }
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
        // Fallback for CLIs that merge several queued prompts into one larger committed entry:
        // allow subsequent bubbles to claim the same larger commit instead of staying orphaned.
        if (idx == null && !opt.queued && claimed.isNotEmpty()) {
            val tailWindowStart = (committed.size - 3).coerceAtLeast(0)
            val mergedCandidates = claimed
                .filter { cIdx ->
                    committed[cIdx].seq > opt.afterSeq || (seqRolledBack && cIdx >= tailWindowStart)
                }
                .sorted()
            idx = mergedCandidates.firstOrNull { cIdx -> mergedMatch(committed[cIdx].text, opt.text) }
        }
        if (idx == null) {
            // Drop orphaned bubbles older than maxAgeMs when a transcript already exists so a
            // crashed send never leaves a permanent ghost duplicate at the bottom of the chat.
            if (committed.isNotEmpty() && nowMs - opt.createdMs >= maxAgeMs) {
                continue
            }
            remaining += opt
        } else {
            confirmedThrough = maxOf(confirmedThrough, committed[idx].seq)
            claimed += idx
            matched += opt to committed[idx]
        }
    }
    val unclaimed = committed.indices.filter { it !in claimed }.map { committed[it] }
    return OptimisticMatchResult(remaining, matched, unclaimed)
}

/**
 * Process-scoped cache preserving pending optimistic user prompts across SessionScreen leaves/re-entries
 * (for example while a tmux agent queues follow-ups in memory before writing transcript.jsonl).
 */
internal object OptimisticPromptCache {
    private const val MAX_CACHE_RETENTION_MS = 15 * 60_000L
    private val entries = ConcurrentHashMap<String, List<OptimisticUserMessage>>()

    private fun convKey(bridgeId: String, convId: String): String? {
        if (bridgeId.isBlank() || convId.isBlank() || convId.startsWith("_pending_")) return null
        return "c::$bridgeId::$convId"
    }

    private fun sidKey(bridgeId: String, sid: String): String? {
        if (bridgeId.isBlank() || sid.isBlank()) return null
        return "s::$bridgeId::$sid"
    }

    private fun pruneAndMerge(
        vararg lists: List<OptimisticUserMessage>,
        nowMs: Long,
    ): List<OptimisticUserMessage> {
        val byId = LinkedHashMap<String, OptimisticUserMessage>()
        for (list in lists) {
            for (item in list) {
                if (nowMs - item.createdMs <= MAX_CACHE_RETENTION_MS) {
                    byId[item.id] = item
                }
            }
        }
        return byId.values.sortedBy { it.createdMs }
    }

    fun get(
        bridgeId: String,
        convId: String,
        sid: String,
        nowMs: Long = System.currentTimeMillis(),
    ): List<OptimisticUserMessage> {
        val cKey = convKey(bridgeId, convId)
        val sKey = sidKey(bridgeId, sid)
        val fromConv = cKey?.let { entries[it] }.orEmpty()
        val fromSid = sKey?.let { entries[it] }.orEmpty()
        val merged = pruneAndMerge(fromConv, fromSid, nowMs = nowMs)
        if (cKey != null && merged.isEmpty()) entries.remove(cKey)
        if (sKey != null && merged.isEmpty()) entries.remove(sKey)
        return merged
    }

    fun put(
        bridgeId: String,
        convId: String,
        sid: String,
        list: List<OptimisticUserMessage>,
    ) {
        val cKey = convKey(bridgeId, convId)
        val sKey = sidKey(bridgeId, sid)
        if (list.isEmpty()) {
            cKey?.let { entries.remove(it) }
            sKey?.let { entries.remove(it) }
            return
        }
        if (cKey != null) {
            entries[cKey] = list
            sKey?.let { entries.remove(it) }
        } else if (sKey != null) {
            entries[sKey] = list
        }
    }

    fun migrate(
        bridgeId: String,
        sid: String,
        newConvId: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val cKey = convKey(bridgeId, newConvId) ?: return
        val sKey = sidKey(bridgeId, sid) ?: return
        val fromSid = entries.remove(sKey).orEmpty()
        if (fromSid.isEmpty()) return
        val existing = entries[cKey].orEmpty()
        val merged = pruneAndMerge(existing, fromSid, nowMs = nowMs)
        if (merged.isEmpty()) {
            entries.remove(cKey)
        } else {
            entries[cKey] = merged
        }
    }

    fun clear(bridgeId: String, convId: String, sid: String) {
        convKey(bridgeId, convId)?.let { entries.remove(it) }
        sidKey(bridgeId, sid)?.let { entries.remove(it) }
    }

    fun clearAll() {
        entries.clear()
    }
}
