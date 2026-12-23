package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.core.protocol.RpcTimeoutException
import dev.ddgrcf.sidekick.core.relay.RelayTransientDisconnectException
import dev.ddgrcf.sidekick.proto.v1.DesktopPreviewResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class DesktopRecoveryTest {
    @Test fun grantedPreviewStopsPromptingAndLongPollDoesNotExtendStartup() {
        val startup = DesktopStartup()
        assertTrue(startup.waiting(0, 0, false, true).contains("允许"))
        assertTrue(startup.waiting(2, 5000, false, true).contains("已授权"))
        assertTrue(startup.waiting(2, 34999, true, false).contains("准备画面"))
        startup.checkDeadline(34999, 90000)
        assertThrows(IllegalStateException::class.java) { startup.checkDeadline(35000, 90000) }
        assertTrue(startup.preparing)
        startup.offered()
        assertFalse(startup.preparing)
        assertThrows(IllegalStateException::class.java) { DesktopStartup().waiting(5, 0, false, true) }
    }

    @Test fun shortAppSwitchDoesNotConsumeReturnOrOverlapPreviousReceiver() = runTest {
        val recovery = DesktopRecovery()
        recovery.playing(true)
        assertTrue(recovery.background(100))
        val previous = CompletableDeferred<Unit>()
        var resumed = false
        val glance = launch { resumed = recovery.resumeWhenStable(previous, { 200L }) { true } == true }
        delay(100)
        glance.cancel()
        assertFalse(resumed)
        assertNull(recovery.resumeWhenStable(null, { 300L }) { false })
        val actual = launch { resumed = recovery.resumeWhenStable(previous, { 400L }) { true } == true }
        delay(350)
        assertFalse(resumed)
        previous.complete(Unit)
        actual.join()
        assertTrue(resumed)
        assertFalse(recovery.foreground(800))
    }

    @Test fun localTeardownNeverWaitsForRemoteStop() = runTest {
        val released = CompletableDeferred<Unit>()
        val stop = CompletableDeferred<Unit>()
        val cleanup = launch {
            finishDesktop({ stop.await() }, { released.complete(Unit) })
        }
        assertNotNull(withTimeoutOrNull(50) { released.await() })
        assertFalse(cleanup.isCompleted)
        cleanup.join()
        assertTrue(cleanup.isCompleted)
    }

    @Test fun retriesBusyAndOfflineButDoesNotReplayDenials() = runTest {
        var attempts = 0
        val result = resumeDesktop {
            when (++attempts) {
                1 -> throw RelayTransientDisconnectException()
                2 -> DesktopPreviewResponse(state = "busy")
                else -> DesktopPreviewResponse(state = "waiting")
            }
        }
        assertEquals("waiting", result.state)
        assertEquals(3, attempts)
        val denied = runCatching {
            resumeDesktop {
                attempts++
                throw RpcRemoteException("ERROR_CODE_UNAVAILABLE", "电脑端已取消共享")
            }
        }
        assertTrue(denied.exceptionOrNull() is RpcRemoteException)
        assertEquals(4, attempts)
        assertNull(withTimeoutOrNull(15_000) {
            resumeDesktop { DesktopPreviewResponse(state = "busy") }
        })
    }

    @Test fun backgroundReturnIsShortLivedAndRequiresRememberedLiveStream() {
        val recovery = DesktopRecovery()
        assertFalse(recovery.background(100))
        recovery.playing(false)
        assertFalse(recovery.background(200))
        recovery.playing(true)
        assertTrue(recovery.background(400))
        assertTrue(recovery.foreground(20_399))
        assertFalse(recovery.foreground(20_400))
        assertFalse(recovery.background(21_000))
    }

    @Test fun lostLeaseIsDistinctFromRefusedPermission() {
        val recovery = DesktopRecovery()
        val expired = RpcRemoteException("ERROR_CODE_UNAVAILABLE", "预览已结束，请重新打开")
        assertFalse(recovery.retry(0, expired))
        recovery.playing(true)
        assertFalse(recovery.retry(1, RpcRemoteException("ERROR_CODE_UNAVAILABLE", "电脑端已取消共享")))
        assertTrue(recovery.retry(2, expired))
    }

    @Test fun neverRetriesAuthorizationOrLoopsOnAnUnstableStream() {
        val recovery = DesktopRecovery()
        assertFalse(recovery.retry(0, RpcTimeoutException(1)))
        recovery.playing(true)
        assertFalse(recovery.retry(110, RpcRemoteException("ERROR_CODE_UNAVAILABLE", "电脑已锁屏")))
        assertFalse(recovery.retry(115, SecurityException()))
        assertTrue(recovery.retry(120, RpcTimeoutException(1)))
        assertFalse(recovery.retry(130, RpcTimeoutException(2)))
        recovery.playing(true)
        assertFalse(recovery.retry(150, DesktopInterrupted()))
        assertTrue(recovery.retry(31_000, DesktopInterrupted()))
        recovery.playing(false)
        assertFalse(recovery.retry(63_000, DesktopInterrupted()))
    }
}
