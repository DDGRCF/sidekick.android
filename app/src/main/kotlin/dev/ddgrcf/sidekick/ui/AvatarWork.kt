package dev.ddgrcf.sidekick.ui

import android.os.SystemClock
import dev.ddgrcf.sidekick.data.ToolActivityKind
import dev.ddgrcf.sidekick.data.UiPart
import dev.ddgrcf.sidekick.data.classifyToolKind
import dev.ddgrcf.sidekick.data.normalizeToolName
import dev.ddgrcf.sidekick.motion.Cue
import dev.ddgrcf.sidekick.motion.CuePolicy
import dev.ddgrcf.sidekick.motion.LocalCues
import dev.ddgrcf.sidekick.motion.growth.Activity

/** 仅保存限定数量的调用标识与分类，按调用关联结果，不保存工具参数、输出或正文。 */
internal class AvatarWork(private val policy: CuePolicy = LocalCues) {
    private data class Call(val kind: ToolActivityKind, val verified: Boolean)
    private val pending = linkedMapOf<String, Call>()
    private val finished = linkedSetOf<String>()
    private var lastSeq: Long? = null
    private var lastCue = Cue.NEUTRAL
    private var cueAt = 0L
    var cue: Cue
        get() = if (SystemClock.uptimeMillis() - cueAt < 90_000L) lastCue else Cue.NEUTRAL
        private set(value) {
            lastCue = value
            cueAt = SystemClock.uptimeMillis()
        }
    var habit: Activity? = null
        private set

    fun begin() { habit = null }

    fun prompt(text: String) {
        cue = LocalCues.prompt(text)
    }

    fun accept(seq: Long, parts: List<UiPart>, director: AvatarDirector) {
        val initial = lastSeq == null
        if (seq < (lastSeq ?: seq)) return
        lastSeq = seq
        for ((index, part) in parts.withIndex()) {
            when (part) {
                is UiPart.ToolCall -> {
                    val id = part.callId.ifBlank { "$seq/$index" }
                    if (id in pending || id in finished) continue
                    val name = normalizeToolName(part.name)
                    pending[id] = Call(classifyToolKind(name), isVerification(name))
                    if (!initial) director.onToolCall(name)
                }
                is UiPart.ToolResult -> {
                    val id = part.callId.ifBlank { "$seq/$index" }
                    if (!finished.add(id)) continue
                    val call = pending.remove(id)
                    if (initial) continue
                    val verified = call?.verified == true
                    val kind = if (verified) ToolActivityKind.COMMAND else call?.kind
                    val activity = when (kind) {
                        ToolActivityKind.READ, ToolActivityKind.SEARCH, ToolActivityKind.WEB -> Activity.STUDY
                        ToolActivityKind.EDIT, ToolActivityKind.COMMAND -> Activity.TRAIN
                        ToolActivityKind.AGENT -> Activity.BOND
                        else -> null
                    }
                    if (!part.isError && activity != null) {
                        if (habit != activity && activity != Activity.TRAIN) {
                            director.mind.learn(activity, SystemClock.uptimeMillis())
                        }
                        habit = activity
                    }
                    if (part.isError || verified || (cue == Cue.NEUTRAL && activity == Activity.STUDY)) {
                        cue = policy.suggest(activity, part.isError) ?: LocalCues.suggest(activity, part.isError)
                    }
                    director.onToolResult(part.isError, verified = verified)
                }
                else -> continue
            }
            if (pending.size > 64) pending.remove(pending.keys.first())
            if (finished.size > 128) finished.remove(finished.first())
        }
    }
}

internal fun isVerification(name: String) = name == "run_checks" ||
    name.split('_', '-', '.').any { it == "test" || it == "tests" || it == "build" || it == "compile" }

/** 列表和聊天同步疲劳与轮次。仅用本轮已观察到的成功工具结算成长，工作标志消失本身不能触发庆祝。 */
internal class AvatarTurn {
    private var started: Long? = null
    private var baseline = -1L
    private var answered = false
    private var latest = -1L

    fun observe(
        ctrl: AgentAvatarController, phase: String, seq: Long? = null, parts: List<UiPart>? = null,
        assistant: Boolean = false, now: Long = SystemClock.uptimeMillis(),
    ): Activity? {
        val working = phase.isAvatarWorking()
        ctrl.director.mind.work(working, now)
        if (seq != null) latest = maxOf(latest, seq)
        if (working && started == null) {
            started = now
            baseline = latest
            answered = false
            ctrl.work.begin()
        }
        if (seq != null && parts != null) {
            if (baseline < 0) baseline = seq
            ctrl.work.accept(seq, parts, ctrl.director)
            if (started != null && seq > baseline && assistant &&
                parts.any { it is UiPart.Media || (it is UiPart.Text && it.text.isNotBlank()) }) answered = true
        }
        if (working || phase == "approval" || phase == "question") return null
        val start = started ?: return null
        started = null
        if (phase == "idle" && (answered || (seq != null && ctrl.work.habit != null))) {
            ctrl.director.onTurnFinished(now - start, now)
            ctrl.touchWake()
            return ctrl.work.habit
        }
        return null
    }
}
