package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ddgrcf.sidekick.vm.FileDownloadUi

/**
 * The one transfer-progress presentation shared by the attachment file card, the workspace
 * binary page, and the under-turn progress row: determinate bar with an animated fraction
 * when the total is known, indeterminate bar when it is not, and an explicit failed state
 * with retry instead of silently returning to idle.
 */
@Composable
internal fun TransferProgressBar(
    bytes: Long,
    total: Long,
    error: String? = null,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    val barModifier = modifier
        .height(height)
        .clip(RoundedCornerShape(height / 2))
    when {
        error != null -> LinearProgressIndicator(
            progress = { 0f },
            color = MaterialTheme.colorScheme.error,
            trackColor = MaterialTheme.colorScheme.errorContainer,
            modifier = barModifier,
        )
        total > 0L -> {
            val fraction by animateFloatAsState(
                targetValue = (bytes.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 240),
                label = "transfer-progress",
            )
            LinearProgressIndicator(
                progress = { fraction },
                modifier = barModifier.semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                },
            )
        }
        else -> LinearProgressIndicator(modifier = barModifier)
    }
}

@Composable
internal fun TransferProgressRow(
    bytes: Long,
    total: Long,
    speedPerSec: Long = 0L,
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    title: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        if (error != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "下载失败：$error",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                if (onRetry != null) {
                    TextButton(onClick = onRetry) { Text("重试") }
                }
                if (onDismiss != null) {
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TransferProgressBar(
                    bytes = bytes,
                    total = total,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = transferProgressLabel(bytes, total, speedPerSec),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onCancel != null) {
                    var showCancelConfirm by remember { mutableStateOf(false) }
                    TextButton(
                        onClick = {
                            if (shouldConfirmTransferCancel(bytes, total)) {
                                showCancelConfirm = true
                            } else {
                                onCancel()
                            }
                        },
                    ) { Text("取消") }
                    if (showCancelConfirm) {
                        ConfirmCancelTransferDialog(
                            bytes = bytes,
                            onDismiss = { showCancelConfirm = false },
                            onConfirm = {
                                showCancelConfirm = false
                                onCancel()
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Slim transfer strip pinned above the composer so an in-flight download stays visible (and
 * cancellable) while the user reads the bottom of the chat, instead of only existing on the
 * turn that started it. Workspace downloads take precedence; extra attachment downloads
 * collapse into a count line.
 */
@Composable
internal fun TransferStatusBar(
    fileDownloads: Map<String, FileDownloadUi>,
    mediaProgress: Map<String, Pair<Long, Long>>,
    mediaNames: Map<String, String>,
    mediaSpeed: Map<String, Long> = emptyMap(),
    onCancelWorkspace: (String) -> Unit,
    onCancelMedia: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val workspaceEntries = fileDownloads.values.filter { it.active }.sortedBy { it.relPath }
    val workspace = workspaceEntries.firstOrNull()
    val mediaEntry = mediaProgress.entries.firstOrNull()
    if (workspace == null && mediaEntry == null) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (workspace != null) {
                TransferProgressRow(
                    bytes = workspace.bytes,
                    total = workspace.total,
                    speedPerSec = workspace.bytesPerSec,
                    onCancel = { onCancelWorkspace(workspace.relPath) },
                    title = workspace.name.ifBlank { null },
                    modifier = Modifier.fillMaxWidth(),
                )
                val extraText = buildList {
                    if (workspaceEntries.size > 1) add("+${workspaceEntries.size - 1} 个文件下载中")
                    if (mediaEntry != null) {
                        add(
                            if (mediaProgress.size == 1) {
                                mediaNames[mediaEntry.key].orEmpty().ifBlank { "附件下载中" }
                            } else {
                                "${mediaProgress.size} 个附件下载中"
                            },
                        )
                    }
                }.joinToString(" · ")
                if (extraText.isNotBlank()) {
                    Text(
                        text = extraText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (mediaEntry != null) {
                TransferProgressRow(
                    bytes = mediaEntry.value.first,
                    total = mediaEntry.value.second,
                    speedPerSec = mediaSpeed[mediaEntry.key] ?: 0L,
                    onCancel = { onCancelMedia(mediaEntry.key) },
                    title = mediaNames[mediaEntry.key]?.ifBlank { null } ?: "附件",
                    modifier = Modifier.fillMaxWidth(),
                )
                if (mediaProgress.size > 1) {
                    Text(
                        text = "+${mediaProgress.size - 1} 个附件下载中",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Turns a raw transport/runtime error into a one-line user-facing reason. Messages that are
 * already human (CJK) pass through; known English transport failures map to plain wording
 * and anything unrecognized long becomes a generic retry prompt (the raw error stays in logcat).
 */
internal fun humanizeTransferError(raw: String): String {
    val msg = raw.trim()
    if (msg.isEmpty()) return "下载失败，请重试"
    if (msg.any { it.code in 0x4E00..0x9FFF }) return msg
    val lower = msg.lowercase()
    return when {
        lower.contains("48 mib") || lower.contains("too large") -> "文件过大，请在电脑上下载"
        lower.contains("no such file") || lower.contains("not found") || lower.contains("404") -> "文件不存在或已被删除"
        lower.contains("unable to resolve host") || lower.contains("unknownhost") -> "无法连接电脑端，请检查网络"
        lower.contains("timeout") || lower.contains("deadline") || lower.contains("timed out") -> "连接超时，请重试"
        lower.contains("eof") || lower.contains("connection reset") || lower.contains("broken pipe") -> "连接中断"
        lower.contains("no space") || lower.contains("space left") -> "手机存储空间不足"
        msg.length <= 40 -> msg
        else -> "网络或服务端错误，请重试"
    }
}

internal fun shouldConfirmTransferCancel(bytes: Long, total: Long): Boolean =
    bytes >= 10L * 1024 * 1024 || (total >= 10L * 1024 * 1024 && bytes * 2 >= total)

@Composable
internal fun ConfirmCancelTransferDialog(
    bytes: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("取消下载？") },
        text = { Text("已下载 ${formatByteSize(bytes)}，取消后需要重新下载。") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("取消下载") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("继续下载") }
        },
    )
}

internal fun transferProgressLabel(bytes: Long, total: Long, speedPerSec: Long = 0L): String {
    val base = if (total > 0L) {
        val pct = ((bytes * 100) / total).coerceIn(0, 100)
        "${formatByteSize(bytes)} / ${formatByteSize(total)} · $pct%"
    } else {
        formatByteSize(bytes)
    }
    if (speedPerSec <= 0L) return base
    val etaText = if (total > bytes) {
        val etaSeconds = ((total - bytes) / speedPerSec).coerceAtLeast(1L)
        if (etaSeconds >= 60L) " · 约 ${etaSeconds / 60}分" else " · 约 ${etaSeconds}秒"
    } else {
        ""
    }
    return "$base · ${formatByteSize(speedPerSec)}/s$etaText"
}

/** Bytes/sec over the trailing 2s window of `(timestampMs, bytes)` samples; 0 when unknown. */
internal fun transferRatePerSec(samples: List<Pair<Long, Long>>, nowMs: Long): Long {
    val window = samples.filter { it.first >= nowMs - 2_000L }
    if (window.size < 2) return 0L
    val first = window.first()
    val last = window.last()
    val dtMs = last.first - first.first
    if (dtMs <= 0L) return 0L
    val deltaBytes = last.second - first.second
    return if (deltaBytes <= 0L) 0L else deltaBytes * 1000L / dtMs
}

/**
 * Whether a workspace file transfer belongs under [turnText] / the turn's media. Bound by the
 * download's workspace relPath (present in the prose link or matching a media part name), not
 * by bare filename, so same-named files and common words do not render under the wrong turn.
 * The name-in-text check remains only as the legacy fallback when no relPath was recorded.
 */
internal fun fileDownloadMatchesTurn(
    download: FileDownloadUi,
    turnText: String,
    turnMediaNames: List<String>,
): Boolean {
    if (!download.active && download.error == null) return false
    val rel = download.relPath.trim()
    if (rel.isNotBlank()) {
        if (turnText.contains(rel)) return true
        return download.name.isNotBlank() && turnMediaNames.any { it == download.name }
    }
    return download.name.isNotBlank() && turnText.contains(download.name)
}
