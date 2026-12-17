package dev.ddgrcf.sidekick.vm

import dev.ddgrcf.sidekick.data.SessionRepository
import dev.ddgrcf.sidekick.util.ChatTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class MessageSyncCoordinator(
    private val scope: CoroutineScope,
    private val repo: SessionRepository,
    private val route: () -> SessionRoute,
    private val routeId: () -> String,
    private val preview: () -> Boolean,
    private val _syncingHistory: MutableStateFlow<Boolean>,
    private val onReset: () -> Unit,
    private val onReady: () -> Unit,
) {
    private val bridgeId get() = route().bridge
    private val sid get() = route().session
    private val tool get() = route().tool
    private val routeSid get() = routeId()
    private val connectionState get() = repo.connectionState
    val busy get() = historyCheck?.isActive == true || gapJob?.isActive == true
    private var historyCheck: Job? = null
    private var gapJob: Job? = null
    private var gapPending = false

    fun cancel() {
        generation++
        historyCheck?.cancel()
        gapJob?.cancel()
        gapPending = false
        _syncingHistory.value = false
    }

    private var generation = 0L
    // 同一会话的连续缺帧合并处理。补拉过程中再次发现缺口时，再检查一次尾部。
    fun resyncAfterGap(replaceTail: Boolean = false) {
        val current = route()
        val cid = current.activeConversation
        val bid = current.bridge
        val session = current.session
        val backend = current.tool
        if (bid.isBlank() || cid.isBlank() || cid.startsWith("_pending_")) return
        if (!replaceTail && gapJob?.isActive == true) {
            gapPending = true
            return
        }
        gapJob?.cancel()
        gapJob = scope.launch {
            var reset = replaceTail
            do {
                gapPending = false
                for (attempt in 0..2) {
                    if (attempt > 0) delay(400L shl (attempt - 1))
                    val live = route()
                    if (live.bridge != bid || live.session != session || live.activeConversation != cid) return@launch
                    val result = runCatchingNonCancel {
                        repo.fetchMessages(bid, backend, cid, sid = session, forceTailRefresh = true, replaceTail = reset)
                    }
                    if (result.isSuccess) {
                        reset = false
                        break
                    }
                    ChatTrace.w("vm.event", "gap sync failed conv=$cid attempt=${attempt + 1}", result.exceptionOrNull()!!)
                }
            } while (gapPending)
        }
    }

    // A warm entry only requests rows after the cached cursor. The repository also repairs
    // gaps and unsettled tool rows. Never hold the live subscription behind a retry delay.
    fun checkHistory(cid: String, showProgress: Boolean = true) {
        historyCheck?.cancel()
        val bid = bridgeId
        val backend = tool
        val owner = routeSid
        val gen = ++generation
        historyCheck = scope.launch {
            val pending = cid.isBlank() || cid.startsWith("_pending_")
            fun current() = bridgeId == bid && routeSid == owner && generation == gen && route().activeConversation == cid
            if (!pending && showProgress) _syncingHistory.value = true
            try {
                val reset = syncHistoryOnEntry(
                    connectionState, ::current,
                    onFailure = { ChatTrace.w("vm.history", "sync failed conv=$cid", it) },
                ) {
                    if (pending) {
                        // observeSessions binds the real conversation and starts its first fetch.
                        repo.refreshSessions(bid)
                        false
                    } else repo.fetchMessages(bid, backend, cid, sid = if (preview()) "" else sid)
                }
                if (reset == true && current()) {
                    onReset()
                }
            } finally {
                if (!pending && current()) {
                    _syncingHistory.value = false
                    onReady()
                }
            }
        }
    }

}
