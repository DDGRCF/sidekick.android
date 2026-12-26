package dev.ddgrcf.sidekick.motion.behavior

import dev.ddgrcf.sidekick.motion.Cue
import dev.ddgrcf.sidekick.motion.growth.Activity

enum class Feeling { CALM, CURIOUS, HAPPY, WORRIED, TIRED }
enum class Experience(val mood: Int, val curiosity: Int, val effort: Int) {
    DISCOVER(4, 34, 2), EXPLORE(2, -18, 0), PRACTICE(6, 3, 18),
    FAIL(-34, 8, 6), PASS(34, 0, 2), RECOVER(65, 0, 2),
    COMPANY(22, 0, -4), BREAK(4, -5, -28), DUEL(13, 0, 24),
}

/** 最近八次经历，按单调时间衰减。读取不改变状态，帧率不会影响判断。 */
class CompanionMind {
    private val events = arrayOfNulls<Experience>(8)
    private val times = LongArray(events.size)
    private var cursor = 0
    private var recorded = 0
    private var effort = 0f
    private var updated = 0L
    private var working = false
    private var lastChoice = ""
    private var choice = 0

    fun fatigue(now: Long): Float {
        val elapsed = (now - updated).coerceAtLeast(0L)
        return (effort + if (working) elapsed / 1500f else -elapsed / 3000f).coerceIn(0f, 100f)
    }

    fun work(active: Boolean, now: Long) {
        if (active == working) return
        effort = fatigue(now)
        updated = now
        working = active
    }

    fun record(event: Experience, now: Long) {
        effort = (fatigue(now) + event.effort).coerceIn(0f, 100f)
        updated = now
        times[cursor] = now
        events[cursor] = event
        cursor = (cursor + 1) % events.size
        recorded = (recorded + 1).coerceAtMost(events.size)
    }

    fun learn(activity: Activity, now: Long) = record(when (activity) {
        Activity.STUDY -> Experience.DISCOVER
        Activity.TRAIN -> Experience.PRACTICE
        Activity.BOND -> Experience.COMPANY
    }, now)

    fun recent(event: Experience, now: Long): Int {
        var count = 0
        for (i in events.indices) {
            if (events[i] == event && now - times[i] in 0 until MEMORY_MS) count++
        }
        return count
    }

    private fun score(now: Long, curiosity: Boolean): Float {
        var sum = 0f
        for (i in events.indices) {
            val event = events[i] ?: continue
            val age = now - times[i]
            if (age !in 0 until MEMORY_MS) continue
            val weight = 1f - age.toFloat() / MEMORY_MS
            sum += weight * if (curiosity) event.curiosity else event.mood
        }
        return sum.coerceIn(-100f, 100f)
    }

    fun curiosity(now: Long) = score(now, true).coerceAtLeast(0f)
    fun mood(now: Long) = score(now, false)
    fun feeling(now: Long): Feeling {
        if (fatigue(now) >= 65) return Feeling.TIRED
        val tone = mood(now)
        return when {
            tone <= -20 -> Feeling.WORRIED
            curiosity(now) >= 25 -> Feeling.CURIOUS
            tone >= 18 -> Feeling.HAPPY
            else -> Feeling.CALM
        }
    }

    fun cue(now: Long): Cue = when (feeling(now)) {
        Feeling.TIRED -> Cue.REST
        Feeling.WORRIED -> Cue.SETBACK
        Feeling.CURIOUS -> Cue.DISCOVERY
        else -> Cue.NEUTRAL
    }

    /** 只在空闲动作的选择点调用。中性时交还物种自己的动作池。 */
    fun idle(now: Long, habit: Activity?, fallback: String): String {
        val pool = when (feeling(now)) {
            Feeling.TIRED -> tired
            Feeling.WORRIED -> worried
            Feeling.CURIOUS -> curious
            Feeling.HAPPY -> happy
            Feeling.CALM -> when {
                choice % 2 != 0 -> null
                habit == Activity.TRAIN -> active
                habit == Activity.STUDY -> curious
                habit == Activity.BOND -> social
                else -> null
            }
        }
        val index = choice++ and Int.MAX_VALUE
        var picked = pool?.get(index % pool.size) ?: fallback
        if (picked == lastChoice) {
            picked = if (pool != null) pool[(index % pool.size + 1) % pool.size]
                else if (picked == "peek") "stretch" else "peek"
        }
        lastChoice = picked
        return picked
    }

    fun preview(now: Long): CompanionMind = CompanionMind().also {
        events.copyInto(it.events)
        times.copyInto(it.times)
        it.cursor = cursor
        it.effort = fatigue(now)
        it.updated = now
    }

    /** 只合并预览期间发生的经历，保留编辑期间真实任务的记忆和计时。 */
    fun applyTo(live: CompanionMind, now: Long) {
        require(live !== this)
        for (back in recorded downTo 1) {
            val index = (cursor + events.size - back) % events.size
            if (now - times[index] in 0 until MEMORY_MS) live.record(events[index]!!, now)
        }
        recorded = 0
    }

    fun reset() {
        events.fill(null)
        recorded = 0
        effort = 0f
        working = false
        lastChoice = ""
        choice = 0
    }

    companion object {
        const val MEMORY_MS = 120_000L
        private val tired = arrayOf("sleep_yawn", "stretch", "coffee", "stopped")
        private val worried = arrayOf("thinking", "peek", "read")
        private val curious = arrayOf("search", "read", "peek_right")
        private val happy = arrayOf("dance", "wave", "bounce", "sing")
        private val active = arrayOf("squat", "stretch", "jump")
        private val social = arrayOf("wave", "sing", "love")
    }
}
