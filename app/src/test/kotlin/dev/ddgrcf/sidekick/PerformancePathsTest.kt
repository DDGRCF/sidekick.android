package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.DownloadBytes
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.ui.AttachmentIndex
import dev.ddgrcf.sidekick.ui.ChatTurn
import dev.ddgrcf.sidekick.ui.collectSessionAttachments
import dev.ddgrcf.sidekick.ui.compactProgressLabel
import dev.ddgrcf.sidekick.ui.needsQuotaRefresh
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class PerformancePathsTest {
    @Test
    fun resumedChunksCountWithoutObserverAndThrottleWithObserver() {
        val silent = DownloadBytes(12, null)
        silent.add(8)
        silent.add(4)
        assertTrue(silent.complete)
        val updates = mutableListOf<Long>()
        var now = 0L
        val progress = DownloadBytes(5, { n, _ -> updates.add(n) }) { now }
        repeat(5) {
            progress.add(1)
            now += 40
        }
        assertTrue(progress.complete)
        assertEquals(listOf(1L, 4L, 5L), updates)
        assertTrue(compactProgressLabel(1, 2, 1024).startsWith("50%"))
    }

    @Test
    fun quotaWarmupSkipsFreshSnapshotsButRetriesMissingAndExpired() {
        val fresh = QuotaInfoUi(updatedUnixMs = 120_000)
        assertEquals(false, needsQuotaRefresh(fresh, 179_999))
        assertTrue(needsQuotaRefresh(fresh, 180_000))
        assertTrue(needsQuotaRefresh(null, 120_000))
        assertTrue(needsQuotaRefresh(fresh, 10))
    }

    @Test
    fun attachmentIndexSurvivesAppendRewriteAndPrepend() {
        val index = AttachmentIndex()
        fun row(n: Long) = ChatTurn.User("user-$n", n, emptyList(),
            listOf(UiPart.Media("m$n", "image", "image/png", "$n.png")))
        val a = row(2)
        val b = row(3)
        for (turns in listOf(listOf(a), listOf(a, b), listOf(a, row(4)), listOf(row(1), a, b), emptyList())) {
            assertEquals(collectSessionAttachments(turns), index.update(turns, "Agent"))
        }
    }
}
