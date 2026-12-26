package dev.ddgrcf.sidekick.motion

import kotlin.math.abs

/** 身体先受力，爪子和耳朵有各自的滞后。抓边、触摸及正在执行的动作保留手势控制权。 */
internal fun StackPose.reactToMotion(input: StackInteraction, freePaws: Boolean): StackPose {
    val x = input.driftX.coerceIn(-1f, 1f)
    val y = input.driftY.coerceIn(-1f, 1f)
    val z = input.depth.coerceIn(-1f, 1f)
    val grasp = input.catchReach.coerceIn(0f, 1f)
    if (maxOf(abs(x), abs(y), abs(z), grasp) < 0.001f) return this
    val recoil = (-z).coerceAtLeast(0f)
    val brace = maxOf(grasp, abs(x) * 0.58f, abs(y) * 0.48f)
    val hands = freePaws && input.clingPaws == 0
    val catching = if (hands) grasp else 0f
    val lift = catching * 4.8f
    return copy(
        depth = z,
        shakeX = shakeX + 3.5f * x,
        bobY = bobY + y * 3f - recoil * 1.5f,
        pitch = (pitch + z * 0.17f + y * 0.10f).coerceIn(0.08f, 0.62f),
        roll = roll + x * 0.18f,
        squash = (squash * (1f - 0.08f * recoil + y * 0.05f)).coerceIn(0.74f, 1.24f),
        pawL = if (hands) maxOf(pawL, lift + 2.8f * x.coerceAtLeast(0f)) else pawL,
        pawR = if (hands) maxOf(pawR, lift + 2.8f * (-x).coerceAtLeast(0f)) else pawR,
        pawIn = maxOf(pawIn, catching * 0.85f),
        reach = maxOf(reach, catching),
        compress = maxOf(compress, recoil, y.coerceAtLeast(0f)),
        earLeft = earLeft - brace * 0.44f - x * 0.25f,
        earRight = earRight - brace * 0.44f + x * 0.25f,
        earLag = (earLag + x * 0.8f).coerceIn(-1f, 1f),
        surprisedMouth = surprisedMouth || (hands && brace > 0.62f),
    )
}
