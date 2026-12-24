package dev.ddgrcf.sidekick.vm

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionConfigReadTest {
    @Test
    fun quotaRefreshDoesNotHideConfirmedModelOrRevertNewActivity() {
        val prior = SessionConfigUi(sessionId = "s", model = "old")
        val latest = prior.copy(quota = QuotaInfoUi(updatedUnixMs = 20))
        val confirmed = prior.copy(model = "new")
        assertEquals("new", confirmed.afterSelection(prior, latest)?.model)
        assertEquals(20L, confirmed.afterSelection(prior, latest)?.quota?.updatedUnixMs)
        assertNull(confirmed.afterSelection(prior, latest, modelScopedQuota = true))
        assertNull(confirmed.afterSelection(prior, latest.copy(isRunning = true)))
        assertNull(confirmed.afterSelection(prior, latest.copy(sessionId = "other")))
        assertNull(confirmed.afterSelection(prior, latest.copy(model = "third")))
    }

    @Test
    fun boundSessionDoesNotWaitForBackgroundResumeWork() = runBlocking {
        assertEquals("live", selectionTarget("live") { error("already bound") })
        assertEquals("ready", selectionTarget("_resume_123") { "ready" })
        assertNull(selectionTarget("_resume_123") { null })
    }

    @Test
    fun lateResumeAndReconnectReadsCannotUndoSelectionOrPush() = runBlocking {
        val reads = SessionConfigReads()
        val old = CompletableDeferred<String>()
        val restored = async(start = CoroutineStart.UNDISPATCHED) { reads.read { old.await() } }
        reads.invalidate()
        val reconnected = async(start = CoroutineStart.UNDISPATCHED) { reads.read { old.await() } }
        reads.invalidate()
        old.complete("old")
        assertNull(restored.await())
        assertNull(reconnected.await())
        assertEquals("new", reads.read { "new" })
    }
}
