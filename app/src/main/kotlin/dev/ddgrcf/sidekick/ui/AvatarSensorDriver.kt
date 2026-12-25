package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 归一化重力与甩动状态（纯 Kotlin 可单测）。
 * - `tiltX` / `tiltY` ∈ [-1, 1]：供玩偶倾斜视差、配饰垂摆与阴影偏移使用
 * - `gravityX` / `gravityY`：单位平面重力向量，供破界像素粒子按真实手机方向下落/飘升
 *   （正常竖屏正拿时约 `(0f, 1f)`；向右歪手机时 `gravityX > 0`；倒拿手机时 `gravityY < 0`）
 */
internal data class GravitySample(
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val gravityX: Float = 0f,
    val gravityY: Float = 1f,
    val jerkX: Float = 0f,
    val jerkY: Float = 0f,
)

internal class GravityFilter(
    private val alpha: Float = 0.28f,
    private val deadzone: Float = 0.06f,
    private val shakeThreshold: Float = 4.6f,
    private val shakeCooldownMs: Long = 2_000L,
    private val upsideDownCooldownMs: Long = 4_000L,
) {
    private var gx = 0f
    private var gy = 9.81f
    private var gz = 0f
    private var prevNx = 0f
    private var prevNy = 1f
    private var jerkX = 0f
    private var jerkY = 0f
    private var initialized = false
    private var lastSampleMs = 0L
    private var lastShakeMs = -shakeCooldownMs
    private var lastUpsideDownMs = -upsideDownCooldownMs

    var lastSample: GravitySample = GravitySample()
        private set

    fun onGravityOrAccel(rawX: Float, rawY: Float, rawZ: Float, isAccelFallback: Boolean, nowMs: Long): Boolean {
        val dt = if (lastSampleMs == 0L) 0.032f else ((nowMs - lastSampleMs).coerceIn(8L, 120L) / 1000f)
        lastSampleMs = nowMs
        if (!initialized) {
            gx = rawX; gy = rawY; gz = rawZ
            initialized = true
        } else {
            val k = if (isAccelFallback) alpha * 0.85f else alpha
            gx += (rawX - gx) * k
            gy += (rawY - gy) * k
            gz += (rawZ - gz) * k
        }
        // Android 设备坐标系：竖屏正拿时 rawX≈0, rawY≈+9.81。
        // 向右歪手机时 rawX 为负，所以屏幕右向分量 = -gx / g；屏幕向下分量 = +gy / g。
        val gMag = sqrt(gx * gx + gy * gy + gz * gz).coerceAtLeast(1e-3f)
        val nx = (-gx / gMag).coerceIn(-1f, 1f)
        val ny = (gy / gMag).coerceIn(-1f, 1f)
        val nz = (gz / gMag).coerceIn(-1f, 1f)

        // 计算甩动冲量（Jerk）：突然歪手机或急停那一下给玩偶注入真实惯性！
        val rawJx = ((nx - prevNx) / dt).coerceIn(-3.5f, 3.5f)
        val rawJy = ((ny - prevNy) / dt).coerceIn(-3.5f, 3.5f)
        prevNx = nx; prevNy = ny
        jerkX = (jerkX * 0.62f + rawJx * 0.38f).coerceIn(-3.5f, 3.5f)
        jerkY = (jerkY * 0.62f + rawJy * 0.38f).coerceIn(-3.5f, 3.5f)

        val tiltX = if (abs(nx) < deadzone) 0f else ((nx - kotlin.math.sign(nx) * deadzone) / (1f - deadzone)).coerceIn(-1f, 1f)
        val rawTiltY = (nz - 0.35f).coerceIn(-1f, 1f)
        val tiltY = if (abs(rawTiltY) < deadzone) 0f else rawTiltY

        val pLen = sqrt(nx * nx + ny * ny)
        val gravX = if (pLen < 0.12f) 0f else (nx / pLen).coerceIn(-1f, 1f)
        val gravY = if (pLen < 0.12f) 1f else (ny / pLen).coerceIn(-1f, 1f)

        lastSample = GravitySample(
            tiltX = tiltX,
            tiltY = tiltY,
            gravityX = gravX,
            gravityY = gravY,
            jerkX = jerkX,
            jerkY = jerkY,
        )

        // 若无陀螺仪，使用加速度突刺作为摇晃兜底
        var triggeredShake = false
        if (isAccelFallback) {
            val rawMag = sqrt(rawX * rawX + rawY * rawY + rawZ * rawZ)
            if (abs(rawMag - 9.81f) > 7.8f && nowMs - lastShakeMs >= shakeCooldownMs) {
                lastShakeMs = nowMs
                triggeredShake = true
            }
        }
        return triggeredShake
    }

    fun onGyro(wx: Float, wy: Float, wz: Float, nowMs: Long): Boolean {
        val omega = sqrt(wx * wx + wy * wy + wz * wz)
        if (omega > shakeThreshold && nowMs - lastShakeMs >= shakeCooldownMs) {
            lastShakeMs = nowMs
            return true
        }
        return false
    }

    fun checkUpsideDown(nowMs: Long): Boolean {
        if (lastSample.gravityY < -0.78f && nowMs - lastUpsideDownMs >= upsideDownCooldownMs) {
            lastUpsideDownMs = nowMs
            return true
        }
        return false
    }
}

/**
 * 进程级共享传感器驱动（引用计数）：
 * - 无论界面上同时有几个像素玩偶，只注册 1 个 `SensorEventListener`
 * - 退后台或界面无像素玩偶时立刻注销，零额外耗电；无硬件传感器时静默降级
 * - Android 上 `TYPE_GRAVITY` / `TYPE_ACCELEROMETER` / `TYPE_GYROSCOPE` 均无需运行时权限
 */
internal object AvatarSensorHub : SensorEventListener {
    private var sensorManager: SensorManager? = null
    private var gravitySensor: Sensor? = null
    private var gyroSensor: Sensor? = null
    private var usingAccelFallback = false
    private var refCount = 0
    private val filter = GravityFilter()

    var tiltX by mutableFloatStateOf(0f)
        private set
    var tiltY by mutableFloatStateOf(0f)
        private set
    var gravityX by mutableFloatStateOf(0f)
        private set
    var gravityY by mutableFloatStateOf(1f)
        private set
    var jerkX by mutableFloatStateOf(0f)
        private set
    var jerkY by mutableFloatStateOf(0f)
        private set
    var shakeTick by mutableIntStateOf(0)
        private set
    var upsideDownTick by mutableIntStateOf(0)
        private set

    private var lastPushMs = 0L

    @Synchronized
    fun acquire(context: Context) {
        refCount++
        if (refCount > 1) return
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        sensorManager = sm
        val g = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
        if (g != null) {
            gravitySensor = g
            usingAccelFallback = false
        } else {
            gravitySensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            usingAccelFallback = true
        }
        gyroSensor = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        gravitySensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyroSensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    @Synchronized
    fun release() {
        if (refCount <= 0) return
        refCount--
        if (refCount == 0) {
            sensorManager?.unregisterListener(this)
            sensorManager = null
            gravitySensor = null
            gyroSensor = null
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        val ev = event ?: return
        val now = SystemClock.uptimeMillis()
        when (ev.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val shook = filter.onGravityOrAccel(
                    ev.values[0], ev.values[1], ev.values[2],
                    isAccelFallback = usingAccelFallback,
                    nowMs = now,
                )
                if (shook) shakeTick++
                if (filter.checkUpsideDown(now)) upsideDownTick++
                if (now - lastPushMs >= 16L) {
                    lastPushMs = now
                    val s = filter.lastSample
                    if (abs(s.tiltX - tiltX) > 0.01f || abs(s.tiltY - tiltY) > 0.01f) {
                        tiltX = s.tiltX
                        tiltY = s.tiltY
                    }
                    if (abs(s.gravityX - gravityX) > 0.015f || abs(s.gravityY - gravityY) > 0.015f) {
                        gravityX = s.gravityX
                        gravityY = s.gravityY
                    }
                    jerkX = s.jerkX
                    jerkY = s.jerkY
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (filter.onGyro(ev.values[0], ev.values[1], ev.values[2], now)) {
                    shakeTick++
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

@Composable
internal fun rememberAvatarSensorEnabled(active: Boolean): Boolean {
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val enabled = active && lifecycle == Lifecycle.State.RESUMED && ValueAnimator.areAnimatorsEnabled()
    DisposableEffect(context, enabled) {
        if (enabled) AvatarSensorHub.acquire(context)
        onDispose {
            if (enabled) AvatarSensorHub.release()
        }
    }
    return enabled
}
