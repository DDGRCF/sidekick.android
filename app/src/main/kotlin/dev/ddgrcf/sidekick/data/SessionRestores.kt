package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async

internal data class RestoreKey(val bridge: String, val tool: String, val conversation: String, val cwd: String)
internal enum class RestoreStatus { RUNNING, RETRYING, FAILED }

/** The application owns the RPC. Leaving a screen only cancels its await and navigation. */
internal class SessionRestores<T>(private val scope: CoroutineScope) {
    private val tasks = mutableMapOf<RestoreKey, Deferred<T>>()
    private val states = MutableStateFlow<Map<RestoreKey, RestoreStatus>>(emptyMap())
    val status = states.asStateFlow()

    // A preview can follow an existing request, but must never initiate a new restore.
    suspend fun joinActive(key: RestoreKey): T? = synchronized(tasks) { tasks[key] }?.await()

    suspend fun await(key: RestoreKey, operation: suspend () -> T): T {
        val result = synchronized(tasks) {
            tasks[key] ?: start(key, operation)
        }
        return result.await()
    }

    private fun start(key: RestoreKey, operation: suspend () -> T): Deferred<T> {
        check(tasks.size < 16) { tr(R.string.docklet_several_sessions_are_resuming_try_again) }
        val result = scope.async(start = CoroutineStart.LAZY) {
            try {
                operation()
            } catch (failure: Exception) {
                if (failure is CancellationException || !isRetryableResumeError(failure)) throw failure
                synchronized(tasks) { states.value = states.value + (key to RestoreStatus.RETRYING) }
                delay(RESUME_RETRY_DELAY_MS)
                operation()
            }
        }
        tasks[key] = result
        states.value = states.value + (key to RestoreStatus.RUNNING)
        result.invokeOnCompletion { cause ->
            synchronized(tasks) {
                tasks.remove(key)
                val next = (states.value - key).toMutableMap()
                if (cause != null && cause !is CancellationException) {
                    next[key] = RestoreStatus.FAILED
                    val failures = next.filterValues { it == RestoreStatus.FAILED }.keys
                    if (failures.size > 16) next.remove(failures.first())
                }
                states.value = next
            }
        }
        result.start()
        return result
    }
}

internal fun isTransientConnectionError(t: Throwable?): Boolean {
    if (t == null) return false
    if (t is dev.ddgrcf.sidekick.core.relay.RelayTransientDisconnectException) return true
    val msg = t.message.orEmpty().lowercase()
    return msg.contains("relay websocket offline") ||
        msg.contains("disconnected") ||
        msg.contains("connection reset") ||
        msg.contains("socket closed") ||
        msg.contains("broken pipe") ||
        msg.contains("正在重连") ||
        msg.contains("正在恢复")
}

/** Backoff before the one automatic retry of a failed resume. */
internal const val RESUME_RETRY_DELAY_MS = 6_000L

/**
 * Whether a failed `start_session` on the resume path is worth retrying once.
 *
 * The bridge refuses a resume while another process still holds the
 * conversation's writer flock, and provider CLIs refuse while the conversation
 * is open elsewhere. Both clear by themselves when the previous agent exits, so
 * the same request succeeds a few seconds later. A rejected workspace or an
 * unknown tool never will, and retrying only delays the error.
 */
internal fun isRetryableResumeError(t: Throwable?): Boolean {
    if (t == null) return false
    if (isTransientConnectionError(t)) return true
    val msg = t.message.orEmpty().lowercase()
    return msg.contains("conversation already active or starting") ||
        msg.contains("active writer") ||
        msg.contains("writer state could not be confirmed") ||
        msg.contains("already open in another process") ||
        msg.contains("timed out") ||
        msg.contains("timeout")
}
