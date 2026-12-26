package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.behavior.Temperament
import kotlin.random.Random

/**
 * 一段空闲期只安排下一次小动作和一次小睡。页面只采样当前时刻，离屏时不运行定时器。
 * 触摸和任务会取消整个计划。体感只改变身体平衡，不会唤醒同屏的所有伙伴。
 */
internal class AvatarRest(private val random: Random) {
    private var night = false
    private var sleepAt = -1L
    private var wakeAt = 0L
    private var gestureAt = 0L
    private var previous = ""

    fun reset() {
        sleepAt = -1L
    }

    fun sample(now: Long, isNight: Boolean, fatigue: Float, traits: Temperament): String {
        if (sleepAt < 0L || night != isNight || now >= wakeAt) {
            night = isNight
            val tired = fatigue.coerceIn(0f, 100f) * .01f
            val alert = .8f + .4f * traits.energy
            val awake = if (night) random.nextLong(18_000L, 30_000L) else random.nextLong(55_000L, 86_000L)
            sleepAt = now + (awake * alert * (1f - .55f * tired)).toLong()
            val nap = if (night) random.nextLong(28_000L, 50_000L) else random.nextLong(7_000L, 14_000L)
            wakeAt = sleepAt + (nap * (1f + .45f * tired)).toLong()
            scheduleGesture(now, traits)
        }
        if (now >= sleepAt) return "stopped"
        val yawnAt = sleepAt - PixelStack.clipDurationMs("sleep_yawn")
        if (now >= yawnAt) {
            // 只有看到了入睡前的起势才播放哈欠。回到页面时不从头补播。
            return if (now - yawnAt <= 300L) "sleep_yawn" else "idle"
        }
        if (now < gestureAt) return "idle"
        val late = now - gestureAt > 300L
        scheduleGesture(now, traits)
        if (late || yawnAt - now < 2_500L) return "idle"

        // 每次只抽一个片段。读书和喝茶是闲暇动作，不产生任务事件。
        val choice = when {
            random.nextFloat() < traits.curiosity -> listOf("peek", "peek_right", "read")
            random.nextFloat() < traits.sociability -> listOf("nod", "peek", "peek_right")
            else -> listOf("coffee", "stretch", "nod")
        }
        previous = choice.filter { it != previous }.random(random)
        return previous
    }

    private fun scheduleGesture(now: Long, traits: Temperament) {
        gestureAt = now + (random.nextLong(7_000L, 15_000L) * (1.2f - .4f * traits.energy)).toLong()
    }
}
