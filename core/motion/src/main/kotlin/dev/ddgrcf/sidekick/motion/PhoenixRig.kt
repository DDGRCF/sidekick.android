package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 赤凤。骨架、飞羽、尾羽共用连续时钟，动作混合只改变振幅和姿势。 */
internal class PhoenixRig(private val c: Canvas, ch: PixelCharacter, private val pose: StackPose) {
    private val red = ch.paletteArgb[1]
    private val orange = ch.paletteArgb[2]
    private val ember = ch.paletteArgb[8]
    private val gold = ch.paletteArgb[9]
    private val cream = mix(gold, WHITE_ARGB, 0.68f)
    private val wine = shade(ember, 0.65f)
    // 同步栅格化时只需保留相邻两排的羽缘和羽轴，所有羽片复用。
    private val plumeRows = Array(6) { Vec3() }
    private val form = ch.form
    private val t = pose.animSec
    private val rest = pose.rest
    private val active = 1f - rest
    private val reach = pose.reach.coerceIn(0f, 1f)
    private val recoil = (-pose.depth).coerceIn(0f, 1f)
    // 每几拍短暂滑翔。相位前半段加速，下拍用时更短。
    private val glide = maxOf(
        ((sin(t * 1.48f - 1.4f) - 0.24f) * 1.6f).coerceIn(0f, 1f),
        reach,
    ) * (1f - pose.excitement)
    private val beat = t * (7.4f - form.maturity * 0.7f)
    private val phase = beat + 0.32f * (1f - cos(beat))
    private val power = active * pose.motionScale * (1f - glide * 0.93f) * (1f - pose.focus * 0.25f)
    private val lift = power * sin(phase - 0.68f)
    private val bank = pose.balanceX * 0.22f + active * pose.motionScale * sin(t * 2.2f) * 0.07f
    private val y = -4f - lift * 7.2f + 2.4f * pose.motionScale * sin(t * 2.1f) + rest * 7f
    private val head = Vec3(
        4f + pose.gazeX * 2.4f + sin(t * 2f) * 2f + 16f * bank,
        y - 43f + rest * 17f + pose.focus * 5f - pose.gazeZ * 3f + pose.balanceY * 5f +
            lift * 3f - pose.excitement * 4f + 4f * recoil - reach * 3f,
        20f + pose.focus * 6f + glide * 4f + 12f * pose.depth + 5f * reach,
    )

    fun draw() {
        // 外侧短尾羽从尾综骨向两侧展开，随主尾同相位摆动。
        val k = form.crest
        if (k > 0f) for (s in -1..1 step 2) for (i in 0..1) {
            val sway = sin(t * 3.3f + s * 0.8f - i * 0.6f)
            val root = Vec3(0f, y + 16f, -18f)
            val tip = root.offset(s * (85f - i * 12f + 6f * sway) * k,
                (20f + i * 24f + sway * 6f - rest * 10f) * k, -24f * k)
            plume(root, tip, 12f * k, -s * k * 18f, red, gold, true)
            plume(root, tip, 5f * k, -s * k * 18f, orange, cream)
        }
        for (i in -2..2) tail(i)
        wing(-1f)
        wing(1f)
        torso()
        face()
    }

    private fun Vec3.offset(x: Float, y: Float, z: Float) = Vec3(this.x + x, this.y + y, this.z + z)

    private fun stroke(a: Vec3, b: Vec3, r: Float, end: Float, color: Int, tip: Int = color) {
        c.line(a.x, a.y, a.z, b.x, b.y, b.z, r, end, color, tip)
    }

    private fun strip(a: Vec3, b: Vec3, d: Vec3, e: Vec3, ca: Int, cb: Int, cd: Int, ce: Int) {
        c.quad(a.x, a.y, a.z, ca, b.x, b.y, b.z, cb, d.x, d.y, d.z, cd, e.x, e.y, e.z, ce)
    }

    /** 羽轴按弧线弯曲，两侧羽片共用隆起的脊线，羽缘随轴的切线转向。 */
    private fun plume(a: Vec3, b: Vec3, width: Float, bend: Float, root: Int, tip: Int, quill: Boolean = false) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val scale = bend * 4f / sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val bx = -dy * scale
        val by = dx * scale
        var left = a
        var spine = a
        var right = a
        var color = root
        var shadow = shade(root, 0.64f)
        val n = if (quill) 12 else 7
        for (i in 1..n) {
            val u = i.toFloat() / n
            val bow = u * (1f - u)
            val x = a.x + u * dx + bow * bx
            val yp = a.y + u * dy + bow * by
            val z = a.z + u * (b.z - a.z)
            val tx = dx + (1f - 2f * u) * bx
            val ty = dy + (1f - 2f * u) * by
            val w = width * bow * (5.6f - 3.2f * u)
            val k = w / sqrt(tx * tx + ty * ty).coerceAtLeast(1f)
            val row = (i % 2) * 3
            val l = plumeRows[row].set(x - ty * k, yp + tx * k, z)
            val m = plumeRows[row + 1].set(x, yp, z + w * 0.27f)
            val r = plumeRows[row + 2].set(x + ty * k, yp - tx * k, z)
            val light = mix(root, tip, u * u)
            val dark = shade(light, 0.64f + 0.27f * u)
            strip(left, spine, m, l, shadow, color, light, dark)
            strip(spine, right, r, m, color, shadow, dark, light)
            if (quill && i in 4 until n) {
                if (i % 2 == 0) {
                    val barb = mix(light, cream, 0.48f)
                    for (side in -1..1 step 2) {
                        val vane = if (side < 0) l else r
                        c.tri(spine.x, spine.y, spine.z + 0.24f, barb,
                            spine.x * 0.64f + m.x * 0.36f, spine.y * 0.64f + m.y * 0.36f,
                            spine.z * 0.64f + m.z * 0.36f + 0.24f, light,
                            vane.x, vane.y, vane.z + 0.18f, dark, flat = true)
                    }
                }
                c.line(spine.x, spine.y, spine.z, m.x, m.y, m.z, 0.86f - 0.5f * (i - 1) / n, 0.86f - 0.5f * u,
                    mix(light, cream, 0.52f), flat = true)
            }
            left = l
            spine = m
            right = r
            color = light
            shadow = dark
        }
    }

    private fun wing(s: Float) {
        // 上臂向后，前臂向前。肘先行，腕和翼指依次滞后。屈腕时翼指后掠并拢。
        val shoulder = Vec3(8f * s, y - 5f, 1f)
        val fold = ((-sin(phase - 0.08f)).coerceAtLeast(0f) * power * (1f - 0.52f * reach) +
            recoil * 0.62f).coerceAtMost(1f)
        // 挥手和敬礼时由两侧动作差驱动单翼，保留当前翼拍相位。
        val gesture = (pose.pawR - pose.pawL).coerceIn(-4f, 4f) * 0.05f * active
        val trim = (s * (bank + gesture) - pose.balanceY * 0.10f + 0.12f * reach).coerceIn(-0.4f, 0.4f)
        val upper = -0.53f - 0.39f * power * cos(phase + 0.27f) - rest * 0.35f - trim
        val fore = -0.36f - 0.78f * power * cos(phase - 0.18f) + rest * 1.06f - trim
        val hand = -0.06f - 0.72f * power * cos(phase - 0.53f) + fold * 0.92f + rest * 1.54f - trim
        fun bone(from: Vec3, length: Float, angle: Float, depth: Float): Vec3 {
            val z = depth.coerceIn(-length, length)
            val span = sqrt(length * length - z * z)
            return from.offset(s * span * cos(angle), span * sin(angle), z)
        }
        val elbow = bone(shoulder, 27f + 3f * form.strength, upper, -12f - 7f * fold)
        val wrist = bone(elbow, 31f + 4f * form.reach, fore, 13f + 9f * fold + 6f * rest + 6f * reach)
        val finger = bone(wrist, 22f, hand, -6f - 10f * fold + 14f * reach)
        c.anchors.place(c, if (s < 0f) "elbowL" else "elbowR", elbow.x, elbow.y, elbow.z)
        c.anchors.place(c, if (s < 0f) "pawL" else "pawR", wrist.x, wrist.y, wrist.z)

        // 次级飞羽沿肩到腕的二次曲线排列。肩侧短，腕侧衔接初级飞羽扇面。
        fun leading(u: Float): Vec3 {
            val v = 1f - u
            return shoulder * (v * v) + elbow * (2f * v * u) + wrist * (u * u)
        }
        var prev = shoulder
        var edge = shoulder.offset(0f, 22f, -14f)
        for (i in 1..6) {
            val u = i / 6f
            val a = leading(u)
            val b = a.offset(s * (2f + 5f * u), 21f - 3f * u, -14f)
            strip(prev, a, b, edge, orange, orange, ember, ember)
            val end = b.offset(s * (u * 5f - rest * 11f), 12f + 9f * sin(3.14f * u), -7f)
            plume(prev, end, 10.5f - u, s * 5.6f, ember, orange, true)
            plume(prev.offset(0f, -1f, 4f), b.offset(3f * s, 4f, 7f), 8.6f, s * 3.2f, ember, gold)
            prev = a
            edge = b
        }

        val spread = (1.34f - hand) * (1f - fold * 0.44f) + 0.27f * rest
        for (i in 0..6) {
            val u = i / 6f
            val a = wrist + (finger - wrist) * (u * 0.66f)
            val angle = hand + spread * (1f - u)
            val end = bone(wrist, 42f + 24f * u + 7f * form.reach * u, angle,
                -20f - fold * 12f - rest * 7f + 5f * u + 25f * reach)
            val arc = -s * (3.5f + 6f * u - 4f * fold)
            plume(a, end, 10.8f - u * 3.1f, arc, if (i % 2 == 0) ember else red,
                if (i >= 4) cream else gold, true)
            plume(a.offset(0f, 0f, 3f), a + (end - a) * 0.52f, 7f, arc * 0.74f, red, gold)
        }
        // 前缘的小覆羽包住肩、肘、腕，肩部与胸羽叠接。
        for (i in 0..5) {
            val u = i / 6f
            val a = leading(u)
            val b = leading(u + 0.2f)
            plume(a.offset(-s * 4f, 1f, 4f), b.offset(s * 4f, 12f, 2f), 9f - u * 2f,
                -s * 5f, orange, cream)
        }
        plume(leading(0.72f), finger.offset(0f, -4f, 2f), 5.2f, -s * 3f, red, gold)
        plume(leading(0.70f).offset(0f, 2f, 6f), finger.offset(0f, 8f, 6f), 5f, -s * 3f, ember, cream)
    }

    private fun tail(index: Int) {
        val side = index.toFloat()
        val rank = abs(side)
        val fan = side * (23f + form.softness * 7f - 8f * rest + 4f * pose.excitement + 3f * reach + 2f * cos(phase - 1.4f) * power)
        val length = 65f + form.softness * 10f - rank * 10f - 6f * recoil
        val rhythm = t * 3.3f + side * 0.34f
        // 从尾综骨到羽眼逐段延迟，根部随躯干升降，末端保留上一拍的惯性。
        fun axis(u: Float): Vec3 {
            val sway = ((14f - 8f * rest) * pose.motionScale * sin(rhythm - u * 5.6f) + 15f * pose.earLag) * u
            return Vec3(
                side * 3f + fan * u + sway,
                y + 18f + length * u + u * (lift * 5f + 4f * cos(rhythm - 4.5f * u)),
                -9f - (24f + 6f * rank + 14f * glide + 12f * pose.depth) * u + u * 7f * sin(rhythm - 4f * u),
            )
        }
        var l = axis(0f)
        var m = l
        var r = l
        for (i in 1..10) {
            val u = i / 12f
            val a = axis(u)
            val w = 7f - 4f * sin(2.5f * u)
            val left = a.offset(-w, 0f, -w * 0.24f)
            val right = a.offset(w, 0f, -w * 0.24f)
            strip(l, m, a, left, wine, orange, orange, wine)
            strip(m, r, right, a, gold, red, red, gold)
            l = left
            m = a
            r = right
        }
        val end = axis(1f)
        val root = axis(0.74f)
        val drift = side * 5f + sin(rhythm - 5.8f) * 7f
        val tip = end.offset(drift, 25f - rank * 2f, -6f)
        eyeFeather(root, tip, side * 2f)
        if (form.radiance > 0f) c.glowSph(tip.x, tip.y, tip.z, 10f * form.radiance, gold)
    }

    /** 金环和翠眼直接嵌在同一曲面，斜视和背视也保持轮廓。 */
    private fun eyeFeather(a: Vec3, b: Vec3, bend: Float) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len
        val previous = Array(7) { a }
        val colors = IntArray(7) { red }
        for (i in 1..10) {
            val u = i / 10f
            val bow = u * (1f - u) * 4f
            val mid = a.offset(dx * u + nx * bow * bend, dy * u + ny * bow * bend, (b.z - a.z) * u)
            val width = (12f - 6f * u) * bow
            val rim = width * (1f - abs(u - 0.46f) * 2f).coerceIn(0f, 0.78f)
            val eye = width * (0.52f - abs(u - 0.46f) * 1.85f).coerceAtLeast(0f)
            var prev = a
            var lower = a
            var prevColor = red
            var lowerColor = red
            for (j in -3..3) {
                val d = when (abs(j)) {
                    3 -> width
                    2 -> rim
                    1 -> eye
                    else -> 0f
                }
                val tint = when (abs(j)) {
                    3 -> mix(ember, red, u)
                    2 -> mix(orange, cream, u)
                    1 -> if (eye > 0f) 0xFF076B71.toInt() else gold
                    else -> if (eye > 0f) MINT_ARGB else orange
                }
                val sign = if (j < 0) -1f else 1f
                val p = mid.offset(nx * d * sign, ny * d * sign, (width - d) * 0.24f)
                val k = j + 3
                if (k > 0) strip(prev, previous[k], p, lower, prevColor, colors[k], tint, lowerColor)
                prev = previous[k]
                prevColor = colors[k]
                previous[k] = p
                colors[k] = tint
                lower = p
                lowerColor = tint
            }
        }
    }

    /** 从头顶连续放样到尾根。每圈的前后径独立，胸口饱满，颈后收窄。 */
    private fun torso() {
        val n = 16
        val previous = Array(n) { head.offset(0f, -14f, 0f) }
        val colors = IntArray(n) { orange }
        fun ring(center: Vec3, width: Float, depth: Float, back: Int, front: Int) {
            var last = previous[n - 1]
            var color = colors[n - 1]
            val edge = 6.283185f * (n - 1) / n
            var below = center.offset(sin(edge) * width, 0f, cos(edge) * depth)
            var tint = mix(back, front, cos(edge) * cos(edge))
            for (i in 0 until n) {
                val angle = i * 6.283185f / n
                val z = cos(angle)
                val p = center.offset(sin(angle) * width, 0f, z * depth)
                val hue = mix(back, front, z * z)
                strip(last, previous[i], p, below, color, colors[i], hue, tint)
                last = previous[i]
                color = colors[i]
                previous[i] = p
                colors[i] = hue
                below = p
                tint = hue
            }
        }
        val shoulder = Vec3(0f, y - 6f, 5f)
        val throat = head.offset(-3f, 9f, -1f)
        ring(head.offset(-2f, -11f, -1f), 10f, 9f, red, orange)
        ring(head.offset(0f, -6f, 0f), 14.5f, 13.6f, ember, red)
        ring(head, 16f, 14.4f, ember, red)
        ring(head.offset(0f, 5f, 0f), 14.5f, 13.6f, ember, red)
        ring(throat, 11.6f, 11.6f, wine, orange)
        ring(throat + (shoulder - throat) * 0.36f + Vec3(-5.5f, 0f, 0f), 9f, 10f, ember, gold)
        ring(throat + (shoulder - throat) * 0.74f + Vec3(-3f, 0f, 0f), 12.3f, 13.6f, ember, orange)
        ring(shoulder, 17f, 16.6f, ember, orange)
        ring(Vec3(0f, y + 4f, 2f), 19f, 18f, wine, red)
        ring(Vec3(0f, y + 14f, -2f), 16f, 16f, wine, red)
        ring(Vec3(0f, y + 23f, -7f), 11f, 10f, wine, ember)
        ring(Vec3(0f, y + 30f, -10f), 2f, 2f, wine, ember)
        c.jewel(0f, y + 2f, 24f, 4.6f, 7.6f, gold)
        c.jewel(0f, y + 2f, 25.9f, 2.8f, 5f, red)
        c.anchors.place(c, "body", 0f, y, 2f)
        c.anchors.place(c, "feet", 0f, y + 33f - 3f * lift + 3f * rest, 6f)
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            // 披肩、颈侧绒羽和胸甲边缘的短金羽。
            for (i in 0..2) {
                val a = Vec3(s * (4f + i * 4f), y - 13f + i * 3f, 22f - i * 2f)
                plume(a, a.offset(-s * 4f, 19f - 2f * i, 1f - i), 5.8f, -s * 3f, orange, gold)
            }
            val a = Vec3(s * 7f, y + 16f, 3f)
            val ankle = a.offset(s * 3f, 12f - 3f * lift, -2f)
            val foot = ankle.offset(s * 2f, 5f + rest * 3f, 5f)
            stroke(a, ankle, 3.2f, 1.7f, ember, GOLD_ARGB)
            stroke(ankle, foot, 1.9f, 1.4f, GOLD_ARGB)
            stroke(foot, foot.offset(-s * 3f, 4f, 3f), 1.6f, 0.55f, GOLD_ARGB, wine)
            c.anchors.place(c, if (s < 0f) "footL" else "footR", foot.x, foot.y, foot.z)
        }
        plume(Vec3(0f, y - 15f, 23f), Vec3(0f, y + 15f, 17f), 7.4f, 0f, cream, orange)
    }

    private fun face() {
        val yaw = 0.25f - pose.gazeX * 0.16f + 0.12f * sin(t * 1.8f) + pose.depth * 0.32f
        val pitch = pose.balanceY * 0.13f + rest * 0.32f - pose.gazeZ * 0.14f +
            0.08f * sin(phase - 1.4f) * power + pose.focus * 0.16f
        val front = Vec3(cos(pitch) * cos(yaw), sin(pitch), cos(pitch) * sin(yaw))
        val down = Vec3(-sin(pitch) * cos(yaw), cos(pitch), -sin(pitch) * sin(yaw))
        val across = Vec3(-sin(yaw), 0f, cos(yaw))
        fun local(x: Float, y: Float, z: Float) = head + front * x + down * y + across * z
        val eye = local(6f, -1.5f, 13f)
        val mouth = local(26f, 3f, 0f)
        c.anchors.face(c, eye.x, eye.y, eye.z, 0f, mouth.x, mouth.y, mouth.z)
        c.anchors.place(c, "head", head.x, head.y - 14f, head.z)
        for (i in 0..2) {
            val flex = sin(t * 4.2f - i * 0.82f) * 3.8f + lift * 3f + pose.earLag * 7f
            val a = local(-1f, -7f + i, 0f)
            val tip = local(-26f - i * 11f - form.reach * 15f, -34f - 9f * form.crest + i * 11f + flex + rest * 10f, i * 3f)
            if (form.radiance > 0f) c.glowSph(tip.x, tip.y, tip.z, 8f * form.radiance, gold)
            plume(a, tip, 6.5f - i * 0.6f, 6f - i, if (i == 1) red else orange,
                if (i == 0) cream else gold, true)
        }
        // 上下喙在同一颌关节开合，钩尖固定在上喙。
        val open = if (pose.surprisedMouth || pose.mood == "sing") 5f else pose.excitement * 2f
        stroke(local(11f, 3f, 0f), local(24f, 5f + open, 0f), 4.8f, 1.6f, ember, orange)
        stroke(local(11f, 0f, 0f), local(25f, 1.5f, 0f), 5.3f, 3f, gold, GOLD_ARGB)
        stroke(local(25f, 1.5f, 0f), local(29f, 7f, 0f), 3f, 0.7f, GOLD_ARGB, orange)
        for (side in -1..1 step 2) {
            val s = side.toFloat()
            fun cheek(x: Float, y: Float, z: Float) = local(x, y, z * s)
            plume(cheek(10f, -2f, 11f), cheek(-19f, -10f, 10f), 5f, 2.8f, gold, orange)
            plume(cheek(7f, 3f, 13f), cheek(-18f, 7f, 11f), 4f, -2.5f, gold, ember)
            val e = cheek(6f, -1.5f, 13.4f)
            if (pose.blink || rest > 0.83f) {
                stroke(cheek(1f, -2.5f, 14.5f), e, 0.8f, 1.4f, PUPIL_DARK_ARGB)
                stroke(e, cheek(10f, -2.5f, 11f), 1.4f, 0.8f, PUPIL_DARK_ARGB)
            } else {
                val tilt = if (pose.angryEyes) 0.32f else 0.1f
                val height = 4.2f - pose.focus * 0.82f
                c.tiltedEllip(e.x, e.y, e.z, 5.8f, height, 1.8f, tilt, PUPIL_DARK_ARGB, flat = true)
                val iris = cheek(6.4f, -1.4f, 15f)
                val hue = if (pose.loveEyes) SculptCanvas.HEART_ARGB else GOLD_ARGB
                c.sph(iris.x, iris.y, iris.z, 3.1f, hue, flat = true)
                val p = cheek(6.8f + pose.gazeX * 0.65f, -1.7f - pose.gazeZ * 0.6f, 16.7f)
                c.sph(p.x, p.y, p.z, 2.3f, PUPIL_DARK_ARGB, flat = true)
                c.sph(p.x - 0.7f, p.y - 1f, p.z + 2f * s, 1.05f, WHITE_ARGB, flat = true)
            }
            if (pose.cryEyes) {
                val tear = cheek(5f, 5f + sin(phase), 14f)
                c.sph(tear.x, tear.y, tear.z, 2.4f, SculptCanvas.SKY_ARGB)
            }
        }
        c.breath(pose, mouth.x, mouth.y, mouth.z, front.x, front.y, front.z)
    }
}
