package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

/** 多个头像共享一个监听器。活动头像在绘制时取样，空闲列表按姿态变化唤醒。 */
internal object AvatarSensorHub : SensorEventListener {
    private var sensorManager: SensorManager? = null
    private var display: Display? = null
    private var hasGravity = false
    private var hasGyro = false
    private var hasLinear = false
    private var refCount = 0
    private var filter = GravityFilter()

    val neutral = GravitySample()
    var sample = neutral
        private set
    private var listSampler = ListMotionSampler()
    var listSample by mutableStateOf(neutral)
        private set
    var shakeTick by mutableIntStateOf(0)
        private set
    var upsideDownTick by mutableIntStateOf(0)
        private set

    @Synchronized
    fun acquire(context: Context, screen: Display?) {
        refCount++
        if (refCount > 1) return
        val sm = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        sensorManager = sm
        display = screen
        filter = GravityFilter()
        fun listen(type: Int): Boolean {
            val sensor = sm.getDefaultSensor(type) ?: return false
            return sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        }
        hasGravity = listen(Sensor.TYPE_GRAVITY)
        hasGyro = listen(Sensor.TYPE_GYROSCOPE)
        hasLinear = listen(Sensor.TYPE_LINEAR_ACCELERATION)
        if (!hasGravity || !hasLinear) listen(Sensor.TYPE_ACCELEROMETER)
    }

    @Synchronized
    fun release() {
        if (refCount == 0) return
        refCount--
        if (refCount == 0) {
            sensorManager?.unregisterListener(this)
            sensorManager = null
            display = null
            sample = neutral
            listSampler = ListMotionSampler()
            listSample = neutral
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (refCount == 0) return
        val now = event.timestamp / 1_000_000L
        val rotation = display?.rotation ?: 0
        val (x, y, z) = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val accel = event.sensor.type == Sensor.TYPE_ACCELEROMETER
                if (!accel || !hasGravity) {
                    if (filter.onGravityOrAccel(x, y, z, accel, now, rotation)) shakeTick++
                    if (filter.checkUpsideDown(now)) upsideDownTick++
                }
                if (accel && !hasLinear) {
                    filter.onRawAcceleration(x, y, z, now, rotation)
                    if (hasGravity && !hasGyro && filter.onAcceleration(x, y, z, now)) shakeTick++
                }
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                filter.translation.advance(x, y, z, now, rotation)
                if (!hasGyro && filter.onLinearShake(x, y, z, now)) shakeTick++
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (filter.onGyro(x, y, z, now, rotation)) shakeTick++
                return
            }
            else -> return
        }
        sample = filter.translation.sample(filter.lastSample)
        listSampler.next(sample, now)?.let { listSample = it }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

@Composable
internal fun rememberAvatarSensorEnabled(active: Boolean): Boolean {
    val context = LocalContext.current
    val screen = LocalView.current.display
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val enabled = active && lifecycle == Lifecycle.State.RESUMED && ValueAnimator.areAnimatorsEnabled()
    DisposableEffect(context, screen, enabled) {
        if (enabled) AvatarSensorHub.acquire(context, screen)
        onDispose {
            if (enabled) AvatarSensorHub.release()
        }
    }
    return enabled
}
