package dev.ddgrcf.sidekick.motion

import kotlin.math.*

/** 非预乘 ARGB。画面外的像素始终透明，光晕和投影也保留各自的透明度。 */
internal class StagePixels(val pixels: IntArray = IntArray(Playroom.WIDTH * Playroom.HEIGHT)) {
    private val width = Playroom.WIDTH
    private val height = Playroom.HEIGHT

    fun rect(x: Int, y: Int, w: Int, h: Int, c: Int) {
        val x1 = x.coerceIn(0, width)
        val x2 = (x + w).coerceIn(0, width)
        for (j in maxOf(0,y) until minOf(height,y+h)) pixels.fill(c or -0x1000000, j*width+x1, j*width+x2)
    }

    fun ellipse(cx: Int, cy: Int, w: Int, h: Int, color: Int, opacity: Float = 1f) {
        for (j in -h..h) {
            val r = (w * sqrt(1f - j*j / (h*h + 0.5f))).toInt()
            if (opacity == 1f) rect(cx-r,cy+j,2*r+1,1,color)
            else if (cy+j in 0 until height) for (x in max(0,cx-r)..min(width-1,cx+r)) {
                val i = (cy+j)*width+x
                pixels[i] = mix(pixels[i], color, opacity)
            }
        }
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        val under = (a ushr 24) / 255f * (1f - t)
        val alpha = under + t
        if (alpha <= 0f) return 0
        fun value(k: Int) = ((((a ushr k) and 255) * under + ((b ushr k) and 255) * t) / alpha)
            .roundToInt().coerceIn(0,255) shl k
        return ((alpha * 255).roundToInt() shl 24) or value(16) or value(8) or value(0)
    }

    fun glow(cx: Int, cy: Int, r: Int, c: Int, intensity: Float) {
        for (y in max(0,cy-r)..min(height-1,cy+r)) for (x in max(0,cx-r)..min(width-1,cx+r)) {
            val strength = 1f - hypot((x-cx).toFloat(),(y-cy).toFloat()) / r
            if (strength > 0f) pixels[y*width+x] = mix(pixels[y*width+x], c, intensity*strength*strength)
        }
    }

    fun star(x: Int, y: Int, radius: Int, color: Int) {
        rect(x-radius,y,radius*2+1,1,color)
        rect(x,y-radius,1,radius*2+1,color)
        if (radius >= 3) rect(x-1,y-1,3,3,color)
    }

    /** 独立预览里的实色圆台。 */
    fun platform(): IntArray {
        for (y in 0 until height) for (x in 0 until width) {
            val dx = (x - Playroom.CX) / Playroom.RX
            val dy = (y - Playroom.CY) / Playroom.RY
            val r = hypot(dx,dy)
            val lower = hypot(dx,dy - 0.068f)
            val i = y * width + x
            fun layer(color: Int, opacity: Float) {
                if (opacity > 0f) pixels[i] = mix(pixels[i], color, opacity)
            }
            if (r <= 1f) {
                pixels[i] = 0xFFE6ECF6.toInt()
                val frosted = r.pow(6)
                layer(0x7F9CDB, 0.07f + frosted * 0.13f)
                layer(0xEEF9FF, max(0f, -dy - 0.30f) * 0.17f)
                layer(0x88CCE4, (1f - abs(r - 0.923f) * 90f) * 0.44f)
            }
            if (dy > 0f && r > 1f) {
                layer(0x525B98, (1.05f - lower).coerceIn(0f,0.05f) * 2.4f)
                layer(0x768BC2, (1.01f - lower).coerceIn(0f,0.02f) * 12f)
            }
            layer(0x6F90CC, (1f - abs(r - 1f) * 60f) * 0.78f)
            layer(0xF6FEFF, (1f - abs(r - 0.979f) * 56f) * (0.45f + abs(dx) * 0.45f))
        }
        return pixels
    }
}
