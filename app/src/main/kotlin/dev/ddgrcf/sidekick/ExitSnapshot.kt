package dev.ddgrcf.sidekick

import android.app.ActivityManager
import android.os.Build
import android.os.Debug
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Metadata only. Android attaches the last successful sample to this process's exit record. */
internal class ExitSnapshot {
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val peak = AtomicLong()
    @Volatile private var network = "-"
    @Volatile private var relay = "-"
    @Volatile private var model = "off"
    @Volatile private var trim = -1
    @Volatile private var overflow = false

    fun start(scope: CoroutineScope, manager: ActivityManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        scope.launch {
            while (true) {
                if (model == "off") changes.receive()
                else kotlinx.coroutines.withTimeoutOrNull(30_000L) { changes.receive() }
                val runtime = Runtime.getRuntime()
                val heap = (runtime.totalMemory() - runtime.freeMemory()) / 1048576
                val native = Debug.getNativeHeapAllocatedSize() / 1048576
                val sample = encode(System.currentTimeMillis() / 1000, heap, native)
                runCatching { manager.setProcessStateSummary(sample) }
                delay(2000)
            }
        }
    }

    fun relay(state: String, bytes: Long) {
        peak.updateAndGet { maxOf(it, bytes) }
        when (state) {
            "OVERFLOW" -> overflow = true
            "QUEUE" -> Unit
            else -> relay = state
        }
        changes.trySend(Unit)
    }

    fun network(state: String) {
        network = state
        changes.trySend(Unit)
    }

    fun model(state: String) {
        if (model == state) return
        model = state
        changes.trySend(Unit)
    }

    fun trim(level: Int) {
        trim = level
        changes.trySend(Unit)
    }

    internal fun encode(time: Long, heap: Long, native: Long): ByteArray =
        ("sk1 t=$time net=$network ws=$relay llm=$model heapMiB=$heap nativeMiB=$native " +
            "peakKiB=${peak.get() / 1024} full=${if (overflow) 1 else 0} trim=$trim")
            .take(128).toByteArray(Charsets.US_ASCII)
}
