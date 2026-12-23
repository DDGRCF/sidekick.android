// 2026-12-22 从视频媒体段读取 MID，禁止向 WebRTC JNI 传空标识。
package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.os.SystemClock
import dev.ddgrcf.sidekick.SidekickApp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.*

internal fun videoOnlyOffer(offer: String, pointer: Boolean = false): Boolean {
    val lines = offer.lineSequence().map { it.trim() }.toList()
    val media = lines.filter { it.startsWith("m=") }
    return offer.length <= 32768 && lines.firstOrNull() == "v=0" &&
        media.firstOrNull()?.startsWith("m=video ") == true &&
        media.size == (if (pointer) 2 else 1) &&
        (!pointer || media.last().matches(Regex("m=application [0-9]+ UDP/DTLS/SCTP webrtc-datachannel"))) &&
        "a=sendonly" in lines.takeWhile { !it.startsWith("m=application ") } &&
        lines.none { it == "a=sendrecv" || it == "a=recvonly" }
}

/** v5 仅转发第零条媒体的候选，后续数据通道的 MID 不属于视频。 */
internal fun desktopVideoMid(offer: String): String {
    val mid = offer.lineSequence().map { it.trim() }
        .dropWhile { !it.startsWith("m=") }.drop(1).takeWhile { !it.startsWith("m=") }
        .filter { it.startsWith("a=mid:") }.singleOrNull()?.removePrefix("a=mid:")
    check(!mid.isNullOrEmpty() && mid.all { it in '!'..'~' }) { tr(R.string.docklet_invalid_video_channel_id) }
    return mid
}

private object RtcRuntime {
    private var initialized = false

    @Synchronized
    fun start(context: Context) {
        if (initialized) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                .createInitializationOptions(),
        )
        initialized = true
    }
}

private class DescriptionCallback : SdpObserver {
    val done = CompletableDeferred<SessionDescription?>()
    override fun onCreateSuccess(description: SessionDescription) { done.complete(description) }
    override fun onSetSuccess() { done.complete(null) }
    override fun onCreateFailure(message: String) { done.completeExceptionally(IllegalStateException(tr(R.string.docklet_could_not_create_video_answer))) }
    override fun onSetFailure(message: String) { done.completeExceptionally(IllegalStateException(tr(R.string.docklet_video_format_negotiation_failed))) }
}

/** One receiver per foreground preview. No camera, microphone, outgoing track or ICE server. */
internal class DesktopReceiver(
    private val renderer: SurfaceViewRenderer,
    private val pointer: Boolean,
    private val onAspect: (Float) -> Unit,
) : PeerConnection.Observer {
    private var resources: DesktopResources? = null
    private var peer: PeerConnection? = null
    private val candidates = DesktopCandidates()
    val changes = Channel<Unit>(Channel.CONFLATED)
    @Volatile var gathered = false
        private set
    fun drainIce() = candidates.drain()
    private lateinit var videoMid: String

    /** 仅在远端描述和本地应答均设置成功后接收候选。 */
    fun addIce(values: List<String>) {
        check(values.size <= 32) { tr(R.string.docklet_too_many_network_candidates) }
        for (candidate in values) {
            check(validCandidate(candidate) && peer?.addIceCandidate(IceCandidate(videoMid, 0, candidate)) == true) {
                tr(R.string.docklet_invalid_network_candidate)
            }
        }
    }
    @Volatile var failed = false
        private set
    @Volatile var lastFrameMs = 0L
        private set

    suspend fun open(): Boolean {
        val context = renderer.context.applicationContext
        withContext(Dispatchers.Default) {
            RtcRuntime.start(context)
            resources = DesktopResources.acquire(context as SidekickApp)
        }
        val shared = checkNotNull(resources)
        renderer.init(shared.root.eglBaseContext, object : RendererCommon.RendererEvents {
            override fun onFirstFrameRendered() = Unit
            override fun onFrameResolutionChanged(width: Int, height: Int, rotation: Int) {
                if (width <= 0 || height <= 0) return
                val aspect = if (rotation % 180 == 0) width.toFloat() / height else height.toFloat() / width
                renderer.post { if (renderer.isAttachedToWindow) onAspect(aspect) }
            }
        })
        renderer.setEnableHardwareScaler(true)
        renderer.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FIT)
        return withContext(Dispatchers.Default) { createPeer(shared.factory) }
    }

    private fun createPeer(rtc: PeerConnectionFactory): Boolean {
        val configuration = PeerConnection.RTCConfiguration(emptyList()).apply {
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        peer = checkNotNull(rtc.createPeerConnection(configuration, this)) { tr(R.string.docklet_could_not_create_video_connection) }
        return rtc.getRtpReceiverCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO).codecs.any {
            it.name.equals("H264", true) && it.parameters["packetization-mode"] == "1" &&
                it.parameters["profile-level-id"]?.matches(Regex("42[ec]0(1f|[2-9a-f][0-9a-f])", RegexOption.IGNORE_CASE)) == true
        }
    }

    /** 在进入原生协商之前验证视频通道标识。 */
    suspend fun answer(offer: String): String {
        check(videoOnlyOffer(offer, pointer)) { tr(R.string.docklet_the_computer_s_screen_sharing_channel) }
        videoMid = desktopVideoMid(offer)
        val rtc = checkNotNull(peer)
        val remote = DescriptionCallback()
        rtc.setRemoteDescription(remote, SessionDescription(SessionDescription.Type.OFFER, offer))
        remote.done.await()
        val create = DescriptionCallback()
        rtc.createAnswer(create, MediaConstraints())
        val local = DescriptionCallback()
        rtc.setLocalDescription(local, checkNotNull(create.done.await()))
        local.done.await()
        return checkNotNull(create.done.await()).description
    }

    @Volatile private var texture = false
    suspend fun statistics(): VideoSample? {
        if (closing) return null
        val rtc = peer ?: return null
        val stats = CompletableDeferred<VideoSample?>()
        rtc.getStats(RTCStatsCollectorCallback { report -> stats.complete(report.videoSample(texture)) })
        return withTimeoutOrNull(800) { stats.await() }
    }

    override fun onTrack(transceiver: RtpTransceiver) {
        val video = transceiver.receiver.track() as? VideoTrack ?: return
        video.addSink { frame ->
            if (closing) return@addSink
            val first = lastFrameMs == 0L
            lastFrameMs = SystemClock.elapsedRealtime()
            if (first) changes.trySend(Unit)
            // EglRenderer retains the latest pending frame. Never convert textures to I420 here.
            texture = frame.buffer is VideoFrame.TextureBuffer
            renderer.onFrame(frame)
        }
    }

    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
        if (state == PeerConnection.IceGatheringState.COMPLETE) {
            gathered = true
            changes.trySend(Unit)
        }
    }
    override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
        if (!closing && (state == PeerConnection.PeerConnectionState.FAILED || state == PeerConnection.PeerConnectionState.CLOSED)) {
            failed = true
            changes.trySend(Unit)
        }
    }
    override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
    override fun onIceCandidate(candidate: IceCandidate) {
        if (!closing && candidate.sdpMLineIndex == 0 && candidates.add(candidate.sdp)) changes.trySend(Unit)
    }
    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
    override fun onAddStream(stream: MediaStream) = Unit
    override fun onRemoveStream(stream: MediaStream) = Unit
    @Volatile private var closing = false
    private val mouse = java.util.concurrent.atomic.AtomicReference<DataChannel?>()
    @Volatile var inputs = 0
        private set
    val pointerReady get() = mouse.get()?.state() == DataChannel.State.OPEN

    override fun onDataChannel(channel: DataChannel) {
        val flags = channel.label().removePrefix("input-").toIntOrNull()
        if (!pointer || flags == null || flags !in 0..7 || channel.label() != "input-$flags" ||
            !mouse.compareAndSet(null, channel)
        ) {
            channel.dispose()
            return
        }
        inputs = flags
        changes.trySend(Unit)
    }

    private val batch = MouseBatch(::writePointer)
    private var scheduled = false
    private val flush = Runnable {
        scheduled = false
        batch.flush()
    }

    fun sendPointer(command: String) {
        if (!closing && batch.add(command) && !scheduled) {
            scheduled = true
            renderer.postOnAnimation(flush)
        }
    }

    private fun writePointer(command: String) {
        if (closing) return
        val channel = mouse.get() ?: return
        if (command.startsWith("m ") && channel.bufferedAmount() > 512) return
        if (channel.state() != DataChannel.State.OPEN || (command != "u" && channel.bufferedAmount() > 4096) ||
            !channel.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(command.toByteArray()), false))
        ) failed = true
    }
    override fun onRenegotiationNeeded() = Unit

    suspend fun close() = withContext(NonCancellable) {
        if (closing) return@withContext
        closing = true
        renderer.removeCallbacks(flush)
        withContext(Dispatchers.Default) {
            peer?.close()
            mouse.getAndSet(null)?.dispose()
            peer?.dispose()
            // WebRTC release waits for the EGL thread. Keep this off the UI thread.
            resources?.let { shared ->
                renderer.release()
                shared.recycle(lastFrameMs > 0L)
                resources = null
            }
        }
    }
}
