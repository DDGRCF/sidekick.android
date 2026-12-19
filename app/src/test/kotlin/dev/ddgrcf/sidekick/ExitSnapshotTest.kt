package dev.ddgrcf.sidekick

import org.junit.Assert.assertTrue
import org.junit.Test

class ExitSnapshotTest {
    @Test
    fun reconnectKeepsOverflowEvidenceWithinSystemBudget() {
        val snapshot = ExitSnapshot()
        snapshot.network("switch")
        snapshot.relay("OVERFLOW", 25L * 1024 * 1024)
        snapshot.relay("CONNECTING", 0)
        snapshot.model("loading")
        snapshot.trim(80)
        val bytes = snapshot.encode(1797658038L, 1024, 4096)
        val summary = bytes.toString(Charsets.US_ASCII)
        assertTrue(bytes.size <= 128)
        assertTrue(summary.contains("net=switch ws=CONNECTING llm=loading"))
        assertTrue(summary.endsWith("peakKiB=25600 full=1 trim=80"))
    }
}
