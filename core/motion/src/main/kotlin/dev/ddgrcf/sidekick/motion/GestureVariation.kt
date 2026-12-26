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
    private enum class Gesture { LOOK, LISTEN, STRETCH, WAVE, DIP }
    private var gesture = Gesture.LOOK
    private var lastGesture = Gesture.LOOK

    private fun choose(style: MotionStyle, context: MotionContext): Gesture {
        var weight = 0f
        var choice = Gesture.LOOK
        for (candidate in Gesture.entries) {
            if (candidate == gesture) continue
            val preference = when (candidate) {
                Gesture.LOOK -> 0.7f + style.curiosity
                Gesture.LISTEN -> 0.22f + style.curiosity * 1.5f
                Gesture.STRETCH -> 0.24f + style.energy
                Gesture.WAVE -> if (context == MotionContext.INSPECTOR || context == MotionContext.PLAYROOM)
                    style.sociability * 1.8f else 0f
                Gesture.DIP -> 0.1f + style.energy * style.curiosity
            }
            val score = if (candidate == lastGesture) preference * 0.25f else preference
            if (score == 0f) continue
            weight += score
            if (random.nextFloat() * weight < score) choice = candidate
        }
        lastGesture = gesture
        return choice
    }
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

    fun pose(raw: StackPose, now: Long, traits: MotionStyle, context: MotionContext, intensity: Float): StackPose {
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
            val pause = random.nextInt(750, 2350) * speed * context.pause
            next = now + duration.toLong() + pause.toLong()
            gesture = choose(traits, context)
            val side = if (random.nextBoolean()) 1f else -1f
            turn = side * (0.14f + random.nextFloat() * 0.35f) * (0.58f + traits.curiosity)
            tilt = (random.nextFloat() - 0.48f) * 0.5f
            lean = (random.nextFloat() - 0.35f) * side * (0.24f + traits.sociability * 0.33f)
            lift = (random.nextFloat() - 0.26f) * (0.5f + traits.energy * 1.1f)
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
        val left = turn < 0f
        val listen = if (gesture == Gesture.LISTEN) ears else 0f
        val flick = listen * (0.58f + 0.30f * sin(u * 19f))
        val stretch = if (gesture == Gesture.STRETCH) body else 0f
        val wave = if (gesture == Gesture.WAVE) ears * (3.1f + 1.2f * sin(u * 20f)) else 0f
        val crouch = if (gesture == Gesture.DIP) body else 0f
        val paw = stretch * 3.1f + crouch * 0.6f
        return raw.copy(
            pawL = maxOf(raw.pawL, paw, if (left) wave else 0f),
            pawR = maxOf(raw.pawR, paw, if (left) 0f else wave),
            reach = maxOf(raw.reach, stretch * 0.7f, crouch * 0.45f),
            compress = maxOf(raw.compress, crouch * 0.8f),
            earLeft = raw.earLeft + if (left) flick else -listen * 0.24f,
            earRight = raw.earRight + if (left) -listen * 0.24f else flick,
            neck = raw.neck + turn * (listen * 0.33f + crouch * 0.24f),
            gazeX = raw.gazeX + turn * glance * 2.4f,
            gazeZ = raw.gazeZ - tilt * eyes * 2.6f,
            yaw = raw.yaw + turn * pivot,
            pitch = raw.pitch + tilt * body + dip + crouch * 0.16f - stretch * 0.13f,
            roll = raw.roll + lean * body,
            shakeX = raw.shakeX + turn * pivot * 7f,
            bobY = raw.bobY + dip * 1.8f + lift * (push * 0.35f - body) + crouch * 0.65f - stretch * 0.45f,
            squash = raw.squash * (1f + lift * (body - push * 2f) * 0.004f + stretch * 0.06f - crouch * 0.07f),
            earLag = raw.earLag + turn * (ears - body) * 1.7f,
        )
    }

    private fun envelope(t: Float, start: Float, rise: Float, fall: Float, end: Float): Float {
        val u = minOf((t - start) / (rise - start), (end - t) / (end - fall)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }
}
