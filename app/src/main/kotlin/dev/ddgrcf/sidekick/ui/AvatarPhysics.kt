package dev.ddgrcf.sidekick.ui

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sin

/** 桌面玩偶的真实 2D 重力物理状态。 */
internal enum class AvatarPhysicsState {
    GROUNDED,
    SLIDING,
    CLINGING,
    FALLING,
}

/** 抓取“围栏”的方向模式，用于切换旋转支点、爪势与像素爪扣提示。 */
internal enum class AvatarClingMode {
    NONE,
    SLIDE,
    TOP,
    LEFT,
    RIGHT,
}

/** 每帧物理求解输出，驱动绘制层位移、单摆旋转、支点与体素爪势。 */
internal data class AvatarPhysicsOutput(
    val state: AvatarPhysicsState = AvatarPhysicsState.GROUNDED,
    val clingMode: AvatarClingMode = AvatarClingMode.NONE,
    val offsetXdp: Float = 0f,
    val offsetYdp: Float = 0f,
    val rollRad: Float = 0f,
    val yawRad: Float = 0f,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 0.88f,
    val squashMod: Float = 1f,
    val clingPaws: Int = 0, // 0 无 1 抓顶 2 抓左 3 抓右 4 打滑张开
    val scared: Boolean = false,
    val earLagBoost: Float = 0f,
)

/**
 * 2D 重力物理体 + 扒边抓握 + 真实单摆晃荡 + 翻正落地缓冲（纯 Kotlin 可单测）。
 * - 轻倾 (<22°)：大幅歪身找平衡，重心明显滑向低侧
 * - 大倾 (22°-62°)：突破摩擦往低侧滑出、张开双爪、蹭出像素尘土
 * - 倒置 / 猛倾 (>62°)：失重飞出 → 啪地扒住顶栏/侧边围栏 → 绕爪子单摆晃荡 → 挣扎蹬腿冒汗
 * - 翻正：松手噗通落回原位 → 压扁缓冲 + 砸出双侧尘土
 */
internal class AvatarPhysics {
    var state: AvatarPhysicsState = AvatarPhysicsState.GROUNDED
        private set
    private var clingMode: AvatarClingMode = AvatarClingMode.NONE

    private var ox = 0f
    private var oy = 0f
    private var vx = 0f
    private var vy = 0f

    private var swingAngle = 0f
    private var swingVel = 0f
    private var struggleTime = 0f
    private var lastDustMs = 0L
    private var lastStruggleMs = 0L
    private var landImpact = 0f
    private var lastStepMs = 0L

    var lastOutput: AvatarPhysicsOutput = AvatarPhysicsOutput()
        private set

    fun step(
        gravityX: Float,
        gravityY: Float,
        tiltX: Float,
        jerkX: Float,
        jerkY: Float,
        nowMs: Long,
        onSlideDust: () -> Unit = {},
        onClingStart: () -> Unit = {},
        onStruggle: () -> Unit = {},
        onLand: () -> Unit = {},
    ): AvatarPhysicsOutput {
        val dt = if (lastStepMs == 0L) 0.032f else ((nowMs - lastStepMs).coerceIn(4L, 64L) / 1000f)
        lastStepMs = nowMs

        val absGx = abs(gravityX)
        val inverted = gravityY < -0.38f
        val steepSide = absGx > 0.80f && gravityY <= 0.58f
        val slidingTilt = absGx >= 0.36f || gravityY < 0.58f

        when (state) {
            AvatarPhysicsState.GROUNDED -> {
                clingMode = AvatarClingMode.NONE
                if (inverted || steepSide) {
                    enterCling(inverted, gravityX, jerkX, jerkY, nowMs, onClingStart)
                } else if (slidingTilt) {
                    state = AvatarPhysicsState.SLIDING
                    clingMode = AvatarClingMode.SLIDE
                } else {
                    val targetX = (gravityX * 7f).coerceIn(-5.5f, 5.5f)
                    val targetY = ((1f - gravityY.coerceIn(0f, 1f)) * 2.5f).coerceIn(0f, 2.2f)
                    vx += ((targetX - ox) * 42f - vx * 7.2f + jerkX * 13f) * dt
                    vy += ((targetY - oy) * 48f - vy * 8.0f + jerkY * 10f) * dt
                    ox = (ox + vx * dt).coerceIn(-7.5f, 7.5f)
                    oy = (oy + vy * dt).coerceIn(-5f, 3.5f)

                    val targetSwing = (gravityX * 0.38f).coerceIn(-0.42f, 0.42f)
                    swingVel += ((targetSwing - swingAngle) * 34f - swingVel * 6.5f + jerkX * 1.9f) * dt
                    swingAngle = (swingAngle + swingVel * dt).coerceIn(-0.48f, 0.48f)
                }
            }
            AvatarPhysicsState.SLIDING -> {
                clingMode = AvatarClingMode.SLIDE
                if (inverted || steepSide) {
                    enterCling(inverted, gravityX, jerkX, jerkY, nowMs, onClingStart)
                } else if (absGx < 0.28f && gravityY > 0.72f) {
                    state = AvatarPhysicsState.GROUNDED
                    clingMode = AvatarClingMode.NONE
                } else {
                    val dir = if (absGx > 0.05f) sign(gravityX) else sign(tiltX)
                    val targetX = (dir * (5.5f + absGx * 4.5f)).coerceIn(-10f, 10f)
                    val targetY = 1.5f + (1f - gravityY.coerceIn(-1f, 1f)) * 1.8f
                    vx += ((targetX - ox) * 36f - vx * 5.8f + jerkX * 17f) * dt
                    vy += ((targetY - oy) * 40f - vy * 7.0f + jerkY * 12f) * dt
                    ox = (ox + vx * dt).coerceIn(-11f, 11f)
                    oy = (oy + vy * dt).coerceIn(-5f, 4.5f)

                    val targetSwing = (gravityX * 0.48f).coerceIn(-0.52f, 0.52f)
                    swingVel += ((targetSwing - swingAngle) * 30f - swingVel * 5.5f + jerkX * 2.4f) * dt
                    swingAngle = (swingAngle + swingVel * dt).coerceIn(-0.56f, 0.56f)

                    if (nowMs - lastDustMs >= 320L && (abs(vx) > 5f || absGx > 0.45f)) {
                        lastDustMs = nowMs
                        onSlideDust()
                    }
                }
            }
            AvatarPhysicsState.CLINGING -> {
                struggleTime += dt
                val stillInverted = gravityY < -0.25f
                val stillSteep = absGx > 0.72f && gravityY <= 0.64f
                if (!stillInverted && !stillSteep) {
                    // 手机翻正，松手“噗通”掉回原位
                    state = AvatarPhysicsState.FALLING
                    clingMode = AvatarClingMode.NONE
                    vy += 28f
                } else {
                    clingMode = when {
                        stillInverted -> AvatarClingMode.TOP
                        gravityX >= 0f -> AvatarClingMode.RIGHT
                        else -> AvatarClingMode.LEFT
                    }
                    val targetX: Float
                    val targetY: Float
                    when (clingMode) {
                        AvatarClingMode.TOP -> {
                            targetX = (gravityX * 7.5f).coerceIn(-7.5f, 7.5f)
                            // 抓顶边时每隔 1.9s 差点脱手滑下一截再拉紧！
                            val slip = if ((struggleTime % 1.9f) in 1.45f..1.72f) 2.8f else 0f
                            targetY = -8.0f + slip
                            val targetSwing = (-gravityX * 0.50f + sin(struggleTime * 7.5f) * 0.08f).coerceIn(-0.60f, 0.60f)
                            // 真实单摆角加速度 + 手机甩动冲量
                            swingVel += (-26f * (swingAngle - targetSwing) - 3.6f * swingVel + jerkX * 6.0f) * dt
                            swingAngle = (swingAngle + swingVel * dt).coerceIn(-0.68f, 0.68f)
                        }
                        AvatarClingMode.RIGHT -> {
                            targetX = 10f
                            targetY = 2.6f + sin(struggleTime * 8.0f) * 1.0f
                            val targetSwing = 0.38f + sin(struggleTime * 6.5f) * 0.10f
                            swingVel += (-24f * (swingAngle - targetSwing) - 4.0f * swingVel + jerkY * 4.2f) * dt
                            swingAngle = (swingAngle + swingVel * dt).coerceIn(-0.56f, 0.64f)
                        }
                        AvatarClingMode.LEFT -> {
                            targetX = -10f
                            targetY = 2.6f + sin(struggleTime * 8.0f) * 1.0f
                            val targetSwing = -0.38f - sin(struggleTime * 6.5f) * 0.10f
                            swingVel += (-24f * (swingAngle - targetSwing) - 4.0f * swingVel + jerkY * 4.2f) * dt
                            swingAngle = (swingAngle + swingVel * dt).coerceIn(-0.64f, 0.56f)
                        }
                        else -> {
                            targetX = 0f; targetY = 0f
                        }
                    }
                    vx += ((targetX - ox) * 32f - vx * 5.2f + jerkX * 15f) * dt
                    vy += ((targetY - oy) * 34f - vy * 5.2f + jerkY * 14f) * dt
                    ox = (ox + vx * dt).coerceIn(-11.5f, 11.5f)
                    oy = (oy + vy * dt).coerceIn(-10f, 6.5f)

                    if (nowMs - lastStruggleMs >= 1_850L) {
                        lastStruggleMs = nowMs
                        onStruggle()
                    }
                }
            }
            AvatarPhysicsState.FALLING -> {
                clingMode = AvatarClingMode.NONE
                vx += ((0f - ox) * 44f - vx * 6.5f) * dt
                vy += ((0f - oy) * 52f - vy * 5.5f) * dt
                ox += vx * dt
                oy += vy * dt
                swingVel += ((0f - swingAngle) * 38f - swingVel * 7.0f) * dt
                swingAngle += swingVel * dt
                if (abs(ox) < 2.2f && abs(oy) < 2.2f && abs(vy) < 42f) {
                    ox = 0f; oy = 0f; vx = 0f; vy = 0f
                    state = AvatarPhysicsState.GROUNDED
                    landImpact = 1f
                    onLand()
                }
            }
        }

        // 落地压扁缓冲自然衰减
        landImpact = (landImpact - dt * 3.8f).coerceAtLeast(0f)

        val (pivotX, pivotY) = when (clingMode) {
            AvatarClingMode.TOP -> 0.5f to 0.14f
            AvatarClingMode.LEFT -> 0.18f to 0.36f
            AvatarClingMode.RIGHT -> 0.82f to 0.36f
            else -> 0.5f to 0.88f
        }
        val squashMod = when {
            landImpact > 0.01f -> 1f - 0.22f * sin(landImpact * Math.PI.toFloat())
            clingMode == AvatarClingMode.TOP -> 1.13f + sin(struggleTime * 8f) * 0.03f
            clingMode == AvatarClingMode.LEFT || clingMode == AvatarClingMode.RIGHT -> 1.08f
            clingMode == AvatarClingMode.SLIDE -> 0.94f
            else -> 1f
        }
        val clingPaws = when (clingMode) {
            AvatarClingMode.TOP -> 1
            AvatarClingMode.LEFT -> 2
            AvatarClingMode.RIGHT -> 3
            AvatarClingMode.SLIDE -> 4
            AvatarClingMode.NONE -> 0
        }
        val yawRad = (gravityX * 0.42f + swingAngle * 0.25f).coerceIn(-0.48f, 0.48f)
        val earLagBoost = (swingAngle * 1.15f + gravityX * 0.55f).coerceIn(-1f, 1f)

        lastOutput = AvatarPhysicsOutput(
            state = state,
            clingMode = clingMode,
            offsetXdp = ox,
            offsetYdp = oy,
            rollRad = swingAngle,
            yawRad = yawRad,
            pivotX = pivotX,
            pivotY = pivotY,
            squashMod = squashMod.coerceIn(0.76f, 1.22f),
            clingPaws = clingPaws,
            scared = state == AvatarPhysicsState.CLINGING || state == AvatarPhysicsState.SLIDING,
            earLagBoost = earLagBoost,
        )
        return lastOutput
    }

    private fun enterCling(
        inverted: Boolean,
        gravityX: Float,
        jerkX: Float,
        jerkY: Float,
        nowMs: Long,
        onClingStart: () -> Unit,
    ) {
        state = AvatarPhysicsState.CLINGING
        struggleTime = 0f
        lastStruggleMs = nowMs
        clingMode = when {
            inverted -> AvatarClingMode.TOP
            gravityX >= 0f -> AvatarClingMode.RIGHT
            else -> AvatarClingMode.LEFT
        }
        // 失重冲一下再抓稳（轻微克制，保持在原位附近）
        vx += jerkX * 18f
        vy += if (inverted) -30f + jerkY * 11f else 10f
        swingVel += jerkX * 5.0f
        onClingStart()
    }
}
