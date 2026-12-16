package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.core.relay.ConnectionState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/** Returns the server reset flag, or null when superseded or all attempts failed. */
internal suspend fun syncHistoryOnEntry(
    connection: StateFlow<ConnectionState>,
    current: () -> Boolean,
    onFailure: (Throwable) -> Unit,
    retryDelays: List<Long> = listOf(600L, 2000L, 6000L),
    fetch: suspend () -> Boolean,
): Boolean? {
    for (attempt in 0..retryDelays.size) {
        if (attempt > 0) delay(retryDelays[attempt - 1])
        connection.first { it == ConnectionState.CONNECTED }
        if (!current()) return null
        val result = runCatchingNonCancel { fetch() }
        if (!current()) return null
        if (result.isSuccess) return result.getOrThrow()
        onFailure(result.exceptionOrNull()!!)
    }
    return null
}

// 首帧可以从非 1 序号开始，进入会话时的历史请求已经负责核对已有记录。
internal fun hasSessionEventGap(previous: Long, incoming: Long) =
    previous > 0L && incoming > previous && incoming - previous > 1L

internal fun draftDelayMs(elapsedMs: Long, firstContent: Boolean): Long =
    if (firstContent) 0L else (40L - elapsedMs.coerceAtLeast(0L)).coerceAtLeast(0L)
