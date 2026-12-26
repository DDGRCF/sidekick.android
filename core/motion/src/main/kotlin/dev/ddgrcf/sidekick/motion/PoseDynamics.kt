package dev.ddgrcf.sidekick.motion

import kotlin.math.exp

/**
 * 每个通道保留自己的速度。目标改变时只替换目标值，从当前姿势继续走。
 * 取临界阻尼方程的解析解，采样率变化时不需要补播中间帧。
 */
internal class PoseDynamics {
    private enum class Joint {
        YAW, PITCH, ROLL, BOB, SHAKE, SQUASH, PAW_L, PAW_R, PAW_IN, LOOK_X, LOOK_Z, EAR_LAG,
        EAR_L, EAR_R, NECK, REACH, COMPRESS, STRIDE, STEP_LIFT, AIR, REST, FOCUS, EXCITEMENT, IDLE
    }

    private val velocity = FloatArray(Joint.entries.size)
    private var current: StackPose? = null

    fun reset(pose: StackPose) {
        current = pose
        velocity.fill(0f)
    }

    fun syncAngles(yaw: Float, roll: Float) {
        current = current?.copy(yaw = yaw, roll = roll)
        velocity[Joint.YAW.ordinal] = 0f
        velocity[Joint.ROLL.ordinal] = 0f
    }

    fun step(goal: StackPose, dtSec: Float, stiffness: Float, maxYawRate: Float): StackPose {
        val last = current ?: return goal.also { reset(it) }
        val dt = dtSec.coerceIn(0f, 0.6f)
        val body = stiffness * 1.45f
        val eyes = stiffness * 2.8f
        val bodyDecay = exp(-body * dt)
        val eyeDecay = exp(-eyes * dt)
        fun follow(joint: Joint, from: Float, to: Float, fast: Boolean = false): Float {
            val omega = if (fast) eyes else body
            val decay = if (fast) eyeDecay else bodyDecay
            val i = joint.ordinal
            val offset = from - to
            val change = velocity[i] + omega * offset
            velocity[i] = (velocity[i] - omega * change * dt) * decay
            return to + (offset + change * dt) * decay
        }
        fun angle(joint: Joint, from: Float, to: Float, rate: Float): Float {
            val next = follow(joint, from, from + PixelStack.wrapAngle(to - from))
            val limit = rate * dt
            val travel = (next - from).coerceIn(-limit, limit)
            velocity[joint.ordinal] = velocity[joint.ordinal].coerceIn(-rate, rate)
            return PixelStack.wrapAngle(from + travel)
        }
        // 视线先到、头身跟随。平移弹簧和传感器已按事件时钟积分，避免二次阻尼。
        val result = goal.copy(
            yaw = angle(Joint.YAW, last.yaw, goal.yaw, minOf(maxYawRate, 16f)),
            roll = angle(Joint.ROLL, last.roll, goal.roll, 16f),
            pitch = follow(Joint.PITCH, last.pitch, goal.pitch),
            bobY = follow(Joint.BOB, last.bobY, goal.bobY),
            shakeX = follow(Joint.SHAKE, last.shakeX, goal.shakeX),
            squash = follow(Joint.SQUASH, last.squash, goal.squash),
            pawL = follow(Joint.PAW_L, last.pawL, goal.pawL),
            pawR = follow(Joint.PAW_R, last.pawR, goal.pawR),
            pawIn = follow(Joint.PAW_IN, last.pawIn, goal.pawIn),
            gazeX = follow(Joint.LOOK_X, last.gazeX, goal.gazeX, true),
            gazeZ = follow(Joint.LOOK_Z, last.gazeZ, goal.gazeZ, true),
            earLag = follow(Joint.EAR_LAG, last.earLag, goal.earLag),
            earLeft = follow(Joint.EAR_L, last.earLeft, goal.earLeft),
            earRight = follow(Joint.EAR_R, last.earRight, goal.earRight),
            neck = follow(Joint.NECK, last.neck, goal.neck),
            reach = follow(Joint.REACH, last.reach, goal.reach),
            compress = follow(Joint.COMPRESS, last.compress, goal.compress),
            stride = follow(Joint.STRIDE, last.stride, goal.stride),
            stepLift = follow(Joint.STEP_LIFT, last.stepLift, goal.stepLift),
            airborne = follow(Joint.AIR, last.airborne, goal.airborne),
            rest = follow(Joint.REST, last.rest, goal.rest),
            focus = follow(Joint.FOCUS, last.focus, goal.focus),
            excitement = follow(Joint.EXCITEMENT, last.excitement, goal.excitement),
            idleWeight = follow(Joint.IDLE, last.idleWeight, goal.idleWeight),
        )
        current = result
        return result
    }
}
