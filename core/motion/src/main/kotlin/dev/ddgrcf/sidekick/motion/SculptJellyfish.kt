package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 伞缘、口腕和触手共用一次喷射的相位，末梢依次跟进。 */
internal class SculptJellyfish(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private companion object {
        const val SIDES = 24
        val radial = FloatArray(SIDES) { cos(it * PI / 12).toFloat() }
        val lateral = FloatArray(SIDES) { sin(it * PI / 12).toFloat() }
        val radii = floatArrayOf(0f, 0.21f, 0.40f, 0.55f, 0.67f, 0.78f, 0.86f, 0.93f, 0.97f, 1f, 0.98f, 0.93f)
        val heights = floatArrayOf(-54f, -53.3f, -51f, -47.6f, -43f, -38f, -32f, -25.5f, -19f, -9f, -3f, 2f)
    }

    private val blue = ch.paletteArgb[1]
    private val sky = ch.paletteArgb[2]
    private val violet = ch.paletteArgb[8]
    private val pink = ch.paletteArgb[7]
    private val glow = ch.eyeArgb
    private val fringe = mix(violet, glow, 0.27f)
    private val colors = intArrayOf(sky, mix(sky, glow, 0.5f), glow, mix(glow, sky, 0.5f), sky,
        mix(sky, blue, 0.5f), blue, blue, blue, violet, pink, sky)
    private val form = ch.form
    private val t = pose.animSec
    private val phase = t * 4.25f
    private val reach = maxOf(pose.depth, pose.reach)
    private val recoil = maxOf(-pose.depth, pose.compress)
    private val effort = pose.motionScale * (pose.resting(1f, 0.21f) + 0.3f * pose.excitement - 0.2f * pose.focus)
    private val squeeze = (pulse(phase) - 0.5f) * effort + 0.43f * (reach - recoil)
    private val radius = 44f + 10f * form.strength - 9f * squeeze
    private val rise = -8f - 12f * (pulse(phase - 0.86f) - 0.5f) * effort - 7f * pose.airborne + 5f * recoil
    private val lean = pose.balanceX * 0.15f + pose.neck * 0.5f
    private val depth = pose.depth * 16f
    private val prevRing = Array(SIDES) { Vec3() }
    private val nextRing = Array(SIDES) { Vec3() }
    private val rim = Array(SIDES) { Vec3() }
    private val xs = FloatArray(16)
    private val ys = FloatArray(16)
    private val zs = FloatArray(16)

    // 弯曲相位使收缩快、回弹慢；周期首尾的位置和速度连续。
    private fun pulse(a: Float) = 0.5f - 0.5f * cos(a + 0.68f * (1f - cos(a)))

    private fun surface(p: Vec3, i: Int, j: Int) {
        val r = radii[i] * radius
        val drop = if (i == radii.lastIndex && j % 2 == 0) 3.5f else 0f
        val y = heights[i] * (1f + squeeze * 0.21f) + drop
        p.set(r * radial[j] - y * lean, rise + y + r * radial[j] * lean, depth + r * lateral[j])
    }

    fun draw() {
        for (j in rim.indices) surface(rim[j], radii.lastIndex, j)
        shell(front = false)
        for (j in rim.indices step 2) tendril(j, oral = false)
        for (j in 0 until SIDES step 6) tendril(j, oral = true)
        star()
        shell(front = true)
        if (form.crest > 0f) for (j in 0 until SIDES step 4) {
            val root = rim[j]
            val size = form.crest * (10f + 8f * form.study)
            c.featherBlade(root.x, root.y, root.z,
                root.x + radial[j] * size, root.y - size, root.z + lateral[j] * size,
                size * 0.31f, violet, glow, alpha = 0.76f)
        }
        for (k in 0..5) {
            val a = pose.orbitSec * 0.79f + k * PI.toFloat() / 3f
            val x = cos(a) * (radius + 14f + form.reach * 5f) + lean * 17f
            val y = rise - 13f + sin(a * 2f) * 11f - x * lean
            val z = sin(a) * (radius + 12f) + depth
            val near = ((x * c.m20 + (z - depth) * c.m22) / radius + 1f).coerceIn(0f, 1f)
            c.glowSph(x, y, z, 7f, glow, 0.75f * near)
            c.sph(x, y, z, 2.1f * near, WHITE_ARGB, flat = true, outlineTag = false)
        }
    }

    // 先画远侧伞膜，让星核和后方触手透过近侧膜。相邻两圈的顶点和光脉共享。
    private fun shell(front: Boolean) {
        var prev = prevRing
        var next = nextRing
        for (i in radii.indices) {
            for (j in next.indices) surface(next[j], i, j)
            if (i > 0) for (j in next.indices) {
                val k = (j + 1) % SIDES
                val a = prev[j]
                val b = prev[k]
                val d = next[k]
                val e = next[j]
                val area = (c.pxOf(d.x, d.y, d.z) - c.pxOf(a.x, a.y, a.z)) *
                    (c.pyOf(e.x, e.y, e.z) - c.pyOf(a.x, a.y, a.z)) -
                    (c.pyOf(d.x, d.y, d.z) - c.pyOf(a.x, a.y, a.z)) *
                    (c.pxOf(e.x, e.y, e.z) - c.pxOf(a.x, a.y, a.z))
                if ((area < 0f) != front) continue
                val shade = if (j % 2 == 0) 0.2f else 0f
                val alpha = when {
                    i == radii.lastIndex -> 0.94f
                    !front -> 0.46f
                    i in 5..9 -> 0.38f
                    else -> 0.70f
                }
                c.quad(a.x, a.y, a.z, mix(colors[i - 1], WHITE_ARGB, shade),
                    b.x, b.y, b.z, colors[i - 1], d.x, d.y, d.z, colors[i],
                    e.x, e.y, e.z, mix(colors[i], WHITE_ARGB, shade), flat = true, alpha = alpha)
                if (front && j % 2 == 0 && i >= 3) {
                    val light = mix(colors[i], WHITE_ARGB, 0.46f)
                    c.line(a.x, a.y, a.z, e.x, e.y, e.z, 0.36f, 0.39f, light, flat = true)
                    if (i == 4 || i == 9) c.sph(e.x, e.y, e.z, 1.25f, WHITE_ARGB, flat = true)
                }
                if (i == radii.lastIndex && front) {
                    val x = (e.x + d.x) * 0.5f
                    val y = (e.y + d.y) * 0.5f + 1.1f
                    val z = (e.z + d.z) * 0.5f
                    c.line(e.x, e.y, e.z, x, y, z, 0.75f, 1f, fringe, flat = true)
                    c.line(x, y, z, d.x, d.y, d.z, 1f, 0.75f, fringe, flat = true)
                }
                if (front && j % 2 == 0 && i in 4..10 && (i % 2 == 0 || i == 9)) {
                    c.glowSph(e.x, e.y, e.z, if (i == 4) 6f else 3f, WHITE_ARGB, 0.64f)
                }
            }
            val swap = prev
            prev = next
            next = swap
        }
    }

    private fun tendril(j: Int, oral: Boolean) {
        val root = rim[j]
        val long = j % 6 == 0
        val side = radial[j]
        val lift = if (side < 0f) pose.pawL else pose.pawR
        val length = when {
            oral -> 55f
            long -> 84f
            j % 4 == 0 -> 73f
            else -> 63f
        } - 11f * pose.rest + (if (long) 3f else 12f) * form.softness
        val reachX = if (oral) 0f else side * lift * 3.2f
        for (i in xs.indices) {
            val u = i / xs.lastIndex.toFloat()
            val a = phase - u * 4.1f
            val delayed = (pulse(a) - 0.5f) * effort
            val trail = u * u * pose.earLag
            val spread = if (oral) 10f else radius * (0.93f - u * (0.20f + 0.37f * delayed + 0.26f * reach - 0.12f * recoil))
            val wave = sin(a + j * 0.54f) * (if (oral) 9f else 14f) * effort
            val vertical = cos(a + j)
            xs[i] = side * spread + u * (wave + reachX + 8f * pose.stride) - 19f * trail + (root.x - side * radius * 0.93f) * (1f - u)
            ys[i] = root.y - 3f + u * (length + delayed * 9f - lift * 4.8f) + 4f * u * vertical
            zs[i] = depth * (1f - u) + lateral[j] * spread + u * (vertical * 8f + 16f * reach)
        }
        if (oral) {
            c.ribbon(xs, ys, zs, xs.size, 7.5f, 2.4f, pink, violet, alpha = 0.75f, outlineTag = false,
                widthCurve = { u -> 0.9f + 0.4f * sin(u * 16f) })
        } else {
            val color = if (j % 4 == 0) violet else blue
            c.ribbon(xs, ys, zs, xs.size, 2.7f, 1f, color, if (long) violet else pink, alpha = 0.85f, outlineTag = false)
            if (long) {
                val last = xs.lastIndex
                c.glowSph(xs[last], ys[last], zs[last], 7f, glow, 0.74f)
                c.sph(xs[last], ys[last], zs[last], 2f, glow, flat = true, outlineTag = false)
                if (abs(side) > 0.9f) c.anchors.place(c, if (side < 0f) "pawL" else "pawR", xs[last], ys[last], zs[last])
            }
        }
    }

    private fun star() {
        val x = 24f * lean + pose.gazeX * 3f
        val y = rise - 22f - 3f * pose.gazeZ
        val z = depth + 10f
        c.anchors.face(c, x, y, z, 8f)
        c.anchors.place(c, "body", lean * 22f, rise - 22f, depth)
        // 水母没有眼睑，休息时由星核收拢、光晕变暗传达睡意。
        c.glowSph(x, y, z, radius * 0.74f, pink, pose.resting(0.73f, 0.24f))
        val r = 17f + 2f * squeeze - 5f * pose.rest
        for (k in 0..5) {
            val a = k * PI.toFloat() / 3f + t * 0.36f
            c.featherBlade(x, y, z, x + cos(a) * r, y + sin(a) * r, z + 2f * sin(a), 4.6f,
                WHITE_ARGB, pink, alpha = 0.96f, outlineTag = false)
        }
        c.sph(x, y, z + 1f, 5f, WHITE_ARGB, flat = true, outlineTag = false)
    }
}
