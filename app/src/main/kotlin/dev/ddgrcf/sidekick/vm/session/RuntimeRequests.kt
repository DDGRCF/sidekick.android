package dev.ddgrcf.sidekick.vm.session

import dev.ddgrcf.sidekick.vm.RuntimeRequestUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 主线程独占。一次提交只允许回滚自身，远端已解决或切换路由后迟到的失败无效。 */
internal class RuntimeRequests(private val scope: CoroutineScope) {
    class Submission(val request: RuntimeRequestUi)

    private val waiting = MutableStateFlow<List<RuntimeRequestUi>>(emptyList())
    private val answered = MutableStateFlow<Set<String>>(emptySet())
    private val sending = mutableMapOf<String, Submission>()
    private val timers = mutableMapOf<String, Job>()
    val pending = waiting.asStateFlow()
    val answeredIds = answered.asStateFlow()

    fun receive(request: RuntimeRequestUi) {
        val id = request.requestId
        if (id in sending || id in answered.value) return
        waiting.value = waiting.value.filterNot { it.requestId == id } + request
    }

    fun begin(request: RuntimeRequestUi, hideQuestion: Boolean): Submission? {
        val id = request.requestId
        if (request !in waiting.value || id in sending) return null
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
        if (!success) {
            resolve(request.requestId)
            waiting.value = listOf(request) + waiting.value
        }
        return true
    }

    fun resolve(id: String) {
        sending.remove(id)
        waiting.value = waiting.value.filterNot { it.requestId == id }
        timers.remove(id)?.cancel()
        answered.value -= id
    }

    fun reset() {
        timers.values.forEach { it.cancel() }
        timers.clear()
        sending.clear()
        waiting.value = emptyList()
        answered.value = emptySet()
    }
}
