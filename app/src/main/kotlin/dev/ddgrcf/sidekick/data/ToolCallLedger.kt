package dev.ddgrcf.sidekick.data

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Per-question tool budget and repeat-call cache for the workstation briefing agent.
 *
 * A 1.7B~2B model loops: it re-issues the same read tool with the same arguments and burns the
 * whole budget on identical results, so a question that needed two lookups ran out of budget
 * before it could queue its send card. Reads and writes are therefore counted separately, and a
 * repeated call returns the first result without spending any budget.
 */
internal class ToolCallLedger(
    private val maxReads: Int,
    private val maxWrites: Int,
) {
    private val reads = AtomicInteger(0)
    private val writes = AtomicInteger(0)
    private val results = ConcurrentHashMap<String, String>()

    /** Result of an earlier identical call, or null when this call has not been made yet. */
    fun cached(key: String): String? = results[key]

    fun remember(key: String, value: String) {
        results[key] = value
    }

    /** Consumes one read slot. Returns false once the read budget is spent. */
    fun tryRead(): Boolean = reads.incrementAndGet() <= maxReads

    /** Consumes one write slot. Returns false once the write budget is spent. */
    fun tryWrite(): Boolean = writes.incrementAndGet() <= maxWrites
}
