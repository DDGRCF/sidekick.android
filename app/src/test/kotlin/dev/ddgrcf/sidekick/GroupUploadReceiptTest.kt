package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.GroupUploadReceipt
import dev.ddgrcf.sidekick.ui.WorkstationGroupAttachments
import dev.ddgrcf.sidekick.vm.MediaKind
import dev.ddgrcf.sidekick.vm.PendingAttachment
import kotlinx.coroutines.runBlocking
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GroupUploadReceiptTest {
    @Test fun receiptIsBoundToWorkstationGroupAndDigestAndReuseDoesNotExtendItsLife() {
        var clock = 100L
        val receipt = GroupUploadReceipt { clock }
        val digest = "same".encodeUtf8().sha256()
        receipt.save("station", "room", digest, "agf-synthetic")
        assertNull(receipt.find("other", "room", digest))
        assertNull(receipt.find("station", "other", digest))
        assertNull(receipt.find("station", "room", "edit".encodeUtf8().sha256()))
        clock += 8 * 60_000L
        assertEquals("agf-synthetic", receipt.find("station", "room", digest))
        clock += 60_000L
        assertNull(receipt.find("station", "room", digest))
    }

    @Test fun repeatedLastFileFailuresOnlyStageFiveFilesThenRetryChangedOrRemovedItems() = runBlocking {
        val files = (1..6).map {
            PendingAttachment("f$it", "content://synthetic/$it", "$it.txt", "text/plain", 4L, MediaKind.FILE)
        }
        val staged = mutableListOf<String>()
        val edited = mutableSetOf<String>()
        var disconnected = true
        val media = WorkstationGroupAttachments(
            sendItem = { item, receipt, _ ->
                val digest = (if (item.id in edited) "edit" else "same").encodeUtf8().sha256()
                receipt.find("station", "room", digest) ?: run {
                    if (item.id == files.last().id && disconnected) error("synthetic disconnect")
                    staged += item.id
                    "agf-${staged.size}".also { receipt.save("station", "room", digest, it) }
                }
            },
            fetchItem = { _, _ -> error("Unexpected download") },
        )
        assertNull(media.addPicked(files))
        repeat(6) {
            assertTrue(runCatching { media.upload() }.isFailure)
        }
        assertEquals(files.take(5).map { it.id }, staged)
        disconnected = false
        edited += files[1].id
        assertEquals(listOf("agf-1", "agf-6", "agf-3", "agf-4", "agf-5", "agf-7"), media.upload())
        assertEquals(listOf("f2", "f6"), staged.takeLast(2))
        media.remove(files.first())
        assertNull(media.addPicked(listOf(files.first())))
        assertEquals("agf-8", media.upload().last())
        media.clear()
        assertTrue(media.draftKeys.isEmpty())
        assertNull(media.addPicked(listOf(files.first())))
        assertEquals(listOf("agf-9"), media.upload())
    }
}
