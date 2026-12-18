package dev.ddgrcf.sidekick.vm.session

/** 只采样本机发起的空闲轮次，不把插话、旧轮或回放当作新回复。时间来自同一单调时钟。 */
internal class FirstOutput(private val now: () -> Long) {
    private var request: String? = null
    private var after = 0L
    private var started = 0L
    private var turn = 0L

    fun start(id: String, afterSeq: Long) {
        request = id
        after = afterSeq
        started = now()
        turn = 0L
    }

    fun reset(id: String? = null) {
        if (id == null || request == id) request = null
    }

    fun user(seq: Long): Boolean {
        if (request == null || seq <= after) return false
        if (turn != 0L && turn != seq) {
            reset()
            return false
        }
        turn = seq
        return true
    }

    fun receive(turnId: String? = null): OutputTiming? {
        if (request == null || turn == 0L || (turnId != null && turnId.toLongOrNull() != turn)) return null
        reset()
        val received = now()
        return OutputTiming(received, received - started)
    }
}

/** 时间包含模型等待和传输。首帧回调仅代表 Compose 帧时机。 */
class OutputTiming internal constructor(val received: Long, val waitMs: Long) {
    private var sampled = false

    internal fun frameDelay(now: Long): Long? {
        if (sampled) return null
        sampled = true
        return (now - received).takeIf { it in 0..5_000 }
    }
}
