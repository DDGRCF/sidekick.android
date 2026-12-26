package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.math.sin

/** 抓边时一侧固定，另一侧随全局时间挣扎。 */
internal fun StackInteraction.gripPaw(side: Int, time: Float) = when (clingPaws) {
    1 -> 5.2f
    2, 3 -> if ((side < 0) == (clingPaws == 2)) 5f else 1.6f + abs(sin(time * 14f)) * 1.4f
    else -> 3.8f
}

/** 显式事件和工作按正常幅度表现。只收敛自发动作，不缩小之后加上的体感。 */
internal val StackPose.sessionAmplitude: Float
    get() = when {
        mood == "stopped" || mood == "sleep_yawn" -> 0.12f
        burstProgress > 0f || surprisedMouth -> 1f
        mood == "idle" -> 0.36f
        mood in PixelStack.observing -> 0.62f
        else -> 1f
    }

internal val StackPose.orbitSec: Float
    get() = if (orbitClock >= 0f) orbitClock else animSec * motionScale

private fun StackPose.sessionMotion(): StackPose {
    val scale = sessionAmplitude
    if (scale == 1f) return this
    val head = 0.42f + scale * 0.58f
    return copy(
        yaw = yaw * head, roll = roll * head, pitch = 0.28f + (pitch - 0.28f) * head,
        shakeX = shakeX * scale, bobY = bobY * scale, squash = 1f + (squash - 1f) * scale,
        pawL = pawL * scale, pawR = pawR * scale, pawIn = pawIn * scale,
        stride = stride * scale, stepLift = stepLift * scale, airborne = airborne * scale,
        compress = compress * scale, reach = reach * scale, neck = neck * head,
        earLeft = earLeft * head, earRight = earRight * head, earLag = earLag * head,
        excitement = excitement * head, idleWeight = idleWeight * scale,
        blink = blink || mood == "stopped" || mood == "sleep_yawn",
        motionScale = scale,
    )
}

internal fun StackPose.projectMotion(character: PixelCharacter, interaction: StackInteraction): StackPose {
    val base = HiResSculpt.orient(character.id, this).sessionMotion()
    val grip = interaction.clingPaws != 0
    if (interaction.tiltX == 0f && interaction.tiltY == 0f && interaction.depth == 0f &&
        interaction.driftX == 0f && interaction.driftY == 0f && interaction.catchReach == 0f &&
        !grip && interaction.physicsSquash == 1f && !interaction.physicsScared &&
        interaction.physicsYawBoost == 0f && interaction.physicsEarLag == 0f) return base

    // 待机零帧的角度、位移与手势均为零。只采样体感，避免二次叠加视线、点击和入场动作。
    val input = StackInteraction(
        tiltX = interaction.tiltX, tiltY = interaction.tiltY, depth = interaction.depth,
        driftX = interaction.driftX, driftY = interaction.driftY, catchReach = interaction.catchReach,
        clingPaws = interaction.clingPaws,
        physicsScared = interaction.physicsScared,
        physicsSquash = interaction.physicsSquash,
        physicsYawBoost = interaction.physicsYawBoost,
        physicsEarLag = interaction.physicsEarLag,
    )
    val force = HiResSculpt.orient(character.id,
        PixelStack.pose("idle", 0L, interaction = character.style.respond(input)))
    val free = !grip && burstProgress == 0f && (base.mood == "idle" || base.mood in PixelStack.observing)
    fun paw(side: Int, height: Float, lift: Float) = when {
        grip -> input.gripPaw(side, animSec)
        free -> maxOf(height, lift)
        else -> height
    }
    return base.copy(
        yaw = base.yaw + force.yaw, roll = base.roll + force.roll,
        pitch = (base.pitch + (force.pitch - 0.28f)).coerceIn(0.08f, 0.62f),
        bobY = base.bobY + force.bobY, shakeX = base.shakeX + force.shakeX,
        squash = (base.squash * force.squash).coerceIn(0.74f, 1.24f),
        balanceX = force.balanceX, balanceY = force.balanceY, depth = force.depth,
        gazeX = base.gazeX + force.gazeX * (1f - abs(interaction.lookX).coerceAtMost(1f)),
        gazeZ = base.gazeZ + force.gazeZ * (1f - abs(interaction.lookY).coerceAtMost(1f)),
        earLag = (base.earLag + force.earLag).coerceIn(-1f, 1f),
        earLeft = base.earLeft + force.earLeft, earRight = base.earRight + force.earRight,
        pawL = paw(-1, base.pawL, force.pawL), pawR = paw(1, base.pawR, force.pawR),
        pawIn = if (free) maxOf(base.pawIn, force.pawIn) else base.pawIn,
        neck = base.neck + if (free) force.neck else 0f,
        reach = if (grip) 0f else maxOf(base.reach, force.reach),
        compress = maxOf(base.compress, force.compress),
        surprisedMouth = base.surprisedMouth || input.physicsScared || (free && force.surprisedMouth),
    )
}
