package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.cos
import kotlin.math.sin

/** 每个角点分成沿三个轴的三个顶点。六个主面、十二条斜面和八个角共用这些顶点。 */
internal class BeveledBox {
    private val x = FloatArray(24)
    private val y = FloatArray(24)
    private val z = FloatArray(24)
    private val colors = IntArray(6)

    fun draw(
        c: Canvas, cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float,
        color: Int, topCol: Int = mix(color, SculptCanvas.WARM_HI_ARGB, 0.24f),
        bevel: Float = 3.2f, rotZ: Float = 0f,
    ) {
        require(minOf(hx, hy, hz) > 0f && bevel >= 0f)
        if (bevel == 0f) {
            c.box(cx, cy, cz, hx, hy, hz, color, topCol = topCol, rotZ = rotZ)
            return
        }
        val cut = minOf(bevel, minOf(hx, hy, hz) * 0.85f)
        val cs = cos(rotZ)
        val sn = sin(rotZ)
        // 角点编号的低三位分别是 x、y、z 的符号。
        for (corner in 0..7) {
            for (axis in 0..2) {
                val i = corner * 3 + axis
                val u = sign(corner, 0) * (if (axis == 0) hx else hx - cut)
                val v = sign(corner, 1) * (if (axis == 1) hy else hy - cut)
                x[i] = cx + cs * u - sn * v
                y[i] = cy + sn * u + cs * v
                z[i] = cz + sign(corner, 2) * (if (axis == 2) hz else hz - cut)
            }
        }

        val side = shade(mix(color, SculptCanvas.COOL_SH_ARGB, 0.26f), 0.80f)
        colors[0] = side
        colors[1] = side
        colors[2] = mix(topCol, SculptCanvas.WHITE_ARGB, 0.10f)
        colors[3] = shade(side, 0.78f)
        colors[4] = side
        colors[5] = color
        // 将相机方向转入盒子局部空间。斜面的法线是相接主面法线的和。
        val vx = c.m20 * cs + c.m21 * sn
        val vy = c.m21 * cs - c.m20 * sn
        val vz = c.m22
        for (axis in 0..2) {
            val a = (axis + 1) % 3
            val b = (axis + 2) % 3
            val normal = when (axis) { 0 -> vx; 1 -> vy; else -> vz }
            val corner = if (normal > 0f) 1 shl axis else 0
            val i = corner * 3 + axis
            val j = 3 shl a
            val k = 3 shl b
            val face = colors[axis * 2 + (corner shr axis)]
            if (axis == 1 || minOf(hx, hy, hz) < 4f) {
                quad(c, i, i + j, i + j + k, i + k, face)
            } else {
                // 使用局部 Y 轴，转动时上沿的反光和下沿的暗色都贴着壳体移动。
                val upper = mix(face, SculptCanvas.WHITE_ARGB, 0.13f)
                val lower = mix(face, SculptCanvas.COOL_SH_ARGB, 0.20f)
                val alongY = if (a == 1) j else k
                val across = if (a == 1) k else j
                val right = i + across
                val bottom = i + alongY
                val far = bottom + across
                c.quad(x[i], y[i], z[i], upper, x[right], y[right], z[right], face,
                    x[far], y[far], z[far], lower, x[bottom], y[bottom], z[bottom], lower)
            }
        }
        for (corner in 0..7) {
            val dx = sign(corner, 0) * vx
            val dy = sign(corner, 1) * vy
            val dz = sign(corner, 2) * vz
            val i = corner * 3
            val colX = colors[corner and 1]
            val colY = colors[2 + ((corner shr 1) and 1)]
            val colZ = colors[4 + (corner shr 2)]
            if (corner and 1 == 0 && dy + dz > 0f)
                quad(c, i + 1, i + 2, i + 5, i + 4, mix(colY, colZ, if (corner and 2 == 0) 0.22f else 0.65f))
            if (corner and 2 == 0 && dx + dz > 0f)
                quad(c, i, i + 2, i + 8, i + 6, mix(colX, colZ, 0.5f))
            if (corner and 4 == 0 && dx + dy > 0f)
                quad(c, i, i + 1, i + 13, i + 12, mix(colX, colY, 0.5f))
            if (dx + dy + dz > 0f) {
                val tint = mix(mix(colX, colZ, 0.5f), colY, 0.33f)
                c.tri(x[i], y[i], z[i], tint, x[i+1], y[i+1], z[i+1], tint,
                    x[i+2], y[i+2], z[i+2], tint)
            }
        }
    }

    private fun sign(corner: Int, axis: Int) = if (corner and (1 shl axis) == 0) -1f else 1f

    private fun quad(canvas: Canvas, a: Int, b: Int, c: Int, d: Int, color: Int) {
        canvas.quad(x[a], y[a], z[a], color, x[b], y[b], z[b], color,
            x[c], y[c], z[c], color, x[d], y[d], z[d], color)
    }
}
