// 2026-12-22 回归视频 MID 校验。
package dev.ddgrcf.sidekick.ui

import kotlinx.coroutines.test.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class DesktopResourceTest {
    /** 验证视频标识不受第二条媒体影响，空值和歧义必须在 JNI 之前被拒绝。 */
    @Test fun videoMidIsBoundToFirstMedia() {
        val video = "v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\n"
        val data = "m=application 0 UDP/DTLS/SCTP webrtc-datachannel\r\na=mid:data1\r\n"
        for (mid in listOf("video0", "0")) {
            assertEquals(mid, desktopVideoMid(video + "a=mid:$mid\r\n" + data))
        }
        for (bad in listOf("", "a=mid:", "a=mid:a b", "a=mid:0\na=mid:1")) {
            assertThrows(IllegalStateException::class.java) { desktopVideoMid(video + bad + "\n" + data) }
        }
    }

    @Test fun expiredSlotDoesNotDisposeReusedOrReplacementResource() = runTest {
        val released = mutableListOf<String>()
        val slot = DesktopIdleSlot<String>(this) { released.add(it) }
        slot.put("one")
        advanceTimeBy(19_999)
        assertEquals("one", slot.take())
        slot.put("two")
        advanceTimeBy(2)
        assertTrue(released.isEmpty())
        slot.put("three")
        runCurrent()
        assertEquals(listOf("two"), released)
        advanceTimeBy(20_001)
        assertEquals(listOf("two", "three"), released)
        slot.put("four")
        slot.trim()
        advanceUntilIdle()
        assertNull(slot.take())
        assertEquals(listOf("two", "three", "four"), released)
    }

    @Test fun trickleIceIsBoundedDeduplicatedAndRejectsControlCharacters() {
        val queue = DesktopCandidates()
        val sample = "candidate:1 1 UDP 1 192.0.2.1 1234 typ host"
        assertFalse(queue.add(sample + "\nA"))
        assertFalse(queue.add("x".repeat(1025)))
        assertTrue(queue.add(sample))
        assertEquals(listOf(sample), queue.drain())
        assertFalse(queue.add(sample))
        assertTrue(queue.drain().isEmpty())
        repeat(50) { queue.add("$sample generation $it") }
        assertEquals(31, queue.drain().size)
    }
}
