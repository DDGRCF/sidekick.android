package dev.ddgrcf.sidekick.core.protocol

import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.ProtocolVersion
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.Deflater
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

object FrameCodec {
    private const val COMPRESS_THRESHOLD_BYTES = 1024
    private const val MAX_DECOMPRESSED_BYTES = 8 * 1024 * 1024

    fun encode(frame: Frame): ByteArray {
        val normalized = if (frame.version == ProtocolVersion.PROTOCOL_VERSION_UNSPECIFIED) {
            frame.copy(version = ProtocolVersion.PROTOCOL_VERSION_2)
        } else {
            frame
        }
        val raw = normalized.encode()
        if (raw.size < COMPRESS_THRESHOLD_BYTES) {
            return raw
        }
        val compressed = runCatching { gzipBestSpeed(raw) }.getOrNull() ?: return raw
        return if (compressed.size < raw.size) compressed else raw
    }

    /**
     * Decodes a protobuf Frame (transparently gunzipping when gzip magic 0x1f 0x8b
     * is present). Returns null for unknown/unsupported protocol versions,
     * oversized payloads, or malformed frames per remote-sync-android.md §3.
     */
    fun decode(bytes: ByteArray): Frame? {
        val payload = if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            gunzipBounded(bytes) ?: return null
        } else {
            bytes
        }
        val frame = try {
            Frame.ADAPTER.decode(payload)
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        // V2 only. V1 peers cannot stamp conversation id / turn id / draft revision /
        // event seq, and a transcript rendered without them silently mixes
        // conversations, so an unstamped peer is rejected rather than tolerated.
        if (frame.version != ProtocolVersion.PROTOCOL_VERSION_2) {
            return null
        }
        return frame
    }

    private fun gzipBestSpeed(raw: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(raw.size / 2)
        object : GZIPOutputStream(out) {
            init {
                def.setLevel(Deflater.BEST_SPEED)
            }
        }.use { gz ->
            gz.write(raw)
        }
        return out.toByteArray()
    }

    private fun gunzipBounded(bytes: ByteArray): ByteArray? {
        return try {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { gz ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = gz.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_DECOMPRESSED_BYTES) {
                        return null
                    }
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: IOException) {
            null
        }
    }
}
