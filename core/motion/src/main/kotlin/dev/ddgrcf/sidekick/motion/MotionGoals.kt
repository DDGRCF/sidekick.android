package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 将动作时间、腾空高度和落地压力统一交给骨架。表情可能已经归为 done，
 * 所以在这里使用原始动作计算目标，绘制时不再用表情反推步态。
 */
internal fun StackPose.withMotionGoals(action: String, progress: Float, envelope: Float, freePaws: Boolean): StackPose {
    if (action == "soar") return forBody(Locomotion.FLIGHT)
    if (action == "swim") return forBody(Locomotion.WATER)
    val flight = when (action) {
        "jump", "pounce", "hyper_hop", "bounce", "celebrate", "flip", "cartwheel" ->
            (-bobY / 6f).coerceIn(0f, 1f)
        else -> 0f
    }
    val load = when (action) {
        "jump", "pounce", "squat" -> ((1f - squash) * 5f).coerceIn(0f, 1f)
        else -> 0f
    }
    val extension = when (action) {
        "stretch" -> 0.75f * sin(progress * PI.toFloat())
        "pounce" -> flight
        else -> 0f
    }
    if (action == "run") {
        val phase = progress * 4f * PI.toFloat()
        val swing = sin(phase) * envelope
        return copy(
            stride = swing, stepLift = cos(phase) * envelope,
            pawL = if (freePaws) 2.2f * (envelope + swing) else pawL,
            pawR = if (freePaws) 2.2f * (envelope - swing) else pawR,
        )
    }
    if (flight == 0f && load == 0f && extension <= 0f) return this
    return copy(airborne = flight, compress = maxOf(compress, load), reach = maxOf(reach, extension))
}
