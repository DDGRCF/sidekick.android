package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.core.protocol.RpcRemoteException
import dev.ddgrcf.sidekick.core.protocol.RpcTimeoutException
import dev.ddgrcf.sidekick.core.relay.RelayTransientDisconnectException
import dev.ddgrcf.sidekick.proto.v1.DesktopPreviewResponse
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

class DesktopRecoveryTest {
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
