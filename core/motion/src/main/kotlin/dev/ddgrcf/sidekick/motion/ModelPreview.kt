package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** 坐标、拖动距离均用预览边长归一化。手势只改变观察视角，不改原始动作。 */
@ConsistentCopyVisibility
data class ModelView private constructor(
    val yaw: Float, val pitch: Float, val zoom: Float, val panX: Float, val panY: Float,
) {
    fun orbit(dx: Float, dy: Float): ModelView {
        if (!dx.isFinite() || !dy.isFinite()) return this
        return copy(yaw = (yaw + (dx % 1f) * TURN) % TURN,
            pitch = (pitch - dy * 3.14f).coerceIn(-1.05f, 1.05f))
    }

    fun transform(x: Float, y: Float, factor: Float, dx: Float = 0f, dy: Float = 0f): ModelView {
        if (!x.isFinite() || !y.isFinite() || !factor.isFinite() || factor <= 0f ||
            !dx.isFinite() || !dy.isFinite()) return this
        val next = (zoom * factor).coerceIn(0.75f, 2.5f)
        val ratio = next / zoom
        val limit = maxOf(0f, (next - 1f) / 2f)
        if (limit == 0f) return copy(zoom = next, panX = 0f, panY = 0f)
        fun shift(pan: Float, at: Float, delta: Float) =
            (pan * ratio + (at - 0.5f) * (1f - ratio) + delta).coerceIn(-limit, limit)
        return copy(zoom = next, panX = shift(panX, x, dx), panY = shift(panY, y, dy))
    }

    companion object {
        private const val TURN = (2 * PI).toFloat()
        val DEFAULT = ModelView(0f, 0f, 1f, 0f, 0f)
    }
}

enum class TouchZone(val action: String) {
    TOP("love"), SIDE("wave"), CENTER("bounce"), BASE("jump")
}

/** 大图专用缓冲。深度反投影到角色局部空间，允许转身、俯仰和缩放后继续点按。 */
class ModelPreview {
    private val canvas = SculptCanvas.Buffer(SIZE).canvas
    val anchors get() = canvas.anchors
    private var id = ""
    private val pixels = canvas.buf.out

    private val rig = canvas.headRig
    private var time = 0f
    private var released = Float.NaN
    private var returnX = 0f
    private var returnUp = 0f

    /** 命中表只保留最前方不透明面的部件编号。 */
    fun beginDrag(x: Float, y: Float): Boolean {
        val ids = canvas.parts ?: return false
        if (x !in 0f..1f || y !in 0f..1f) return false
        val side = ids[(y * SIZE).toInt().coerceAtMost(SIZE - 1) * SIZE +
            (x * SIZE).toInt().coerceAtMost(SIZE - 1)].toInt()
        if (side == 0) return false
        if (side != rig.side) endDrag(false)
        released = Float.NaN
        rig.side = side
        return true
    }

    /** 将相邻两次的屏幕位移投到关节平面。接近侧视时避免除以接近零的投影面积。 */
    fun dragBy(dx: Float, dy: Float) {
        if (rig.side == 0 || !released.isNaN() || !dx.isFinite() || !dy.isFinite()) return
        with(canvas) {
            val u = dx.coerceIn(-1f, 1f) * SIZE / sx
            val v = dy.coerceIn(-1f, 1f) * SIZE / sy
            val det = m00 * m11 - m01 * m10
            val localX = if (abs(det) > 0.35f) (u * m11 - v * m01) / det else u * m00 + v * m10
            val localY = if (abs(det) > 0.35f) (v * m00 - u * m10) / det else u * m01 + v * m11
            rig.pullX = (rig.pullX + localX).coerceIn(-24f, 24f)
            rig.pullUp = (rig.pullUp - localY).coerceIn(-20f, 12f)
        }
    }

    fun endDrag(animate: Boolean = true) {
        if (animate && rig.side != 0) {
            released = time
            returnX = rig.pullX
            returnUp = rig.pullUp
        } else {
            released = Float.NaN
            rig.side = 0
            rig.pullX = 0f
            rig.pullUp = 0f
        }
    }

    fun render(actor: PixelCharacter, pose: StackPose, view: ModelView): IntArray {
        time = pose.animSec
        if (id != actor.id) {
            endDrag(false)
            id = actor.id
            canvas.parts = if (hasJoints(id)) canvas.parts ?: ByteArray(SIZE * SIZE) else null
        }
        if (!released.isNaN()) {
            val dt = time - released
            if (dt < 0f || dt >= 0.60f) endDrag(false)
            else {
                val factor = exp(-10f * dt) * (cos(17f * dt) + 10f / 17f * sin(17f * dt))
                rig.pullX = returnX * factor
                rig.pullUp = returnUp * factor
            }
        }
        canvas.view = view
        HiResSculpt.render(actor, pose, pixels, null, canvas)
        PixelStack.drawMarks(actor.id, pose, pixels, SIZE, anchors)
        return pixels
    }

    fun hit(x: Float, y: Float): TouchZone? {
        if (x !in 0f..1f || y !in 0f..1f || id.isEmpty()) return null
        val px = (x * SIZE).toInt().coerceAtMost(SIZE - 1)
        val py = (y * SIZE).toInt().coerceAtMost(SIZE - 1)
        val depth = canvas.buf.depth[py * SIZE + px]
        if (depth < -90000f) return null
        with(canvas) {
            val u = (px - ox) / sx
            val v = (py - oy) / sy
            val w = depth / sz
            val localX = m00 * u + m10 * v + m20 * w
            val localY = m01 * u + m11 * v + m21 * w
            return when {
                localY < -18f -> TouchZone.TOP
                localY > 30f -> TouchZone.BASE
                abs(localX) > 28f -> TouchZone.SIDE
                else -> TouchZone.CENTER
            }
        }
    }

    companion object {
        const val SIZE = PixelStack.RESOLUTION
        fun hasJoints(id: String) = when (id) {
            "head_bot", "head_tv", "head_kitty", "head_shiba", "robot", "lion", "cat",
            "dog", "bunny", "fox", "tiger", "spirit_deer", "nine_tail_fox", "cube_tv", "sprout" -> true
            else -> false
        }
    }
}
