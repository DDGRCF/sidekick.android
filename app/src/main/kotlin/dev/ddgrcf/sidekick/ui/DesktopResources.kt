package dev.ddgrcf.sidekick.ui

import android.media.MediaCodecInfo
import android.os.Build
import dev.ddgrcf.sidekick.SidekickApp
import kotlinx.coroutines.*
import org.webrtc.*

/** One idle owner. An expiry scheduled for an old entry cannot evict a new one. */
internal class DesktopIdleSlot<T : Any>(
    private val scope: CoroutineScope,
    private val release: (T) -> Unit,
) {
    private var idle: T? = null
    private var expiry: Job? = null

    @Synchronized fun take(): T? {
        expiry?.cancel()
        expiry = null
        return idle.also { idle = null }
    }

    @Synchronized fun put(value: T) {
        trim()
        idle = value
        expiry = scope.launch {
            delay(20_000)
            val old = synchronized(this@DesktopIdleSlot) {
                if (expiry !== coroutineContext.job) return@launch
                expiry = null
                idle.also { idle = null }
            }
            old?.let(release)
        }
    }

    @Synchronized fun trim() {
        take()?.let { scope.launch { release(it) } }
    }
}

// Prefer a hardware decoder advertising low latency. Keep the SDK's software
// fallback and use its normal codec selection on devices without that feature.
private class DesktopDecoders(context: EglBase.Context) : VideoDecoderFactory {
    private val default = DefaultVideoDecoderFactory(context)
    private val lowLatency = if (Build.VERSION.SDK_INT >= 30) {
        HardwareVideoDecoderFactory(context) { info ->
            info.isHardwareAccelerated && info.supportedTypes.any { type ->
                type.equals("video/avc", true) && runCatching {
                    info.getCapabilitiesForType(type).isFeatureSupported(
                        MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency,
                    )
                }.getOrDefault(false)
            }
        }
    } else null

    override fun getSupportedCodecs(): Array<VideoCodecInfo> = default.supportedCodecs

    override fun createDecoder(info: VideoCodecInfo): VideoDecoder? {
        if (info.name.equals("H264", true)) {
            val preferred = lowLatency?.createDecoder(info)
            if (preferred != null) {
                val fallback = SoftwareVideoDecoderFactory().createDecoder(info)
                    ?: PlatformSoftwareVideoDecoderFactory(eglContext).createDecoder(info)
                if (fallback != null) return VideoDecoderFallback(fallback, preferred)
                return preferred
            }
        }
        return default.createDecoder(info)
    }

    private val eglContext = context
}

internal class DesktopResources private constructor(val root: EglBase, val factory: PeerConnectionFactory) {
    private fun dispose() {
        factory.dispose()
        root.release()
    }

    fun recycle(healthy: Boolean) {
        if (healthy) cache.put(this) else dispose()
    }

    companion object {
        private val cache = DesktopIdleSlot(CoroutineScope(SupervisorJob() + Dispatchers.Default), DesktopResources::dispose)

        fun acquire(app: SidekickApp): DesktopResources {
            app.releaseIdleVideo = cache::trim
            cache.take()?.let { return it }
            val root = EglBase.create()
            return try {
                val factory = PeerConnectionFactory.builder()
                    .setVideoDecoderFactory(DesktopDecoders(root.eglBaseContext))
                    .createPeerConnectionFactory()
                DesktopResources(root, factory)
            } catch (e: Throwable) {
                root.release()
                throw e
            }
        }
    }
}
