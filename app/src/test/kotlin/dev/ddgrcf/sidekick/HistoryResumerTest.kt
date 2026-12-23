package dev.ddgrcf.sidekick.data

import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.core.protocol.RpcTimeoutException
import dev.ddgrcf.sidekick.proto.v1.ErrorCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class HistoryResumerTest {
    @Test fun leavingChatKeepsRestoreRunningAndReopenJoinsIt() = runBlocking {
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val restores = SessionRestores<String>(app)
            val key = RestoreKey("b", "pi", "c", "/work")
            assertNull(restores.joinActive(key))
            val release = CompletableDeferred<Unit>()
            val first = async(start = CoroutineStart.UNDISPATCHED) {
                restores.await(key) { release.await(); "live" }
            }
            first.cancelAndJoin()
            assertEquals(RestoreStatus.RUNNING, restores.status.value[key])
            val preview = async(start = CoroutineStart.UNDISPATCHED) { restores.joinActive(key) }
            val second = async(start = CoroutineStart.UNDISPATCHED) {
                restores.await(key) { error("不能重复启动") }
            }
            assertEquals("other", restores.await(key.copy(bridge = "other")) { "other" })
            release.complete(Unit)
            assertEquals("live", preview.await())
            assertEquals("live", second.await())
            assertNull(restores.joinActive(key))
            assertTrue(restores.status.value.isEmpty())
        } finally {
            app.cancel()
        }
    }

    @Test fun failedRestoreIsVisibleAndCanBeRetried() = runBlocking {
        val app = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val restores = SessionRestores<String>(app)
            val key = RestoreKey("b", "pi", "c", "/work")
            assertTrue(runCatching { restores.await(key) { error("unknown tool") } }.isFailure)
            assertEquals(RestoreStatus.FAILED, restores.status.value[key])
            assertEquals("live", restores.await(key) { "live" })
            assertTrue(restores.status.value.isEmpty())
        } finally {
            app.cancel()
        }
    }

    private val resumer = HistoryResumer()
    private fun missing() = RpcRemoteException(ErrorCode.ERROR_CODE_NOT_FOUND.name, "localized message")

    @Test fun liveConversationReusesProcess() = runBlocking {
        val result = resumer.resume("b", "pi", "c", { "live" }, { error("重复启动") })
        assertEquals("live", result)
    }

    @Test fun typedMissingOwnerRestoresExactlyOnceAcrossConcurrentOpens() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var live = false
        var notices = 0
        var attempts = 0
        suspend fun open() = resumer.resume("b", "pi", "c", {
            if (!live) throw missing()
            "restored"
        }, {
            attempts++
            started.complete(Unit)
            release.await()
            live = true
            "restored"
        }, onRestored = { notices++ })
        val first = async { open() }
        started.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { open() }
        assertFalse(second.isCompleted)
        release.complete(Unit)
        assertEquals("restored", first.await())
        assertEquals(first.await(), second.await())
        assertEquals(1, attempts)
        assertEquals(1, notices)
    }

    @Test fun missingHistoryNeverFallsBackToNewChat() = runBlocking {
        val history = missing()
        var attempts = 0
        val error = runCatching {
            resumer.resume<String>("b", "codex", "c", { throw missing() }, {
                attempts++
                throw history
            })
        }.exceptionOrNull()
        assertSame(history, error)
        assertEquals(1, attempts)
    }

    @Test fun timeoutDenialConflictAndCancellationNeverStartProcesses() = runBlocking {
        for (failure in listOf(
            RpcRemoteException(ErrorCode.ERROR_CODE_FORBIDDEN.name, "no live owner"),
            RpcRemoteException(ErrorCode.ERROR_CODE_UNAVAILABLE.name, "multiple live owners"),
            RpcRemoteException(ErrorCode.ERROR_CODE_TIMED_OUT.name, "timeout"),
            RpcTimeoutException(12), CancellationException(),
        )) {
            val actual = runCatching {
                resumer.resume<String>("b", "opencode", "c", { throw failure }, { error("错误启动") })
            }.exceptionOrNull()
            assertSame(failure, actual)
        }
    }

    @Test fun refusesBlankHistoryOrTerminal() = runBlocking {
        for ((tool, id) in listOf("pi" to " ", "shell" to "c")) {
            val failure = runCatching {
                resumer.resume<String>("b", tool, id, { error("意外挂接") }, { error("意外启动") })
            }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
        }
    }
}
