package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
internal const val VIDEO_PREPARE_TIMEOUT_MS = 15_000L

internal data class VideoPreviewStatus(
    val label: String,
    val busy: Boolean = false,
    val retry: Boolean = false,
)

// 播放地址可用后，下载任务的收尾状态不应覆盖播放器的结果。
internal fun videoPreviewStatus(
    hasSource: Boolean,
    prepared: Boolean,
    playbackError: String?,
    loading: Boolean,
    progress: Pair<Long, Long>?,
    downloadError: String?,
    demo: Boolean,
): VideoPreviewStatus? {
    if (hasSource) {
        if (playbackError != null) return VideoPreviewStatus(playbackError, retry = true)
        return if (prepared) null else VideoPreviewStatus(tr(R.string.docklet_preparing_playback), busy = true)
    }
    if (demo) return VideoPreviewStatus(tr(R.string.docklet_demo_video_preview))
    if (loading) {
        val percent = progress?.let { (done, total) ->
            if (total > 0) (done.coerceIn(0L, total).toDouble() / total * 100).toInt() else null
        }
        val label = when (percent) {
            null -> tr(R.string.docklet_downloading_video)
            100 -> tr(R.string.docklet_verifying_video)
            else -> tr(R.string.docklet_downloading_video_2, percent)
        }
        return VideoPreviewStatus(label, busy = true)
    }
    return VideoPreviewStatus(downloadError ?: tr(R.string.docklet_video_not_downloaded_yet), retry = true)
}
