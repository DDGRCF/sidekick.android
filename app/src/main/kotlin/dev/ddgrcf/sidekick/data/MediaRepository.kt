package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.net.Uri
import dev.ddgrcf.sidekick.core.relay.RelaySocketManager
import dev.ddgrcf.sidekick.proto.v1.Frame
import dev.ddgrcf.sidekick.proto.v1.GetMediaRequest
import dev.ddgrcf.sidekick.proto.v1.MediaKind as ProtoMediaKind
import dev.ddgrcf.sidekick.proto.v1.UploadMediaRequest
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString

/** 共享缓存、分片传输及校验，不持有页面状态。 */
internal class MediaRepository(
    private val context: Context,
    private val socketManager: RelaySocketManager,
) {
    // 同一设备同一附件的预览和下载复用一次传输。固定数量的锁避免历史越长锁越多。
    // 约束整个仓库的并发。每个活动文件持有一个首块，后续所有文件共享分片预算。
    private val files = Semaphore(3)
    private val chunks = Semaphore(MEDIA_PIPELINE_CONCURRENCY)
    private val fetchLocks = Array(64) { Mutex() }

    private fun mediaKey(bridgeId: String, mediaId: String): String =
        UUID.nameUUIDFromBytes("$bridgeId\u0000$mediaId".toByteArray()).toString()

    fun getCachedMediaPath(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
    ): String? {
        if (mediaId.isBlank()) return null
        val safeId = mediaKey(bridgeId, mediaId)
        val ext = resolveMediaExtension(mimeType, filename)
        val cacheDir = File(context.cacheDir, "sidekick_media")
        val target = File(cacheDir, "$safeId.$ext")
        return if (target.exists() && target.length() > 0L && (expectedSizeBytes <= 0L || target.length() == expectedSizeBytes)) {
            target.absolutePath
        } else {
            null
        }
    }

    suspend fun fetchMedia(
        bridgeId: String,
        mediaId: String,
        mimeType: String,
        filename: String,
        expectedSizeBytes: Long = 0L,
        onProgress: ((downloadedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): File = withContext(Dispatchers.IO) {
        val safeId = mediaKey(bridgeId, mediaId)
        fetchLocks[safeId.hashCode() and 63].withLock {
            files.withPermit {
                fetchMediaLocked(bridgeId, mediaId, mimeType, filename, expectedSizeBytes, onProgress, safeId)
            }
        }
    }

    private suspend fun fetchMediaLocked(
        bridgeId: String, mediaId: String, mimeType: String, filename: String,
        expectedSizeBytes: Long, onProgress: ((Long, Long) -> Unit)?, safeId: String,
    ): File {
        val ext = resolveMediaExtension(mimeType, filename)
        val cacheDir = File(context.cacheDir, "sidekick_media").apply { mkdirs() }
        val target = File(cacheDir, "$safeId.$ext")
        val cachedLen = target.length()
        if (target.exists() && cachedLen > 0L && (expectedSizeBytes <= 0L || cachedLen == expectedSizeBytes)) {
            onProgress?.invoke(cachedLen, cachedLen)
            return target
        }

        val isLargeBinary = expectedSizeBytes >= 512L * 1024L ||
            ext == "apk" ||
            mimeType.equals("application/vnd.android.package-archive", ignoreCase = true) ||
            !mimeType.startsWith("image/", ignoreCase = true)
        val chunkLimit = if (isLargeBinary) LARGE_MEDIA_CHUNK_BYTES else MEDIA_CHUNK_BYTES

        val tmp = File(cacheDir, "$safeId.$ext.part")
        val checkpoint = File(cacheDir, "$safeId.$ext.offsets")
        var resumable = false
        return try {
            val firstResp = chunks.withPermit {
                socketManager.request(bridgeId) { id ->
                    Frame(id = id, get_media = GetMediaRequest(media_id = mediaId, offset = 0L, limit = chunkLimit))
                }.media ?: error("empty media response")
            }

            val firstBytes = firstResp.data_.toByteArray()
            val totalSize = firstResp.total_size.takeIf { it > 0L } ?: firstBytes.size.toLong()
            val expectedSha = firstResp.sha256_plain.toByteArray().takeIf { it.isNotEmpty() }

            check(totalSize > 0 && (expectedSizeBytes <= 0 || expectedSizeBytes == totalSize)) { tr(R.string.docklet_attachment_size_mismatch) }
            check(firstBytes.size.toLong() == minOf(totalSize, chunkLimit.toLong())) { tr(R.string.docklet_first_attachment_chunk_is_incomplete) }
            val signature = expectedSha?.joinToString("") { "%02x".format(it) }
            val version = "$signature:$totalSize:$chunkLimit"
            val saved = if (signature != null && tmp.length() == totalSize && checkpoint.isFile) {
                checkpoint.readLines()
            } else emptyList()
            val completed = if (saved.firstOrNull() == version) saved.drop(1).mapNotNull { it.toLongOrNull() }.toSet()
                else emptySet()
            if (signature != null && completed.isEmpty()) checkpoint.writeText(version + "\n")
            resumable = signature != null
            RandomAccessFile(tmp, "rw").use { raf ->
                if (totalSize > 0L) {
                    raf.setLength(totalSize)
                }
                if (firstBytes.isNotEmpty()) {
                    raf.seek(0L)
                    raf.write(firstBytes)
                }
                val progress = DownloadBytes(totalSize, onProgress)
                progress.add(firstBytes.size.toLong())

                if (!firstResp.eof && firstBytes.isNotEmpty() && totalSize > firstResp.next_offset) {
                    val fileMutex = Mutex()
                    val chunkStep = chunkLimit.toLong()
                    val nextOffset = AtomicLong(firstResp.next_offset)
                    val count = (totalSize - firstResp.next_offset + chunkStep - 1) / chunkStep
                    coroutineScope {
                        repeat(minOf(count, MEDIA_PIPELINE_CONCURRENCY.toLong()).toInt()) {
                            launch {
                                while (true) {
                                    val chunkOff = nextOffset.getAndAdd(chunkStep)
                                    if (chunkOff >= totalSize) break
                                    val expected = minOf(chunkStep, totalSize - chunkOff)
                                    if (chunkOff in completed) {
                                        progress.add(expected)
                                        continue
                                    }
                                    chunks.withPermit {
                                        val resp = socketManager.request(bridgeId) { id ->
                                            Frame(
                                                id = id,
                                                get_media = GetMediaRequest(
                                                    media_id = mediaId,
                                                    offset = chunkOff,
                                                    limit = chunkLimit,
                                                ),
                                            )
                                        }.media ?: error("empty media chunk at $chunkOff")
                                        val bytes = resp.data_.toByteArray()
                                        check(bytes.size.toLong() == expected) { tr(R.string.docklet_incomplete_attachment_chunk) }
                                        if (bytes.isNotEmpty()) {
                                            fileMutex.withLock {
                                                raf.seek(chunkOff)
                                                raf.write(bytes)
                                                if (resumable) checkpoint.appendText("$chunkOff\n")
                                            }
                                            progress.add(bytes.size.toLong())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                check(progress.complete) { tr(R.string.docklet_incomplete_attachment_transfer) }
                raf.fd.sync()
            }

            if (expectedSha != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(64 * 1024)
                FileInputStream(tmp).use { fis ->
                    while (true) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        digest.update(buf, 0, n)
                    }
                }
                val actualSha = digest.digest()
                if (!actualSha.contentEquals(expectedSha)) {
                    resumable = false
                    error("media sha256 mismatch")
                }
            }
            check(tmp.renameTo(target)) { tr(R.string.docklet_could_not_write_to_the_cache) }
            checkpoint.delete()
            target
        } catch (t: Throwable) {
            if (!resumable && t !is kotlinx.coroutines.CancellationException) {
                tmp.delete()
                checkpoint.delete()
            }
            throw t
        }
    }

    suspend fun uploadMedia(
        bridgeId: String,
        sid: String,
        kind: String,
        mimeType: String,
        filename: String,
        uriString: String,
        onProgress: (Int) -> Unit = {},
        groupId: String = "",
        groupReceipt: GroupUploadReceipt? = null,
    ): String = withContext(Dispatchers.IO) {
        require(sid.isNotBlank() xor groupId.isNotBlank())
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(MEDIA_CHUNK_BYTES)
        var totalSize = 0L
        openAttachmentStream(uriString).use { input ->
            while (true) {
                ensureActive()
                val n = input.read(buf)
                if (n <= 0) break
                totalSize += n
                require(totalSize <= MAX_UPLOAD_MEDIA_BYTES) { tr(R.string.docklet_attachments_must_be_16_mib_or) }
                digest.update(buf, 0, n)
            }
        }
        require(totalSize > 0L) { tr(R.string.docklet_the_attachment_is_empty_or_unreadable) }

        val shaBytes = digest.digest().toByteString()
        if (groupId.isNotEmpty()) {
            groupReceipt?.find(bridgeId, groupId, shaBytes)?.let { return@withContext it }
        }
        val uploadId = UUID.randomUUID().toString()
        val protoKind = when (kind.lowercase()) {
            "image" -> ProtoMediaKind.MEDIA_KIND_IMAGE
            "video" -> ProtoMediaKind.MEDIA_KIND_VIDEO
            "audio" -> ProtoMediaKind.MEDIA_KIND_AUDIO
            else -> ProtoMediaKind.MEDIA_KIND_UNSPECIFIED
        }

        var offset = 0L
        var committedPath: String? = null
        var lastUpdate = 0L
        openAttachmentStream(uriString).use { input ->
            while (offset < totalSize) {
                ensureActive()
                val n = input.read(buf)
                if (n <= 0) break
                val nextOffset = offset + n
                val eof = nextOffset >= totalSize
                val resp = socketManager.request(bridgeId) { id ->
                    Frame(
                        id = id,
                        upload_media = UploadMediaRequest(
                            upload_id = uploadId,
                            session_id = sid,
                            group_id = groupId,
                            kind = protoKind,
                            mime_type = mimeType,
                            filename = filename,
                            total_size = totalSize,
                            offset = offset,
                            data_ = buf.toByteString(0, n),
                            eof = eof,
                            sha256_plain = if (eof) shaBytes else okio.ByteString.EMPTY,
                        ),
                    )
                }.upload_media_resp ?: error("empty upload response")
                if (groupId.isNotEmpty()) {
                    require(resp.upload_id == uploadId && resp.next_offset == nextOffset && resp.committed == eof)
                }
                if (eof) {
                    require(resp.committed) { "media upload not committed" }
                    committedPath = if (groupId.isEmpty()) {
                        require(resp.rel_path.startsWith(".docklet/attachments/")) { tr(R.string.docklet_update_bridge_before_uploading_attachments_again) }
                        resp.rel_path
                    } else {
                        require(resp.sha256_plain == shaBytes && resp.rel_path.isEmpty() && resp.media_id.startsWith("agf-"))
                        groupReceipt?.save(bridgeId, groupId, shaBytes, resp.media_id)
                        resp.media_id
                    }
                }
                offset = nextOffset
                val now = android.os.SystemClock.elapsedRealtime()
                if (eof || now - lastUpdate >= 300L) {
                    lastUpdate = now
                    onProgress(((offset * 100) / totalSize).toInt().coerceIn(0, 100))
                }
            }
        }
        committedPath ?: error("media upload incomplete")
    }

    private fun openAttachmentStream(uriString: String): InputStream {
        if (uriString.startsWith("/")) {
            return File(uriString).inputStream()
        }
        return context.contentResolver.openInputStream(Uri.parse(uriString))
            ?: error(tr(R.string.docklet_could_not_open_attachment, uriString))
    }

    private fun resolveMediaExtension(mimeType: String, filename: String): String {
        val rawExt = filename.substringAfterLast('.', "").lowercase()
        if (rawExt in SUPPORTED_MEDIA_EXTENSIONS) {
            return rawExt
        }
        val m = mimeType.lowercase()
        return when {
            m.contains("android.package-archive") -> "apk"
            m.contains("zip") -> "zip"
            m.contains("pdf") -> "pdf"
            m.contains("png") -> "png"
            m.contains("webp") -> "webp"
            m.contains("gif") -> "gif"
            m.contains("mp4") -> "mp4"
            m.contains("quicktime") -> "mov"
            m.contains("webm") -> "webm"
            m.contains("matroska") -> "mkv"
            m.contains("mpeg") -> "mp3"
            m.contains("mp4a") || m.contains("aac") -> "m4a"
            m.contains("wav") -> "wav"
            m.contains("opus") -> "opus"
            m.contains("ogg") -> "ogg"
            m.contains("flac") -> "flac"
            else -> "bin"
        }
    }

    private companion object {
        private const val MEDIA_CHUNK_BYTES = 262_144
        private const val LARGE_MEDIA_CHUNK_BYTES = 1_048_576
        private const val MEDIA_PIPELINE_CONCURRENCY = 4
        private const val MAX_UPLOAD_MEDIA_BYTES = 16L * 1024 * 1024
        private val SUPPORTED_MEDIA_EXTENSIONS = setOf(
            "png", "jpg", "jpeg", "webp", "gif", "heic", "heif", "avif", "bmp",
            "html", "htm", "xhtml", "svg", "md", "markdown",
            "mp4", "mov", "webm", "mkv",
            "mp3", "m4a", "wav", "ogg", "opus", "aac", "flac",
            "apk", "zip", "pdf",
        )
    }
}


/** Account for every chunk, including resumed chunks without a UI observer. */
internal class DownloadBytes(
    private val total: Long,
    private val notify: ((Long, Long) -> Unit)?,
    private val clock: () -> Long = { android.os.SystemClock.elapsedRealtime() },
) {
    private var received = 0L
    private var lastUpdate: Long? = null
    val complete: Boolean get() = synchronized(this) { received == total }

    @Synchronized
    fun add(bytes: Long) {
        received += bytes
        if (notify == null) return
        val now = clock()
        if (received < total && lastUpdate?.let { now - it < 120L } == true) return
        lastUpdate = now
        notify(received.coerceAtMost(total), total)
    }
}
