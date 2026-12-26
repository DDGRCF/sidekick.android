package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 同一项互动在排程时就选好动作和时长，头像、圆盘和桌面共用。 */
enum class Locomotion(val clip: String) {
    GROUND("jump"), FLIGHT("soar"), WATER("swim");

    fun action(request: String): String =
        if (this != GROUND && travels(request)) clip else request

    companion object {
        fun of(id: String) = when (id) {
            "dragon", "azure_dragon", "ember_dragon", "frost_dragon", "storm_dragon",
            "phoenix", "cube_owl" -> FLIGHT
            "koi_fish", "star_jellyfish" -> WATER
            else -> GROUND
        }

        internal fun travels(action: String) = when (action) {
            "jump", "bounce", "hyper_hop", "pounce", "squat", "run", "cartwheel", "flip",
            "celebrate", "soar", "swim" -> true
            else -> false
        }
    }
}

/** 以原片段进度驱动侧倾和前探，扑翼、游动仍跟随连续时钟。也适用于直接渲染通用片段。 */
internal fun StackPose.forBody(mode: Locomotion): StackPose {
    if (mode == Locomotion.GROUND) return this
    if (travelPhase < 0f) {
        // 笑、拍手、轻触时保留表情与手势，过滤反复蹬地的弹性位移。
        return if (mood == "done" || mood == "clap" || mood == "dance" || mood == "party" || burstProgress > 0f)
            copy(bobY = bobY * 0.12f, squash = 1f) else this
    }
    val u = travelPhase
    val theta = u * PI.toFloat()
    val arc = if (u >= 1f) 0f else sin(theta)
    val lift = arc * arc
    val bank = sin(theta * 2f) * arc
    val flying = mode == Locomotion.FLIGHT
    return copy(
        mood = mode.clip, travelPhase = -1f,
        // 升力随前进逐渐建立，在弧顶转入滑翔。水中依靠尾鳍或伞膜推进。
        yaw = balanceX * 0.4f + bank * if (flying) 0.58f else 0.84f,
        roll = balanceX * 0.32f + bank * if (flying) 0.37f else 0.21f,
        pitch = 0.28f + balanceY * 0.14f - 0.12f * bank,
        shakeX = bank * if (flying) 2.6f else 3.8f,
        bobY = if (flying) -3.6f * lift else -1.6f * bank,
        reach = lift * 0.68f,
        excitement = lift * (0.6f + 0.4f * cos(theta)),
        airborne = 0f, compress = 0f, squash = 1f, stride = 0f, stepLift = 0f,
        pawL = 0f, pawR = 0f, pawIn = 0f,
    )
}
