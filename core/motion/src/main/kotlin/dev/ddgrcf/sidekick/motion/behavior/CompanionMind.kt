package dev.ddgrcf.sidekick.motion.behavior

import dev.ddgrcf.sidekick.motion.Cue
import dev.ddgrcf.sidekick.motion.growth.Activity
import kotlin.random.Random

enum class Feeling { CALM, CURIOUS, HAPPY, WORRIED, TIRED }
enum class Experience(val mood: Int, val curiosity: Int, val effort: Int) {
    DISCOVER(4, 34, 2), EXPLORE(2, -18, 0), PRACTICE(6, 3, 18),
    FAIL(-34, 8, 6), PASS(34, 0, 2), RECOVER(65, 0, 2),
    COMPANY(22, 0, -4), BREAK(4, -5, -28), DUEL(13, 0, 24),
}

/** 最近八次经历，按单调时间衰减。读取不改变状态，帧率不会影响判断。 */
class CompanionMind(private val random: Random = Random.Default) {
    private val events = arrayOfNulls<Experience>(8)
    private val times = LongArray(events.size)
    private var cursor = 0
    private var recorded = 0
    private var effort = 0f
    private var updated = 0L
    private var working = false
    private val recentActions = arrayOfNulls<String>(3)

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

    /** 先满足当前情绪，再按个性和习惯挑选。候选不足时从最早的动作开始解除冷却。 */
    fun idle(now: Long, habit: Activity?, fallback: String, traits: Temperament? = null): String {
        val mood = feeling(now)
        val pool = when (mood) {
            Feeling.TIRED -> tired
            Feeling.WORRIED -> worried
            Feeling.CURIOUS -> curious
            Feeling.HAPPY -> happy
            Feeling.CALM -> {
                if (recentActions[0] == null && habit != null) return remember(fallback)
                if (random.nextFloat() < 0.32f && fallback !in recentActions) return remember(fallback)
                val study = (traits?.curiosity ?: 0.5f) + if (habit == Activity.STUDY) 1f else 0f
                val train = (traits?.energy ?: 0.5f) + if (habit == Activity.TRAIN) 1f else 0f
                val bond = (traits?.sociability ?: 0.5f) + if (habit == Activity.BOND) 1f else 0f
                val draw = random.nextFloat() * (study + train + bond + 0.5f)
                when {
                    draw < study -> curious
                    draw < study + train -> active
                    draw < study + train + bond -> social
                    else -> quiet
                }
            }
        }
        if (recentActions[0] == null && traits == null) {
            return remember(if (mood == Feeling.CALM) fallback else pool.first())
        }
        // 至少保留两个候选，避免小动作池被冷却限制成固定轮播。
        val limit = minOf(recentActions.size, pool.size - 2)
        var picked = fallback
        var count = 0
        for (candidate in pool) {
            if ((0 until limit).any { recentActions[it] == candidate }) continue
            if (random.nextInt(++count) == 0) picked = candidate
        }
        return remember(picked)
    }

    private fun remember(action: String): String {
        recentActions[2] = recentActions[1]
        recentActions[1] = recentActions[0]
        recentActions[0] = action
        return action
    }

    fun preview(now: Long): CompanionMind = CompanionMind().also {
        events.copyInto(it.events)
        times.copyInto(it.times)
        recentActions.copyInto(it.recentActions)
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
        recentActions.fill(null)
    }

    companion object {
        const val MEMORY_MS = 120_000L
        private val tired = arrayOf("sleep_yawn", "stretch", "coffee", "stopped")
        private val worried = arrayOf("thinking", "peek", "read", "confused", "nod")
        private val curious = arrayOf("search", "read", "peek_right", "peek", "thinking", "nod")
        // 自发动作保持支撑。跳跃、翻滚和冲刺由触摸、切磋等明确事件发起。
        private val happy = arrayOf("wave", "nod", "sing", "clap", "laugh", "proud")
        private val active = arrayOf("stretch", "proud", "salute", "search", "nod", "peek")
        private val social = arrayOf("wave", "sing", "love", "bow", "shy", "laugh")
        private val quiet = arrayOf("coffee", "stretch", "eat", "read", "idle")
    }
}
