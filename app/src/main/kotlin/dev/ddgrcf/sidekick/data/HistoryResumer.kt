package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 串行化同一工作站、工具、对话的挂接与恢复，避免并发点击重复启动。 */
internal class HistoryResumer {
    private val locks = Array(64) { Mutex() }

    suspend fun <T> resume(
        bridgeId: String,
        tool: String,
        conversationId: String,
        attach: suspend () -> T,
        restore: suspend () -> T,
        onRestored: () -> Unit = {},
    ): T {
        require(bridgeId.isNotBlank() && tool.isNotBlank() && conversationId.isNotBlank() && tool != "shell") {
            tr(R.string.docklet_missing_session_details_for_recovery)
        }
        val key = (bridgeId.hashCode() * 31 + tool.hashCode()) * 31 + conversationId.hashCode()
        return locks[key and (locks.size - 1)].withLock {
            try {
                attach()
            } catch (error: RpcRemoteException) {
                // 仅检查挂接响应的协议码。恢复自身的错误必须交回上层，不能降级为空白对话。
                if (error.codeName != ErrorCode.ERROR_CODE_NOT_FOUND.name) throw error
                restore().also { onRestored() }
            }
        }
    }
}
