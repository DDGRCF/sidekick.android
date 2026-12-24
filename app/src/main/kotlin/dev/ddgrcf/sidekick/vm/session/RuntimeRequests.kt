package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 主线程独占。一次提交只允许回滚自身，远端已解决或切换路由后迟到的失败无效。 */
internal class RuntimeRequests(private val scope: CoroutineScope, private val now: () -> Long = System::currentTimeMillis) {
    class Submission(val request: RuntimeRequestUi)

    private val waiting = MutableStateFlow<List<RuntimeRequestUi>>(emptyList())
    private val answered = MutableStateFlow<Set<String>>(emptySet())
    private val sending = mutableMapOf<String, Submission>()
    private val timers = mutableMapOf<String, Job>()
    private val deadlines = mutableMapOf<String, Job>()
    private val recovered = MutableStateFlow("")
    val recoveredText = recovered.asStateFlow()
    private val replayDrafts = mutableMapOf<String, RuntimeRequestUi>()
    private var endedText = ""
    fun consumeRecovery() {
        replayDrafts.clear()
        endedText = ""
        recovered.value = ""
    }

    // A new subscription starts with config and replays only still-pending requests.
    // Retire old cards immediately so a missed cancellation cannot intercept a message.
    fun startSnapshot() {
        endedText = recovered.value
        replayDrafts.clear()
        for (request in waiting.value) {
            deadlines.remove(request.requestId)?.cancel()
            if (request.custom.isNotEmpty() || request.selections.isNotEmpty()) {
                replayDrafts[request.requestId] = request
            }
        }
        waiting.value = emptyList()
        publishRecovery()
    }
    val pending = waiting.asStateFlow()
    val answeredIds = answered.asStateFlow()

    fun receive(request: RuntimeRequestUi) {
        val id = request.requestId
        if (id in sending || id in answered.value) return
        val active = waiting.value.firstOrNull { it.requestId == id }
        if (active == request) return
        val old = active ?: replayDrafts.remove(id)?.also {
            if (it.questions != request.questions) recover(it) else publishRecovery()
        }
        if (old != null && old.questions == request.questions) {
            request.custom.putAll(old.custom)
            request.selections.putAll(old.selections)
        }
        deadlines.remove(id)?.cancel()
        waiting.value = (waiting.value.filterNot { it.requestId == id } + request).sortedByDescending { it.blocking }
        request.deadlineMs?.let { end ->
            if (end <= now()) {
                resolve(id)
            } else {
                deadlines[id] = scope.launch {
                    delay((end - now()).coerceAtLeast(0))
                    if (id !in sending) resolve(id)
                }
            }
        }
    }

    fun isExpired(request: RuntimeRequestUi) = request.deadlineMs?.let { it <= now() } == true

    fun begin(request: RuntimeRequestUi, hideQuestion: Boolean): Submission? {
        val id = request.requestId
        if (request !in waiting.value || id in sending) return null
        if (isExpired(request)) {
            resolve(id)
            return null
        }
        waiting.value = waiting.value.filterNot { it.requestId == id }
        if (hideQuestion) {
            answered.value += id
            timers[id] = scope.launch {
                delay(45_000L)
                timers.remove(id)
                answered.value -= id
            }
        }
        return Submission(request).also { sending[id] = it }
    }

    fun isCurrent(submission: Submission) = sending[submission.request.requestId] === submission

    fun finish(submission: Submission, success: Boolean): Boolean {
        if (!isCurrent(submission)) return false
        val request = submission.request
        sending.remove(request.requestId)
        if (success) {
            deadlines.remove(request.requestId)?.cancel()
        } else if (isExpired(request)) {
            recover(request)
            resolve(request.requestId)
        } else {
            timers.remove(request.requestId)?.cancel()
            answered.value -= request.requestId
            waiting.value = (listOf(request) + waiting.value).sortedByDescending { it.blocking }
        }
        return true
    }

    private fun draftText(request: RuntimeRequestUi) = if (request.isAgentSurface) "" else request.questions.mapNotNull { q ->
        request.custom[q.id]?.takeIf { it.isNotBlank() }
    }.joinToString("\n")

    private fun publishRecovery() {
        recovered.value = (listOf(endedText) + replayDrafts.values.map(::draftText))
            .filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun recover(request: RuntimeRequestUi) {
        endedText = listOf(endedText, draftText(request)).filter { it.isNotBlank() }.joinToString("\n")
        publishRecovery()
    }

    fun resolve(id: String, rejected: Boolean = false) {
        val inFlight = sending.remove(id)?.request
        val request = waiting.value.firstOrNull { it.requestId == id }
            ?: inFlight?.takeIf { rejected }
        request?.let(::recover)
        deadlines.remove(id)?.cancel()
        waiting.value = waiting.value.filterNot { it.requestId == id }
        timers.remove(id)?.cancel()
        answered.value -= id
    }

    fun reset() {
        consumeRecovery()
        deadlines.values.forEach { it.cancel() }
        deadlines.clear()
        timers.values.forEach { it.cancel() }
        timers.clear()
        sending.clear()
        waiting.value = emptyList()
        answered.value = emptySet()
    }
}
