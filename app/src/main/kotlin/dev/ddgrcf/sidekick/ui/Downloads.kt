package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.vm.DOWNLOAD_FILE_LIMIT
import dev.ddgrcf.sidekick.vm.FileDownloadUi
import dev.ddgrcf.sidekick.vm.MAX_DOWNLOAD_BYTES
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DownloadRequest(
    val bridge: String, val session: String, val name: String,
    val mediaId: String = "", val path: String = "", val cwd: String = "",
    val mime: String = "", val size: Long = 0, val hash: String = "", val remoteSid: String = "",
) {
    val key by lazy { java.util.UUID.nameUUIDFromBytes(Json.encodeToString(this).toByteArray()).toString() }
}

@Serializable
data class DownloadRecord(
    val request: DownloadRequest, val uri: String = "", val message: String = "",
    val cache: String = "",
    val savedBytes: Long = 0,
    val outsideWorkspace: Boolean = false,
) {
    val key get() = request.key
}

enum class DownloadPhase { OTHER, DOWNLOADING, SAVING }

data class DownloadRow(
    val record: DownloadRecord,
    val progress: FileDownloadUi,
    val status: String,
    val phase: DownloadPhase = DownloadPhase.OTHER,
) {
    val request get() = record.request
    val key get() = record.key
}

// 进程重启或从历史恢复时 sid 会改变，工作站和绝对路径才标识链接目标。
internal fun DownloadRequest.workspaceTarget(): String? {
    val absolute = when {
        path.isBlank() -> return null
        path.startsWith('/') -> path
        cwd.startsWith('/') -> "${cwd.trimEnd('/')}/$path"
        else -> return null
    }
    // 工作站路径可能包含符号链接，不能在手机上折叠 ".."。
    if ("//" !in absolute && "/./" !in absolute) return absolute
    return absolute.split('/').filter { it.isNotEmpty() && it != "." }.joinToString("/", prefix = "/")
}

internal fun DownloadRequest.matchesLink(other: DownloadRequest): Boolean {
    if (bridge != other.bridge || path.isBlank() || other.path.isBlank()) return false
    val target = workspaceTarget()
    return if (target != null) target == other.workspaceTarget() else key == other.key
}

// 队列只在主线程启动。检查副本会挂起，返回后要重新核对任务，避免两个点击依次启动下载。
internal suspend fun <T : Any> DownloadRequest.openWorkspaceCopy(
    rows: () -> List<DownloadRow>,
    jobs: Map<String, Job>,
    enqueue: (DownloadRequest) -> Unit,
    local: suspend (DownloadRecord) -> T?,
): T? {
    fun matches() = rows().filter { it.request.matchesLink(this) }
    val apk = isApkMedia(mime, name)
    val candidates = matches()
    var pending = candidates.firstOrNull { it.progress.active }
    if (pending == null) {
        for (candidate in candidates) {
            val record = candidate.record
            if (record.cache.isEmpty() && record.uri.isEmpty()) continue
            val copy = local(record)
            val current = matches()
            pending = current.firstOrNull { it.progress.active }
            if (pending != null) break
            // 用户可能在校验期间删除记录或退出账号，不要重新创建任务。
            if (current.firstOrNull() !== candidates.first() || current.none { it === candidate }) return null
            if (copy != null) return copy
        }
    }
    if (pending == null) enqueue(this)
    // 安装包需要用户主动确认。离开页面只取消等待，不中断应用级下载。
    if (apk) return null
    val taskKey = pending?.key ?: key
    val task = jobs[taskKey] ?: return null
    task.join()
    if (task.isCancelled) return null
    val saved = matches().firstOrNull { it.key == taskKey && !it.progress.active } ?: return null
    return local(saved.record)?.takeIf { matches().any { it === saved } }
}

// 只读本地元数据，既不重传文件也不在每次点击时重新计算大文件哈希。
internal fun DownloadRecord.localCopy(
    savedSize: (String) -> Long?,
    cacheUri: (File) -> String?,
): String? {
    fun valid(bytes: Long) = bytes > 0 && (savedBytes <= 0 || savedBytes == bytes)
    fun cached(): String? {
        if (cache.isBlank()) return null
        val file = File(cache)
        return if (file.isFile && file.canRead() && valid(file.length())) cacheUri(file) else null
    }
    // 安装器需要可转授的读取权限，优先用应用自己的 FileProvider。
    val apk = isApkMedia(request.mime, request.name)
    if (apk) cached()?.let { return it }
    if (uri.isNotBlank() && savedSize(uri)?.let(::valid) == true) return uri
    return if (apk) null else cached()
}

@Singleton
class Downloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: SessionRepository,
) {
    private val prefs = context.getSharedPreferences("download_history", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val slots = Semaphore(3)
    private val jobs = mutableMapOf<String, Job>()
    private val state = MutableStateFlow<List<DownloadRow>>(emptyList())
    val rows = state.asStateFlow()
    // Transient events only. Restoring download history must never replay old failures.
    private val notices = MutableSharedFlow<DownloadNotice>(
        extraBufferCapacity = 8, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    internal val notifications = notices.asSharedFlow()

    private fun notifyDownload(key: String, message: String? = null) {
        val row = state.value.find { it.key == key } ?: return
        notices.tryEmit(DownloadNotice(row, message))
    }

    private val writes = Channel<List<DownloadRow>>(Channel.CONFLATED)
    private val restored = CompletableDeferred<Unit>()
    private var cleared = false

    init {
        scope.launch(Dispatchers.IO) {
            for (snapshot in writes) {
                prefs.edit().putString("items", Json.encodeToString(snapshot.map { it.record })).apply()
            }
        }
        scope.launch {
            val history = withContext(Dispatchers.IO) {
                val records = runCatching {
                    Json.decodeFromString<List<DownloadRecord>>(prefs.getString("items", "[]")!!)
                }.getOrDefault(emptyList())
                records.map { r ->
                    DownloadRow(r, FileDownloadUi(name = r.request.name, relPath = r.request.path,
                        error = if (r.outsideWorkspace) OUTSIDE_WORKSPACE else null,
                        localPath = r.cache.takeIf { File(it).isFile }.orEmpty()),
                        if (r.outsideWorkspace) OUTSIDE_WORKSPACE else if (r.uri.isEmpty()) tr(R.string.docklet_paused) else r.message)
                }
            }
            if (!cleared) state.update { current -> (current + history).distinctBy { it.key } }
            restored.complete(Unit)
            persist()
        }
    }

    fun clearAccount() {
        cleared = true
        jobs.keys.toList().forEach { key ->
            jobs.remove(key)?.cancel()
            cancelTransferNotification(context, key)
        }
        state.value = emptyList()
        writes.trySend(emptyList())
    }

    private fun persist() {
        if (restored.isCompleted) writes.trySend(state.value)
    }

    private fun replace(key: String, change: (DownloadRow) -> DownloadRow) {
        state.update { list -> list.map { if (it.key == key) change(it) else it } }
    }

    // The attachment list can include other conversations. Report to the initiating window.
    fun saveCopy(row: DownloadRow, destination: android.net.Uri, onResult: (String) -> Unit) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val resolver = context.contentResolver
                    val source = checkNotNull(localUri(row.record))
                    if (source == destination) return@withContext
                    checkNotNull(resolver.openInputStream(source)).use { input ->
                        checkNotNull(resolver.openOutputStream(destination)).use { output ->
                            check(input.copyTo(output) > 0)
                        }
                    }
                }
                if (row.record.uri.isEmpty()) {
                    runCatching { context.contentResolver.takePersistableUriPermission(destination, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    replace(row.key) { it.copy(record = it.record.copy(uri = destination.toString(), message = tr(R.string.docklet_saved)), status = tr(R.string.docklet_saved), phase = DownloadPhase.OTHER) }
                    persist()
                }
                onResult(tr(R.string.docklet_saved))
            } catch (e: IOException) {
                onResult(tr(R.string.docklet_could_not_save_check_the_file))
            } catch (e: SecurityException) {
                onResult(tr(R.string.docklet_no_file_access_permission))
            } catch (e: IllegalStateException) {
                onResult(tr(R.string.docklet_file_unavailable))
            }
        }
    }

    fun clearCompleted(keys: Set<String>) {
        state.update { rows -> rows.filterNot { it.key in keys && it.record.uri.isNotEmpty() && !it.progress.active } }
        persist()
    }

    fun remove(row: DownloadRow) {
        jobs.remove(row.key)?.cancel()
        cancelTransferNotification(context, row.key)
        state.update { list -> list.filterNot { it.key == row.key } }
        persist()
    }

    fun pause(row: DownloadRow) {
        jobs.remove(row.key)?.cancel() ?: return
        cancelTransferNotification(context, row.key)
        replace(row.key) { it.copy(status = tr(R.string.docklet_paused), phase = DownloadPhase.OTHER, progress = it.progress.copy(active = false)) }
    }

    // 只给聊天链接复用已下载的副本。显式下载、重试仍走 start。
    internal suspend fun openWorkspaceLink(req: DownloadRequest): Uri? {
        restored.await()
        return req.openWorkspaceCopy({ state.value }, jobs, ::start, ::localUri)
    }

    internal suspend fun localUri(record: DownloadRecord): Uri? =
        withContext(Dispatchers.IO) {
            record.localCopy(
                savedSize = { raw ->
                    runCatching {
                        context.contentResolver.openAssetFileDescriptor(Uri.parse(raw), "r")?.use { fd ->
                            if (fd.length >= 0) fd.length
                            else fd.createInputStream().use { if (it.read() < 0) 0L else record.savedBytes.coerceAtLeast(1L) }
                        }
                    }.getOrNull()
                },
                cacheUri = { file ->
                    runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()
                    }.getOrNull()
                },
            )?.let(Uri::parse)
        }

    fun start(req: DownloadRequest) {
        val key = req.key
        if (jobs.containsKey(key) || req.bridge.isBlank()) return
        if (req.path.isNotBlank() && state.value.any { it.progress.active && it.request.matchesLink(req) }) return
        val initial = FileDownloadUi(active = true, name = req.name, total = req.size, relPath = req.path)
        val record = DownloadRecord(req)
        state.update { list -> listOf(DownloadRow(record, initial, tr(R.string.docklet_queued))) + list.filterNot { it.key == key } }
        persist()
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = currentCoroutineContext().job
            try {
                slots.withPermit {
                    var last = 0L
                    var previous = 0L
                    val samplingLock = Any()
                    val progress: (Long, Long) -> Unit = { done, total ->
                        synchronized(samplingLock) {
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (owner.isActive && done >= previous && (now - last >= 300 || done == total)) {
                                val rate = if (last == 0L) 0 else (done - previous).coerceAtLeast(0) * 1000 / (now - last).coerceAtLeast(1)
                                previous = done
                                last = now
                                replace(key) { it.copy(status = tr(R.string.docklet_downloading), phase = DownloadPhase.DOWNLOADING, progress = initial.copy(bytes = done, total = total, bytesPerSec = rate)) }
                                notifyTransferProgress(context, key, req.name, done, total, rate, req.bridge, req.session)
                            }
                        }
                    }
                    var retries = 0
                    suspend fun fetch(): File {
                        while (true) {
                            previous = 0
                            last = 0
                            replace(key) { it.copy(status = tr(R.string.docklet_connecting), phase = DownloadPhase.OTHER) }
                            try {
                                return withContext(Dispatchers.IO) {
                                    if (req.path.isEmpty()) repo.fetchMedia(req.bridge, req.mediaId, req.mime, req.name, req.size, progress)
                                    else workspace(req, progress)
                                }
                            } catch (e: Exception) {
                                if (isWorkspaceDenial(e.message.orEmpty())) throw e
                                if (e !is IOException && e !is dev.ddgrcf.sidekick.core.relay.RelayTransientDisconnectException) throw e
                                if (++retries > 3) throw e
                                replace(key) { it.copy(status = tr(R.string.docklet_waiting_to_retry_3, retries), phase = DownloadPhase.OTHER) }
                                delay(1000L shl retries)
                            }
                        }
                    }
                    val file = fetch()
                    replace(key) { it.copy(status = tr(R.string.docklet_saving), phase = DownloadPhase.SAVING) }
                    val savedBytes = withContext(Dispatchers.IO) {
                        check(req.size <= 0 || file.length() == req.size) { tr(R.string.docklet_file_size_mismatch) }
                        if (req.hash.isNotBlank()) {
                            val digest = MessageDigest.getInstance("SHA-256")
                            file.inputStream().use { input ->
                                val buffer = ByteArray(65536)
                                while (true) {
                                    ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    digest.update(buffer, 0, count)
                                }
                            }
                            if (!digest.digest().joinToString("") { "%02x".format(it) }.equals(req.hash, true)) {
                                file.delete()
                                error(tr(R.string.docklet_file_verification_failed))
                            }
                        }
                        file.length()
                    }
                    // 系统目录写入失败也保留已校验的缓存，下次点链接即可直接打开。
                    val cached = record.copy(cache = file.path, savedBytes = savedBytes)
                    if (android.os.Build.VERSION.SDK_INT < 29) {
                        val msg = tr(R.string.docklet_cached_choose_a_save_location_in)
                        replace(key) { it.copy(record = cached, status = msg, phase = DownloadPhase.OTHER,
                            progress = it.progress.copy(active = false, localPath = file.path)) }
                        persist()
                        notifyDownload(key, msg)
                        return@withPermit
                    }
                    val (msg, uri) = saveMediaToPublicStorageResult(context, file, inferMediaMime(req.name, req.mime), req.name)
                    if (uri == null) {
                        replace(key) { it.copy(record = cached, progress = it.progress.copy(localPath = file.path)) }
                        persist()
                        error(msg)
                    }
                    replace(key) { it.copy(record = cached.copy(uri = uri, message = msg),
                        status = msg, phase = DownloadPhase.OTHER, progress = it.progress.copy(active = false, localPath = file.path)) }
                    persist()
                    notifyDownload(key)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                val error = humanizeTransferError(e.message ?: tr(R.string.docklet_download_failed))
                val blocked = isWorkspaceDenial(error)
                replace(key) { it.copy(record = it.record.copy(outsideWorkspace = blocked),
                    status = error, phase = DownloadPhase.OTHER, progress = it.progress.copy(active = false, error = error)) }
                if (blocked) persist()
                notifyDownload(key)
            } finally {
                if (jobs[key] === owner) {
                    jobs.remove(key)
                    cancelTransferNotification(context, key)
                }
            }
        }
        jobs[key] = job
        job.start()
    }

    private suspend fun workspace(req: DownloadRequest, progress: (Long, Long) -> Unit): File {
        val dir = File(context.cacheDir, "sidekick_media/${req.key}").apply { mkdirs() }
        val target = File(dir, safeDisplayName(req.name))
        val tmp = File.createTempFile("pull", ".part", dir)
        try {
            tmp.outputStream().use { output ->
                var size: Long? = null
                var offset = 0L
                do {
                    currentCoroutineContext().ensureActive()
                    val part = repo.readFile(req.bridge, req.remoteSid.ifBlank { req.session }, req.path, offset, DOWNLOAD_FILE_LIMIT, req.cwd)
                    val bytes = part.data_.toByteArray()
                    check(part.total_size <= MAX_DOWNLOAD_BYTES && offset + bytes.size <= MAX_DOWNLOAD_BYTES) { tr(R.string.docklet_file_exceeds_512_mib) }
                    check(!part.truncated) { tr(R.string.docklet_host_does_not_support_this_size) }
                    if (size == null) {
                        size = part.total_size
                        check(dir.usableSpace > part.total_size * 2) { tr(R.string.docklet_not_enough_storage) }
                    }
                    check(size == part.total_size) { tr(R.string.docklet_file_changed_download_it_again) }
                    check(bytes.isNotEmpty()) { tr(R.string.docklet_file_is_empty_or_transfer_was) }
                    output.write(bytes)
                    offset += bytes.size
                    progress(offset, part.total_size)
                    if (part.eof) {
                        check(part.total_size <= 0 || offset == part.total_size) { tr(R.string.docklet_incomplete_file) }
                        break
                    }
                    check(part.next_offset == offset && !part.truncated) { tr(R.string.docklet_incomplete_file_chunks) }
                } while (true)
            }
            check(tmp.renameTo(target)) { tr(R.string.docklet_could_not_write_to_cache) }
            return target
        } finally {
            tmp.delete()
        }
    }
}

class SessionDownloads(val store: Downloads, val bridge: String, val session: String) {
    internal val events = store.notifications.filter {
        it.row.request.bridge == bridge && it.row.request.session == session
    }
    fun request(media: UiPart.Media) = DownloadRequest(bridge, session, media.name.ifBlank { "attachment" },
        mediaId = media.mediaId, mime = media.mimeType, size = media.sizeBytes, hash = media.sha256Hex)
}
val LocalDownloads = androidx.compose.runtime.staticCompositionLocalOf<SessionDownloads?> { null }
