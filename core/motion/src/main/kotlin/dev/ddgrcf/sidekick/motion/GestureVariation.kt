package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Temperament
import kotlin.math.sin
import kotlin.random.Random

/** 仅在动作起点或一次停顿结束时选目标。眼睛、身体和耳朵依次跟随，再平滑回正。 */
internal class GestureVariation(private val random: Random) {
    private var start = 0L
    private var duration = 0f
    private var next = 0L
    private var turn = 0f
    private var tilt = 0f
    private var lift = 0f
    private var lean = 0f
    private var secondLook = 0f
    private var nod = 0f
    private var accent = 0f
    private var clip = 0L
    private var previous = -1L

    fun begin(action: String, now: Long) {
        next = now
        previous = -1L
        clip = if (PixelStack.isLoopingAction(action)) 0L else PixelStack.clipDurationMs(action)
    }

    /** 同一闭环动作可提前发力或稍作蓄势，首尾和外部事件时钟保持对齐。 */
    fun timing(elapsed: Long, traits: Temperament): Long {
        if (clip == 0L) return elapsed
        if (previous < 0L || elapsed < previous) {
            accent = (random.nextFloat() - 0.5f) * 0.88f + (traits.energy - 0.5f) * 0.4f
            lean = (random.nextFloat() - 0.5f) * (0.20f + 0.20f * traits.sociability)
        }
        previous = elapsed
        if (elapsed !in 1 until clip) return elapsed
        val u = elapsed.toFloat() / clip
        return (elapsed + accent * elapsed * (1f - u)).toLong()
    }

    fun pose(raw: StackPose, now: Long, traits: Temperament, intensity: Float): StackPose {
        if (clip > 0L) {
            if (previous !in 1 until clip) return raw
            val weight = sin(3.141593f * previous / clip)
            return raw.copy(roll = raw.roll + lean * weight, earLag = raw.earLag + lean * weight * 1.8f)
        }
        if (intensity <= 0f) return raw
        if (now >= next) {
            val speed = 1.28f - traits.energy * 0.54f
            start = now
            duration = random.nextInt(930, 2150) * speed
            next = now + duration.toLong() + (random.nextInt(280, 1720) * speed).toLong()
            val side = if (random.nextBoolean()) 1f else -1f
            turn = side * (0.14f + random.nextFloat() * 0.35f) * (0.58f + traits.curiosity)
            tilt = (random.nextFloat() - 0.48f) * 0.5f
            lean = (random.nextFloat() - 0.35f) * side * (0.24f + traits.sociability * 0.33f)
            lift = (random.nextFloat() - 0.26f) * (3f + traits.energy * 9f)
            secondLook = if (random.nextFloat() < traits.curiosity * 0.65f) 1f + random.nextFloat() * 0.7f else 0f
            nod = if (random.nextFloat() < traits.sociability * 0.65f) 0.12f + random.nextFloat() * 0.23f else 0f
        }
        val u = (now - start) / duration
        if (u >= 1f) return raw
        val eyes = envelope(u, 0f, 0.14f, 0.53f, 0.78f) * intensity
        val body = envelope(u, 0.08f, 0.39f, 0.62f, 0.96f) * intensity
        val ears = envelope(u, 0.17f, 0.46f, 0.68f, 1f) * intensity
        val push = envelope(u, 0f, 0.11f, 0.13f, 0.29f) * intensity
        // 二次观察先移开视线再转头，点头时重心随之下沉。
        val glance = eyes * (1f - secondLook * envelope(u, 0.31f, 0.47f, 0.78f, 0.95f))
        val pivot = body * (1f - secondLook * envelope(u, 0.39f, 0.68f, 0.96f, 1f))
        val dip = nod * intensity * envelope(u, 0.40f, 0.56f, 0.58f, 0.80f)
        return raw.copy(
            gazeX = raw.gazeX + turn * glance * 2.4f,
            gazeZ = raw.gazeZ - tilt * eyes * 2.6f,
            yaw = raw.yaw + turn * pivot,
            pitch = raw.pitch + tilt * body + dip,
            roll = raw.roll + lean * body,
            shakeX = raw.shakeX + turn * pivot * 7f,
            bobY = raw.bobY + dip * 9f + lift * (push * 0.35f - body),
            squash = raw.squash * (1f + lift * (body - push * 2f) * 0.004f),
            earLag = raw.earLag + turn * (ears - body) * 1.7f,
        )
    }

    private fun envelope(t: Float, start: Float, rise: Float, fall: Float, end: Float): Float {
        val u = minOf((t - start) / (rise - start), (end - t) / (end - fall)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }
}
