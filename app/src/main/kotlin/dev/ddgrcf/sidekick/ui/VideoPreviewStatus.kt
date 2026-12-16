package dev.ddgrcf.sidekick.ui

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
        return if (prepared) null else VideoPreviewStatus("正在准备播放…", busy = true)
    }
    if (demo) return VideoPreviewStatus("演示视频预览")
    if (loading) {
        val percent = progress?.let { (done, total) ->
            if (total > 0) (done.coerceIn(0L, total).toDouble() / total * 100).toInt() else null
        }
        val label = when (percent) {
            null -> "正在下载视频…"
            100 -> "正在校验视频…"
            else -> "正在下载视频 $percent%"
        }
        return VideoPreviewStatus(label, busy = true)
    }
    return VideoPreviewStatus(downloadError ?: "视频尚未下载", retry = true)
}
