package dev.ddgrcf.sidekick.ui

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt

private fun screenX(x: Float, y: Float, rotation: Int) = when (rotation) {
    1 -> -y
    2 -> -x
    3 -> y
    else -> x
}

private fun screenY(x: Float, y: Float, rotation: Int) = when (rotation) {
    1 -> x
    2 -> -y
    3 -> -x
    else -> y
}

/** 表演用的倾斜量与驱动滑动、粒子的屏幕重力分别计算，放大动作不会提前触发抓边。 */
internal data class GravitySample(
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val gravityX: Float = 0f,
    val gravityY: Float = 1f,
    val jerkX: Float = 0f,
    val jerkY: Float = 0f,
    val driftX: Float = 0f,
    val driftY: Float = 0f,
    val depth: Float = 0f,
    val catchReach: Float = 0f,
) {
    val moving get() = abs(jerkX) + abs(jerkY) > 0.45f ||
        abs(driftX) + abs(driftY) + abs(depth) + catchReach > 0.08f
}

/** 姿态变化可以提前唤醒下一帧。只对唤醒信号去噪，两页实际绘制读取相同的完整样本。 */
internal class ListMotionSampler {
    private val rest = GravitySample()
    private var shown = rest
    private var lastMs = -1L

    fun next(value: GravitySample, nowMs: Long): GravitySample? {
        if (lastMs >= 0 && nowMs - lastMs in 0L until 40L) return null
        fun changed(from: GravitySample) =
            abs(value.tiltX - from.tiltX) >= 0.035f || abs(value.tiltY - from.tiltY) >= 0.035f ||
                abs(value.driftX - from.driftX) >= 0.035f || abs(value.driftY - from.driftY) >= 0.035f ||
                abs(value.depth - from.depth) >= 0.025f || abs(value.catchReach - from.catchReach) >= 0.035f
        val next = when {
            !changed(rest) -> if (shown == rest) return null else rest
            !changed(shown) -> return null
            else -> value
        }
        lastMs = nowMs
        shown = next
        return next
    }
}

/** 设备坐标转换为当前屏幕坐标。rotation 的单位是逆时针四分之一圈。 */
internal class GravityFilter(
    private val shakeThreshold: Float = 4.6f,
    private val shakeCooldownMs: Long = 2_000L,
    private val upsideDownCooldownMs: Long = 4_000L,
) {
    private var prevNx = 0f
    private var prevNy = 0f
    private var neutralPitch = 0f
    private var rotation = -1
    private var lastSampleMs = -1L
    private var lastShakeMs = -shakeCooldownMs
    private var lastUpsideDownMs = -upsideDownCooldownMs
    private var inverted = false
    private var turn = 0f
    private var lean = 0f
    private var lastGyroMs = -1L
    val translation = TranslationSpring()
    private var sensorX = 0f
    private var sensorY = 0f
    private var sensorZ = 0f

    /** 缺少线性加速度传感器时，减去重力。两路传感器共用设备坐标系。 */
    fun onRawAcceleration(x: Float, y: Float, z: Float, nowMs: Long, screenRotation: Int) {
        if (rotation == screenRotation && nowMs - lastSampleMs in -60L..120L) {
            translation.advance(x - sensorX, y - sensorY, z - sensorZ, nowMs, screenRotation)
        }
    }

    var lastSample = GravitySample()
        private set

    // 约 2 度内消抖，15 度已可明显看出姿势，接近 45 度逐渐饱和。
    private fun response(value: Float): Float {
        val u = ((abs(value) - 0.038f) / 0.67f).coerceIn(0f, 1f)
        return sign(value) * u * (2f - u)
    }

    private fun shake(nowMs: Long): Boolean {
        if (nowMs - lastShakeMs < shakeCooldownMs) return false
        lastShakeMs = nowMs
        return true
    }

    // 沿法线平移留给回弹动作。摇晃需有明显的横向或竖向分量。
    fun onLinearShake(x: Float, y: Float, z: Float, nowMs: Long): Boolean =
        x * x + y * y > maxOf(64f, z * z) && shake(nowMs)

    fun onAcceleration(x: Float, y: Float, z: Float, nowMs: Long): Boolean =
        abs(sqrt(x * x + y * y + z * z) - 9.81f) > 7.8f && shake(nowMs)

    fun onGravityOrAccel(
        rawX: Float, rawY: Float, rawZ: Float, isAccelFallback: Boolean, nowMs: Long,
        screenRotation: Int = 0,
    ): Boolean {
        val first = rotation != screenRotation || lastSampleMs < 0 || nowMs - lastSampleMs > 500L
        rotation = screenRotation
        val dt = (nowMs - lastSampleMs).coerceIn(1L, 120L) * 0.001f
        lastSampleMs = nowMs
        // 同样的倾斜在不同采样率下有相同的跟随速度。加速度计需要多滤掉一些手抖。
        val k = if (first) 1f else 1f - exp(-dt / if (isAccelFallback) 0.095f else 0.050f)
        sensorX += (rawX - sensorX) * k
        sensorY += (rawY - sensorY) * k
        sensorZ += (rawZ - sensorZ) * k
        val gx = screenX(sensorX, sensorY, rotation)
        val gy = screenY(sensorX, sensorY, rotation)
        val gz = sensorZ
        val mag = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(0.001f)
        val nx = -gx / mag
        val ny = gy / mag
        val plane = sqrt(nx * nx + ny * ny)
        val pitch = atan2(gz / mag, plane)
        if (first) {
            neutralPitch = pitch
            lastGyroMs = -1L
            inverted = false
        }
        val impulse = 1f - exp(-dt / 0.045f)
        fun jerk(value: Float, previous: Float, smoothed: Float): Float {
            if (first) return 0f
            val speed = ((value - previous) / dt).coerceIn(-3.5f, 3.5f)
            return smoothed + (speed - smoothed) * impulse
        }
        // 接近平放时，归一化投影会把很小的抖动变成侧翻。让重力平顺回到屏幕下方。
        val projected = ((plane - 0.15f) / 0.40f).coerceIn(0f, 1f)
        val weight = projected / plane.coerceAtLeast(0.15f)
        val inertia = if (lastGyroMs < 0L) 0f else exp(-(nowMs - lastGyroMs).coerceAtLeast(0L) / 85f)
        lastSample = GravitySample(
            tiltX = (response(nx) + turn * inertia).coerceIn(-1f, 1f),
            tiltY = (response(pitch - neutralPitch) + lean * inertia).coerceIn(-1f, 1f),
            gravityX = nx * weight,
            gravityY = 1f - projected + ny * weight,
            jerkX = jerk(nx, prevNx, lastSample.jerkX),
            jerkY = jerk(ny, prevNy, lastSample.jerkY),
        )
        prevNx = nx
        prevNy = ny
        return isAccelFallback && onAcceleration(rawX, rawY, rawZ, nowMs)
    }

    fun onGyro(wx: Float, wy: Float, wz: Float, nowMs: Long, screenRotation: Int = 0): Boolean {
        // 轻转手腕也能产生瞬时姿态，不依靠积分，停下后不会漂移。
        val x = screenX(wx, wy, screenRotation)
        val y = screenY(wx, wy, screenRotation)
        val k = if (lastGyroMs < 0L) 1f else 1f - exp(-(nowMs - lastGyroMs).coerceAtLeast(1L) / 36f)
        lastGyroMs = nowMs
        turn += ((-wz * 0.16f + y * 0.12f).coerceIn(-0.38f, 0.38f) - turn) * k
        lean += ((-x * 0.16f).coerceIn(-0.34f, 0.34f) - lean) * k
        return wx * wx + wy * wy + wz * wz > shakeThreshold * shakeThreshold && shake(nowMs)
    }

    fun checkUpsideDown(nowMs: Long): Boolean {
        if (lastSample.gravityY > -0.42f) inverted = false
        if (lastSample.gravityY >= -0.78f || inverted) return false
        inverted = true
        if (nowMs - lastUpsideDownMs < upsideDownCooldownMs) return false
        lastUpsideDownMs = nowMs
        return true
    }
}

/**
 * 屏幕上的相对位移，不从 IMU 积分猜测手机移动了多少米。
 * 每个传感器事件只推进一次，所有角色共用同一时刻的位移。身体先退，前肢随后追赶。
 */
internal class TranslationSpring {
    private class Axis {
        var position = 0f
        var speed = 0f
        fun advance(acceleration: Float, dt: Float) {
            val drive = sign(acceleration) * (abs(acceleration) - 0.38f).coerceIn(0f, 11f)
            // 在 8 ms 内分步积分，避免低采样率时回弹发散。
            speed += (drive * 34f - position * 155f - 12.5f * speed) * dt
            position += speed * dt
            if (abs(position) > 1f) {
                position = sign(position)
                if (position * speed > 0f) speed = 0f
            }
        }
        fun reset() { position = 0f; speed = 0f }
    }

    private val x = Axis()
    private val y = Axis()
    private val z = Axis()
    private var previous = -1L
    private var rotation = -1
    private var reach = 0f

    fun advance(ax: Float, ay: Float, az: Float, nowMs: Long, screenRotation: Int = 0) {
        val elapsed = nowMs - previous
        previous = nowMs
        if (rotation != screenRotation || elapsed > 250L) {
            rotation = screenRotation
            x.reset()
            y.reset()
            z.reset()
            reach = 0f
            return
        }
        if (elapsed <= 0L) return
        val count = ((elapsed + 7) / 8).toInt()
        val dt = elapsed * 0.001f / count
        val right = screenX(ax, ay, rotation)
        val up = screenY(ax, ay, rotation)
        repeat(count) {
            x.advance(-right, dt)
            y.advance(up, dt)
            z.advance(az, dt)
            // 沿屏幕法线拉远时先后缩，再借急停的回弹速度向前够。
            val target = (abs(z.position) * 0.78f + z.speed.coerceAtLeast(0f) * 0.055f).coerceAtMost(1f)
            reach += (target - reach) * dt * if (target > reach) 15f else 6f
        }
    }

    fun sample(gravity: GravitySample) = gravity.copy(
        driftX = x.position, driftY = y.position, depth = z.position, catchReach = reach,
    )
}
