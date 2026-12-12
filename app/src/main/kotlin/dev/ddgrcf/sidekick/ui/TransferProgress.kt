package dev.ddgrcf.sidekick.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    error: String? = null,
    onRetry: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (error != null) {
        Row(
            modifier = modifier,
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
        }
        return
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TransferProgressBar(
            bytes = bytes,
            total = total,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = transferProgressLabel(bytes, total),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onCancel != null) {
            TextButton(onClick = onCancel) { Text("取消") }
        }
    }
}

internal fun transferProgressLabel(bytes: Long, total: Long): String =
    if (total > 0L) {
        val pct = ((bytes * 100) / total).coerceIn(0, 100)
        "${formatByteSize(bytes)} / ${formatByteSize(total)} · $pct%"
    } else {
        formatByteSize(bytes)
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
