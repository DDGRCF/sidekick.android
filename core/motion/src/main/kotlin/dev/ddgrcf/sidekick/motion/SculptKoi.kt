package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 吻、鳃盖、胸鳍和尾鳍共用鱼身各截面的中心。侧摆从肩后开始，尾鳍沿着同一股水流继续弯曲。 */
internal class SculptKoi(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private companion object {
        val axis = floatArrayOf(-83f, -79f, -72f, -63f, -53f, -42f, -32f, -22f, -13f, -4f, 5f, 14f, 22f, 29f, 36f, 43f)
        val height = floatArrayOf(0f, 9f, 15f, 20f, 24f, 27f, 28f, 28f, 27f, 25f, 22f, 18f, 14f, 11f, 9f, 8f)
        val width = floatArrayOf(0f, 8f, 14f, 18f, 21f, 23f, 24f, 23f, 22f, 20f, 17f, 14f, 11f, 8f, 6f, 5f)
        val dorsal = floatArrayOf(0f, 9f, 13f, 12f, 10f, 9f, 7f, 6f, 0f)
        // 以每圈红斑、墨斑的实际弧度分配顶点。白腹始终保留六个面。
        val vermilion = floatArrayOf(0f, 0f, 0.97f, 1.22f, 1.10f, 0f, 0f, 1.59f, 1.73f, 1.66f, 0.73f, 0f, 0f, 1.36f, 1.56f, 0f)
        val sumi = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0.67f, 0f, 0f, 0f, 0f, 0.91f, 1.53f, 0f, 0f, 0f, 0f)
        val profile = Array(axis.size) { i ->
            Array(13) { j ->
                val red = vermilion[i]
                val ink = sumi[i]
                val angle = when {
                    j <= 4 -> red * j / 4f
                    j <= 6 -> red + ink * (j - 4) / 2f
                    else -> red + ink + (PI.toFloat() - red - ink) * (j - 6) / 6f
                }
                val bend = when (i) {
                    7, 13 -> -3f
                    4, 9, 11 -> 4f
                    else -> 0f
                }
                val skew = sin(angle) * (bend - 2f * cos(angle))
                Vec3(skew, -height[i] * cos(angle), width[i] * sin(angle))
            }
        }
    }

    private val pearl = ch.paletteArgb[1]
    private val red = ch.paletteArgb[7]
    private val coral = ch.paletteArgb[5]
    private val ink = ch.paletteArgb[10]
    private val shadow = mix(pearl, SculptCanvas.COOL_SH_ARGB, 0.40f)
    private val form = ch.form
    private val t = pose.animSec
    private val phase = t * 3.8f
    private val reach = maxOf(pose.reach, pose.depth)
    private val recoil = maxOf(pose.compress, -pose.depth)
    private val push = reach - recoil
    private val effort = pose.motionScale *
        (pose.resting(1f, 0.18f) - 0.33f * pose.focus + 0.52f * pose.excitement + 0.32f * reach)
    private val nod = 5f * pose.balanceY - 2f * pose.gazeZ + 6f * pose.rest - 6f * pose.airborne + 3f * recoil
    private val spine = Array(axis.size) { i ->
        val s = (axis[i] - axis.first()) / (axis.last() - axis.first())
        val front = (1f - s) * (1f - s)
        val tail = s * s
        val sweep = effort * sin(phase - s * 4.2f) + 0.42f * (pose.stride * cos(4f * s) - pose.stepLift * sin(4f * s))
        Vec3(
            axis[i] - 8f * push * front - tail * (pose.earLag * 7f + sweep * sweep * 3f),
            6f * pose.motionScale * sin(1.45f * t - s) * pose.resting(1f, 0.3f) + front * nod + tail * (sweep * 7f - pose.balanceX * 5f),
            front * (pose.depth * 18f + pose.neck * 14f) + tail * (17f * sweep - pose.balanceX * 9f),
        )
    }

    fun draw() {
        c.anchors.place(c, "body", spine[7].x, spine[7].y, spine[7].z)
        for (side in -1..1 step 2) flank(side)
        val p = spine.last()
        c.ellip(p.x, p.y, p.z, 4f, height.last(), width.last(), pearl)
        face()
        dorsalFin()
        for (side in -1..1 step 2) {
            tailLobe(side)
            pectoral(side)
        }
    }

    private fun flank(side: Int) {
        var prev = Array(profile.first().size) { Vec3() }
        var next = Array(prev.size) { Vec3() }
        for (i in spine.indices) {
            val p = spine[i]
            for (j in next.indices) {
                val offset = profile[i][j]
                next[j].set(p.x + offset.x, p.y + offset.y, p.z + side * offset.z)
                if (i == 0 || j == 0) continue
                val color = when {
                    j <= 4 -> red
                    j <= 6 -> ink
                    else -> pearl
                }
                val a = prev[j - 1]
                val b = next[j - 1]
                val d = next[j]
                val e = prev[j]
                if (a.y == e.y && b.y == d.y) continue
                val top = mix(color, WHITE_ARGB, if (j == 3) 0.26f else 0.05f)
                val base = mix(color, shadow, (j - 9) * 0.29f)
                val sideColor = mix(top, shadow, (j - 10) * 0.26f)
                if (i in 5..13 && j in 7..10) {
                    val sheen = mix(pearl, WHITE_ARGB, if ((i + j) % 2 == 0) 0.86f else 0.32f)
                    c.scaleFacet(a, b, d, e, 0f, 0f, side * width[i] * 0.04f,
                        sideColor, mix(base, shadow, 0.23f), sheen, flat = true)
                } else {
                    c.quad(a.x, a.y, a.z, sideColor, b.x, b.y, b.z, sideColor,
                        d.x, d.y, d.z, base, e.x, e.y, e.z, base, flat = true)
                }
            }
            val swap = prev
            prev = next
            next = swap
        }
    }

    private fun face() {
        val p = spine[3]
        val lip = spine[0]
        c.anchors.place(c, "head", p.x, p.y - height[3], p.z)
        c.anchors.place(c, "mouth", lip.x, lip.y + 2f, lip.z)
        val gape = if (pose.surprisedMouth) 2f else 0.5f + 0.5f * sin(phase)
        c.ellip(lip.x, lip.y + 2f, lip.z, 3f, 2.5f + gape, 6f, coral)
        c.ellip(lip.x - 2f, lip.y + 2f, lip.z, 1.6f, 0.7f + gape, 4f, ink)
        for (s in -1..1 step 2) {
            val z = p.z + s * 17f
            val x = p.x - 1f + pose.gazeX.coerceIn(-1.5f, 1.5f)
            val y = p.y - 4f - pose.gazeZ.coerceIn(-1.5f, 1.5f)
            c.anchors.place(c, if (s < 0) "eyeL" else "eyeR", x, y, z + s * 5f)
            if (pose.blink || pose.rest > 0.8f) {
                c.line(x - 5f, y, z + s * 2f, x, y + 1.7f, z + s * 3f, 1f, 1.5f, ink, flat = true)
                c.line(x, y + 1.7f, z + s * 3f, x + 5f, y, z + s * 4f, 1.5f, 1f, ink, flat = true)
            } else {
                c.sph(p.x, p.y - 4f, z, 6.4f, ink, flat = true)
                c.sph(p.x, p.y - 4f, z + s * 2f, 5.5f, SculptCanvas.GOLD_ARGB)
                c.sph(x, y, z + s * 5f, 4.2f, PUPIL_DARK_ARGB, flat = true)
                c.sph(x - 1.4f, y - 1.5f, z + s * 8.4f, 1.6f, WHITE_ARGB, flat = true)
            }
            val g = spine[4]
            val pulse = sin(phase) * 0.7f
            val edge = g.z + s * (21f + pulse)
            c.line(g.x, g.y - 9f, g.z + s * 19f, g.x + 4f, g.y - 2f, edge, 0.65f, 1f, coral)
            c.line(g.x + 4f, g.y - 2f, edge, g.x + 4f, g.y + 6f, edge, 1f, 1.25f, coral)
            c.line(g.x + 4f, g.y + 6f, edge, g.x - 2f, g.y + 14f, g.z + s * 17f, 1.25f, 0.6f, coral)
            c.line(lip.x, lip.y + 3f, lip.z + s * 5f, lip.x + 5f, lip.y + 14f, lip.z + s * 12f, 1.4f, 1f, coral)
            c.line(lip.x + 5f, lip.y + 14f, lip.z + s * 12f, p.x, p.y + 19f + 3f * sin(phase - s), z, 1f, 0.5f, coral)
        }
    }

    private fun dorsalFin() {
        val edge = Vec3()
        for (k in dorsal.indices) {
            val i = k + 5
            val p = spine[i]
            val h = dorsal[k] * (1f + form.reach * 0.74f) * (1f - reach * 0.36f - pose.rest * 0.5f)
            val x = p.x + k * 0.8f
            val y = p.y - height[i] - h
            val z = p.z + h * (pose.balanceX * 0.45f + 0.17f * sin(phase - k * 0.5f))
            if (k > 0) {
                val prev = spine[i - 1]
                c.quad(prev.x, prev.y - height[i - 1], prev.z, red, p.x, p.y - height[i], p.z, coral,
                    x, y, z, pearl, edge.x, edge.y, edge.z, coral, alpha = 0.9f)
            }
            edge.set(x, y, z)
        }
    }

    // 每根鳍条有根、中段和梢，末梢晚于尾柄转向。两叶在最短的中央鳍条处相接。
    private fun tailLobe(side: Int) {
        val p = spine.last()
        val bend = sin(phase - 4.85f) * 14f * effort - 8f * pose.balanceX
        val flick = sin(phase - 5.68f) * 21f * effort + 6f * pose.stride - 12f * pose.earLag
        val spread = 1f - 0.34f * reach + 0.14f * recoil - 0.32f * pose.rest
        val mid = Vec3()
        val tip = Vec3()
        for (k in 0..6) {
            val u = k / 6f
            val h = side * u * (43f + 17f * form.softness) * spread
            val length = 27f + u * (22f + 11f * form.reach) + sin(PI.toFloat() * u) * 10f
            val x = p.x + length * sqrt(1f - (flick * flick * 0.00018f).coerceAtMost(0.44f))
            val y = p.y + h + flick * 0.43f
            val z = p.z + flick * (0.65f + u * 0.35f)
            val mx = p.x + length * 0.48f
            val my = p.y + h * 0.45f + bend * 0.43f
            val mz = p.z + bend * (0.6f + u * 0.4f)
            if (k > 0) {
                val edge = if (k == 6) red else mix(pearl, coral, 0.48f)
                c.tri(p.x, p.y, p.z, red, mid.x, mid.y, mid.z, coral, mx, my, mz, pearl, alpha = 0.94f)
                c.quad(mid.x, mid.y, mid.z, coral, mx, my, mz, pearl, x, y, z, edge, tip.x, tip.y, tip.z, edge, alpha = 0.84f)
            }
            if (k % 2 == 1) for (s in -1..1 step 2) {
                val offset = s * 0.28f
                c.line(p.x, p.y, p.z, mx, my, mz + offset, 0.74f, 0.57f, red, pearl, flat = true)
                c.line(mx, my, mz + offset, x, y, z + offset, 0.57f, 0.26f, pearl, WHITE_ARGB, flat = true)
            }
            if (form.crest > 0f && k in 4..6) {
                val ribbon = form.crest * (k - 3)
                c.line(x, y, z, x + 3f * ribbon, y + side * ribbon * 4f, z + bend * form.crest,
                    0.88f * ribbon, 0.23f * ribbon, coral, pearl)
            }
            mid.set(mx, my, mz)
            tip.set(x, y, z)
        }
    }

    private fun pectoral(side: Int) {
        val p = spine[5]
        val z = p.z + side * 19f
        val lift = if (side < 0) pose.pawL else pose.pawR
        val stroke = sin(phase - side) * 4f * effort + 6f * side * pose.balanceX
        val x = p.x + 30f - 17f * reach + 3f * stroke / 4f
        val y = p.y + 36f + 12f * form.strength + stroke - 4f * lift - 11f * pose.rest
        val tipZ = z + side * (21f + 11f * reach) + pose.depth * 12f
        c.anchors.place(c, if (side < 0) "pawL" else "pawR", x, y, tipZ)
        val prev = Vec3()
        for (k in 0..6) {
            val u = (k - 3) / 3f
            val tx = x + 13f * u - 8f * u * u
            val ty = y - 11f * u - 7f * u * u
            val tz = tipZ - side * u * u * 7f
            if (k > 0) {
                c.tri(p.x, p.y + 9f, z, red, prev.x, prev.y, prev.z, coral, tx, ty, tz, pearl, alpha = 0.91f)
            }
            prev.set(tx, ty, tz)
        }
    }
}
