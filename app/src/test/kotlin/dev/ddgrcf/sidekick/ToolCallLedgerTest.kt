package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.ToolCallLedger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallLedgerTest {
    @Test
    fun readsAndWritesHaveSeparateBudgets() {
        val ledger = ToolCallLedger(maxReads = 2, maxWrites = 1)
        assertTrue(ledger.tryRead())
        assertTrue(ledger.tryRead())
        assertFalse(ledger.tryRead())
        // A spent read budget must not block the one send card of the same question.
        assertTrue(ledger.tryWrite())
        assertFalse(ledger.tryWrite())
    }

    @Test
    fun cachedResultLeavesTheBudgetUntouched() {
        val ledger = ToolCallLedger(maxReads = 1, maxWrites = 1)
        assertNull(ledger.cached("getSessionDetail|s-1"))
        ledger.remember("getSessionDetail|s-1", "detail")
        // The model asks again with the same arguments: the cache answers, so no read slot is
        // spent and the one slot of this question is still available for a different session.
        assertEquals("detail", ledger.cached("getSessionDetail|s-1"))
        assertTrue(ledger.tryRead())
        assertFalse(ledger.tryRead())
    }

    @Test
    fun differentArgumentsAreCachedSeparately() {
        val ledger = ToolCallLedger(maxReads = 4, maxWrites = 1)
        ledger.remember("getSessionDetail|s-1", "one")
        assertNull(ledger.cached("getSessionDetail|s-2"))
        ledger.remember("getSessionDetail|s-2", "two")
        assertEquals("one", ledger.cached("getSessionDetail|s-1"))
        assertEquals("two", ledger.cached("getSessionDetail|s-2"))
    }

    @Test
    fun budgetIsPerQuestionNotGlobal() {
        val first = ToolCallLedger(maxReads = 1, maxWrites = 1)
        assertTrue(first.tryRead())
        assertFalse(first.tryRead())
        val second = ToolCallLedger(maxReads = 1, maxWrites = 1)
        assertTrue(second.tryRead())
    }
}
