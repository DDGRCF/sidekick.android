package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.os.Build
import android.os.PowerManager
import org.webrtc.RTCStats
import org.webrtc.RTCStatsReport
import kotlin.math.roundToInt

// Wire values increase as the maximum cost decreases. Network limits still apply.
internal enum class VideoBudget(val wire: Int) {
    Full(1), Balanced(2), Small(3), Hot(4);

    companion object {
        fun viewport(mode: DesktopMode, pixels: Int, zoom: Float): VideoBudget = when {
            mode == DesktopMode.Full || pixels <= 0 -> Full
            pixels * zoom <= 680 -> Small
            pixels * zoom <= 960 -> Balanced
            else -> Full
        }
    }
}

internal data class VideoSample(
    val atMs: Long,
    val decoded: Long,
    val dropped: Long,
    val decodeSeconds: Double,
    val rttMs: Int?,
    val decoder: String,
    val texture: Boolean,
    val resolution: String,
)

internal data class VideoLoad(val fps: Int, val dropPercent: Int, val decodeMs: Double) {
    fun label(sample: VideoSample): String = buildString {
        append(tr(R.string.docklet_decode_fps_dropped_frames, sample.resolution, fps, dropPercent))
        sample.rttMs?.let { append(" · RTT $it ms") }
        append(tr(R.string.docklet_n_ms_frame, sample.decoder, if (sample.texture) tr(R.string.docklet_texture) else tr(R.string.docklet_memory_frame), decodeMs.roundToInt()))
    }
}

internal class VideoMonitor {
    private var last: VideoSample? = null
    private var slow = 0
    private var healthy = 0
    private var limited = false
    private var thermal = VideoBudget.Full
    private var cool = 0

    fun sample(now: VideoSample): VideoLoad? {
        val old = last
        last = now
        if (old == null || old.atMs >= now.atMs || old.decoded > now.decoded || old.dropped > now.dropped) return null
        val frames = now.decoded - old.decoded
        val drops = now.dropped - old.dropped
        val cost = (now.decodeSeconds - old.decodeSeconds).coerceAtLeast(0.0) * 1000 / frames.coerceAtLeast(1)
        val loss = (100.0 * drops / (frames + drops).coerceAtLeast(1)).roundToInt()
        // Static screens deliberately send very few frames. Don't treat that as decoder pressure.
        if (frames + drops >= 8) {
            if (cost > 26 || loss >= 8) {
                slow++
                healthy = 0
                if (slow >= 2) limited = true
            } else {
                slow = 0
                if (cost < 20 && loss <= 2) healthy++ else healthy = 0
                if (healthy >= 4) limited = false
            }
        }
        return VideoLoad((frames * 1000.0 / (now.atMs - old.atMs)).roundToInt(), loss, cost)
    }

    fun limit(status: Int): VideoBudget {
        val next = when {
            status >= 3 -> VideoBudget.Hot
            status == 2 -> VideoBudget.Balanced
            else -> VideoBudget.Full
        }
        if (next >= thermal || ++cool >= 4) {
            thermal = next
            cool = 0
        }
        return maxOf(thermal, if (limited) VideoBudget.Small else VideoBudget.Full)
    }
}

internal fun Context.desktopThermalStatus(): Int =
    if (Build.VERSION.SDK_INT >= 29) getSystemService(PowerManager::class.java)?.currentThermalStatus ?: 0 else 0

internal fun RTCStatsReport.videoSample(texture: Boolean): VideoSample? {
    fun RTCStats.number(name: String) = members[name] as? Number
    val rows = statsMap.values
    val video = rows.firstOrNull {
        it.type == "inbound-rtp" && it.members["kind"] == "video" && it.number("framesDecoded") != null
    } ?: return null
    val selected = rows.firstOrNull { it.type == "transport" }?.members?.get("selectedCandidatePairId") as? String
    val pair = selected?.let { statsMap[it] } ?: rows.firstOrNull {
        it.type == "candidate-pair" && it.members["nominated"] == true && it.members["state"] == "succeeded"
    }
    return VideoSample(
        (timestampUs / 1000).toLong(),
        video.number("framesDecoded")?.toLong() ?: return null,
        video.number("framesDropped")?.toLong() ?: 0,
        video.number("totalDecodeTime")?.toDouble() ?: 0.0,
        pair?.number("currentRoundTripTime")?.toDouble()?.let { (it * 1000).roundToInt() },
        (video.members["decoderImplementation"] as? String)?.take(32) ?: tr(R.string.docklet_unknown_decoder),
        texture,
        "${video.number("frameWidth") ?: "–"}×${video.number("frameHeight") ?: "–"}",
    )
}
