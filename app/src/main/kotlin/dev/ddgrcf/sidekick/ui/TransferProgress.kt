package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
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
internal fun TransferProgressDetail(bytes: Long, total: Long) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TransferProgressBar(bytes, total, modifier = Modifier.fillMaxWidth(), height = 4.dp)
        Text(transferProgressLabel(bytes, total), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun TransferProgressRow(
    bytes: Long,
    total: Long,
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
                    text = tr(R.string.pref_transfer_failed_detail, error),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                if (onRetry != null && !isWorkspaceDenial(error)) {
                    TextButton(onClick = onRetry) { Text(tr(R.string.pref_retry)) }
                }
                if (onDismiss != null) {
                    TextButton(onClick = onDismiss) { Text(tr(R.string.pref_close)) }
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (total > 0L) "${transferPercent(bytes, total)}%" else tr(R.string.pref_downloading),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TransferProgressBar(bytes, total, modifier = Modifier.fillMaxWidth(), height = 4.dp)
                }
                if (onCancel != null) {
                    var showCancelConfirm by remember { mutableStateOf(false) }
                    IconButton(
                        onClick = {
                            if (shouldConfirmTransferCancel(bytes, total)) {
                                showCancelConfirm = true
                            } else {
                                onCancel()
                            }
                        },
                    ) { Icon(Icons.Rounded.Close, contentDescription = tr(R.string.pref_cancel_download)) }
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

internal val OUTSIDE_WORKSPACE get() = tr(R.string.docklet_file_is_outside_the_authorized_workspace)

internal fun isWorkspaceDenial(raw: String): Boolean =
    raw.contains("path is outside configured workspaces", ignoreCase = true) ||
        raw.contains("path escapes workspace", ignoreCase = true) || raw == "文件不在授权工作区内" || raw == OUTSIDE_WORKSPACE

/**
 * Turns a raw transport/runtime error into a one-line user-facing reason. Messages that are
 * already human (CJK) pass through; known English transport failures map to plain wording
 * and anything unrecognized long becomes a generic retry prompt (the raw error stays in logcat).
 */
internal fun humanizeTransferError(raw: String): String {
    val msg = raw.trim()
    if (isWorkspaceDenial(msg)) return OUTSIDE_WORKSPACE
    if (msg.isEmpty()) return tr(R.string.pref_transfer_failed)
    if (msg.any { it.code in 0x4E00..0x9FFF }) return msg
    val lower = msg.lowercase()
    return when {
        lower.contains("48 mib") || lower.contains("too large") -> tr(R.string.pref_transfer_too_large)
        lower.contains("no such file") || lower.contains("not found") || lower.contains("404") -> tr(R.string.pref_transfer_missing)
        lower.contains("unable to resolve host") || lower.contains("unknownhost") -> tr(R.string.pref_transfer_offline)
        lower.contains("timeout") || lower.contains("deadline") || lower.contains("timed out") -> tr(R.string.pref_transfer_timeout)
        lower.contains("eof") || lower.contains("connection reset") || lower.contains("broken pipe") -> tr(R.string.pref_transfer_interrupted)
        lower.contains("no space") || lower.contains("space left") -> tr(R.string.pref_transfer_no_space)
        msg.length <= 40 -> msg
        else -> tr(R.string.pref_transfer_network_error)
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
        title = { Text(tr(R.string.pref_cancel_download_title)) },
        text = { Text(tr(R.string.pref_cancel_download_detail, formatByteSize(bytes))) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(tr(R.string.pref_cancel_download)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr(R.string.pref_continue_download)) }
        },
    )
}

private fun transferPercent(bytes: Long, total: Long): Int =
    (bytes.toDouble() * 100 / total).toInt().coerceIn(0, 100)

internal fun transferProgressLabel(bytes: Long, total: Long, speedPerSec: Long = 0L): String {
    val base = if (total > 0L) {
        val pct = transferPercent(bytes, total)
        "${formatByteSize(bytes)} / ${formatByteSize(total)} · $pct%"
    } else {
        formatByteSize(bytes)
    }
    if (speedPerSec <= 0L) return base
    val etaText = if (total > bytes) {
        val etaSeconds = ((total - bytes) / speedPerSec).coerceAtLeast(1L)
        if (etaSeconds >= 60L) tr(R.string.pref_transfer_eta_minutes, etaSeconds / 60) else tr(R.string.pref_transfer_eta_seconds, etaSeconds)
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
    // Require a full second of samples before quoting a rate: shorter windows
    // swing wildly between chunks and make the ETA jump around.
    if (dtMs < 1000L) return 0L
    val deltaBytes = last.second - first.second
    return if (deltaBytes <= 0L) 0L else deltaBytes * 1000L / dtMs
}

private val localDownloadLink = Regex("""(?:file:///|(?<=\]\())[^\s)<>]+""")

internal fun fileDownloadMatchesTurn(
    download: FileDownloadUi,
    turnText: String,
    turnMediaPaths: List<String>,
    workspaceCwd: String,
): Boolean {
    if (!download.active && download.error == null) return false
    val absolute = absoluteDownloadPath(download.relPath, workspaceCwd) ?: return false
    return absolute in turnMediaPaths || absolute in downloadLinks(turnText, workspaceCwd)
}

internal fun absoluteDownloadPath(path: String, cwd: String): String? {
    val rel = path.trim()
    return when {
        rel.isEmpty() -> null
        rel.startsWith('/') -> rel
        cwd.isBlank() -> null
        else -> cwd.trimEnd('/') + "/" + rel
    }
}

internal fun downloadLinks(text: String, workspaceCwd: String): Sequence<String> =
    localDownloadLink.findAll(text).mapNotNull {
        when (val target = classifyLink(it.value, workspaceCwd)) {
            is LinkKind.WorkspaceFile -> workspaceCwd.trimEnd('/') + "/" + target.relPath
            is LinkKind.AbsoluteFile -> target.absPath
            else -> null
        }
    }

/** Keep the percentage visible even in a narrow card. Details remain in Downloads. */
internal fun compactProgressLabel(bytes: Long, total: Long, speed: Long): String {
    val progress = if (total > 0) "${transferPercent(bytes, total)}%" else formatByteSize(bytes)
    return if (speed > 0L) "$progress · ${formatByteSize(speed)}/s" else progress
}
