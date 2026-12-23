package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.core.protocol.RpcTimeoutException
import dev.ddgrcf.sidekick.proto.v1.DesktopPreviewResponse
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import dev.ddgrcf.sidekick.core.relay.RelayTransientDisconnectException

// Portal 返回来源后不再等待授权。重复的长轮询不能延长启动时间。
internal class DesktopStartup {
    private var prepareUntil: Long? = null
    val preparing get() = prepareUntil != null

    fun checkDeadline(now: Long, fallback: Long) {
        val deadline = prepareUntil
        if (deadline != null) {
            check(now < deadline) { tr(R.string.docklet_computer_authorized_but_video_startup_timed) }
        } else {
            check(now < fallback) { tr(R.string.docklet_preview_timed_out_check_computer_authorization) }
        }
    }

    fun offered() {
        prepareUntil = null
    }

    fun waiting(count: Int, now: Long, restoring: Boolean, pointer: Boolean): String {
        check(count in 0..4) { tr(R.string.docklet_invalid_number_of_shared_sources) }
        if (count > 0 && prepareUntil == null) prepareUntil = now + 30_000
        if (preparing) return tr(R.string.docklet_computer_authorized_preparing_video)
        return when {
            restoring -> tr(R.string.docklet_restoring_sharing_check_the_authorization_prompt)
            pointer -> tr(R.string.docklet_allow_screen_and_keyboard_mouse_sharing)
            else -> tr(R.string.docklet_select_screens_or_windows_on_your)
        }
    }
}

internal class DesktopInterrupted : IllegalStateException(tr(R.string.docklet_video_connection_disconnected))

/** Only the current preview can resume. No credential or lifecycle state is persisted. */
internal class DesktopRecovery {
    private var eligible = false
    private var returnBefore = 0L
    private var retryAfter = 0L

    fun playing(remembered: Boolean) {
        eligible = remembered
    }

    fun background(now: Long): Boolean {
        if (!eligible) return false
        eligible = false
        returnBefore = now + 20_000
        return true
    }

    // Do not consume the single return ticket while merely scrolling through Recents.
    suspend fun resumeWhenStable(previous: Job?, now: () -> Long, focused: () -> Boolean): Boolean? {
        val returned = now()
        delay(300)
        previous?.join()
        return if (focused()) foreground(returned) else null
    }

    fun foreground(now: Long): Boolean {
        val resume = now < returnBefore
        returnBefore = 0
        return resume
    }

    fun retry(now: Long, failure: Exception): Boolean {
        if (!eligible || now < retryAfter) return false
        // v4 uses UNAVAILABLE for both lost leases and explicit denial. Fail closed
        // on every remote error except the exact stale-preview response.
        val expired = failure is RpcRemoteException &&
            failure.codeName == ErrorCode.ERROR_CODE_UNAVAILABLE.name &&
            failure.message == "预览已结束，请重新打开"
        if (!expired && failure !is DesktopInterrupted && failure !is RpcTimeoutException &&
            failure !is RelayTransientDisconnectException
        ) return false
        eligible = false
        retryAfter = now + 30_000
        return true
    }
}

// A lost reply may have consumed the single-use grant. Retry only explicit
// contention or a relay disconnect, always using the same preview token.
internal suspend fun resumeDesktop(
    start: suspend () -> DesktopPreviewResponse,
): DesktopPreviewResponse {
    var backoff = 300L
    while (true) {
        val response = try {
            start()
        } catch (_: RelayTransientDisconnectException) {
            null
        }
        if (response != null && response.state != "busy") return response
        delay(backoff)
        backoff = (backoff * 2).coerceAtMost(1500)
    }
}

internal fun validCandidate(value: String) = value.startsWith("candidate:") &&
    value.length <= 1024 && value.all { it in ' '..'~' }

internal class DesktopCandidates {
    private val seen = mutableSetOf<String>()
    private val pending = mutableListOf<String>()

    @Synchronized fun add(value: String): Boolean {
        if (seen.size >= 32 || !validCandidate(value) || !seen.add(value)) return false
        pending.add(value)
        return true
    }

    @Synchronized fun drain(): List<String> = pending.toList().also { pending.clear() }
}

// Local graphics teardown and the bounded stop RPC must both survive page cancellation.
internal suspend fun finishDesktop(stop: suspend () -> Unit, release: suspend () -> Unit) {
    withContext(NonCancellable) {
        launch { runCatching { withTimeout(2000) { stop() } } }
        release()
    }
}
