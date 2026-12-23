package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.content.Context
import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.data.UiPart
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class MediaController(
    private val scope: CoroutineScope,
    private val repo: SessionRepository,
    private val route: () -> SessionRoute,
    private val _toast: MutableStateFlow<String?>,
    private val appContext: Context,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val _fetchedMediaPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val fetchedMediaPaths: StateFlow<Map<String, String>> = _fetchedMediaPaths.asStateFlow()

    private val _loadingMediaIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingMediaIds: StateFlow<Set<String>> = _loadingMediaIds.asStateFlow()

    private val _mediaDownloadProgress = MutableStateFlow<Map<String, Pair<Long, Long>>>(emptyMap())
    val mediaDownloadProgress: StateFlow<Map<String, Pair<Long, Long>>> = _mediaDownloadProgress.asStateFlow()
    private val _mediaDownloadError = MutableStateFlow<Map<String, String>>(emptyMap())
    val mediaDownloadError: StateFlow<Map<String, String>> = _mediaDownloadError.asStateFlow()
    private val _mediaDownloadNames = MutableStateFlow<Map<String, String>>(emptyMap())
    val mediaDownloadNames: StateFlow<Map<String, String>> = _mediaDownloadNames.asStateFlow()
    private val _mediaDownloadSpeed = MutableStateFlow<Map<String, Long>>(emptyMap())
    val mediaDownloadSpeed: StateFlow<Map<String, Long>> = _mediaDownloadSpeed.asStateFlow()
    private val mediaSpeedSamples = mutableMapOf<String, ArrayDeque<Pair<Long, Long>>>()
    private val mediaNotifyPercents = mutableMapOf<String, Int>()
    private val mediaNotifyBytes = mutableMapOf<String, Long>()
    private val lastMediaById = mutableMapOf<String, UiPart.Media>()
    private val _snackbarAction = MutableStateFlow<SnackbarActionUi?>(null)
    val snackbarAction: StateFlow<SnackbarActionUi?> = _snackbarAction.asStateFlow()

    private val mediaFetchJobs = mutableMapOf<String, Job>()
    private val mediaOpenWhenReady = mutableMapOf<String, (File) -> Unit>()
    fun cancelMediaFetch(mediaId: String) {
        mediaOpenWhenReady.remove(mediaId)
        mediaFetchJobs.remove(mediaId)?.cancel()
        _loadingMediaIds.value = _loadingMediaIds.value - mediaId
        _mediaDownloadProgress.value = _mediaDownloadProgress.value - mediaId
        _mediaDownloadError.value = _mediaDownloadError.value - mediaId
        _mediaDownloadNames.value = _mediaDownloadNames.value - mediaId
        _mediaDownloadSpeed.value = _mediaDownloadSpeed.value - mediaId
        mediaSpeedSamples.remove(mediaId)
        lastMediaById.remove(mediaId)
        mediaNotifyPercents.remove(mediaId)
        mediaNotifyBytes.remove(mediaId)
        dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:$mediaId")
    }

    fun fetchMediaIfNeeded(media: UiPart.Media) {
        startMediaFetch(media, onReady = null)
    }

    fun fetchMediaAndOpen(media: UiPart.Media, onReady: (File) -> Unit) {
        startMediaFetch(media, onReady = onReady)
    }

    private fun startMediaFetch(media: UiPart.Media, onReady: ((File) -> Unit)?) {
        if (bridgeId.isBlank() || media.mediaId.isBlank()) return
        val target = bridgeId
        if (onReady != null) mediaOpenWhenReady[media.mediaId] = onReady
        if (mediaFetchJobs[media.mediaId] != null) return
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val owner = kotlin.coroutines.coroutineContext[Job] ?: return@launch
            var lastBytes = -1L
            try {
                val cached = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    repo.getCachedMediaPath(target, media.mediaId, media.mimeType, media.name, media.sizeBytes)
                }
                if (mediaFetchJobs[media.mediaId] !== owner || bridgeId != target) return@launch
                if (cached != null) {
                    _fetchedMediaPaths.update { it + (media.mediaId to cached) }
                    _mediaDownloadError.update { it - media.mediaId }
                    mediaOpenWhenReady.remove(media.mediaId)?.invoke(File(cached))
                    return@launch
                }
                _loadingMediaIds.update { it + media.mediaId }
                _mediaDownloadProgress.update { it + (media.mediaId to (0L to media.sizeBytes.coerceAtLeast(0L))) }
                _mediaDownloadError.update { it - media.mediaId }
                lastMediaById[media.mediaId] = media
                _mediaDownloadNames.update { it + (media.mediaId to media.name) }
                val file = repo.fetchMedia(
                    bridgeId = target,
                    mediaId = media.mediaId,
                    mimeType = media.mimeType,
                    filename = media.name,
                    expectedSizeBytes = media.sizeBytes,
                ) { done, total ->
                    // 分片在多个 IO 协程并行返回，UI 与重试状态统一在主线程按任务身份更新。
                    launch(Dispatchers.Main.immediate) progress@{
                        if (mediaFetchJobs[media.mediaId] !== owner || done <= lastBytes) return@progress
                        val nowMs = android.os.SystemClock.elapsedRealtime()
                        lastBytes = done
                        val samples = mediaSpeedSamples.getOrPut(media.mediaId) { ArrayDeque() }
                        samples.addLast(nowMs to done)
                        while (samples.isNotEmpty() && samples.first().first < nowMs - 2_000L) {
                            samples.removeFirst()
                        }
                        val speedNow = dev.ddgrcf.sidekick.ui.transferRatePerSec(samples.toList(), nowMs)
                        _mediaDownloadProgress.update { it + (media.mediaId to (done to total)) }
                        _mediaDownloadSpeed.update { it + (media.mediaId to speedNow) }
                        val pct = if (total > 0L) ((done * 100) / total).toInt() else -1
                        val lastNotifiedBytes = mediaNotifyBytes[media.mediaId] ?: 0L
                        if (mediaOpenWhenReady.containsKey(media.mediaId) && (mediaNotifyPercents[media.mediaId] != pct || done - lastNotifiedBytes >= 1_048_576L)) {
                            mediaNotifyPercents[media.mediaId] = pct
                            mediaNotifyBytes[media.mediaId] = done
                            dev.ddgrcf.sidekick.ui.notifyTransferProgress(
                                appContext, "media:${media.mediaId}", media.name, done, total, speedNow, bridgeId, sid,
                            )
                        }
                    }
                }
                if (mediaFetchJobs[media.mediaId] !== owner) return@launch
                _fetchedMediaPaths.update { it + (media.mediaId to file.absolutePath) }
                mediaOpenWhenReady.remove(media.mediaId)?.invoke(file)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (mediaFetchJobs[media.mediaId] !== owner) return@launch
                // One surface per failure: the card/transfer-bar row carries the humanized
                // reason with retry and dismiss. A snackbar here duplicated the same event
                // with the raw bridge text (e.g. "path is outside workspace").
                _mediaDownloadError.update {
                    it + (media.mediaId to dev.ddgrcf.sidekick.ui.humanizeTransferError(
                        t.message?.takeIf { msg -> msg.isNotBlank() } ?: tr(R.string.docklet_failed_to_load_file),
                    ))
                }
            } finally {
                if (mediaFetchJobs[media.mediaId] === owner) {
                    mediaOpenWhenReady.remove(media.mediaId)
                    mediaFetchJobs.remove(media.mediaId)
                    _loadingMediaIds.update { it - media.mediaId }
                    _mediaDownloadProgress.update { it - media.mediaId }
                    if (!_mediaDownloadError.value.containsKey(media.mediaId)) {
                        // Success/cancel forget the media; failure keeps name/speed/samples so the
                        // transfer bar can show the failed row with retry until dismissed.
                        _mediaDownloadNames.update { it - media.mediaId }
                        _mediaDownloadSpeed.update { it - media.mediaId }
                        mediaSpeedSamples.remove(media.mediaId)
                        lastMediaById.remove(media.mediaId)
                    }
                    mediaNotifyPercents.remove(media.mediaId)
                    mediaNotifyBytes.remove(media.mediaId)
                    dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:${media.mediaId}")
                }
            }
        }
        mediaFetchJobs[media.mediaId] = job
        job.start()
    }

    fun dismissMediaDownloadError(mediaId: String) {
        _mediaDownloadError.value = _mediaDownloadError.value - mediaId
        _mediaDownloadNames.value = _mediaDownloadNames.value - mediaId
        _mediaDownloadSpeed.value = _mediaDownloadSpeed.value - mediaId
        mediaSpeedSamples.remove(mediaId)
        lastMediaById.remove(mediaId)
    }

    fun retryMediaDownload(mediaId: String) {
        val media = lastMediaById[mediaId] ?: return
        startMediaFetch(media, onReady = null)
    }

    fun clearSnackbarAction() {
        _snackbarAction.value = null
    }

    fun performSnackbarAction() {
        val action = _snackbarAction.value ?: return
        _snackbarAction.value = null
        val uriString = action.contentUri
        if (uriString != null) {
            dev.ddgrcf.sidekick.ui.openOrInstallMediaUri(
                appContext, android.net.Uri.parse(uriString), action.mimeType, action.fileName,
            )?.let { _toast.value = it }
            return
        }
        val file = java.io.File(action.localPath)
        if (!file.exists()) return
        dev.ddgrcf.sidekick.ui.openOrInstallMediaFile(
            appContext, file, action.mimeType, action.fileName,
        )?.let { _toast.value = it }
    }

    fun onMediaSavedToPublic(message: String, contentUri: String, mimeType: String) {
        _snackbarAction.value = SnackbarActionUi(
            message = message,
            actionLabel = tr(R.string.docklet_view),
            localPath = "",
            mimeType = mimeType,
            fileName = "",
            contentUri = contentUri,
        )
    }

    fun openDownloadedFile(localPath: String) {
        val file = java.io.File(localPath)
        if (!file.exists() || file.length() <= 0L) {
            _toast.value = tr(R.string.docklet_file_not_ready_download_it_again)
            return
        }
        dev.ddgrcf.sidekick.ui.openOrInstallMediaFile(
            appContext, file, dev.ddgrcf.sidekick.ui.inferMediaMime(file.name, ""), file.name,
        )?.let { _toast.value = it }
    }

    fun reset() {
        val obsolete = mediaFetchJobs.values.toList()
        mediaFetchJobs.clear()
        mediaOpenWhenReady.clear()
        obsolete.forEach { it.cancel() }
        _loadingMediaIds.value = emptySet()
        _fetchedMediaPaths.value = emptyMap()
        _mediaDownloadProgress.value.keys.forEach {
            dev.ddgrcf.sidekick.ui.cancelTransferNotification(appContext, "media:$it")
        }
        mediaNotifyPercents.clear()
        mediaNotifyBytes.clear()
        _mediaDownloadProgress.value = emptyMap()
        _mediaDownloadError.value = emptyMap()
        _mediaDownloadNames.value = emptyMap()
        _mediaDownloadSpeed.value = emptyMap()
        mediaSpeedSamples.clear()
        lastMediaById.clear()
        _snackbarAction.value = null
    }
}
