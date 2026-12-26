package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.math.sin

/** 沿口部局部前轴绘制，和下颌使用同一深度缓冲。按投影后的剩余空间收短火舌。 */
internal fun SculptCanvas.Canvas.breath(
    pose: StackPose, x: Float, y: Float, z: Float, fx: Float, fy: Float, fz: Float,
    cool: Boolean = false, bias: Float = 0f,
) {
    if (pose.fxMark != "fire") return
    val u = pose.elapsedSec * 1000f / PixelStack.clipDurationMs(pose.mood)
    val strength = minOf((u - 0.10f) * 5f, (0.94f - u) * 4f, 1f)
    if (strength <= 0f) return
    val margin = maxOf(sx, sy) * 10f + 4f
    fun reach(origin: Float, delta: Float): Float {
        val room = (if (delta < 0f) origin else buf.side - origin) - margin
        return room / abs(delta).coerceAtLeast(0.001f)
    }
    val length = strength * minOf(
        46f, reach(pxOf(x, y, z), (m00 * fx + m01 * fy + m02 * fz) * sx),
        reach(pyOf(x, y, z), (m10 * fx + m11 * fy + m12 * fz) * sy),
    )
    if (length < 1f) return
    val outer = if (cool) 0xFF3478ED.toInt() else 0xFFFF562B.toInt()
    val inner = if (cool) 0xFF52ECFF.toInt() else 0xFFFFCB36.toInt()
    for (i in 0..18) {
        val p = i / 18f
        val d = length * p
        val wave = sin(26f * pose.elapsedSec - 12f * p)
        val r = (3.4f + 3.7f * sin(p * 3.14f) + wave - 2f * p) * strength
        val cx = x + fx * d
        val cy = y + fy * d + (wave * 2f - 2f) * p
        val cz = z + fz * d
        sph(cx, cy, cz, r, outer, flat = true, outlineTag = false, zBias = bias)
        sph(cx, cy, cz, r * 0.66f, inner, flat = true, outlineTag = false, zBias = bias + r * 0.54f)
    }
}
