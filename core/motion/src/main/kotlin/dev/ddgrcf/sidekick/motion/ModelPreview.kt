package dev.ddgrcf.sidekick.motion

import kotlin.math.PI
import kotlin.math.abs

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
    private var id = ""
    private val pixels = IntArray(SIZE * SIZE)

    fun render(actor: PixelCharacter, pose: StackPose, view: ModelView): IntArray {
        id = actor.id
        canvas.view = view
        HiResSculpt.render(actor, pose, pixels, null, canvas)
        PixelStack.drawMarks(pose, pixels, SIZE)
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

    companion object { const val SIZE = 384 }
}
