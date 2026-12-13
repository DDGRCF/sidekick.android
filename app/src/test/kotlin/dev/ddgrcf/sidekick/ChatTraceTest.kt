package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.util.ChatTrace
import org.junit.Assert.*
import org.junit.Test

class ChatTraceTest {
    @Test fun boundedDiagnosticExportExcludesBodyAndExceptions() {
        ChatTrace.clear()
        try {
            repeat(121) { ChatTrace.i("input.request", "req=$it") }
            ChatTrace.w("input.failed", "req=121", IllegalArgumentException("private-error"))
            ChatTrace.i("vm.event", "private-message")
            val log = ChatTrace.snapshot()
            assertEquals(120, log.lines().size)
            assertTrue(log.lines().first().endsWith("req=2"))
            assertTrue(log.lines().last().endsWith("req=121"))
            assertFalse(log.contains("private-"))
        } finally {
            ChatTrace.clear()
        }
        assertTrue(ChatTrace.snapshot().isEmpty())
    }
}
