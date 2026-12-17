package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.StreamingMessageState
import dev.ddgrcf.sidekick.vm.draftDelayMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 仅合并同轮中间帧。首字、状态变化与结束帧立即交给界面。 */
internal class StreamingCoordinator(
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val current: () -> StreamingMessageState,
    private val apply: (Boolean, String, String, String, String) -> Unit,
) {
    private var lastEmission = 0L
    private var pending: StreamingMessageState? = null
    private var job: Job? = null

    fun reset() {
        job?.cancel()
        job = null
        pending = null
        lastEmission = 0L
    }

    fun submit(active: Boolean, text: String, thinking: String, status: String, model: String) {
        val cur = current()
        val wait = draftDelayMs(now() - lastEmission,
            (cur.text.isEmpty() && text.isNotEmpty()) || (cur.thinking.isEmpty() && thinking.isNotEmpty()))
        if (!active || !cur.active || status != cur.status || wait == 0L) {
            reset()
            lastEmission = now()
            apply(active, text, thinking, status, model)
            return
        }
        pending = StreamingMessageState(active = active, text = text, thinking = thinking, status = status, model = model)
        if (job != null) return
        job = scope.launch {
            delay(wait)
            job = null
            val latest = pending ?: return@launch
            pending = null
            lastEmission = now()
            apply(latest.active, latest.text, latest.thinking, latest.status, latest.model.orEmpty())
        }
    }
}
