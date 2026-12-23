package dev.ddgrcf.sidekick.ui

import org.junit.Assert.*
import org.junit.Test
import org.webrtc.RTCStats
import org.webrtc.RTCStatsReport

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class DesktopPerformanceTest {
    @Test fun viewportRespectsZoomAndOrientation() {
        assertEquals(VideoBudget.Small, VideoBudget.viewport(DesktopMode.Floating, 600, 1f))
        assertEquals(VideoBudget.Full, VideoBudget.viewport(DesktopMode.Split, 600, 2f))
        assertEquals(VideoBudget.Balanced, VideoBudget.viewport(DesktopMode.Split, 900, 1f))
        assertEquals(VideoBudget.Full, VideoBudget.viewport(DesktopMode.Full, 600, 1f))
    }

    @Test fun heatNeedsSustainedCoolingAndSlowDecoderNeedsRepeatedEvidence() {
        val monitor = VideoMonitor()
        assertEquals(VideoBudget.Hot, monitor.limit(3))
        repeat(3) { assertEquals(VideoBudget.Hot, monitor.limit(0)) }
        assertEquals(VideoBudget.Full, monitor.limit(0))
        var sample = VideoSample(0, 0, 0, 0.0, 10, "test", true, "1280×720")
        assertNull(monitor.sample(sample))
        fun advance(n: Int, seconds: Double) {
            sample = sample.copy(atMs = sample.atMs + 2000, decoded = sample.decoded + n, decodeSeconds = sample.decodeSeconds + seconds)
            assertEquals(n / 2, monitor.sample(sample)?.fps)
        }
        repeat(4) { advance(2, .08) }
        advance(40, 1.2)
        assertEquals(VideoBudget.Full, monitor.limit(0))
        advance(40, 1.2)
        assertEquals(VideoBudget.Small, monitor.limit(0))
        repeat(4) { advance(30, .15) }
        assertEquals(VideoBudget.Full, monitor.limit(0))
    }

    @Test fun readsOnlyVideoAndSelectedPath() {
        val rows = mapOf(
            "video" to RTCStats(10, "inbound-rtp", "video", mapOf("kind" to "video", "framesDecoded" to 60L)),
            "t" to RTCStats(10, "transport", "t", mapOf("selectedCandidatePairId" to "pair")),
            "pair" to RTCStats(10, "candidate-pair", "pair", mapOf("currentRoundTripTime" to .023)),
        )
        val sample = RTCStatsReport(1000000, rows).videoSample(true)
        assertEquals(23, sample?.rttMs)
        assertEquals(60L, sample?.decoded)
    }

    @Test fun mouseMotionIsSummedAndNeverOvertakesButtons() {
        val events = mutableListOf<String>()
        val batch = MouseBatch { events += it }
        listOf("m 10 5", "m -4 6", "d", "m 400 -1", "m 300 0", "u").forEach { batch.add(it) }
        batch.flush()
        assertEquals(listOf("m 6 11", "d", "m 400 -1", "m 300 0", "u"), events)
    }
}
