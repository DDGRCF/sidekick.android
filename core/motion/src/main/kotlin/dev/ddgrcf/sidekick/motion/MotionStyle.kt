package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.Temperament
import dev.ddgrcf.sidekick.motion.growth.Activity
import kotlin.math.abs

/** 场景只规定注意力和动作范围，主动触摸、会话事件仍由各自的入口触发。 */
enum class MotionContext(val attention: Float, val pause: Float) {
    LIST(0.78f, 1.65f),
    CHAT(0.78f, 1.65f),
    INSPECTOR(1f, 1f),
    PLAYROOM(1f, 0.85f),
}

/** 体型决定惯性和擅长的动作，个体性格与养成习惯调整它们的权重。 */
internal class MotionStyle(id: String, traits: Temperament, habit: Activity?) {
    private val sturdy = id in setOf("lion", "dino", "cube_knight", "cube_dino", "cube_bot", "head_king")
    private val alert = id in setOf("spirit_deer", "cat", "fox", "nine_tail_fox", "cube_owl", "head_kitty")
    private val lively = id in setOf("dog", "bunny", "head_shiba", "head_slime", "head_frog", "cube_arcade")
    val energy = (0.68f * traits.energy + when {
        sturdy -> 0.06f
        lively -> 0.32f
        else -> 0.16f
    } + if (habit == Activity.TRAIN) 0.10f else 0f).coerceAtMost(1f)
    val curiosity = 0.65f * traits.curiosity + (if (alert) 0.33f else 0.1f) + if (habit == Activity.STUDY) 0.1f else 0f
    val sociability = 0.65f * traits.sociability + (if (lively) 0.30f else 0.1f) + if (habit == Activity.BOND) 0.1f else 0f
    val stiffness = 15f + 5f * energy + if (alert) 1.5f else 0f
    private val balanceGain = when {
        sturdy -> 0.74f
        alert -> 1.07f
        else -> 0.94f
    } + (traits.energy - 0.5f) * 0.22f

    fun respond(input: StackInteraction): StackInteraction {
        if (input.tiltX == 0f && input.tiltY == 0f && input.depth == 0f &&
            input.driftX == 0f && input.driftY == 0f && input.catchReach == 0f) return input
        val gain = balanceGain
        return input.copy(
            tiltX = input.tiltX * gain, tiltY = input.tiltY * gain,
            driftX = input.driftX * gain, driftY = input.driftY * gain,
            depth = input.depth * gain, catchReach = input.catchReach * gain * (0.82f + sociability * 0.36f),
        )
    }
}

/** 着地角色的上下位移来自提脚、起跳、下蹲。待机呼吸只带动上身。 */
internal val StackPose.effort: Float
    get() = maxOf(abs(stride), abs(stepLift), airborne, compress).coerceAtMost(1f)
