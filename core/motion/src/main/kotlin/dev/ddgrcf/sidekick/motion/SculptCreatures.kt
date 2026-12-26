package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 各物种共用投影和动作目标，关节随各自的游动、挥翼或步态运动。 */
internal object SculptCreatures {
    private val azure = FlightPath("soar8")
    private val ember = FlightPath("spiral")
    private val frost = FlightPath("pearlRing")
    private val storm = FlightPath("lightningS")

    fun drawAzureDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, azure, 28, 0.96f, 0.72f, 0.135f)

    fun drawEmberDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, ember, 27, 1.04f, 0.92f, 0.155f)

    fun drawFrostDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, frost, 29, 0.90f, 0.56f, 0.165f)

    fun drawStormDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, storm, 28, 0.95f, 1.15f, 0.140f)

    // 建表一次，把一个周期内走过的路程换回轨迹参数。弯道与直道上的关节间距保持一致。
    private class FlightPath(val mode: String) {
        private val step = (2 * PI / 128).toFloat()
        private val distance = FloatArray(129)

        init {
            var prev = sampleDragonPath(mode, 0.6f)
            for (i in 1..distance.lastIndex) {
                val point = sampleDragonPath(mode, 0.6f + step * i)
                distance[i] = distance[i - 1] + (point - prev).len()
                prev = point
            }
        }

        fun at(phase: Float): Vec3 {
            val cycle = phase / (2 * PI).toFloat()
            val arc = (cycle - floor(cycle)) * distance.last()
            val result = distance.binarySearch(arc)
            val i = (if (result < 0) -result - 1 else result).coerceIn(1, distance.lastIndex)
            val u = (arc - distance[i - 1]) / (distance[i] - distance[i - 1])
            return sampleDragonPath(mode, 0.6f + step * (i - 1 + u))
        }
    }

    private fun sampleDragonPath(mode: String, u: Float): Vec3 {
        return when (mode) {
            // 优雅凌云 ∞ 字飞升（柔和连续 3D 弧线，龙头始终清晰威严且匀速流畅）
            "soar8" -> {
                val x = sin(u) * 68f
                val y = sin(u * 2f) * 22f + cos(u) * 8f - 4f
                val z = cos(u) * 24f + sin(u * 2f) * 6f
                Vec3(x, y, z)
            }
            // 赤焰盘龙柱螺旋飞升（平滑闭合谐波，零速度突变）
            "spiral" -> {
                val x = cos(u) * 52f + sin(u * 2f) * 10f
                val y = sin(u) * 18f + cos(u * 2f) * 14f - 6f
                val z = sin(u) * 32f
                Vec3(x, y, z)
            }
            // 太极戏珠环游（头尾相望、连贯圆润）
            "pearlRing" -> {
                val x = cos(u) * 54f
                val y = sin(u) * 38f + cos(u * 2f) * 4f
                val z = sin(u * 2f) * 16f
                Vec3(x, y, z)
            }
            // 雷霆疾走 S 波穿云（平滑谐波，无锐角停顿）
            else -> {
                val x = sin(u) * 68f
                val y = sin(u * 2f) * 20f - 4f
                val z = cos(u) * 20f - sin(u * 2f) * 8f
                Vec3(x, y, z)
            }
        }
    }

    private val maneAngles = floatArrayOf(-2.45f, -2.0f, -1.55f, -1.1f, -0.68f, 0.68f, 1.1f, 1.55f, 2.0f, 2.45f)

    private fun drawDragonHeadLocal(
        c: Canvas, ch: PixelCharacter, b: Basis3,
        t: Float, roar: Boolean, pose: StackPose,
    ) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val belly = pal[9]
        val fin = pal[7]
        val horn = pal[5]
        val form = ch.form
        val mane = pal[4]
        val eye = ch.eyeArgb

        // 背后飘飞的火焰/云气鬃毛（严格随局部 -X 切线向后舒展）
        for (k in maneAngles.indices) {
            val a = maneAngles[k]
            val sway = sin(t * 5.2f + k * 0.85f) * 3.2f * pose.motionScale
            val baseY = sin(a) * 12.5f
            val baseZ = cos(a) * 10.5f
            c.localLine(
                b,
                -8f, baseY * 0.8f, baseZ * 0.7f,
                -29f - (k % 2) * 8f - form.softness * 16f,
                baseY * (1.6f + form.softness * 0.8f) + sway, baseZ * (1.45f + form.softness * 0.7f) + cos(t * 3.5f + k) * 2.5f,
                6.8f, 1.5f, if (k % 2 == 0) mane else fin, mix(fin, WHITE_ARGB, 0.25f),
            )
        }

        // 双支三叉鹿角（后掠对称）
        for (sd in -1..1 step 2) {
            val zs = sd * 9.0f
            c.localLine(b, -3f, -11f, zs, -18f, -21f, zs + sd * 5f, 4.0f, 3.0f, horn)
            c.localLine(b, -18f, -21f, zs + sd * 5f, -34f, -35f, zs + sd * 9f, 3.0f, 2.1f, horn)
            val x = -45f - 9f * form.reach
            val y = -44f - 12f * form.reach
            val z = zs + sd * (11f + form.reach * 3f)
            c.localLine(b, -34f, -35f, zs + sd * 9f, x, y, z, 2.1f + form.strength, 1f, horn, WHITE_ARGB)
            if (form.crest > 0f) {
                val branch = form.crest * (0.7f + form.study * 0.7f)
                c.localLine(b, -34f, -35f, zs + sd * 9f, -34f - 19f * branch, -35f - 4f * branch,
                    zs + sd * (9f + 10f * branch), 2.6f * branch, 0.52f * branch, horn, eye)
                c.localSph(b, x, y, z, form.crest * (1.4f + 2.4f * form.study), eye)
                for (i in 0..2) {
                    val span = form.crest * (0.76f + form.bond * 0.62f)
                    val ay = 3f + 4f * i
                    val az = sd * 15f
                    val ex = -10f - (35f - i * 3f) * span
                    val ey = ay + (i * 12f - 7f + sin(t * 3.6f - i) * 5f) * span
                    val ez = az + sd * span * 12f
                    c.featherBlade(b.wx(-8f, ay, az), b.wy(-8f, ay, az), b.wz(-8f, ay, az),
                        b.wx(ex, ey, ez), b.wy(ex, ey, ez), b.wz(ex, ey, ez),
                        7f * span, fin, mix(hi, WHITE_ARGB, 0.6f))
                }
            }
            c.localLine(b, -18f, -21f, zs + sd * 5f, -13f, -36f, zs + sd * 8f, 2.1f, 0.9f, horn)
            c.localLine(b, -34f, -35f, zs + sd * 9f, -27f, -48f, zs + sd * 11f, 1.6f, 0.8f, horn)
            c.localLine(b, -8f, -6f, zs + sd * 2.2f, -23f, -10f, zs + sd * 7.2f, 4.2f, 1.1f, body, hi)
        }

        // 颅骨与饱满颊鳞
        c.localSph(b, -2f, -1f, 0f, 15.2f, body)
        for (sd in -1..1 step 2) {
            c.localSph(b, -5f, 5f, sd * 9.2f, 9.6f, hi)
            for (i in 0..2) {
                val y = 1f + 3.7f * i
                c.localLine(b, -2f, y, sd * 18f, -14f + i * 1.8f, y - 4f, sd * 16f,
                    1.1f, 0.25f, mix(hi, horn, 0.55f), body)
            }
        }

        // 方正厚重东方龙吻 + 隆起鼻梁 + 如意鼻尖 + 鼻孔
        c.localLine(b, 4f, -2f, 0f, 29f, -1f, 0f, 11.2f, 8.6f, body)
        for (sd in -1..1 step 2) {
            c.localLine(b, 7f, 2f, sd * 6.8f, 26f, 2.5f, sd * 6.4f, 5.8f, 4.8f, hi)
        }
        c.localLine(b, 2f, -9.2f, 0f, 24f, -6.2f, 0f, 3.8f, 2.8f, hi)
        c.localSph(b, 31f, -2.2f, 0f, 8.2f, hi)
        c.localSph(b, 35.5f, -6.8f, 0f, 3.4f, fin)
        for (sd in -1..1 step 2) {
            c.localSph(b, 37f, -2.5f, sd * 4.8f, 2.4f, OUTLINE_ARGB, flat = true)
        }

        // 威严下颌 + 獠牙 + 龙舌
        val jawDrop = if (roar) 11.5f else 4.2f
        c.localSph(b, 16f, 5.5f + if (roar) 3.0f else 1.0f, 0f, if (roar) 6.6f else 3.8f, DARK_MOUTH_ARGB, flat = true)
        c.localLine(b, 9f, 7.5f + if (roar) 4.8f else 1.4f, 0f, 25f, 7.5f + if (roar) 6.5f else 2.0f, 0f, 3.0f, 1.8f, TONGUE_ARGB)
        c.localLine(b, 2f, 5.5f, 0f, 27f, 7.8f + jawDrop, 0f, 8.2f, 5.6f, belly)
        c.localLine(b, 26f, 8f + jawDrop, 0f, 17f, 17.5f + jawDrop, 0f, 3.0f, 1.0f, mane)
        for (sd in -1..1 step 2) {
            val zt = sd * 5.8f
            c.localLine(b, 25f, 4.2f, zt, 26f, 10.6f + if (roar) 1.5f else 0f, zt, 1.8f, 0.55f, WHITE_ARGB)
            c.localLine(b, 17f, 4.5f, zt, 17.5f, 9.2f, zt, 1.4f, 0.45f, WHITE_ARGB)
            if (roar) c.localLine(b, 22f, 15.5f, zt * 0.85f, 23f, 9.8f, zt * 0.85f, 1.6f, 0.55f, WHITE_ARGB)
        }

        // 竖瞳龙目 + 上扬火焰剑眉
        for (sd in -1..1 step 2) {
            val ze = sd * 11.2f
            if (pose.blink || pose.rest > 0.65f) {
                c.localLine(b, 2f, -7.8f, ze, 11f, -7.8f, ze, 1.5f, 1.5f, OUTLINE_ARGB)
            } else {
                val x = 7.5f + pose.gazeX.coerceIn(-1.4f, 1.4f) * b.fx
                val y = -7.8f - pose.gazeZ.coerceIn(-1.3f, 1.3f)
                c.localSph(b, 6.2f, -7.8f, ze, 5.8f, OUTLINE_ARGB, flat = true)
                c.localSph(b, 7.0f, -7.8f, ze + sd * 2.3f, 4.5f, eye, flat = true)
                c.localLine(b, x, y - 1.8f, ze + sd * 6f, x, y + 1.8f, ze + sd * 6f,
                    1.55f, 1.12f, PUPIL_DARK_ARGB)
                c.localSph(b, x - 1.1f, y - 1.4f, ze + sd * 7.5f, 1.2f, WHITE_ARGB, flat = true)
            }
            c.localLine(b, 13f, -11.0f, ze + sd * 0.4f, 1f, -15.4f, ze + sd * 1.6f, 3.7f, 3.0f, fin)
            c.localLine(b, 1f, -15.4f, ze + sd * 1.6f, -15f, -20.5f + sin(t * 5.2f + sd) * 1.8f, ze + sd * 3.8f, 3.0f, 1.1f, fin)
        }

        // 顺切线拖曳的双 S 型丝滑长龙须（随速度滞后波浪）
        for (sd in -1..1 step 2) {
            var x0 = 32f; var y0 = 0.5f; var z0 = sd * 8.0f
            var radius = 2.1f
            for (k in 1..16) {
                val u = k / 16f
                val x1 = 32f - u * (48f + form.softness * 22f) + sin(u * PI.toFloat() * 1.1f) * 10f
                val y1 = 0.5f + u * (16f + pose.rest * 8f + sin(t * 5f - u * 4.6f + sd) * pose.resting(8f, 2f))
                val z1 = sd * (8f + u * (18f - 6f * pose.reach)) + u * (cos(t * 3.8f - u * 3.4f) * 3.5f - 7f * pose.earLag)
                val next = 2.1f - u * 1.52f
                c.localLine(b, x0, y0, z0, x1, y1, z1, radius, next, horn, mix(horn, WHITE_ARGB, u * 0.36f))
                radius = next
                x0 = x1; y0 = y1; z0 = z1
            }
        }

    }

    private val radial = FloatArray(12) { cos(it * PI / 6).toFloat() }
    private val lateral = FloatArray(12) { sin(it * PI / 6).toFloat() }

    private fun drawSerpentDragon(
        c: Canvas, ch: PixelCharacter, pose: StackPose,
        path: FlightPath, segs: Int, thick: Float, speed: Float, step: Float,
    ) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val belly = pal[9]
        val fin = pal[7]
        val horn = pal[5]
        val eye = ch.eyeArgb
        val t = pose.animSec
        val mode = path.mode
        val roar = pose.surprisedMouth || pose.fxMark == "fire"
        val reach = maxOf(pose.depth, pose.reach)
        val recoil = maxOf(-pose.depth, pose.compress)
        val drive = reach - recoil
        val wave = t * speed * 4.6f
        // 休息时让龙头缓行。龙身各节仍相隔同样的弧长，避免缩在一起。
        val lead = pose.orbitSec * speed * 1.15f
        // 龙头领航，前胸跟进，尾端留在原轨迹上。收身时只缩短颈部，不重置巡游时钟。
        val pts = Array(segs) { i ->
            val s = i.toFloat() / (segs - 1)
            val neck = (1f - s) * (1f - s)
            val p = path.at(lead - i * step + drive * neck * 0.14f)
            val swing = sin(wave - s * 6f) * (1.6f + pose.excitement * 3f) * (1f - pose.rest) * pose.motionScale
            p.x += 4f * pose.balanceX * neck - 10f * pose.earLag * s * s
            // 前几节抬起并探出盘身，避免龙吻和鬃角被回环的躯干遮挡。
            val chest = neck * neck
            p.x *= 1f - 0.09f * chest
            p.y += swing + neck * (4f * pose.balanceY + 6f * pose.rest - 7f * reach) + 4f * pose.stride * s - 8f * chest
            p.z += chest * (34f - p.z * 0.64f + pose.depth * 15f + 5f * pose.reach) + s * s * 7f * pose.stepLift
            p
        }

        // 从头颈向尾端传递腹向，尾巴绕弯时不会扭转整个胸腔。
        var down = Vec3(0f, 1f, 0f)
        val frames = Array(segs) { i ->
            val forward = pts[maxOf(i - 1, 0)] - pts[minOf(i + 1, segs - 1)]
            val b = Basis3.transport(pts[i], forward, down)
            down = Vec3(b.dx, b.dy, b.dz)
            b
        }

        // 戏珠龙珠（太极/盘龙时位于路径中心发光）
        if (mode == "pearlRing" || mode == "spiral") {
            val pearlX = if (mode == "spiral") -14f else 0f
            val pearlY = sin(t * 2.2f) * 6f * pose.motionScale - (if (mode == "spiral") 8f else 0f)
            val pearlCol = if (mode == "spiral") GOLD_ARGB else SKY_ARGB
            c.glowSph(pearlX, pearlY, 10f, 19f, pearlCol, 0.36f)
            c.sph(pearlX, pearlY, 10f, 8.2f, pearlCol, rimStrength = 0.55f)
            c.sph(pearlX - 2.6f, pearlY - 2.6f, 16f, 2.8f, WHITE_ARGB, flat = true)
        }

        // 1. 雷龙背周微弱电弧
        if (ch.id == "storm_dragon") {
            for (k in 2 until segs - 4 step 5) {
                val p0 = pts[k]; val p1 = pts[k + 2]
                val jitter = sin(t * 18f + k * 2.7f) * 10f * pose.motionScale
                c.line(p0.x, p0.y - 10f, p0.z, (p0.x + p1.x) * 0.5f + jitter, (p0.y + p1.y) * 0.5f - 18f, (p0.z + p1.z) * 0.5f, 1.4f, 0.9f, SKY_ARGB, WHITE_ARGB, flat = true)
            }
        }

        // 相邻横截面共享顶点，腹甲和背鳍随同一截面的法线转向。
        var prev = Array(12) { Vec3() }
        var curr = Array(12) { Vec3() }
        val form = ch.form
        val tip = mix(fin, YELLOW_ARGB, 0.35f)
        for (i in frames.indices.reversed()) {
            val s = i.toFloat() / (segs - 1)
            val r = (15.4f - 7f * s - 3.2f * s * s) * thick * (1f + 0.15f * form.strength)
            val b = frames[i]
            for (j in curr.indices) {
                val x = if (j % 2 == 0) r * 0.08f else -r * 0.10f
                val y = radial[j] * r
                val z = lateral[j] * r
                curr[j].set(b.wx(x, y, z), b.wy(x, y, z), b.wz(x, y, z))
            }
            if (i < frames.lastIndex) for (j in curr.indices) {
                val k = (j + 1) % curr.size
                val a = prev[j]
                val d = curr[k]
                val f = curr[j]
                val e = prev[k]
                if (j == 2 || j == 10) {
                    c.line(a.x, a.y, a.z, f.x, f.y, f.z, r * 0.062f, r * 0.069f, horn, tip)
                }
                val underside = j < 2 || j >= 10
                val base = if (underside) belly else body
                val edge = if (underside) mix(belly, horn, 0.32f) else mix(body, hi, if ((i + j) % 2 == 0) 0.64f else 0.28f)
                if (form.radiance > 0f && (j == 3 || j == 9) && i % 2 == 0) {
                    val pulse = 1f + 0.28f * sin(wave - s * 9f)
                    c.sph(f.x, f.y, f.z, r * 0.09f * form.radiance * pulse, eye, flat = true)
                    c.glowSph(f.x, f.y, f.z, r * 0.38f * form.radiance, eye, 0.43f)
                }
                if (underside || r < 7f) {
                    c.quad(a.x, a.y, a.z, edge, e.x, e.y, e.z, edge,
                        d.x, d.y, d.z, base, f.x, f.y, f.z, base)
                } else {
                    val u = (radial[j] + radial[k]) * r * 0.035f
                    val v = (lateral[j] + lateral[k]) * r * 0.035f
                    c.scaleFacet(a, e, d, f, b.dx * u + b.rx * v, b.dy * u + b.ry * v,
                        b.dz * u + b.rz * v, edge, base, mix(hi, WHITE_ARGB, 0.18f))
                }
            }
            val swap = prev
            prev = curr
            curr = swap

            if (i % 2 == 1 && i < segs - 2) {
                val ripple = sin(wave - s * 7f) * pose.resting(0.14f, 0.03f)
                val h = -r * (1.73f + form.reach * 0.56f + ripple - 0.40f * reach - 0.32f * pose.rest + 0.18f * recoil)
                val x = -r * (0.9f + 0.38f * reach)
                val z = r * (pose.balanceX * 0.36f + ripple)
                val a = prev[6]
                val d = frames[i + 2]
                c.tri(a.x, a.y, a.z, fin, b.wx(x, h, z), b.wy(x, h, z), b.wz(x, h, z), tip,
                    d.wx(0f, -r * 0.96f, 0f), d.wy(0f, -r * 0.96f, 0f), d.wz(0f, -r * 0.96f, 0f), fin)
                c.localLine(b, 0f, -r * 0.8f, 0f, x, h, z, r * 0.29f, 0.7f, fin, tip)
            }

            if (i == 5 || i == 14) for (side in -1..1 step 2) {
                val front = i == 5
                val lift = if (!front) 0f else if (side < 0) pose.pawL else pose.pawR
                val paddle = sin(wave - i * 0.37f + side) * pose.resting(3f, 0.6f)
                val extend = if (front) 17f * drive + 1.9f * lift else -4f * drive
                val elbow = -7f + 0.45f * extend
                val wrist = -13f + extend + paddle + side * pose.stride * 5f
                val y = r + 9f - lift * 2f - 3f * pose.rest
                val z = side * (r + 7f + lift + reach * 4f)
                c.localLine(b, 0f, r * 0.38f, side * r * 0.65f, elbow, y - 5f, z * 0.8f, r * 0.36f, r * 0.27f, body)
                c.localLine(b, elbow, y - 5f, z * 0.8f, wrist, y, z, r * 0.27f, r * 0.21f, hi)
                for (claw in -1..2) {
                    val spread = (claw - 0.5f) * (3.2f + 1.2f * reach)
                    c.localLine(b, wrist, y, z, wrist + 5.5f - abs(spread) * 0.4f, y + 4.5f, z + spread, 1.8f, 0.65f, horn)
                }
                if (front) c.anchors.place(c, if (side < 0) "pawL" else "pawR",
                    b.wx(wrist, y, z), b.wy(wrist, y, z), b.wz(wrist, y, z))
            }
        }

        // 3. 火焰凤尾状龙尾簇（复用末节连续平行输运标架向后舒展，零翻折）
        val tl = segs - 1
        val tb = frames[tl]
        c.localSph(tb, 0f, 0f, 0f, 5.2f * thick, body)
        val tailB = Basis3(tb.ox, tb.oy, tb.oz, -tb.fx, -tb.fy, -tb.fz, tb.dx, tb.dy, tb.dz, -tb.rx, -tb.ry, -tb.rz, 1f)
        for (k in -2..2) {
            val sway = sin(t * speed * 5.2f + k * 0.8f) * 5.5f
            val length = 24f - abs(k) * 4f + form.softness * (12f - 2f * abs(k))
            val fan = k * (6.5f + form.softness * 3.4f)
            val tx = tailB.wx(length, sway * 0.5f, fan)
            val ty = tailB.wy(length, sway * 0.5f, fan)
            val tz = tailB.wz(length, sway * 0.5f, fan)
            c.featherBlade(
                pts[tl].x, pts[tl].y, pts[tl].z, tx, ty, tz,
                width = 4.6f - abs(k) * 0.6f + form.softness * 2.1f,
                baseCol = if (k == 0) eye else fin,
                tipCol = mix(fin, WHITE_ARGB, 0.4f),
                alpha = 0.92f,
            )
        }

        // 四节颈椎的平均朝向决定回首幅度。头骨主动保持水平，龙角不随盘身倒悬。
        val neck = pts[0] - pts[4]
        val turn = 1.09f * tanh(neck.x * 0.075f) + pose.neck * 0.32f + pose.gazeX * 0.07f
        val pitch = neck.y * 0.009f - pose.gazeZ * 0.09f + 0.14f * pose.rest
        val look = Vec3(sin(turn), pitch, cos(turn) + pose.depth * 0.25f)
        val headB = Basis3.fromForward(pts[0], look, sc = 0.96f * thick,
            bankRad = 0.16f * pose.balanceX + 0.05f * sin(wave))
        drawDragonHeadLocal(c, ch, headB, t, roar, pose)
        with(headB) {
            fun mark(name: String, x: Float, y: Float, z: Float) =
                c.anchors.place(c, name, wx(x, y, z), wy(x, y, z), wz(x, y, z))
            mark("head", 0f, -24f, 0f)
            mark("eyeL", 8.4f, -7.8f, -13.8f)
            mark("eyeR", 8.4f, -7.8f, 13.8f)
            mark("mouth", 34f, 9f, 0f)
            c.breath(pose, wx(34f, 9f, 0f), wy(34f, 9f, 0f), wz(34f, 9f, 0f),
                fx, fy, fz, cool = ch.id == "azure_dragon")
        }
    }

    // -------------------------------------------------------------------------
    // 2. 锦鲤（亚鲹科游动：稳头甩尾 + 透明蝴蝶扇鳍 + 红白墨三色花纹）
    // -------------------------------------------------------------------------
    fun drawKoi(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptKoi(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 3. 赤凤（完全重塑：优雅 S 颈 + 三层羽翼非对称扇翅 + 孔雀焰尾丝带）
    // -------------------------------------------------------------------------
    fun drawPhoenix(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        PhoenixRig(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 4. 灵鹿
    // -------------------------------------------------------------------------
    fun drawSpiritDeer(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptSpiritDeer(c, ch, pose).draw()

    // -------------------------------------------------------------------------
    // 5. 九尾灵狐（完全重塑：优雅狐姿 + 真实三层错相 9 条丰盈火尖狐尾 + 绕体狐火）
    // -------------------------------------------------------------------------
    private val tailFan = arrayOf(
        // 尾尖位置、外弧偏移、毛束宽度。低处一对朝镜头前卷。
        floatArrayOf(72f, 40f, 23f, 5f, 20f, 12f),
        floatArrayOf(84f, 4f, -7f, 8f, 5f, 13f),
        floatArrayOf(73f, -37f, -20f, 8f, -8f, 13f),
        floatArrayOf(43f, -66f, -30f, 12f, -12f, 13f),
        floatArrayOf(0f, -77f, -40f, 0f, -4f, 14f),
    )

    fun drawNineTailFox(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val body = ch.paletteArgb[1]
        val crimson = ch.paletteArgb[7]
        val peach = ch.paletteArgb[9]
        val glow = ch.eyeArgb
        val t = pose.animSec
        val breath = sin(t * 2.4f) * 2.2f
        for (k in tailFan.indices.reversed()) {
            val spec = tailFan[k]
            for (s in -1..1 step 2) {
                if (k == 4 && s < 0) continue
                val phase = k * 1.4f + s * 0.65f
                val spread = pose.resting(1f, 0.66f) * (1f + ch.form.reach * 0.095f)
                val tx = s * spec[0] * spread + sin(t * 2.1f + phase) * 5f * pose.motionScale + pose.earLag * 3f
                val ty = pose.resting(spec[1], spec[1] * 0.41f + 31f) - ch.form.reach * (5f + k)
                if (ch.form.crest > 0f) {
                    val flare = ch.form.crest * (5f + ch.form.bond * 3f)
                    c.glowSph(tx, ty, spec[2], flare * 1.8f, crimson, 0.44f)
                    c.featherBlade(tx, ty + 3f, spec[2], tx + s * flare * 0.58f, ty - flare * 1.7f,
                        spec[2], flare * 0.54f, crimson, WHITE_ARGB)
                }
                val base = mix(body, peach, k * 0.105f)
                SculptFur.tail(c, pose, s * 4f, 40f, -7f, tx, ty, spec[2],
                    s * spec[3], spec[4], spec[5] * (1f + ch.form.softness * 0.22f), base, crimson, phase)
            }
        }
        SculptFur.body(c, ch, pose, breath * 0.5f, spirit = true)
        val bellX = pose.balanceX * 5f + sin(t * 2.8f)
        val bellY = 21f + breath * 0.6f
        for (s in -1..1 step 2) {
            c.line(s * 15f, 14f + breath, 19f, bellX, bellY, 30f, 2.1f, 1.7f, crimson)
            val stride = s * pose.stride
            // 双爪一起伸展时留足支撑，只有前扑、腾空才允许一起举高。
            val shared = min(pose.pawL, pose.pawR) * pose.idleWeight * (1f - abs(pose.depth))
            val paw = (if (s < 0) pose.pawL else pose.pawR) - shared * if (s < 0) 1f else 0.62f
            val lift = paw * 3.7f + max(0f, s * pose.stepLift) * 8f
            val x = s * 13f - pose.balanceX * 3f
            val y = 59f - lift
            val z = 26f + stride * 7f + pose.reach * 8f
            c.line(s * 12f, 26f, 18f, x, y - 3f, z, 6f, 4.5f, body, peach)
            c.ellip(x, y, z, 6f, 4f, 6f, crimson)
            c.anchors.place(c, if (s < 0) "pawL" else "pawR", x, y, z)
        }
        c.sph(bellX, bellY, 30f, 4.4f, GOLD_ARGB)
        c.ellip(bellX, bellY + 0.4f, 30f, 4.9f, 0.75f, 4.9f, YELLOW_ARGB)
        c.sph(bellX - 1.3f, bellY - 1.4f, 34f, 1.1f, WHITE_ARGB, flat = true)
        c.line(bellX, bellY + 1.5f, 34f, bellX, bellY + 3.6f, 32.6f, 0.88f, 0.43f, crimson, flat = true)

        val turn = pose.neck.coerceIn(-0.4f, 0.4f)
        c.turnHead(turn)
        val hy = -11f + breath * 0.8f + pose.rest * 4f
        val eye = hy + 1f
        c.anchors.face(c, 0f, eye, 35f, 10.5f, 0f, hy + 11f, 44f)
        SculptFur.face(c, ch, hy, scale = 0.64f, z = 15f)
        SculptFur.ears(c, ch, pose, hy, spirit = true)
        c.line(0f, hy + 6f, 30f, 0f, hy + 10f, 42f, 8f, 4f, body, CREAM_ARGB)
        c.sph(0f, hy + 9f, 46f, 2.8f, PUPIL_DARK_ARGB, flat = true)
        c.jewel(0f, hy - 9f, 36f, 4.2f, 6.8f, crimson)
        c.sph(-1f, hy + 8f, 48.5f, 0.76f, WHITE_ARGB, flat = true)
        for (s in -1..1 step 2) {
            if (c.m22 + s * c.m20 * 0.46f < 0.18f) continue
            val x = s * 10.5f
            val lift = pose.focus + pose.balanceX * s
            if (pose.rest > 0.65f || pose.blink) {
                c.line(s * 6f, eye, 35f, x, eye + 2f, 35f, 1f, 1.5f, OUTLINE_ARGB, flat = true)
                c.line(x, eye + 2f, 35f, s * 16f, eye - 1f, 32f, 1.5f, 0.8f, OUTLINE_ARGB, flat = true)
            } else {
                c.tiltedEllip(x, eye, 35f, 5.5f, 4.4f - lift * 0.5f, 2f, -s * 0.22f, OUTLINE_ARGB, flat = true)
                val iris = x + pose.gazeX * 1.2f
                c.sph(iris, eye, 36.4f, 3.3f, glow, flat = true)
                c.ellip(iris, eye - pose.gazeZ, 39f, 1.5f, 2.4f, 1.5f, PUPIL_DARK_ARGB, flat = true)
                c.sph(iris - 1.4f, eye - 1.5f, 40f, 1.3f, WHITE_ARGB, flat = true)
            }
            c.line(s * 14f, eye - 2f, 34f, s * 21f, eye - 7f - lift, 26f, 1.7f, 0.5f, crimson, flat = true)
            c.line(s * 13f, eye + 6f, 33f, s * 22f, eye + 4f, 27f, 1.4f, 0.5f, crimson, flat = true)
        }
        c.turnHead(-turn)

        // 4. 三朵绕体漂浮幽蓝狐火（带渐变拖尾火苗，绝非死板圆球！）
        for (i in 0..2) {
            val a = t * 1.9f + i * 2.09f
            val fx = cos(a) * 58f
            val fy = -6f + sin(a * 1.5f) * 24f
            val fz = sin(a) * 28f + 16f
            c.glowSph(fx, fy, fz, 13f, glow, 0.36f)
            c.featherBlade(fx, fy + 4f, fz, fx + cos(a) * -4f, fy - 14f, fz, 5.2f, glow, WHITE_ARGB, alpha = 0.88f, outlineTag = false)
            c.sph(fx, fy + 2f, fz + 2f, 3.0f, WHITE_ARGB, flat = true)
        }
    }

    // -------------------------------------------------------------------------
    // 6. 星环水母
    // -------------------------------------------------------------------------
    fun drawStarJellyfish(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        SculptJellyfish(c, ch, pose).draw()
}
