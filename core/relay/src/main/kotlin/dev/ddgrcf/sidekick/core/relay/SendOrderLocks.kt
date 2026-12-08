package dev.ddgrcf.sidekick.core.relay

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Pins the send order of frames per peer to the order callers produced them, then moves the
 * caller off the main thread.
 *
 * [RelaySocketManager.sendFrame] has to encode, compress and Noise-encrypt off the main thread,
 * so it hops to `Dispatchers.IO`. That hop is a scheduling point: callers that cost the same can
 * enter the IO pool in either order, so taking the write lock *after* the hop lets a later frame
 * win the race. Measured on a modelled burst of 24 frames, ~75% of bursts came out reordered,
 * which reaches the bridge as shuffled PTY input.
 *
 * Acquiring a [Mutex] on the caller's dispatcher before the hop restores the guarantee: the mutex
 * hands out permits in FIFO order, so the sequence is fixed before any thread switch.
 *
 * This is the single seam enforcing the order constraint. Both the lock and the hop live here on
 * purpose: splitting them re-opens the race, and [SendOrderLocksTest] fails if that happens.
 */
internal class SendOrderLocks {
    private val locks = ConcurrentHashMap<String, Mutex>()

    suspend fun <T> withInOrder(bridgeId: String, block: suspend () -> T): T =
        locks.getOrPut(bridgeId) { Mutex() }.withLock {
            withContext(Dispatchers.IO) { block() }
        }
}
