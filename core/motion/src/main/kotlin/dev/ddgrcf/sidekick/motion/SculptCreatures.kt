package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Basis3
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Vec3
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.*

/**
 * 9 只纯动物 / 神兽的 256×256 精雕造型与物种专属真实运动学引擎：
 * - 4 条东方真龙：严格 Follow-the-Leader 轨迹行波 + 平行输运 3D 标架（龙头严格沿切线俯仰转向，零瞬间翻面）
 * - 锦鲤：亚鲹科游动（头部稳健、尾柄二次方甩尾、尾鳍滞后 70° 划水 + 透明扇形鳍）
 * - 赤凤：非对称鸟类扇翼空气动力学（下扑快而展开、上提慢而收腕、升力滞后 + 5 束渐变孔雀焰尾飘带）
 * - 灵鹿：四足三关节对角小跑/跃步（前膝后飞节正确弯折 + 抬头平衡 + 鹿角灵珠）
 * - 九尾灵狐：优雅三层错相 9 尾丝滑 S 波 + 独立耳动呼吸 + 绕体狐火
 * - 星环水母：非对称喷射推进脉动（快速收缩上冲收拢触手 → 缓慢舒张滑翔散开触手 + 半透明内发光核）
 */
internal object SculptCreatures {

    fun drawAzureDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, "soar8", 28, 0.96f, 0.72f)

    fun drawEmberDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, "spiral", 27, 1.04f, 0.92f)

    fun drawFrostDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, "pearlRing", 29, 0.90f, 0.56f)

    fun drawStormDragon(c: Canvas, ch: PixelCharacter, pose: StackPose) =
        drawSerpentDragon(c, ch, pose, "lightningS", 28, 0.95f, 1.15f)

    // -------------------------------------------------------------------------
    // 1. 东方真龙：Follow-the-Leader 脊柱行波 + 3D 切线对齐精雕龙头
    // -------------------------------------------------------------------------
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

    private fun drawDragonHeadLocal(
        c: Canvas, ch: PixelCharacter, b: Basis3,
        t: Float, roar: Boolean,
    ) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val belly = pal[9]
        val fin = pal[7]
        val horn = pal[5]
        val mane = pal[4]
        val eye = ch.eyeArgb

        // 背后飘飞的火焰/云气鬃毛（严格随局部 -X 切线向后舒展）
        val maneAngles = floatArrayOf(-2.45f, -2.0f, -1.55f, -1.1f, -0.68f, 0.68f, 1.1f, 1.55f, 2.0f, 2.45f)
        for (k in maneAngles.indices) {
            val a = maneAngles[k]
            val sway = sin(t * 5.2f + k * 0.85f) * 3.2f
            val baseY = sin(a) * 12.5f
            val baseZ = cos(a) * 10.5f
            c.localLine(
                b,
                -8f, baseY * 0.8f, baseZ * 0.7f,
                -29f - (k % 2) * 8f, baseY * 1.6f + sway, baseZ * 1.45f + cos(t * 3.5f + k) * 2.5f,
                6.8f, 1.5f, if (k % 2 == 0) mane else fin, mix(fin, WHITE_ARGB, 0.25f),
            )
        }

        // 双支三叉鹿角（后掠对称）
        for (sd in intArrayOf(-1, 1)) {
            val zs = sd * 9.0f
            c.localLine(b, -3f, -11f, zs, -18f, -21f, zs + sd * 5f, 4.0f, 3.0f, horn)
            c.localLine(b, -18f, -21f, zs + sd * 5f, -34f, -35f, zs + sd * 9f, 3.0f, 2.1f, horn)
            c.localLine(b, -34f, -35f, zs + sd * 9f, -45f, -44f, zs + sd * 11f, 2.1f, 1.0f, WHITE_ARGB)
            c.localLine(b, -18f, -21f, zs + sd * 5f, -13f, -36f, zs + sd * 8f, 2.1f, 0.9f, horn)
            c.localLine(b, -34f, -35f, zs + sd * 9f, -27f, -48f, zs + sd * 11f, 1.6f, 0.8f, horn)
            c.localLine(b, -8f, -6f, zs + sd * 2.2f, -23f, -10f, zs + sd * 7.2f, 4.2f, 1.1f, body, hi)
        }

        // 颅骨与饱满颊鳞
        c.localSph(b, -2f, -1f, 0f, 15.2f, body)
        for (sd in intArrayOf(-1, 1)) {
            c.localSph(b, -5f, 5f, sd * 9.2f, 9.6f, hi)
        }

        // 方正厚重东方龙吻 + 隆起鼻梁 + 如意鼻尖 + 鼻孔
        c.localLine(b, 4f, -2f, 0f, 29f, -1f, 0f, 11.2f, 8.6f, body)
        for (sd in intArrayOf(-1, 1)) {
            c.localLine(b, 7f, 2f, sd * 6.8f, 26f, 2.5f, sd * 6.4f, 5.8f, 4.8f, hi)
        }
        c.localLine(b, 2f, -9.2f, 0f, 24f, -6.2f, 0f, 3.8f, 2.8f, hi)
        c.localSph(b, 31f, -2.2f, 0f, 8.2f, hi)
        c.localSph(b, 35.5f, -6.8f, 0f, 3.4f, fin)
        for (sd in intArrayOf(-1, 1)) {
            c.localSph(b, 37f, -2.5f, sd * 4.8f, 2.4f, OUTLINE_ARGB, flat = true)
        }

        // 威严下颌 + 獠牙 + 龙舌
        val jawDrop = if (roar) 11.5f else 4.2f
        c.localSph(b, 16f, 5.5f + if (roar) 3.0f else 1.0f, 0f, if (roar) 6.6f else 3.8f, DARK_MOUTH_ARGB, flat = true)
        c.localLine(b, 9f, 7.5f + if (roar) 4.8f else 1.4f, 0f, 25f, 7.5f + if (roar) 6.5f else 2.0f, 0f, 3.0f, 1.8f, TONGUE_ARGB)
        c.localLine(b, 2f, 5.5f, 0f, 27f, 7.8f + jawDrop, 0f, 8.2f, 5.6f, belly)
        c.localLine(b, 26f, 8f + jawDrop, 0f, 17f, 17.5f + jawDrop, 0f, 3.0f, 1.0f, mane)
        for (sd in intArrayOf(-1, 1)) {
            val zt = sd * 5.8f
            c.localLine(b, 25f, 4.2f, zt, 26f, 10.6f + if (roar) 1.5f else 0f, zt, 1.8f, 0.55f, WHITE_ARGB)
            c.localLine(b, 17f, 4.5f, zt, 17.5f, 9.2f, zt, 1.4f, 0.45f, WHITE_ARGB)
            if (roar) c.localLine(b, 22f, 15.5f, zt * 0.85f, 23f, 9.8f, zt * 0.85f, 1.6f, 0.55f, WHITE_ARGB)
        }

        // 竖瞳龙目 + 上扬火焰剑眉
        for (sd in intArrayOf(-1, 1)) {
            val ze = sd * 11.2f
            c.localSph(b, 6.2f, -7.8f, ze, 5.2f, OUTLINE_ARGB, flat = true)
            c.localSph(b, 7.0f, -7.8f, ze + sd * 1.4f, 3.8f, eye, flat = true)
            c.localSph(b, 8.4f, -7.8f, ze + sd * 2.6f, 1.9f, PUPIL_DARK_ARGB, flat = true)
            c.localSph(b, 5.4f, -9.2f, ze + sd * 3.0f, 1.25f, WHITE_ARGB, flat = true)
            c.localLine(b, 13f, -11.0f, ze + sd * 0.4f, 1f, -15.4f, ze + sd * 1.6f, 3.7f, 3.0f, fin)
            c.localLine(b, 1f, -15.4f, ze + sd * 1.6f, -15f, -20.5f + sin(t * 5.2f + sd) * 1.8f, ze + sd * 3.8f, 3.0f, 1.1f, fin)
        }

        // 顺切线拖曳的双 S 型丝滑长龙须（随速度滞后波浪）
        for (sd in intArrayOf(-1, 1)) {
            var x0 = 32f; var y0 = 0.5f; var z0 = sd * 8.0f
            for (k in 1..8) {
                val u = k / 8f
                val x1 = 32f - u * 48f + sin(u * PI.toFloat() * 1.1f) * 10f
                val y1 = 0.5f + u * 16f + sin(t * 5.0f - u * 4.6f + sd) * (2.5f + u * 7f)
                val z1 = sd * (8.0f + u * 18f) + cos(t * 3.8f - u * 3.4f) * 3.5f
                c.localLine(b, x0, y0, z0, x1, y1, z1, 2.1f - u * 0.8f, 1.8f - u * 0.8f, horn)
                x0 = x1; y0 = y1; z0 = z1
            }
        }

    }

    private fun drawSerpentDragon(
        c: Canvas, ch: PixelCharacter, pose: StackPose,
        defaultMode: String, segs: Int, thick: Float, speed: Float,
    ) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val hi = pal[2]
        val belly = pal[9]
        val fin = pal[7]
        val horn = pal[5]
        val eye = ch.eyeArgb
        // 使用严格单调连续的 animSec，绝不因一次性动作起止重置跳回轨迹起点！
        val t = pose.animSec
        // 每条神龙始终稳健沿着自身标志性 C∞ 连续轨迹游弋，杜绝情绪切换时整条龙瞬移换轨！
        val mode = defaultMode
        val roar = pose.surprisedMouth || pose.fxMark == "fire"

        // 严格 Follow-the-Leader：头部领航于 headU，每节身体严格采样龙头刚经过的轨迹点！
        val headU = t * speed * 1.15f + 0.6f
        val ds = when (mode) {
            "pearlRing" -> 0.165f
            "spiral" -> 0.155f
            "lightningS" -> 0.140f
            else -> 0.135f
        }

        val pts = Array(segs) { i ->
            val p = sampleDragonPath(mode, headU - i * ds)
            val s = i.toFloat() / (segs - 1)
            // 轻微跟随交互滞后惯性，不破坏轨迹连续性
            p.x += pose.earLag * (s * s * 14f - (1f - s) * 5f)
            p
        }

        // 连续平行输运计算每节平滑切线与背/腹正交标架（Bishop Frame），彻底杜绝 90°~180° 瞬间翻转！
        val tangents = Array(segs) { i ->
            when (i) {
                0 -> (pts[0] - pts[1]).normalized()
                segs - 1 -> (pts[segs - 2] - pts[segs - 1]).normalized()
                else -> (pts[i - 1] - pts[i + 1]).normalized()
            }
        }
        val frames = Array(segs) { Basis3(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 1f) }
        var curDown = Vec3(0f, 1f, 0f)
        for (i in segs - 1 downTo 0) {
            val fb = Basis3.transport(pts[i], tangents[i], curDown, 1f)
            frames[i] = fb
            curDown = Vec3(fb.dx, fb.dy, fb.dz)
        }

        // 戏珠龙珠（太极/盘龙时位于路径中心发光）
        if (mode == "pearlRing" || mode == "spiral") {
            val pearlY = sin(t * 2.2f) * 6f - (if (mode == "spiral") 28f else 0f)
            val pearlCol = if (ch.id == "frost_dragon") SKY_ARGB else if (ch.id == "ember_dragon") GOLD_ARGB else YELLOW_ARGB
            c.glowSph(0f, pearlY, 10f, 19f, pearlCol, 0.36f)
            c.sph(0f, pearlY, 10f, 8.2f, pearlCol, rimStrength = 0.55f)
            c.sph(-2.6f, pearlY - 2.6f, 16f, 2.8f, WHITE_ARGB, flat = true)
        }

        // 1. 雷龙背周微弱电弧
        if (ch.id == "storm_dragon") {
            for (k in 2 until segs - 4 step 5) {
                val p0 = pts[k]; val p1 = pts[k + 2]
                val jitter = sin(t * 18f + k * 2.7f) * 10f
                c.line(p0.x, p0.y - 10f, p0.z, (p0.x + p1.x) * 0.5f + jitter, (p0.y + p1.y) * 0.5f - 18f, (p0.z + p1.z) * 0.5f, 1.4f, 0.9f, SKY_ARGB, WHITE_ARGB, flat = true)
            }
        }

        // 2. 从尾向头平滑渲染龙身、腹鳞、背焰脊、顺流贴体四爪
        for (i in segs - 1 downTo 1) {
            val s = i.toFloat() / (segs - 1)
            val p = pts[i]
            val pPrev = pts[i - 1]
            val r = (12.4f * (1f - s * 0.72f) + 3.0f) * thick
            val rPrev = (12.4f * (1f - ((i - 1f) / (segs - 1)) * 0.72f) + 3.0f) * thick
            val b = frames[i]

            // 光泽鳞片渐变过渡（主色与高光交替微调）
            val scaleTint = if (i % 2 == 0) body else mix(body, hi, 0.28f)
            c.sph(p.x, p.y, p.z, r, scaleTint)
            c.line(p.x, p.y, p.z, pPrev.x, pPrev.y, pPrev.z, r * 0.96f, rPrev * 0.96f, scaleTint)

            // 腹甲鳞片：始终沿着局部 +down 方向贴合腹侧
            if (i < segs - 3) {
                val bx = b.wx(0f, r * 0.44f, 0f)
                val by = b.wy(0f, r * 0.44f, 0f)
                val bz = b.wz(0f, r * 0.44f, 0f)
                c.sph(bx, by, bz, r * 0.68f, belly, rimStrength = 0.14f)
            }

            // 背焰脊鳍：始终沿局部 -down（背部）向后掠起
            if (i % 2 == 1 && i < segs - 2) {
                val fx0 = b.wx(0f, -r * 0.68f, 0f)
                val fy0 = b.wy(0f, -r * 0.68f, 0f)
                val fz0 = b.wz(0f, -r * 0.68f, 0f)
                val fx1 = b.wx(-r * 0.9f, -r * 1.65f, 0f)
                val fy1 = b.wy(-r * 0.9f, -r * 1.65f, 0f)
                val fz1 = b.wz(-r * 0.9f, -r * 1.65f, 0f)
                c.line(fx0, fy0, fz0, fx1, fy1, fz1, r * 0.42f, r * 0.12f, fin, mix(fin, YELLOW_ARGB, 0.35f))
            }

            // 四爪：在龙身第 5、14 节沿腹外侧顺气流自然向后收拢（划空微摆）
            if (i == 5 || i == 14) {
                val paddle = sin(t * speed * 3.8f + i * 0.9f) * 4.5f
                val reach = if (roar && i == 5) 10f else 0f
                for (sd in intArrayOf(-1, 1)) {
                    val shx = b.wx(0f, r * 0.38f, sd * r * 0.65f)
                    val shy = b.wy(0f, r * 0.38f, sd * r * 0.65f)
                    val shz = b.wz(0f, r * 0.38f, sd * r * 0.65f)
                    val elx = b.wx(-7f + reach * 0.4f, r * 0.85f + 4f, sd * (r * 0.95f + 5f))
                    val ely = b.wy(-7f + reach * 0.4f, r * 0.85f + 4f, sd * (r * 0.95f + 5f))
                    val elz = b.wz(-7f + reach * 0.4f, r * 0.85f + 4f, sd * (r * 0.95f + 5f))
                    val pax = b.wx(-14f + reach + paddle, r * 0.95f + 7f, sd * (r * 1.0f + 7f))
                    val pay = b.wy(-14f + reach + paddle, r * 0.95f + 7f, sd * (r * 1.0f + 7f))
                    val paz = b.wz(-14f + reach + paddle, r * 0.95f + 7f, sd * (r * 1.0f + 7f))
                    c.line(shx, shy, shz, elx, ely, elz, r * 0.36f, r * 0.27f, body)
                    c.line(elx, ely, elz, pax, pay, paz, r * 0.27f, r * 0.21f, hi)
                    // 4 指锐利弯曲龙爪（沿前/外方向张开）
                    for (cl in -1..2) {
                        val spread = (cl - 0.5f) * 3.2f
                        c.line(
                            pax, pay, paz,
                            b.wx(-14f + reach + paddle + 4.5f, r * 0.95f + 11.5f, sd * (r * 1.0f + 7f) + spread),
                            b.wy(-14f + reach + paddle + 4.5f, r * 0.95f + 11.5f, sd * (r * 1.0f + 7f) + spread),
                            b.wz(-14f + reach + paddle + 4.5f, r * 0.95f + 11.5f, sd * (r * 1.0f + 7f) + spread),
                            1.8f, 0.65f, horn,
                        )
                    }
                }
            }
        }

        // 3. 火焰凤尾状龙尾簇（复用末节连续平行输运标架向后舒展，零翻折）
        val tl = segs - 1
        val tb = frames[tl]
        val tailB = Basis3(tb.ox, tb.oy, tb.oz, -tb.fx, -tb.fy, -tb.fz, tb.dx, tb.dy, tb.dz, -tb.rx, -tb.ry, -tb.rz, 1f)
        for (k in -2..2) {
            val sway = sin(t * speed * 5.2f + k * 0.8f) * 5.5f
            val tx = tailB.wx(24f - abs(k) * 4f, sway * 0.5f, k * 6.5f)
            val ty = tailB.wy(24f - abs(k) * 4f, sway * 0.5f, k * 6.5f)
            val tz = tailB.wz(24f - abs(k) * 4f, sway * 0.5f, k * 6.5f)
            c.featherBlade(
                pts[tl].x, pts[tl].y, pts[tl].z, tx, ty, tz,
                width = 4.6f - abs(k) * 0.6f,
                baseCol = if (k == 0) eye else fin,
                tipCol = mix(fin, WHITE_ARGB, 0.4f),
                alpha = 0.92f,
            )
        }

        // 4. 龙头严格沿首节连续平行输运 3D 标架朝向，绝无任何角度突变翻转！
        val hb = frames[0]
        val headB = Basis3(hb.ox, hb.oy, hb.oz, hb.fx, hb.fy, hb.fz, hb.dx, hb.dy, hb.dz, hb.rx, hb.ry, hb.rz, 0.90f * thick)
        drawDragonHeadLocal(c, ch, headB, t, roar)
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
    fun drawKoi(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val pearl = ch.paletteArgb[1]
        val hi = ch.paletteArgb[2]
        val sumi = OUTLINE_ARGB
        val redSpot = ch.paletteArgb[7]
        val finCol = ch.paletteArgb[5]
        val t = pose.animSec
        val freq = 3.8f

        val segs = 24
        val xs = FloatArray(segs); val ys = FloatArray(segs); val zs = FloatArray(segs)
        // 温和 S 型池中巡游弧度
        val driftY = sin(t * 1.45f) * 10f
        for (i in 0 until segs) {
            val s = i.toFloat() / (segs - 1)
            // 亚鲹科典型振幅曲线：前半稳健，尾柄二次方加速甩动
            val amp = 2.0f + (s * s) * (24f + pose.excitement * 6f - pose.focus * 5f)
            val wave = sin(t * freq - s * 3.7f) * amp
            xs[i] = -58f + s * 108f + pose.earLag * s * 12f
            ys[i] = driftY + sin(t * 1.45f - s * 1.4f) * 9f + wave * 0.22f
            zs[i] = wave
        }

        // 1. 柔和流畅的半透明背鳍（带弧形鳍骨）
        val dorsalPts = 11
        for (i in 0 until dorsalPts - 1) {
            val idx = 5 + i
            val h0 = sin((i / (dorsalPts - 1f)) * PI.toFloat()) * 17f + 5f
            val h1 = sin(((i + 1) / (dorsalPts - 1f)) * PI.toFloat()) * 17f + 5f
            val bx0 = xs[idx]; val by0 = ys[idx] - 11f; val bz0 = zs[idx] - 1f
            val bx1 = xs[idx + 1]; val by1 = ys[idx + 1] - 11f; val bz1 = zs[idx + 1] - 1f
            c.quad(
                bx0, by0, bz0, finCol,
                bx1, by1, bz1, finCol,
                bx1 + 4f, by1 - h1, bz1, mix(finCol, WHITE_ARGB, 0.6f),
                bx0 + 4f, by0 - h0, bz0, WHITE_ARGB,
                alpha = 0.78f, outlineTag = false,
            )
            c.line(bx0, by0, bz0, bx0 + 4f, by0 - h0 * 0.92f, bz0, 1.0f, 0.5f, mix(finCol, redSpot, 0.25f), flat = true)
        }

        // 2. 宽大蝴蝶扇形半透明尾鳍（相对尾柄滞后 ~70° 实现划水推进感）
        val tl = segs - 1
        val tailLag = sin(t * freq - 3.7f - 1.25f) * 28f
        val pedX = xs[tl]; val pedY = ys[tl]; val pedZ = zs[tl]
        for (sd in intArrayOf(-1, 1)) {
            for (r in 0..4) {
                val u = r / 4f
                val spreadY = sd * (8f + u * 36f)
                val sweepX = 50f - u * 9f
                val tipX = pedX + sweepX
                val tipY = pedY + spreadY + tailLag * 0.28f
                val tipZ = pedZ + tailLag * (0.55f + u * 0.35f)
                val edgeCol = if (r == 0 || r == 4) redSpot else WHITE_ARGB
                c.featherBlade(
                    pedX, pedY, pedZ, tipX, tipY, tipZ,
                    width = 9.0f,
                    baseCol = mix(finCol, redSpot, 0.38f),
                    tipCol = edgeCol,
                    alpha = 0.80f,
                    outlineTag = false,
                )
                c.line(pedX, pedY, pedZ, tipX - 3f, tipY, tipZ, 1.0f, 0.5f, WHITE_ARGB, flat = true)
            }
        }

        // 3. 饱满流线型锦鲤体躯（宽肩收腰细尾柄，高椭圆截面）
        for (i in segs - 1 downTo 0) {
            val s = i.toFloat() / (segs - 1)
            val profile = sin(s.toDouble().pow(0.55).toFloat() * PI.toFloat() * 0.90f + 0.16f)
            val ry = 24f * profile + 3.8f
            val rx = 20f * profile + 3.4f
            // 经典红白墨三色大正斑纹
            val col = when {
                i in 3..6 -> redSpot
                i in 10..13 -> redSpot
                i == 16 || i == 17 -> sumi
                i in 18..20 -> redSpot
                else -> if (i % 3 == 0) hi else pearl
            }
            c.ellip(xs[i], ys[i], zs[i], rx, ry, rx * 0.9f, col, bellyCol = WHITE_ARGB, rimStrength = 0.34f)
        }

        // 4. 侧胸蝴蝶飘逸双鳍（轻盈交替划水保持平衡）
        for (sd in intArrayOf(-1, 1)) {
            val scull = sin(t * freq * 0.85f + sd * 1.4f) * 0.32f
            val bx = xs[6]; val by = ys[6] + 10f; val bz = zs[6] + sd * 16f
            val tx = bx + 26f; val ty = by + 26f + scull * 16f; val tz = bz + sd * 34f
            val tx2 = bx + 38f; val ty2 = by + 12f + scull * 12f; val tz2 = bz + sd * 28f
            c.quad(
                bx, by - 4f, bz, pearl,
                bx + 8f, by + 6f, bz, finCol,
                tx2, ty2, tz2, WHITE_ARGB,
                tx, ty, tz, mix(finCol, WHITE_ARGB, 0.55f),
                alpha = 0.78f, outlineTag = false,
            )
            // 鳍条高光线
            c.line(bx, by, bz, tx, ty, tz, 1.8f, 0.8f, WHITE_ARGB, flat = true)
            c.line(bx + 2f, by + 2f, bz, tx2, ty2, tz2, 1.4f, 0.6f, WHITE_ARGB, flat = true)
        }

        // 5. 优雅锦鲤圆吻、双侧晶亮大眼与柔美胡须
        val hx = xs[0]; val hy = ys[0]; val hz = zs[0]
        c.anchors.face(c, hx + 5f, hy - 5f, hz + 18.2f, 0f, hx - 10f, hy + 3f, hz)
        c.ellip(hx - 4f, hy + 2f, hz, 12f, 11f, 12f, pearl, bellyCol = WHITE_ARGB)
        c.sph(hx - 10f, hy + 3f, hz, 3.6f, mix(redSpot, pearl, 0.3f))
        for (sd in intArrayOf(-1, 1)) {
            c.sph(hx + 6f, hy - 5f, hz + sd * 14.5f, 5.2f, WHITE_ARGB, rimStrength = 0.4f)
            c.sph(hx + 5f, hy - 5f, hz + sd * 18.2f, 2.8f, PUPIL_DARK_ARGB, flat = true)
            c.sph(hx + 4f, hy - 6.5f, hz + sd * 19.6f, 1.2f, WHITE_ARGB, flat = true)
            // 柔和后飘口须
            val bw = sin(t * freq - 0.8f + sd) * 5f
            c.line(hx - 6f, hy + 7f, hz + sd * 8f, hx + 8f, hy + 18f + bw, hz + sd * 20f, 1.5f, 0.55f, GOLD_ARGB)
        }
        // 水面微光泡泡
        for (bIdx in 0..2) {
            val bp = ((t * 0.7f + bIdx * 0.33f) % 1f)
            c.glowSph(-44f - bp * 12f, driftY - 12f - bp * 38f, 12f + bIdx * 4f, 4.5f - bp * 1.5f, WHITE_ARGB, (1f - bp) * 0.55f)
        }
    }

    // -------------------------------------------------------------------------
    // 3. 赤凤（完全重塑：优雅 S 颈 + 三层羽翼非对称扇翅 + 孔雀焰尾丝带）
    // -------------------------------------------------------------------------
    fun drawPhoenix(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val body = ch.paletteArgb[1]
        val hi = ch.paletteArgb[2]
        val crest = ch.paletteArgb[5]
        val wingMid = ch.paletteArgb[7]
        val gold = ch.paletteArgb[9]
        val crimson = shade(body, 0.76f)
        val emerald = MINT_ARGB
        val t = pose.animSec

        // 非对称鸟类翼拍周期：0..0.42 快速强力下扑，0.42..1.00 较慢收腕上提
        val freq = 1.25f
        val cyc = (t * freq) % 1f
        val flapNorm: Float // +1 最下，-1 最上
        val wristFold: Float // 0 充分展翅，1 收腕减阻
        if (cyc < 0.42f) {
            val u = cyc / 0.42f
            flapNorm = -cos(u * PI.toFloat())
            wristFold = sin(u * PI.toFloat()) * 0.08f
        } else {
            val u = (cyc - 0.42f) / 0.58f
            flapNorm = cos(u * PI.toFloat())
            wristFold = sin(u * PI.toFloat()) * 0.48f
        }
        // 升力滞后：下扑末段至上提初段升起最高
        val lift = -sin((cyc - 0.12f) * PI.toFloat() * 2f) * 11f
        val bodyY = lift - 6f
        val pitch = -0.06f + sin(cyc * PI.toFloat() * 2f) * 0.09f

        // 1. 五束丝滑渐变孔雀焰尾飘带（延迟 S 行波 + 精雕泪滴凤眼斑）
        val tailBaseX = -4f; val tailBaseY = bodyY + 18f; val tailBaseZ = -10f
        for (l in -2..2) {
            val absL = abs(l)
            val len = 66f - absL * 10f
            val spread = l * 21f
            val phase = l * 0.55f
            val pCnt = 10
            val rxs = FloatArray(pCnt); val rys = FloatArray(pCnt); val rzs = FloatArray(pCnt)
            for (k in 0 until pCnt) {
                val u = k / (pCnt - 1f)
                val wave = sin(t * 4.2f - u * 4.4f + phase) * (4f + u * 13f)
                rxs[k] = tailBaseX + spread * u + wave + pose.earLag * u * 14f
                rys[k] = tailBaseY + u * len + cos(t * 3.0f - u * 3f + phase) * 3f
                rzs[k] = tailBaseZ - u * 12f
            }
            c.ribbon(
                rxs, rys, rzs, pCnt,
                w0 = 3.2f, w1 = 1.6f,
                col0 = crimson, col1 = gold,
                alpha = 0.94f, outlineTag = false,
                widthCurve = { u -> 1f - 0.35f * u },
            )
            // 精雕多层孔雀泪滴焰眼
            val ex = rxs[pCnt - 1]; val ey = rys[pCnt - 1]; val ez = rzs[pCnt - 1]
            c.tiltedEllip(ex, ey + 2f, ez, 8.2f, 11.4f, 3.0f, l * -0.18f, crimson)
            c.tiltedEllip(ex, ey + 1.5f, ez + 1.5f, 5.8f, 8.2f, 2.5f, l * -0.18f, gold)
            c.tiltedEllip(ex, ey + 1.5f, ez + 2.8f, 3.1f, 4.9f, 1.8f, l * -0.18f, emerald, flat = true)
            c.glowSph(ex, ey + 2f, ez + 1f, 10.5f, gold, 0.24f)
        }

        // 2. 双翼自然融入肩背披风（宽肩过渡 → 上扬弧展新月翼，绝非平直插上的飞机板！）
        for (sd in intArrayOf(-1, 1)) {
            val spanScale = 1f - wristFold * 0.26f
            // 翼根深嵌背部肩胛处，用饱满肩羽过渡包裹消除拼缝
            val shx = sd * 6f; val shy = bodyY - 4f; val shz = -6f
            val elx = sd * 28f * spanScale; val ely = bodyY - 22f + flapNorm * 14f; val elz = -10f
            val wrx = sd * 56f * spanScale; val wry = bodyY - 38f + flapNorm * 28f; val wrz = -8f + wristFold * 12f
            val tpx = sd * 84f * spanScale; val tpy = bodyY - 46f + flapNorm * 40f; val tpz = -14f + wristFold * 18f

            // 肩胛融羽覆片（把胸背与翼根自然连接为一体！）
            c.tiltedEllip(sd * 13f, bodyY - 6f, -3f, 13f, 14f, 9f, sd * -0.45f, body)
            c.tiltedEllip(sd * 18f, bodyY - 12f, -4f, 12f, 9.5f, 7.5f, sd * -0.55f, gold)

            // 上扬新月弧翼前缘筋骨
            c.line(shx, shy, shz, elx, ely, elz, 8.2f, 5.8f, body, gold)
            c.line(elx, ely, elz, wrx, wry, wrz, 5.8f, 4.0f, gold, hi)
            c.line(wrx, wry, wrz, tpx, tpy, tpz, 3.6f, 1.4f, crest)

            // 饱满新月内翼覆羽面
            c.quad(
                shx, shy - 2f, shz, body,
                elx, ely - 2f, elz, gold,
                elx - sd * 2f, ely + 24f, elz - 4f, wingMid,
                shx, shy + 26f, shz - 4f, crimson,
            )
            c.quad(
                elx, ely - 2f, elz, gold,
                wrx, wry - 2f, wrz, hi,
                wrx - sd * 4f, wry + 20f, wrz - 4f, wingMid,
                elx - sd * 2f, ely + 24f, elz - 4f, crimson,
            )

            // 柔顺后掠次级飞羽（自然贴合新月弧收拢，不呈梳子齿状）
            for (f in 0 until 6) {
                val u = f / 5f
                val bx = shx + (wrx - shx) * (0.18f + u * 0.82f)
                val by = shy + (wry - shy) * (0.18f + u * 0.82f)
                val bz = shz + (wrz - shz) * (0.18f + u * 0.82f)
                val flen = 28f + sin(u * PI.toFloat()) * 10f
                c.featherBlade(
                    bx, by, bz - 1f,
                    bx - sd * (10f - u * 12f), by + flen, bz - 6f,
                    width = 10.2f,
                    baseCol = if (f % 2 == 0) wingMid else body,
                    tipCol = mix(gold, crimson, 0.25f),
                )
            }

            // 外侧长尖后掠初级飞羽（如火焰翎羽自然顺势后展）
            for (f in 0 until 5) {
                val u = f / 4f
                val bx = wrx + (tpx - wrx) * u * 0.78f
                val by = wry + (tpy - wry) * u * 0.78f
                val bz = wrz + (tpz - wrz) * u * 0.78f
                val flareX = bx + sd * (12f + u * 20f)
                val flareY = by + (22f - u * 22f) + flapNorm * 5f
                c.featherBlade(
                    bx, by, bz - 2f,
                    flareX, flareY, bz - 7f,
                    width = 7.6f - u * 1.4f,
                    baseCol = body,
                    tipCol = if (f >= 2) gold else crest,
                )
            }
        }

        // 3. 饱满流线型凤躯 + 腹部绒羽 + 收拢金爪
        c.tiltedEllip(0f, bodyY + 8f, 4f, 15.5f, 22f, 15f, pitch, body)
        c.tiltedEllip(0f, bodyY + 9f, 10f, 10.5f, 16f, 8.5f, pitch, gold, rimStrength = 0.36f)
        for (sd in intArrayOf(-1, 1)) {
            c.line(sd * 6f, bodyY + 24f, 6f, sd * 8f, bodyY + 34f, 12f, 3.0f, 2.0f, GOLD_ARGB)
            c.line(sd * 8f, bodyY + 34f, 12f, sd * 10f, bodyY + 38f, 15f, 2.0f, 1.0f, GOLD_ARGB)
        }

        // 4. 优雅天鹅 S 曲线凤颈（高昂从容）
        c.line(0f, bodyY - 8f, 8f, 3f, bodyY - 26f, 14f, 9.8f, 7.2f, body, hi)
        c.line(3f, bodyY - 26f, 14f, 5f, bodyY - 42f, 20f, 7.2f, 6.2f, hi, gold)
        // 颈部金羽领饰
        for (sd in intArrayOf(-1, 1)) {
            c.featherBlade(0f, bodyY - 12f, 12f, sd * 12f, bodyY + 2f, 16f, 4.5f, gold, body)
        }

        // 5. 高贵猛禽凤首 + 优雅弯钩金喙 + 飘逸后掠凤冠
        val hx = 6f; val hy = bodyY - 46f; val hz = 22f
        c.anchors.face(c, hx + 7.2f, hy - 2.5f, hz + 12.8f, 0f, hx + 26f, hy + 5f, hz + 6f)
        c.ellip(hx, hy, hz, 12.8f, 11.2f, 11.8f, body)
        // 后掠流动的三层火焰羽冠（优雅弧线，绝非硬棍！）
        for (k in 0..2) {
            val wave = sin(t * 4.8f + k * 0.9f) * 3.5f
            c.featherBlade(
                hx - 2f, hy - 8f, hz - 2f,
                hx - 22f - k * 10f, hy - 28f + k * 8f + wave, hz - 12f,
                width = 4.6f - k * 0.6f,
                baseCol = gold,
                tipCol = if (k == 0) WHITE_ARGB else crest,
            )
        }
        // 金色弯钩凤喙
        c.line(hx + 10f, hy - 1f, hz + 3f, hx + 24f, hy + 2f, hz + 6f, 5.2f, 2.4f, GOLD_ARGB)
        c.line(hx + 24f, hy + 2f, hz + 6f, hx + 28f, hy + 8f, hz + 6f, 2.4f, 0.8f, GOLD_ARGB)
        // 凌厉凤目与金色眼纹
        c.tiltedEllip(hx + 6f, hy - 2.5f, hz + 10.5f, 4.2f, 2.6f, 1.8f, -0.25f, OUTLINE_ARGB, flat = true)
        c.sph(hx + 6.5f, hy - 2.5f, hz + 11.6f, 2.2f, GOLD_ARGB, flat = true)
        c.sph(hx + 7.2f, hy - 2.5f, hz + 12.8f, 1.1f, PUPIL_DARK_ARGB, flat = true)
        c.line(hx + 2f, hy - 4.5f, hz + 11f, hx - 8f, hy - 9f, hz + 8f, 1.6f, 0.6f, gold)

        // 轻柔火星微粒环绕凤身
        for (i in 0..3) {
            val a = t * 2.4f + i * 1.57f
            c.glowSph(cos(a) * 58f, bodyY + sin(a * 1.3f) * 28f, sin(a) * 22f, 6.2f, if (i % 2 == 0) gold else crest, 0.42f)
        }
    }

    // -------------------------------------------------------------------------
    // 4. 灵鹿（完全重塑：优雅 S 颈 + 三关节对角小跑/跃步 + 水晶枝角灵珠）
    // -------------------------------------------------------------------------
    fun drawSpiritDeer(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val body = ch.paletteArgb[1]
        val hi = ch.paletteArgb[2]
        val shd = ch.paletteArgb[4]
        val horn = ch.paletteArgb[5]
        val hoof = ch.paletteArgb[8]
        val belly = ch.paletteArgb[9]
        val glow = SKY_ARGB
        val t = pose.animSec

        // 灵动大步幅驰骋对角小跑 / 腾跃（即便缩到 42dp 四足摆动依然清晰可见！）
        val gaitFreq = 4.8f
        val ph = t * gaitFreq
        val bounce = -abs(sin(ph)) * pose.resting(16f + pose.excitement * 4f - pose.focus * 4f, 2f)
        val bodyPitch = sin(ph * 2f) * 0.06f

        // 1. 先绘制远侧双腿（FL/BL Z < 0）
        drawDeerLeg(c, -22f, bounce + 16f, -9f, ph + PI.toFloat(), isFront = false, body, shd, hoof)
        drawDeerLeg(c, 22f, bounce + 10f, -9f, ph, isFront = true, body, shd, hoof)

        // 2. 灵动小云尾 + 飘逸丝带
        val tw = sin(ph * 1.5f) * 4f
        c.featherBlade(-34f, bounce + 6f, 0f, -50f, bounce - 6f + tw, -4f, 8.2f, WHITE_ARGB, glow, alpha = 0.90f)

        // 3. 优雅鹿身解剖轮廓：挺括胸腔 → 纤细收腰 → 圆润臀部（绝非直筒方块！）
        c.ellip(20f, bounce + 8f, 0f, 19f, 17f, 15f, body, bellyCol = belly)
        c.ellip(0f, bounce + 10f, 0f, 20f, 13.5f, 13f, body, bellyCol = belly)
        c.ellip(-20f, bounce + 10f, 0f, 18.5f, 15.5f, 14f, body, bellyCol = shd)
        // 背部莹白灵斑
        c.sph(-14f, bounce + 1f, 12.5f, 3.4f, WHITE_ARGB, flat = true)
        c.sph(-2f, bounce + 2f, 13.0f, 2.8f, WHITE_ARGB, flat = true)
        c.sph(10f, bounce + 0f, 13.5f, 3.0f, WHITE_ARGB, flat = true)
        c.sph(-24f, bounce + 6f, 12.5f, 2.4f, glow, flat = true)

        // 4. 优雅前倾 S 曲线鹿颈 + 胸前雪绒襟毛
        val neckNod = sin(ph * 2f - 0.5f) * 4f
        val hx = 40f; val hy = bounce - 30f + neckNod; val hz = 6f
        c.anchors.face(c, hx + 8f, hy - 2f, hz + 11.8f, 0f, hx + 25f, hy + 6.8f, hz + 4.5f)
        c.line(24f, bounce + 4f, 2f, 33f, bounce - 14f + neckNod * 0.5f, 4f, 12.0f, 8.8f, body, hi)
        c.line(33f, bounce - 14f + neckNod * 0.5f, 4f, hx, hy + 4f, hz, 8.8f, 7.2f, hi, body)
        c.featherBlade(28f, bounce + 6f, 11f, 36f, bounce + 22f, 14f, 5.5f, WHITE_ARGB, glow, alpha = 0.85f)

        // 5. 近侧双腿（FR/BR Z > 0）
        drawDeerLeg(c, -22f, bounce + 16f, 9f, ph, isFront = false, body, shd, hoof)
        drawDeerLeg(c, 22f, bounce + 10f, 9f, ph + PI.toFloat(), isFront = true, body, shd, hoof)

        // 6. 精致修长鹿首、黑绒鼻端、温润星眸、叶形双耳
        c.ellip(hx + 2f, hy, hz, 12.5f, 10.5f, 10f, body)
        c.line(hx + 8f, hy + 1f, hz + 2f, hx + 24f, hy + 7f, hz + 4f, 7.6f, 3.8f, body, CREAM_ARGB)
        c.sph(hx + 25f, hy + 6.8f, hz + 4.5f, 3.0f, hoof)
        // 叶形警觉双耳（轻微独立滞后）
        for (sd in intArrayOf(-1, 1)) {
            val earSway = pose.earLag * 5f
            c.featherBlade(
                hx - 4f, hy - 8f, hz + sd * 6f,
                hx - 20f + earSway, hy - 22f, hz + sd * 12f,
                width = 4.6f,
                baseCol = body,
                tipCol = shd,
            )
        }
        // 温润灵动大眼
        c.sph(hx + 7f, hy - 2.2f, hz + 9.4f, 4.2f, OUTLINE_ARGB, flat = true)
        c.sph(hx + 7.6f, hy - 2.2f, hz + 10.8f, 2.8f, glow, flat = true)
        c.sph(hx + 8.0f, hy - 2.0f, hz + 11.8f, 1.8f, PUPIL_DARK_ARGB, flat = true)
        c.sph(hx + 6.8f, hy - 3.6f, hz + 12.4f, 1.1f, WHITE_ARGB, flat = true)

        // 7. 优雅分支琉璃金鹿角 + 悬浮灵珠光环
        for (sd in intArrayOf(-1, 1)) {
            val a0x = hx - 2f; val a0y = hy - 9f; val a0z = hz + sd * 6f
            val a1x = a0x - 8f; val a1y = a0y - 22f; val a1z = a0z + sd * 10f
            val a2x = a1x - 10f; val a2y = a1y - 20f; val a2z = a1z + sd * 8f
            val a3x = a2x + 6f; val a3y = a2y - 12f; val a3z = a2z + sd * 2f
            c.line(a0x, a0y, a0z, a1x, a1y, a1z, 3.0f, 2.2f, horn, GOLD_ARGB)
            c.line(a1x, a1y, a1z, a2x, a2y, a2z, 2.2f, 1.5f, horn, WHITE_ARGB)
            c.line(a2x, a2y, a2z, a3x, a3y, a3z, 1.5f, 0.8f, WHITE_ARGB)
            // 分叉小枝
            c.line(a1x, a1y, a1z, a1x + 12f, a1y - 12f, a1z + sd * 4f, 1.9f, 0.8f, GOLD_ARGB)
            c.line(a2x, a2y, a2z, a2x - 10f, a2y - 8f, a2z + sd * 5f, 1.5f, 0.7f, WHITE_ARGB)
        }
        // 角间悬浮灵珠
        val py = hy - 44f + sin(t * 2.8f) * 4f
        c.glowSph(hx - 6f, py, hz + 6f, 12f, glow, 0.45f)
        c.sph(hx - 6f, py, hz + 6f, 4.6f, WHITE_ARGB, flat = true)
    }

    /** 三关节真实四足鹿腿运动学：区分支撑期（后推）与摆动期（抬膝/收飞节前伸）。 */
    private fun drawDeerLeg(
        c: Canvas, hipX: Float, hipY: Float, hipZ: Float,
        phase: Float, isFront: Boolean,
        body: Int, shd: Int, hoof: Int,
    ) {
        val swing = sin(phase) // [-1, 1] 大幅度前后跨步
        val lift = max(0f, cos(phase)) // 摆动高抬腿弧度
        val kneeBend = (if (isFront) -1f else 1f) * (8f + lift * 16f)
        val kneeX = hipX + swing * 18f + kneeBend
        val kneeY = hipY + 20f - lift * 12f
        val footX = hipX + swing * 30f
        val footY = hipY + 46f - lift * 22f
        c.line(hipX, hipY, hipZ, kneeX, kneeY, hipZ, if (isFront) 6.2f else 7.6f, 3.8f, body, shd)
        c.line(kneeX, kneeY, hipZ, footX, footY, hipZ, 3.8f, 2.6f, shd, mix(shd, hoof, 0.45f))
        // 亮青灵环 + 深色清晰蹄甲（让每一步摆动在小尺寸下无比清晰！）
        c.sph(footX, footY - 2f, hipZ, 2.8f, SKY_ARGB, flat = true)
        c.ellip(footX + 1.5f, footY + 1.8f, hipZ, 4.4f, 3.6f, 3.4f, OUTLINE_ARGB)
    }

    // -------------------------------------------------------------------------
    // 5. 九尾灵狐（完全重塑：优雅狐姿 + 真实三层错相 9 条丰盈火尖狐尾 + 绕体狐火）
    // -------------------------------------------------------------------------
    fun drawNineTailFox(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val body = ch.paletteArgb[1]
        val hi = ch.paletteArgb[2]
        val crimson = ch.paletteArgb[7]
        val peach = ch.paletteArgb[9]
        val glow = ch.eyeArgb
        val t = pose.animSec
        val breath = sin(t * 2.4f) * 2.2f
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"

        // 1. 真正 9 条从下臀柔顺生长、横向流泻并前绕包身的灵狐大尾（彻底告别竖直插在背上的"胡萝卜墙"！）
        // 尾根隐藏在丰盈下臀绒毛中 (y=40, z=-10)，水平/斜向舒展 S 波，最外两条轻盈环绕身侧形成立体感！
        val tailSpecs = arrayOf(
            // (dirX, endX, endY, endZ, archY, width)
            floatArrayOf(-1f, -66f, 44f, 10f, 18f, 10.5f),  // 左前环抱尾
            floatArrayOf(1f, 66f, 44f, 10f, 18f, 10.5f),    // 右前环抱尾
            floatArrayOf(-1f, -76f, 14f, -6f, -12f, 11.2f), // 左中流霞尾
            floatArrayOf(1f, 76f, 14f, -6f, -12f, 11.2f),   // 右中流霞尾
            floatArrayOf(-1f, -62f, -16f, -16f, -20f, 10.6f), // 左上轻扬尾
            floatArrayOf(1f, 62f, -16f, -16f, -20f, 10.6f),   // 右上轻扬尾
            floatArrayOf(-1f, -34f, -36f, -24f, -18f, 9.8f),  // 左后云冠尾
            floatArrayOf(1f, 34f, -36f, -24f, -18f, 9.8f),    // 右后云冠尾
            floatArrayOf(0f, 0f, -44f, -28f, -10f, 9.5f),     // 中央高曳灵尾
        )
        for (k in tailSpecs.indices.reversed()) {
            val sp = tailSpecs[k]
            val sx = sp[0]; var ex = sp[1]; var ey = sp[2]; var ez = sp[3]
            val arch = sp[4]; val wMax = sp[5]
            ex *= pose.resting(1f, 0.62f)
            ey = pose.resting(ey, ey * 0.45f + 30f)
            ez = pose.resting(ez, if (k <= 1) 18f else ez * 0.5f)
            val phase = k * 0.65f
            val sway = sin(t * 2.6f + phase) * pose.resting(7.5f, 2.5f) + pose.earLag * 12f
            val segN = 12
            var px0 = sx * 4f; var py0 = 40f; var pz0 = -6f
            for (i in 1..segN) {
                val p = i / segN.toFloat()
                val sWave = sin(p * PI.toFloat())
                val nx = sx * 4f + (ex + sway * p - sx * 4f) * p
                val ny = 40f + (ey - 40f) * p + arch * sWave + sin(t * 3.0f - p * 2.8f + phase) * (p * 4.5f)
                val nz = -6f + (ez + 6f) * p
                val rPrev = 5.2f + sin(((i - 1f) / segN).pow(0.72f) * PI.toFloat()) * wMax * (1f - (i - 1f) / segN * 0.18f)
                val rCur = 5.2f + sin(p.pow(0.72f) * PI.toFloat()) * wMax * (1f - p * 0.18f)
                val tipPrev = (((i - 1f) / segN) - 0.55f).coerceIn(0f, 1f) / 0.45f
                val tipCur = (p - 0.55f).coerceIn(0f, 1f) / 0.45f
                val c0 = mix(body, mix(peach, crimson, 0.85f), tipPrev)
                val c1 = mix(body, mix(peach, crimson, 0.85f), tipCur)
                c.line(px0, py0, pz0, nx, ny, nz, rPrev * (1f - (i - 1f) / segN * 0.1f), max(2.2f, rCur * (1f - p * 0.50f)), c0, c1)
                px0 = nx; py0 = ny; pz0 = nz
            }
        }

        // 2. 端庄修长的灵狐坐姿体躯 + 蓬松白狐襟领 + 绯红细袜四足
        c.ellip(0f, 34f + breath * 0.4f, 0f, 22f, 22f, 18f, body, bellyCol = CREAM_ARGB)
        c.ellip(0f, 16f + breath * 0.6f, 10f, 16f, 16f, 12f, hi)
        // 胸前毛领（优雅三角绒毛）
        c.featherBlade(0f, 12f + breath, 18f, 0f, 38f + breath, 24f, 13f, WHITE_ARGB, peach)
        // 修长前腿与绯红袜尖
        for (sd in intArrayOf(-1, 1)) {
            c.line(sd * 11f, 28f, 16f, sd * 13f, 56f, 22f, 5.8f, 4.0f, body, crimson)
            c.ellip(sd * 13f, 59f, 23f, 5.2f, 3.6f, 5.2f, crimson)
        }

        // 3. 精致灵狐尖吻首级（融合脸颊绒毛 + 红妆眼线 + 警觉高耳）
        val headTilt = sin(t * 1.7f) * 0.08f + pose.gazeX * 0.05f
        val hy = -10f + breath * 0.8f; val hz = 16f
        c.anchors.face(c, 0f, hy - 1.8f, hz + 16.8f, 8.8f, 0f, hy + 9f, hz + 27f)
        c.ellip(0f, hy, hz, 18.5f, 16.5f, 16f, body)
        // 脸颊两侧顺滑尖绒（融入轮廓线，绝非分离白球！）
        for (sd in intArrayOf(-1, 1)) {
            c.featherBlade(sd * 10f, hy + 4f, hz + 2f, sd * 30f, hy + 12f, hz - 2f, 7.6f, body, WHITE_ARGB)
        }
        // 精致尖狐吻与小黑鼻
        c.line(0f, hy + 3f, hz + 9f, 0f, hy + 9f, hz + 27f, 10.2f, 3.8f, body, CREAM_ARGB)
        c.sph(0f, hy + 8.8f, hz + 28.5f, 3.0f, PUPIL_DARK_ARGB, flat = true)
        // 绯红额纹小火印
        c.tiltedEllip(0f, hy - 8f, hz + 14.5f, 2.5f, 4.8f, 1.2f, 0f, crimson, flat = true)

        // 高挑优雅双狐耳（独立微颤）
        for (sd in intArrayOf(-1, 1)) {
            val twitch = sin(t * 5.2f + sd * 2f) * (if (sd < 0) 3.5f else 1.2f)
            c.featherBlade(sd * 10f, hy - 12f, hz - 2f, sd * 26f + twitch, hy - 44f, hz - 6f, 8.8f, body, crimson)
            c.featherBlade(sd * 11f, hy - 13f, hz + 2f, sd * 22f + twitch, hy - 34f, hz - 1f, 5.2f, CREAM_ARGB, crimson)
            // 妖冶狭长狐眼（安眠时温柔合上成弯弯睡眼）+ 绯红眼线
            if (sleeping) {
                c.line(sd * 5.0f, hy - 1.5f, hz + 15.8f, sd * 11.8f, hy - 0.5f, hz + 15.0f, 1.5f, 1.3f, OUTLINE_ARGB, flat = true)
            } else {
                c.tiltedEllip(sd * 8.2f, hy - 1.8f, hz + 14.5f, 4.6f, 2.6f, 1.6f, sd * -0.25f + headTilt, OUTLINE_ARGB, flat = true)
                c.sph(sd * 8.6f, hy - 1.8f, hz + 15.8f, 2.2f, glow, flat = true)
                c.sph(sd * 8.8f, hy - 1.8f, hz + 16.8f, 1.0f, PUPIL_DARK_ARGB, flat = true)
                c.line(sd * 12f, hy - 3.5f, hz + 14f, sd * 18f, hy - 6.5f, hz + 12f, 1.5f, 0.5f, crimson)
            }
        }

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
    // 6. 星环水母（完全重塑：非对称喷射脉动 + 半透明内发光伞膜 + 12 根丝绸触手）
    // -------------------------------------------------------------------------
    fun drawStarJellyfish(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val dome = ch.paletteArgb[1]
        val hi = ch.paletteArgb[2]
        val tent = ch.paletteArgb[5]
        val core = ch.paletteArgb[7]
        val glow = ch.eyeArgb
        val t = pose.animSec

        // 非对称喷射推进脉动周期：0..0.34 快速收缩上冲，0.34..1.00 缓慢舒张滑翔
        val freq = 0.95f
        val cyc = (t * freq) % 1f
        val squeeze: Float // +1 收缩细高，-1 舒张扁宽
        val thrustY: Float
        if (cyc < 0.34f) {
            val u = cyc / 0.34f
            squeeze = sin(u * PI.toFloat())
            thrustY = -sin(u * PI.toFloat() * 0.5f) * 20f
        } else {
            val u = (cyc - 0.34f) / 0.66f
            squeeze = -sin(u * PI.toFloat()) * 0.72f
            thrustY = -20f + u * 20f
        }
        val bob = thrustY - 12f
        c.anchors.face(c, 0f, bob - 14f, 30f, 10f)
        val bellW = 1f - squeeze * 0.16f
        val bellH = 1f + squeeze * 0.18f
        val spreadFactor = 1f - squeeze * 0.38f // 喷射时触手收拢，滑翔时飘散！

        // 1. 十二根纤细丝绸触手（延迟波动曲线）
        for (k in 0 until 12) {
            val a = (k / 12f) * PI.toFloat() * 2f
            val rad = 30f * bellW
            val len = if (k % 3 == 0) 86f else if (k % 2 == 0) 70f else 56f
            val pts = 9
            val rxs = FloatArray(pts); val rys = FloatArray(pts); val rzs = FloatArray(pts)
            for (s in 0 until pts) {
                val u = s / (pts - 1f)
                val sw = sin(t * 3.8f - u * 4.2f + k * 0.7f) * (5f + u * 14f) * spreadFactor + pose.earLag * u * 20f
                rxs[s] = cos(a) * rad * (1f - u * (0.28f - spreadFactor * 0.2f)) + sw
                rys[s] = bob + 10f + u * len
                rzs[s] = sin(a) * 18f + cos(t * 2.6f - u * 3f + k) * 7f
            }
            c.ribbon(
                rxs, rys, rzs, pts,
                w0 = 2.6f, w1 = 0.8f,
                col0 = if (k % 2 == 0) tent else glow,
                col1 = WHITE_ARGB,
                alpha = 0.80f, outlineTag = false,
            )
            // 触手星光小露珠
            if (k % 2 == 0) {
                c.glowSph(rxs[pts - 1], rys[pts - 1], rzs[pts - 1], 4.8f, glow, 0.5f)
            }
        }

        // 2. 四条丰盈荷叶边口腕（居于中央透明伞下）
        for (k in 0 until 4) {
            val a = k * PI.toFloat() * 0.5f + 0.4f
            val pts = 8
            val rxs = FloatArray(pts); val rys = FloatArray(pts); val rzs = FloatArray(pts)
            for (s in 0 until pts) {
                val u = s / (pts - 1f)
                val wave = sin(t * 4.2f - u * 3.6f + k * 1.4f) * (6f + u * 8f)
                rxs[s] = cos(a) * 10f + wave
                rys[s] = bob + 4f + u * 54f
                rzs[s] = sin(a) * 8f + cos(t * 3.0f - u * 2.5f + k) * 5f
            }
            c.ribbon(
                rxs, rys, rzs, pts,
                w0 = 5.5f, w1 = 2.2f,
                col0 = core, col1 = mix(dome, WHITE_ARGB, 0.5f),
                alpha = 0.72f, outlineTag = false,
                widthCurve = { u -> 0.85f + 0.45f * sin(u * 14f) },
            )
        }

        // 3. 内部可见粉紫生物发光核心（在半透明外伞渲染之前绘制，通透透出！）
        c.glowSph(0f, bob - 14f, 4f, 30f * bellW, core, 0.68f)
        for (p in 0 until 4) {
            val a = p * PI.toFloat() * 0.5f + t * 0.4f
            c.ellip(cos(a) * 10.5f * bellW, bob - 14f, sin(a) * 6f, 9.0f, 12.5f * bellH, 6.5f, core, rimStrength = 0.55f)
        }
        c.glowSph(0f, bob - 16f, 8f, 14f, WHITE_ARGB, 0.52f)

        // 4. 半透明发光伞帽（真正 alpha 混合 + 贴合球面的柔光弧形伞骨 + 波浪荷叶伞缘）
        c.alphaEllip(0f, bob - 18f, 0f, 40f * bellW, 34f * bellH, 32f, dome, rimCol = glow, alpha = 0.46f, rimBoost = 0.42f)
        // 贴合伞面的柔和弧形光脉（绝非生硬伞架白棍！）
        for (r in -2..2) {
            val ang = r * 0.42f
            for (step in 0..5) {
                val u = step / 5f
                val theta = u * 1.48f
                val rx = sin(theta) * sin(ang) * 38f * bellW
                val ry = bob - 18f - cos(theta) * 32f * bellH
                val rz = sin(theta) * cos(ang) * 28f
                c.glowSph(rx, ry, rz, 4.2f - u * 1.0f, WHITE_ARGB, 0.28f)
            }
        }
        // 发光波浪裙边（7 片优雅扇贝弧边）
        for (k in -3..3) {
            val x = k * 11.0f * bellW
            val z = cos(k * 0.48f) * 16f
            c.alphaEllip(x, bob + 7f, z, 10.0f * bellW, 6.2f, 7f, mix(dome, glow, 0.52f), rimCol = WHITE_ARGB, alpha = 0.68f)
        }
        // 顶部柔和玻璃高光
        c.glowSph(-14f * bellW, bob - 32f * bellH, 22f, 12f, WHITE_ARGB, 0.48f)

        // 5. 绕伞飘荡的星光微尘
        for (i in 0..5) {
            val a = t * 1.4f + (i / 6f) * PI.toFloat() * 2f
            val sr = if (i % 2 == 0) 56f else 48f
            c.glowSph(cos(a) * sr, bob - 8f + sin(a * 2f) * 16f, sin(a) * 32f, 6.5f, glow, 0.45f)
            c.sph(cos(a) * sr, bob - 8f + sin(a * 2f) * 16f, sin(a) * 32f, 2.2f, WHITE_ARGB, flat = true)
        }
    }
}
