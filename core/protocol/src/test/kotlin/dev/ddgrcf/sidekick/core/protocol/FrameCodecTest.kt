package dev.ddgrcf.sidekick.core.protocol

import dev.ddgrcf.sidekick.proto.v1.Ack
import dev.ddgrcf.sidekick.proto.v1.AgentDefault
import dev.ddgrcf.sidekick.proto.v1.AgentDefaultResponse
import dev.ddgrcf.sidekick.proto.v1.ClearAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.GetMessagesResponse
import dev.ddgrcf.sidekick.proto.v1.GetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.SetAgentDefaultRequest
import dev.ddgrcf.sidekick.proto.v1.Message
import dev.ddgrcf.sidekick.proto.v1.Part
import dev.ddgrcf.sidekick.proto.v1.ProtocolVersion
import dev.ddgrcf.sidekick.proto.v1.Role
import dev.ddgrcf.sidekick.proto.v1.TextPart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class FrameCodecTest {
    @Test
    fun agentDefaultFramesRoundTrip() {
        val default = AgentDefault(tool = "pi", model = "openai/gpt-5", thinking_level = "xhigh")
        val frames = listOf(
            Frame(id = 1L, get_agent_default = GetAgentDefaultRequest(tool = "pi")),
            Frame(id = 2L, set_agent_default = SetAgentDefaultRequest(tool = "pi", model = default.model, thinking_level = default.thinking_level)),
            Frame(id = 3L, agent_default_resp = AgentDefaultResponse(default = default)),
            Frame(id = 4L, clear_agent_default = ClearAgentDefaultRequest(tool = "pi")),
        )
        for (frame in frames) {
            val normalized = frame.copy(version = ProtocolVersion.PROTOCOL_VERSION_2)
            val decoded = FrameCodec.decode(FrameCodec.encode(normalized))
            assertEquals(normalized, decoded)
        }
    }

    @Test
    fun smallFrameStaysUncompressedAndLargeFrameCompresses() {
        val small = Frame(id = 1L, ack = Ack())
        val smallBytes = FrameCodec.encode(small)
        assertFalse(
            smallBytes.size >= 2 && smallBytes[0] == 0x1f.toByte() && smallBytes[1] == 0x8b.toByte(),
        )
        assertEquals(1L, FrameCodec.decode(smallBytes)?.id)

        val msgs = (1..40).map { i ->
            Message(
                seq = i.toLong(),
                role = Role.ROLE_ASSISTANT,
                parts = listOf(
                    Part(
                        text = TextPart(
                            text = "Streaming message payload line for compression check. ".repeat(8),
                        ),
                    ),
                ),
            )
        }
        val large = Frame(
            version = ProtocolVersion.PROTOCOL_VERSION_2,
            id = 99L,
            messages = GetMessagesResponse(messages = msgs),
        )
        val rawSize = large.encode().size
        val encoded = FrameCodec.encode(large)
        assertTrue(encoded.size >= 2 && encoded[0] == 0x1f.toByte() && encoded[1] == 0x8b.toByte())
        assertTrue("Expected >3x ratio: raw=$rawSize gz=${encoded.size}", encoded.size * 3 < rawSize)

        val decoded = FrameCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(40, decoded!!.messages?.messages?.size)

        // Raw uncompressed protobuf remains accepted.
        val rawDecoded = FrameCodec.decode(large.encode())
        assertNotNull(rawDecoded)
        assertEquals(40, rawDecoded!!.messages?.messages?.size)
    }

    @Test
    fun rejectsOversizedDecompressedPayload() {
        val huge = ByteArray(8 * 1024 * 1024 + 64) { 0x41 }
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(huge) }
        assertNull(FrameCodec.decode(gzOut.toByteArray()))
    }

    @Test
    fun rpcClientSupportsPerRequestTimeoutOverride() = runBlocking {
        val neverAnswered = CompletableDeferred<Unit>()
        val client = RpcClient(timeoutMs = 60_000L) {
            neverAnswered.complete(Unit)
        }
        val err = runCatching {
            client.request(timeoutMs = 50L) { id -> Frame(id = id, ack = Ack()) }
        }.exceptionOrNull()
        assertTrue("expected RpcTimeoutException, got $err", err is RpcTimeoutException)
    }
}
