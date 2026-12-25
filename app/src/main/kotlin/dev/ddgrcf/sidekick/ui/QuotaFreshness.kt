package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.vm.QuotaInfoUi
import kotlinx.coroutines.delay

// 超过 3 分钟触发后台静默刷新，但最长 24 小时内继续展示上次缓存值，避免冷启动或重进时闪烁为 "—"。
private const val QUOTA_DISPLAY_MS = 180_000L
private const val QUOTA_STALE_MAX_MS = 24L * 60L * 60L * 1000L

internal fun quotaLifetimeMs(observedMs: Long, nowMs: Long): Long =
    (QUOTA_DISPLAY_MS - (nowMs - observedMs).coerceAtLeast(0L)).coerceAtLeast(0L)

internal fun isQuotaStale(snapshot: QuotaInfoUi?, nowMs: Long = System.currentTimeMillis()): Boolean {
    val observed = snapshot?.updatedUnixMs ?: return false
    return observed > 0L && (nowMs - observed) >= QUOTA_DISPLAY_MS
}

@Composable
internal fun visibleQuota(snapshot: QuotaInfoUi?): QuotaInfoUi? {
    if (snapshot == null || snapshot.updatedUnixMs <= 0L) return snapshot
    val observed = snapshot.updatedUnixMs
    var hardExpired by remember(observed) {
        mutableStateOf((System.currentTimeMillis() - observed).coerceAtLeast(0L) >= QUOTA_STALE_MAX_MS)
    }
    if (!hardExpired) {
        LaunchedEffect(observed) {
            val remaining = (QUOTA_STALE_MAX_MS - (System.currentTimeMillis() - observed).coerceAtLeast(0L)).coerceAtLeast(0L)
            if (remaining > 0L) delay(remaining)
            hardExpired = true
        }
    }
    return snapshot.takeUnless { hardExpired }
}

/** 只在没有可展示的数据时使用。无障碍说明保留查询与缺失的区别。 */
@Composable
internal fun QuotaPlaceholder(loading: Boolean) {
    Box(
        modifier = Modifier.width(40.dp).height(16.dp).clearAndSetSemantics {
            contentDescription = if (loading) tr(R.string.chat_quota_loading) else tr(R.string.chat_quota_unavailable)
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.width(40.dp).height(2.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        } else {
            Text("—", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal fun needsQuotaRefresh(snapshot: QuotaInfoUi?, nowMs: Long): Boolean {
    val observed = snapshot?.updatedUnixMs ?: return true
    return observed <= 0L || nowMs - observed !in 0L until 60_000L
}
