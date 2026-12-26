package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 沿局部骨架缝合椭圆截面。宽轴在 XY 平面内跟随骨架，纵深轴保留侧视厚度。 */
internal object SculptFur {
    private const val SIDES = 32
    private val horizontal = FloatArray(SIDES) { sin(it * 2f * PI.toFloat() / SIDES) }
    private val depth = FloatArray(SIDES) { cos(it * 2f * PI.toFloat() / SIDES) }

    private const val MANE_STEPS = 80
    private val maneAngle = FloatArray(MANE_STEPS) { it * (2f * PI.toFloat() / MANE_STEPS) }
    private val maneX = FloatArray(MANE_STEPS) { sin(maneAngle[it]) }
    private val maneY = FloatArray(MANE_STEPS) { -cos(maneAngle[it]) }
    private val ridge = FloatArray(MANE_STEPS) { (1f - cos(16f * maneAngle[it])) * 0.5f }
    private val flare = FloatArray(MANE_STEPS) {
        51f + 7f * ridge[it] + 2.5f * sin(7f * maneAngle[it]) + 2f * cos(5f * maneAngle[it])
    }

    private fun Canvas.band(
        x: Float, y: Float, z: Float, w: Float, h: Float, d: Float, base: Int,
        tx: Float, ty: Float, tz: Float, tw: Float, th: Float, td: Float, tip: Int,
        bib: Int = base, front: Int = tip, stride: Int = 1,
    ) {
        var i = 0
        while (i < SIDES) {
            val j = (i + stride) % SIDES
            val u = horizontal[i]; val v = depth[i]
            val a = horizontal[j]; val b = depth[j]
            val mid = v + b
            val ca = if (mid > 1.44f) bib else base
            val cb = if (mid > 1.44f) front else tip
            quad(x + w * u, y + h * u, z + d * v, ca, x + w * a, y + h * a, z + d * b, ca,
                tx + tw * a, ty + th * a, tz + td * b, cb, tx + tw * u, ty + th * u, tz + td * v, cb)
            i += stride
        }
    }

    /** 狮鬃沿整圈连续起伏。毛峰、前缘和后枕错开，背面也有毛束走向。 */
    fun mane(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val amber = ch.paletteArgb[7]
        val root = ch.paletteArgb[8]
        val light = mix(amber, GOLD_ARGB, 0.56f)
        val low = mix(root, OUTLINE_ARGB, 0.30f)
        val loose = p.resting(1f + p.excitement * 1.8f + abs(p.depth), 0.35f)
        val sway = p.earLag * 4f + p.balanceX * 3f
        var ax = 0f; var ay = 0f; var bx = 0f; var by = 0f; var bz = 0f
        var cx = 0f; var cy = 0f; var dx = 0f; var dy = 0f; var dz = 0f
        var old = amber
        for (i in 0..MANE_STEPS) {
            val k = i % MANE_STEPS
            val u = maneX[k]; val v = maneY[k]
            val tuft = ridge[k]
            // 揉耳只牵动同侧耳根周围的一圈鬃毛。
            val nearEar = max(0f, (abs(u) - v) * 0.7f).let { it * it * it * it }
            val pull = c.headRig.lift(if (u < 0f) -1 else 1)
            val wave = sin(p.animSec * 3.6f - 3f * maneAngle[k]) * loose + nearEar * pull * 0.32f
            val r = flare[k] + wave + ch.form.softness * (5f + 6f * tuft)
            val ex = u * 32f; val ey = y + v * 25f
            val fx = u * 44f - v * 4f + sway * 0.35f
            val fy = y + v * 35f + u * 3f
            val fz = 6f + 8f * tuft + wave * 0.6f - p.depth * 4f
            val gx = u * r - v * 9f + sway
            val gy = y + v * r * 0.83f + u * 7f + p.depth * 3f
            val hx = u * 39f - v * 3f + sway * 0.4f
            val hy = y + v * 33f + u * 3f
            val hz = -27f - tuft * 4f
            val col = mix(root, light, tuft * 0.83f)
            if (i > 0) with(c) {
                quad(ax, ay, 6f, root, ex, ey, 6f, root, fx, fy, fz, col, bx, by, bz, old)
                quad(bx, by, bz, old, fx, fy, fz, col, gx, gy, -10f, amber, cx, cy, -10f, amber)
                quad(cx, cy, -10f, amber, gx, gy, -10f, amber, hx, hy, hz, root, dx, dy, dz, root)
                tri(dx, dy, dz, root, hx, hy, hz, root, 0f, y, -35f, low)
                if (i % 5 == 3) tri(ax, ay, 7f, amber, bx, by, bz + 0.6f, light, fx, fy, fz + 0.6f, amber)
            }
            ax = ex; ay = ey; bx = fx; by = fy; bz = fz; cx = gx; cy = gy
            dx = hx; dy = hy; dz = hz; old = col
        }
    }

    /** 额前的长鬃与后枕相连，毛尖随惯性沿眉弓拂动。 */
    fun forelock(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val root = ch.paletteArgb[7]
        val honey = mix(root, GOLD_ARGB, 0.62f)
        val sway = p.earLag * 3f + sin(p.animSec * 2.6f)
        for (i in -1..1) with(c) {
            val x = i * 11f
            val tip = x + 2f + sway
            val ty = y - 17f - abs(i) * 4f + 2f * p.depth
            val shade = if (i == 0) honey else mix(root, honey, 0.58f)
            band(x - 6f, y - 39f, 3f, 6f, 0f, 5f, root,
                x, y - 31f, 17f, 9f, 0f, 7f, shade, stride = 2)
            band(x, y - 31f, 17f, 9f, 0f, 7f, shade,
                tip + 2f, y - 26f, 24f, 7f, 0f, 5f, shade, stride = 2)
            band(tip + 2f, y - 26f, 24f, 7f, 0f, 5f, shade,
                tip - 3f, ty, 31f, 0f, 0f, 0f, root, stride = 2)
        }
    }

    /** 从额顶、眉弓、颧骨收至下颌，浅色口鼻沿两颊向后收尖。 */
    fun face(c: Canvas, ch: PixelCharacter, y: Float, scale: Float = 1f, z: Float = 2f) {
        val pal = ch.paletteArgb
        val fox = ch.id == "fox" || ch.id == "nine_tail_fox"
        val dog = ch.id == "dog"
        val cat = ch.id == "cat"
        val base = pal[1]; val cream = if (ch.id == "nine_tail_fox") WHITE_ARGB else pal[9]
        val high = mix(base, pal[2], 0.56f)
        val jaw = mix(cream, pal[4], 0.22f)
        val brow = (if (fox) 33f else 37f) * scale
        val cheek = (if (fox) 41f else 39f) * scale
        val chin = (if (fox) 20f else 26f) * scale
        with(c) {
            band(0f, y - 33 * scale, z, 0f, 0f, 0f, high, 0f, y - 27 * scale, z, 23 * scale, 0f, 19 * scale, high)
            band(0f, y - 27 * scale, z, 23 * scale, 0f, 19 * scale, high, 0f, y - 12 * scale, z, brow, 0f, 30 * scale, base)
            band(0f, y - 12 * scale, z, brow, 0f, 30 * scale, base, 0f, y + 5 * scale, z, cheek, 0f, 33 * scale, base)
            band(0f, y + 5 * scale, z, cheek, 0f, 33 * scale, base, 0f, y + 15 * scale, z, cheek * 0.93f, 0f, 32 * scale, high, base, cream)
            band(0f, y + 15 * scale, z, cheek * 0.93f, 0f, 32 * scale, high, 0f, y + 25 * scale, z, chin, 0f, 23 * scale, jaw, cream, cream)
            band(0f, y + 25 * scale, z, chin, 0f, 23 * scale, jaw, 0f, y + 30 * scale, z, 0f, 0f, 0f, jaw)
            for (s in -1..1 step 2) {
                if (!dog && ch.id != "lion") {
                    for (i in 0..1) {
                        val yy = y + (6 + 9 * i) * scale
                        val x = s * (if (fox) 50f else 45f) * scale - s * 6 * i * scale
                        val edge = if (i == 0) high else cream
                        band(s * 26 * scale, yy, z, 0f, 9 * scale, 15 * scale, edge,
                            x, yy + (6 * i - 2) * scale, z - 3 * scale, 0f, 0f, 0f, edge, stride = 2)
                    }
                }
                if (cat || ch.id == "tiger") {
                    for (k in 0..1) {
                        val hair = y - (7f - k * 8f)
                        tri(s * 36f, hair - 4f, z + 9f, pal[8], s * 37f, hair + 3f, z + 9f, pal[8],
                            s * (23f + k * 2f), hair + 5f, z + 28f, pal[8], flat = true)
                    }
                }
            }
            if (ch.id != "nine_tail_fox") {
                val noseDepth = snoutDepth(ch.id) - 30f
                val width = if (fox || cat) 11f else 16f
                band(0f, y + 4f, 26f, 7f, 0f, 6f, cream, 0f, y + 12f, 30f, width, 0f, noseDepth, cream)
                band(0f, y + 12f, 30f, width, 0f, noseDepth, cream, 0f, y + 18f, 29.5f, width, 0f, noseDepth, cream)
                band(0f, y + 18f, 29.5f, width, 0f, noseDepth, cream, 0f, y + 25f, 23f, width * 0.45f, 0f, 4f, jaw)
            }
            if (dog || cat) {
                tri(0f, y - (if (dog) 18f else 7f), z + 31f, cream,
                    -10f, y + 13f, z + 33f, cream, 10f, y + 13f, z + 33f, cream, flat = true)
            }
        }
    }

    /** 耳背、耳缘和凹入的耳腔共同随耳根偏转。 */
    fun ears(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float, spirit: Boolean = false) {
        val bunny = ch.id == "bunny"
        val fox = ch.id == "fox"
        val pal = ch.paletteArgb
        val root = if (bunny) WHITE_ARGB else pal[1]
        val rim = if (fox) pal[8] else if (spirit) pal[7] else pal[2]
        val lining = if (fox) CREAM_ARGB else if (spirit) pal[9] else pal[7]
        val z = if (spirit) 14f else 1f
        for (s in -1..1 step 2) with(c) {
            part = s.toByte()
            val pull = headRig.lift(s)
            val fold = max(0f, -pull)
            val listen = (s * p.gazeX).coerceIn(0f, 1f) * ch.style.curiosity
            val spread = when {
                bunny -> p.compress * 12f - p.airborne * 5f
                spirit -> 0f
                else -> abs(p.depth) * 6f - listen * 4f
            }
            val move = headRig.bend(s, p) + s * spread + p.earLag * 7f + p.balanceX * 3f +
                sin(p.animSec * 4.6f + s * 2f) * p.resting(2.4f, 0.4f) + s * (p.rest * 10f - p.focus * 4f)
            val x = s * when { spirit -> 13f; bunny -> 15f; else -> 22f }
            val baseY = y - when { spirit -> 7f; bunny -> 25f; else -> 15f }
            val tx = s * when { spirit -> 29f; bunny -> 23f; fox -> 39f; else -> 34f } + move
            val ty = y - ch.form.reach * (if (bunny) 6f else 11f) - when { spirit -> 44f; bunny -> 81f; fox -> 56f; else -> 51f } +
                p.rest * 7f + abs(move) * 0.20f + s * p.balanceX * 2f - pull * (if (bunny) 0.80f else 0.55f)
            val tz = z - 5f + p.balanceY * 5f - p.depth * (if (bunny) 16f else 10f) +
                fold * 0.6f + if (spirit) 0f else listen * 7f
            // 耳根保持支撑，拖低时由耳尖向前折，长耳中段比耳尖少摆一些。
            val mx = x + (tx - x) * 0.54f + s * 1.5f - move * (if (bunny) 0.27f else 0.13f)
            val my = baseY + (ty - baseY) * 0.54f - fold * 0.26f
            val mz = z + (tz - z) * (if (bunny) 0.28f else 0.5f)
            val w = if (spirit) 10f else if (bunny) 9f else 15f
            val wt = if (bunny) 11f else w * 0.69f
            band(x, baseY, z, w, 0f, 10f, root, mx, my, mz, wt, 0f, 7f, root, root, lining, stride = 2)
            val ex = tx - (tx - mx) * 0.16f; val ey = ty - (ty - my) * 0.16f
            band(mx, my, mz, wt, 0f, 7f, root, ex, ey, tz, if (bunny) 6f else 3f, 0f, 4f, rim, lining, lining, stride = 2)
            band(ex, ey, tz, if (bunny) 6f else 3f, 0f, 4f, rim, tx, ty, tz, 0f, 0f, 0f, rim, stride = 2)
            line(x, baseY - 3f, z + 9f, mx, my, mz + 7f, w * 0.34f, wt * 0.49f, lining, flat = true)
            line(mx, my, mz + 7f, ex, ey + 2f, tz + 4f, wt * 0.49f, 0.8f, lining, flat = true)
            val light = mix(lining, WHITE_ARGB, 0.64f)
            line(mx - s * wt * 0.28f, my, mz + 11f, ex, ey + 3f, tz + 5f,
                1.14f, 0.34f, light, lining, flat = true)
            for (i in 0..1) {
                val u = mx + s * (i - 0.5f) * wt * 0.40f
                tri(u - 2.4f, my + 7f, mz + 11f, root, u + 2.4f, my + 7f, mz + 11f, light,
                    u + s * 2.6f, my - 4f - 4f * i, mz + 12f, light)
            }
            val tuft = ch.form.crest
            if (tuft > 0f) {
                featherBlade(mx + s * wt * 0.72f, my + 3f, mz, mx + s * (wt + tuft * 9f),
                    my - 18f * tuft, mz + 2f, 5f * tuft, root, light)
                jewel(mx, my + 2f, mz + 13f, 3.6f * tuft, 5f * tuft, ch.paletteArgb[7])
            }
            anchors.place(this, if (s < 0) "earL" else "earR", tx, ty, tz)
            part = 0
        }
    }

    fun body(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float, spirit: Boolean = false) {
        val pal = ch.paletteArgb
        val fur = pal[1]; val dark = pal[4]
        val bib = if (spirit) pal[2] else pal[9]
        val w = 3f * ch.form.strength + when (ch.id) { "fox" -> 23f; "dog" -> 27f; "nine_tail_fox" -> 19f; else -> 25f }
        val top = if (spirit) 11f else 0f
        val mid = (if (spirit) 6f else 0f) + p.balanceY * 2f
        val x = p.balanceX * 2f
        val puff = p.resting(1.2f, 1.8f) * sin(p.animSec * 2.4f)
        with(c) {
            band(x, y + top - 6f, mid, 0f, 0f, 0f, dark, x, y + top + 4f, mid, w * 0.72f, 0f, 15f, dark)
            band(x, y + top + 4f, mid, w * 0.72f, 0f, 15f, dark, x, y + 21f, mid, w, 0f, 21f + puff, fur, dark, bib)
            band(x, y + 21f, mid, w, 0f, 21f + puff, fur, 0f, y + 38f, 0f, w + 3f, 0f, 23f, fur, bib, bib)
            band(0f, y + 38f, 0f, w + 3f, 0f, 23f, fur, 0f, y + 49f, 0f, w - 3f, 0f, 18f, dark, bib, bib)
            band(0f, y + 49f, 0f, w - 3f, 0f, 18f, dark, 0f, y + 54f, 0f, 0f, 0f, 0f, dark, bib, dark)
            // 两层胸毛随呼吸贴合胸廓，每束的两侧共享一条凸起的脊。
            val edge = mix(bib, dark, 0.34f)
            val tip = mix(bib, WHITE_ARGB, 0.62f)
            for (i in 0..1) {
                val row = y + 27f - i * 9f
                val z = 24f + i * 2f + (mid + puff) * (0.32f + i * 0.48f)
                for (k in -1..1) {
                    val u = x + k * (8f + i * 2f)
                    val v = row - abs(k) * 3f
                    val depth = z - abs(k) * 2f
                    for (s in -1..1 step 2) {
                        tri(u, v, depth + 1.8f, tip, u + s * 6f, v - 2f, depth - 2f,
                            if (s == 1) edge else bib, u - k * 2f, v + 12f, depth + 0.6f, edge)
                    }
                }
            }
        }
    }

    /** 毛束沿切线渐收，尾尖的色带与根部在同一曲面上。 */
    fun tail(c: Canvas, p: StackPose, x: Float, y: Float, z: Float,
             tx: Float, ty: Float, tz: Float, archX: Float, archY: Float,
             width: Float, base: Int, tip: Int, phase: Float, striped: Boolean = false) {
        var ax = x; var ay = y; var az = z
        var wx = 0f; var wy = 0f; var d = 0f
        var previous = base
        val half = mix(base, OUTLINE_ARGB, 0.20f)
        val flow = p.resting(1f + p.excitement * 0.75f, 0.3f) * p.motionScale
        val curlX = cos(phase)
        val curlY = sin(phase)
        for (i in 1..13) {
            val u = i / 13f
            val bend = sin(u * PI.toFloat())
            val wave = sin(p.animSec * 3f + phase - u * 3f) * u * flow
            val curl = sin(u * PI.toFloat() * 2f) * u * u * (if (striped) 3f else 9f)
            val bx = x + (tx - x) * u + bend * archX + u * u * p.balanceX * 7f + wave * 2f + curl * curlX
            val by = y + (ty - y) * u + bend * archY + wave * 3f - p.depth * u * u * 6f + curl * curlY
            val bz = z + (tz - z) * u + (p.balanceY * 6f + wave * 4f - p.depth * 10f) * u
            val r = if (striped) width * min(1f, (1f - u) * 9f)
                else width * (0.38f * (1f - u) + bend * (0.55f + 0.64f * u))
            val k = r / hypot(bx - ax, by - ay).coerceAtLeast(0.1f)
            val vx = (ay - by) * k; val vy = (bx - ax) * k
            val col = when {
                striped -> if (i % 4 < 2 || i > 10) tip else base
                i <= 7 -> mix(half, base, i * 0.12f)
                else -> mix(base, tip, (i - 7) * 0.24f)
            }
            c.band(ax, ay, az, wx, wy, d, previous, bx, by, bz, vx, vy, r * 0.89f, col,
                mix(previous, WHITE_ARGB, 0.15f), mix(col, WHITE_ARGB, 0.15f), stride = 2)
            if (!striped && i in 7..12) for (s in -1..1 step 2) {
                val light = mix(col, WHITE_ARGB, 0.6f)
                c.line(ax + s * wx * 0.41f, ay + s * wy * 0.41f, az + d * 0.92f,
                    bx + s * vx * 0.41f, by + s * vy * 0.41f, bz + r * 0.82f,
                    d * 0.062f, r * 0.055f, previous, light, flat = true)
            }
            if (!striped && i == 9) {
                for (s in -1..1 step 2) {
                    c.tri(ax + s * wx * 0.8f, ay + s * wy * 0.8f, az + d * 0.5f, tip,
                        bx + s * vx * 0.24f, by + s * vy * 0.24f, bz + r * 0.95f, tip,
                        ax + (ax - bx) * 2f, ay + (ay - by) * 2f, az + d * 1.4f, base, flat = true)
                }
            }
            ax = bx; ay = by; az = bz; wx = vx; wy = vy; d = r * 0.89f; previous = col
        }
    }

    fun lionTail(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) = with(c) {
        val fur = ch.paletteArgb[1]
        val root = ch.paletteArgb[8]; val tip = ch.paletteArgb[7]
        val sway = sin(p.animSec * 3f) * p.resting(6f + p.excitement * 4f, 1f) * p.motionScale
        val tx = 54f + p.earLag * 4f
        val ty = y + 15f + sway + p.rest * 20f
        val tz = -23f - p.depth * 10f
        line(12f, y + 36f, -16f, 38f, y + 31f, -20f, 4.2f, 3.4f, fur)
        line(38f, y + 31f, -20f, tx, ty, tz, 3.4f, 2.8f, fur)
        band(tx, ty, tz, 2f, 2f, 3f, root, tx + 6f, ty - 6f, tz, 6f, 4f, 7f, root)
        band(tx + 6f, ty - 6f, tz, 6f, 4f, 7f, root,
            tx + 11f, ty - 16f + sway * 0.5f, tz, 0f, 0f, 0f, tip)
    }

    fun wag(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val dog = ch.id == "dog"; val fox = ch.id == "fox"; val cat = ch.id == "cat"
        val wave = sin(p.animSec * (if (fox) 3.2f else 4f)) * p.resting(6f + p.excitement * 6f, 2f)
        // 犬尾从尾根快速甩动，猫尾卷尖，虎尾在前扑时向外伸直。
        val eager = max(p.excitement, minOf(1f, p.pawL / 2.6f, p.pawR / 2.6f))
        val wag = sin(p.animSec * 8f) * 3f + sin(p.animSec * 16f) * eager * 8f
        val tx = 7f * ch.form.reach + when {
            dog -> 56f + wag
            fox -> 64f + wave
            cat -> 38f + wave - p.focus * 6f
            else -> 47f + wave * 0.6f + p.reach * 10f
        }
        val ty = when { dog -> 7f + wag; fox -> -14f; cat -> -10f; else -> 5f + wave }
        val stripe = ch.paletteArgb[8]
        tail(c, p, 10f, y + 37f, -12f, tx, y + p.resting(ty, 38f), -28f,
            when { dog -> 9f; cat -> 19f; else -> 13f }, if (fox) 12f else 2f,
            (if (fox) 14f else if (dog) 9f else 6.5f) + 4f * ch.form.softness,
            ch.paletteArgb[1], if (dog || fox) ch.paletteArgb[9] else stripe, 0f, !dog && !fox)
    }

    fun dogEars(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        for (s in -1..1 step 2) with(c) {
            val ear = ch.paletteArgb[8]
            val hi = mix(ear, ch.paletteArgb[2], 0.38f)
            val swing = p.resting(1.7f + p.excitement * 2.5f, 0.35f)
            val wag = sin(p.animSec * 4.8f + s * 0.5f) * swing + p.earLag * 5f + p.balanceX * 5f
            val spread = (46f + 4f * p.excitement + s * (wag + headRig.bend(s, p))).coerceIn(36f, 64f)
            val x = s * spread
            val ey = y + 19f + 11f * ch.form.softness + sin(p.animSec * 5.2f + s) * swing - s * p.balanceX * 4f -
                abs(spread - 46f) * 0.35f - headRig.lift(s) * 0.75f - abs(p.depth) * 5f
            val z = 4f - p.depth * 15f + p.balanceY * 7f
            val mx = s * 16f + x * 0.64f
            val mz = 2f + (z - 2f) * 0.56f
            part = s.toByte()
            band(s * 28f, y - 27f, 0f, 0f, 0f, 0f, hi, s * 36f, y - 17f, 2f, 10f, 0f, 13f, hi)
            band(s * 36f, y - 17f, 2f, 10f, 0f, 13f, hi, mx, ey - 11f, mz, 12f, 0f, 10f, ear)
            band(mx, ey - 11f, mz, 12f, 0f, 10f, ear, x, ey, z, 10f, 0f, 8f, ear)
            band(x, ey, z, 10f, 0f, 8f, ear, x - s * 4f, ey + 6f, z, 0f, 0f, 0f, ear)
            tri(s * 36f, y - 17f, 16f, hi, x, ey - 4f, z + 10f, ear, mx + s * 6f, ey - 9f, mz + 9f, hi, flat = true)
            anchors.place(this, if (s < 0) "earL" else "earR", x, ey, z)
            part = 0
        }
    }

    /** 五官落在鼻梁曲面上，侧转时允许较远的眉眼被面部遮挡。 */
    fun brows(c: Canvas, ch: PixelCharacter, p: StackPose, y: Float) {
        val pal = ch.paletteArgb
        for (s in -1..1 step 2) with(c) {
            val lift = p.excitement * 2f - p.balanceX * s * 1.8f - p.focus
            val by = y - 10f - lift
            val cream = pal[9]
            when (ch.id) {
                "lion" -> {
                    line(s * 10f, by + 1f, 31f, s * 15f, by - 2f, 30f, 1.2f, 2f, pal[7], flat = true)
                    line(s * 15f, by - 2f, 30f, s * 21f, by, 27f, 2f, 0.6f, pal[7], flat = true)
                }
                "tiger" -> {
                    line(s * 13f, by + 2f, 31f, s * 23f, by - 3f, 25f, 2.8f, 1f, cream, flat = true)
                    line(s * 16f, by - 4f, 29f, s * 25f, by - 7f, 22f, 2f, 0.55f, pal[8], flat = true)
                }
                "dog" -> ellip(s * 17f, by - 1f, 29f, 4.1f, 2.2f, 1.8f, cream, flat = true)
                "fox" -> line(s * 12f, by + 3f, 31f, s * 20f, by - 2f, 26f, 1.5f, 0.5f, pal[4], flat = true)
                else -> line(s * 13f, by, 31f, s * 18f, by + 1f, 29f, 1.5f, 0.7f, pal[2], flat = true)
            }
        }
    }

    fun snoutDepth(id: String) = when (id) {
        "dog" -> 40f
        "lion" -> 37f
        "tiger" -> 36f
        "fox" -> 35.8f
        else -> 35f
    }

    fun muzzle(c: Canvas, ch: PixelCharacter, p: StackPose, x: Float, y: Float, z: Float) {
        val dog = ch.id == "dog"
        val cat = ch.id == "cat"
        val fox = ch.id == "fox"
        val lion = ch.id == "lion"
        val nose = ch.paletteArgb[10]
        val ink = if (cat) ch.paletteArgb[8] else OUTLINE_ARGB
        val w = when { cat -> 2.7f; fox -> 3.1f; lion -> 4.4f; dog -> 4.9f; else -> 3.8f }
        val smile = when { cat -> 4.5f; fox -> 6f; dog -> 7f; else -> 6.5f }
        val ny = y - if (cat || fox) 5f else 6f
        with(c) {
            line(x - w * 0.55f, ny, z, x + w * 0.55f, ny, z, w * 0.51f, w * 0.51f, nose, flat = true)
            tri(x - w, ny, z + 1f, nose, x + w, ny, z + 1f, nose, x, ny + w * 0.88f, z + 1f, nose, flat = true)
            sph(x - w * 0.34f, ny - 0.5f, z + w * 0.5f, 0.72f, mix(nose, WHITE_ARGB, 0.65f), flat = true)
            if (p.surprisedMouth || p.mood == "roar") {
                ellip(x, y + 1f, z, if (lion) 7f else 4.2f, 5f, 2f, SculptCanvas.DARK_MOUTH_ARGB, flat = true)
                if (lion) for (s in -1..1 step 2) {
                    tri(x + s * 3f, y - 3f, z + 2f, WHITE_ARGB, x + s * 6f, y - 2f, z + 2f, WHITE_ARGB,
                        x + s * 4f, y + 1f, z + 2f, CREAM_ARGB, flat = true)
                }
            } else if (dog && p.rest < 0.5f) {
                ellip(x, y + 0.5f, z, 6f, 3.6f, 1.8f, ink, flat = true)
                val tongue = 3.6f + p.excitement * 1.6f + 0.7f * sin(p.animSec * 8f)
                ellip(x, y + tongue * 0.68f, z + 1.6f, 3.8f, tongue, 1f, SculptCanvas.TONGUE_ARGB, flat = true)
                line(x, y, z + 2.7f, x, y + 2f, z + 2.7f, 0.6f, 0.4f, SculptCanvas.DARK_MOUTH_ARGB, flat = true)
            } else if (fox) {
                line(x - 4f, y - 1f, z, x + 1f, y, z, 0.8f, 1.1f, ink, flat = true)
                line(x + 1f, y, z, x + smile, y - 3f, z - 1f, 1.1f, 0.65f, ink, flat = true)
            } else {
                val dip = if (lion) 1.7f else 0.6f
                line(x, ny + 1f, z, x, y - 1.5f, z, 0.85f, 0.8f, ink, flat = true)
                for (s in -1..1 step 2) {
                    line(x, y - 1.5f, z, x + s * smile * 0.48f, y + dip, z, 1.1f, 1.1f, ink, flat = true)
                    line(x + s * smile * 0.48f, y + dip, z, x + s * smile, y - 1f, z - 0.4f, 1.1f, 0.9f, ink, flat = true)
                }
            }
            for (s in -1..1 step 2) {
                val speck = mix(ch.paletteArgb[9], ink, 0.54f)
                for (i in 0..2) sph(x + s * (w + 2.6f + i * 2f), ny + (i % 2) * 2.1f,
                    z - i * 0.8f, 0.65f, speck, flat = true, outlineTag = false)
            }
            if (fox || cat || ch.id == "tiger") {
                val whisker = mix(OUTLINE_ARGB, ch.paletteArgb[1], 0.38f)
                for (s in -1..1 step 2) {
                    val flick = sin(p.animSec * 3.1f + s) * 1.1f - p.depth * 2f
                    for (i in 0..1) {
                        val y1 = ny - 2.6f + i * 6f + flick
                        line(s * 15f, ny + i * 2f, 33f, s * 30f, y1, 30f, 0.82f, 0.65f, whisker, flat = true)
                        line(s * 30f, y1, 30f, s * (46f - 3f * i), y1 + i * 4f, 24f, 0.65f, 0.30f, whisker, flat = true)
                    }
                }
            }
        }
    }
}
