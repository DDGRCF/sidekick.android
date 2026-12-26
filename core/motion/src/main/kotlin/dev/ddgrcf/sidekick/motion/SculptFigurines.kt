package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/** 九种玩偶共享四肢解算和表情，毛皮、鳞片和机壳各自塑形。 */
internal object SculptFigurines {

    private fun Canvas.bellyBands(y: Float, w: Float, h: Float, d: Float, color: Int) {
        for (row in -1..1) {
            var x0 = 0f
            var y0 = 0f
            var z0 = 0f
            for (i in -6..6) {
                val u = i * 0.119f
                val v = row * 0.44f + 0.08f - u * u * 0.30f
                val x = w * u
                val z = 14f + d * sqrt(1f - u * u - v * v)
                val py = y + v * h
                if (i > -6) line(x0, y0, z0, x, py, z, 1.1f - abs(i - 1) * 0.12f,
                    1.1f - abs(i) * 0.12f, color, flat = true)
                x0 = x
                y0 = py
                z0 = z
            }
        }
    }

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val form = ch.form
        val pal = ch.paletteArgb
        val body = pal[1]
        val bodyHi = pal[2]
        val headMain = pal[3]
        val headBack = pal[4]
        val visor = pal[6]
        val accent = pal[7]
        val stripe = pal[8]
        val belly = pal[9]
        val nose = pal[10]
        val t = pose.animSec
        val id = ch.id
        val isRobot = id == "robot"
        val isBunny = id == "bunny"
        val furry = !isRobot && !isBunny && id != "dino" && id != "dragon"
        val lag = pose.earLag * 12f

        // 站立时只让头颈随呼吸起伏。髋部跟随支撑腿受力，兔子腾空后再收腿。
        val gaitTilt = when (id) {
            "dino" -> sin(t * 1.4f) * 0.05f
            "dragon" -> sin(t * 1.8f) * 0.06f
            "robot" -> 0f
            else -> pose.resting(sin(t * (1f + ch.style.energy * 1.6f)) *
                (0.035f + ch.style.curiosity * 0.055f), if (id == "cat") 0.10f else 0f)
        }
        val crouch = max(pose.compress, if (id == "cat") pose.rest else 0f)
        val by = when (id) {
            "dragon" -> (sin(t * 3.6f) * 5.8f * pose.motionScale - 4f) * 0.55f
            "dino" -> -abs(pose.stride) * 4.5f
            "bunny" -> -pose.airborne * 6f + crouch * 5f
            else -> crouch * 4f - abs(pose.stepLift) * (1.4f + ch.style.energy * 2f)
        }
        val pawL = pose.pawL * 4.8f
        val pawR = pose.pawR * 4.8f
        val pawIn = pose.pawIn * 4.2f

        // 1. 专属尾巴（自然S曲线与动态摆动）
        when (id) {
            "dino" -> {
                val sw = sin(t * 2.8f) * 6f
                c.line(-10f, 34f + by, -14f, -34f, 42f + by + sw * 0.3f, -20f, 15.5f, 10f, body, bellyCol = belly)
                c.line(-34f, 42f + by + sw * 0.3f, -20f, -54f, 34f + by + sw, -24f, 10f, 3.8f, body, bellyCol = belly)
                c.featherBlade(-22f, 26f + by, -16f, -26f, 14f + by, -18f, 4.6f, accent, YELLOW_ARGB)
                c.featherBlade(-36f, 31f + by, -20f, -40f, 21f + by, -22f, 3.8f, accent, YELLOW_ARGB)
            }
            "dragon" -> {
                val sw = sin(t * 3.8f) * 7f
                c.line(-8f, 34f + by, -14f, -38f, 30f + by, -22f, 10.5f, 5.5f, body, bellyCol = belly)
                c.line(-38f, 30f + by, -22f, -54f, 12f + by + sw, -24f, 5.5f, 3.0f, body)
                c.featherBlade(-52f, 13f + by + sw, -24f, -64f, -2f + by + sw, -24f, 7.2f, accent, YELLOW_ARGB)
            }
            "tiger", "cat", "dog", "fox" -> SculptFur.wag(c, ch, pose, by)
            "lion" -> SculptFur.lionTail(c, ch, pose, by)
            "bunny" -> {
                // 太空小背包 + 圆茸茸尾巴
                c.bevel.draw(c, 0f, 26f + by, -20f, 18f, 16f, 9f, headBack, bevel = 5f)
                for (sd in -1..1 step 2) {
                    c.bevel.draw(c, sd * 13f, 28f + by, -28f, 5f, 12f, 5f, bodyHi)
                    c.line(sd * 13f, 22f + by, -33f, sd * 13f, 33f + by, -33f, 1.7f, 1.7f, MINT_ARGB, flat = true)
                }
                c.sph(0f, 42f + by, -26f, 10f, WHITE_ARGB)
            }
        }

        // 2. 身体差异化轮廓 + 专属胸饰/领巾/铃铛/声波屏
        val breath = sin(t * (1.6f + ch.style.energy)) * (0.48f + ch.style.energy * 0.6f)
        val headY = -20f + by + breath + pose.focus * 3.8f - pose.excitement * 2.5f
        when {
            isRobot -> {
                // 倒梯形精致机甲躯干 + 发光声波胸屏
                c.ellip(0f, 28f + by, 0f, 27f, 24f, 21f, body)
                c.ellip(0f, 28f + by, 14f, 19f, 14f, 9f, SCREEN_BG_ARGB)
                // 待机时低幅巡航，输入和伸手接物时放大胸屏脉冲。
                val pulse = maxOf(pose.focus, pose.excitement, pose.reach, abs(pose.depth))
                for (b in -2..2) {
                    val h = 1.8f + abs(sin(t * 6.5f + b * 1.1f)) * (2f + pulse * 5f)
                    val col = when {
                        b == 0 -> MINT_ARGB
                        abs(b) == 1 -> SKY_ARGB
                        else -> HEART_ARGB
                    }
                    c.line(b * 5.6f, 32f + by - h, 22.5f, b * 5.6f, 32f + by + h, 22.5f, 1.8f, 1.8f, col, flat = true)
                }
                for (sd in intArrayOf(-1, 1)) {
                    c.dollLeg(pose, sd, by, visor, true)
                }
            }
            id == "dino" -> {
                // 憨态上窄下宽梨形恐龙身 + 温暖淡黄肚皮鳞纹
                c.ellip(0f, 31f + by, 0f, 32f, 26f, 24f, body, bellyCol = belly)
                c.ellip(0f, 33f + by, 14f, 19f, 18f, 12f, belly)
                c.bellyBands(33f + by, 19f, 18f, 12f, mix(belly, body, 0.42f))
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 16f, 54f + by, 6f, 12f, 7.5f, 11f, bodyHi)
                    c.sph(sd * 16f - 4f, 56f + by, 15.5f, 2.2f, WHITE_ARGB, flat = true)
                    c.sph(sd * 16f + 4f, 56f + by, 15.5f, 2.2f, WHITE_ARGB, flat = true)
                }
            }
            id == "dragon" -> {
                c.ellip(0f, 30f + by, 0f, 29f, 25f, 22f, body, bellyCol = belly)
                c.ellip(0f, 32f + by, 14f, 17f, 17f, 11f, belly)
                c.bellyBands(32f + by, 17f, 17f, 11f, mix(belly, accent, 0.60f))
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 14f, 54f + by, 5f, 10f, 7f, 9.5f, bodyHi)
                }
            }
            isBunny -> {
                c.ellip(0f, 29f + by, 0f, 26f, 24f, 20f, body)
                c.ellip(0f, 28f + by, 14f, 15f, 13f, 8f, headBack)
                c.glowSph(0f, 26f + by, 21f, 8.5f, MINT_ARGB, 0.36f)
                c.sph(0f, 26f + by, 21f, 4.4f, MINT_ARGB, flat = true)
                c.sph(-1.4f, 24.6f + by, 24.2f, 1.5f, WHITE_ARGB, flat = true)
                for (sd in -1..1 step 2) {
                    c.ellip(sd * 20f, 18f + by, 8f, 6.2f, 4.2f, 5.2f, headMain)
                    c.dollLeg(pose, sd, by, headMain, false)
                }
            }
            else -> {
                SculptFur.body(c, ch, pose, by)
                for (sd in -1..1 step 2) {
                    c.dollLeg(pose, sd, by, if (id == "fox") stripe else bodyHi, false)
                }
                // 精致颈饰：猫金铃铛 / 狗红领巾 / 狐绯红缎带 / 虎肩斑纹
                when (id) {
                    "cat" -> {
                        c.line(-18f, 10f + by, 16f, 18f, 10f + by, 16f, 3.2f, 3.2f, HEART_ARGB)
                        c.sph(0f, 15f + by, 21f, 5.2f, GOLD_ARGB)
                        c.line(-4.6f, 15f + by, 24f, 4.6f, 15f + by, 24f, 0.9f, 0.9f, YELLOW_ARGB, zBias = 2f)
                        c.sph(0f, 17.2f + by, 25.8f, 1.15f, DARK_MOUTH_ARGB, flat = true)
                        c.line(0f, 17f + by, 26f, 0f, 20f + by, 24f, 0.6f, 0.5f, DARK_MOUTH_ARGB, flat = true)
                        c.sph(-1.5f, 13.5f + by, 24.5f, 1.6f, WHITE_ARGB, flat = true)
                    }
                    "dog" -> {
                        for (s in -1..1 step 2) {
                            c.tri(s * 21f, 10f + by, 17f, HEART_ARGB, 0f, 10f + by, 25f, 0xFFFF9682.toInt(),
                                0f, 30f + by, 28f, 0xFFAD2448.toInt())
                            c.line(s * 15f, 13f + by, 20f, 0f, 27f + by, 28f,
                                0.65f, 0.55f, YELLOW_ARGB, flat = true)
                        }
                        c.sph(0f, 15f + by, 26f, 3.8f, GOLD_ARGB)
                    }
                    "fox" -> {
                        c.jewel(0f, 13f + by, 26f, 4.8f, 5f, GOLD_ARGB)
                        c.line(-18f, 10f + by, 17f, 18f, 10f + by, 17f, 3.6f, 3.6f, 0xFFD94A4A.toInt())
                        c.featherBlade(0f, 12f + by, 21f, -9f, 26f + by, 23f, 3.8f, 0xFFD94A4A.toInt(), GOLD_ARGB)
                        c.featherBlade(0f, 12f + by, 21f, 9f, 26f + by, 23f, 3.8f, 0xFFD94A4A.toInt(), GOLD_ARGB)
                    }
                    "tiger" -> {
                        for (sd in intArrayOf(-1, 1)) {
                            c.line(sd * 20f, 22f + by, 14f, sd * 28f, 27f + by, 8f, 2.6f, 1.8f, stripe)
                            c.line(sd * 20f, 33f + by, 14f, sd * 28f, 38f + by, 8f, 2.6f, 1.8f, stripe)
                        }
                    }
                }
            }
        }

        if (id == "dragon") {
            // 真正弧形舒展小龙翅膜（后移高位环绕双肩，肩→腕→指骨→半透明金膜）
            val fl = sin(t * 7.2f) * (8f + 6f * pose.excitement) * pose.motionScale + pose.rest * 12f - 9f * pose.reach
            for (sd in intArrayOf(-1, 1)) {
                val shx = sd * 18f; val shy = 6f + by; val shz = -18f
                val wrx = sd * (46f + 8f * form.strength); val wry = -16f + by + fl - 14f * form.reach; val wrz = -24f
                val tx1 = sd * (62f + 17f * form.reach); val ty1 = -4f - 12f * form.reach + by + fl * 0.8f; val tz1 = -26f
                val tx2 = sd * (52f + 10f * form.softness); val ty2 = 16f + 9f * form.softness + by + fl * 0.5f; val tz2 = -22f
                val tx3 = sd * 32f; val ty3 = 22f + 10f * form.softness + by + fl * 0.3f; val tz3 = -20f
                c.quad(shx, shy, shz, bodyHi, wrx, wry, wrz, accent, tx1, ty1, tz1, YELLOW_ARGB, tx2, ty2, tz2, accent, alpha = 0.92f)
                c.tri(shx, shy, shz, bodyHi, tx2, ty2, tz2, accent, tx3, ty3, tz3, bodyHi, alpha = 0.92f)
                c.line(shx, shy, shz, wrx, wry, wrz, 4.4f, 3.0f, bodyHi)
                c.line(wrx, wry, wrz, tx2, ty2, tz2, 1.8f, 0.7f, accent, YELLOW_ARGB)
                c.line(wrx, wry, wrz, tx3, ty3, tz3, 1.6f, 0.65f, bodyHi, accent)
                c.line(wrx, wry, wrz, tx1, ty1, tz1, 3f + form.strength, 1.4f, accent)
                if (form.crest > 0f) {
                    val k = form.crest
                    c.featherBlade(wrx, wry, wrz, wrx + sd * k * 12f, wry - k * 16f, wrz,
                        k * 4.6f, accent, WHITE_ARGB)
                    c.jewel(wrx, wry, wrz + 3f, 4f * k, 6f * k, SKY_ARGB)
                }
            }
        }

        val neck = (pose.neck + if (furry || isBunny) gaitTilt * 0.65f else 0f).coerceIn(-0.40f, 0.40f)
        c.turnHead(neck)
        if (id == "lion") SculptFur.mane(c, ch, pose, headY)
        // 4. 精致融合头部轮廓（彻底消除人脸两侧"白棉花球"！）
        when {
            isRobot -> {
                c.ellip(0f, headY, 2f, 41f, 34f, 30f, headMain)
                c.ellip(0f, headY + 2f, 21f, 34f, 24f, 12f, visor, zBias = 3.5f)
                for (s in -1..1 step 2) for (i in 0..2) {
                    val x = s * (10f + i * 3.6f)
                    c.line(x, headY - 26f, 22f, x + s, headY - 23f, 23f, 0.9f, 0.9f, visor)
                }
                c.ellip(0f, headY + 2f, 22f, 32f, 22f, 12f, SCREEN_BG_ARGB, zBias = 4f)
                // 极细角落玻璃微光（退到眼睛后方且远离瞳孔区，绝不遮盖眼睛！）
                c.sph(-19f, headY - 11f, 34f, 1.5f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                c.sph(-14.5f, headY - 12.5f, 34f, 1.0f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 42f, headY + 2f, 0f, 6.2f, 14.5f, 14f, visor)
                    c.sph(sd * 46.5f, headY + 2f, 4f, 4.2f, MINT_ARGB, flat = true)
                }
                for (sd in -1..1 step 2) c.dollAntenna(pose, sd, headY, visor)
            }
            isBunny -> {
                c.bevel.draw(c, 0f, headY, 0f, 37f, 30f, 28f, headBack, bevel = 15f)
                c.bevel.draw(c, 0f, headY + 1f, 26f, 31f, 22f, 7f, body, bevel = 6f)
                c.glass(0f, headY + 1f, 29f, 29f, 20f, 6f, SCREEN_BG_ARGB, bevel = 6f)
                for (sd in -1..1 step 2) {
                    c.bevel.draw(c, sd * 36f, headY + 3f, -1f, 6f, 13f, 11f, bodyHi, bevel = 4f)
                    c.line(sd * 42f, headY - 2f, -1f, sd * 42f, headY + 8f, -1f, 2f, 2f, MINT_ARGB, flat = true)
                }
                // 极细角落玻璃微光（远离眼睛区且置于瞳孔之后，倾斜时绝不会泛白遮盖眼睛！）
                c.sph(-17f, headY - 10f, 35f, 1.4f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                c.sph(-13f, headY - 11.5f, 35f, 0.9f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                SculptFur.ears(c, ch, pose, headY)
            }
            furry -> SculptFur.face(c, ch, headY)
            else -> {
                c.tiltedEllip(0f, headY, 2f, 39f, if (id == "dino") 35f else 32f, 32f, gaitTilt * 0.5f, body)
            }
        }

        // 5. 物种专属耳朵 / 角 / 斑纹（极度精细！）
        when (id) {
            "dino" -> {
                for (s in -1..1 step 2) {
                    // 斑点沿额头的弧面分布，保留平滑的轮廓。
                    val spot = mix(body, headBack, 0.63f)
                    for (k in -1..1) {
                        val x = s * (18f + k * 7f)
                        val y = -20f + k * 5f
                        val z = 2f + 32f * sqrt(1f - x * x / 1521f - y * y / 1225f)
                        val r = if (k == 0) 3.8f else 2.3f
                        c.ellip(x, headY + y, z, r, r * 0.82f, 1f, if (k < 0) bodyHi else spot,
                            flat = true, outlineTag = false, zBias = r * 0.75f)
                    }
                }
                for (i in -1..1) {
                    c.featherBlade(
                        i * 12f, headY - 24f, -2f,
                        i * 15f + lag * 0.35f, headY - 46f + abs(i) * 5f - (17f - 5f * abs(i)) * form.reach, -4f,
                        width = 7.4f - abs(i) * 1.2f + form.strength * 2.2f,
                        baseCol = accent, tipCol = YELLOW_ARGB,
                    )
                }
                c.ellip(0f, headY + 14.5f, 26f, 20f, 11.5f, 10.5f, bodyHi)
            }
            "dragon" -> {
                for (sd in intArrayOf(-1, 1)) {
                    c.line(sd * 8f, headY - 11f, 31f, sd * 18f, headY - 14f, 27f,
                        1.5f, 2.4f, accent, YELLOW_ARGB)
                    c.line(sd * 18f, headY - 14f, 27f, sd * 27f, headY - 19f, 18f,
                        2.4f, 0.35f, YELLOW_ARGB, accent)
                    val ax = sd * (24f + 7f * form.reach) + lag * 0.6f
                    val ay = headY - 54f - 9f * form.reach
                    val tipX = ax + sd * (10f + form.reach * 5f)
                    val tipY = ay - 14f - form.reach * 4f
                    c.line(sd * 16f, headY - 24f, -3f, ax, ay, -6f, 5f + form.strength * 2.6f, 2.5f + form.strength, accent)
                    c.line(ax, ay, -6f, tipX, tipY, -4f, 2.5f + form.strength, 1.2f, YELLOW_ARGB)
                    c.line((sd * 16f + ax) * 0.5f, (headY - 24f + ay) * 0.5f, -4f,
                        sd * (33f + 10f * form.reach), headY - 44f - form.reach * 8f, -2f, 2.6f + form.strength, 1.2f, accent)
                    if (form.crest > 0f) {
                        val k = form.crest
                        c.line(ax, ay, -6f, ax - sd * 6f * k, ay - 16f * k, -4f, 3.4f * k, 0.5f * k, accent, WHITE_ARGB)
                        c.jewel(tipX, tipY, -3f, k * (2f + form.study * 3f), k * (4f + form.study * 4f), SKY_ARGB)
                        val curl = sin(t * 3.4f + sd) * 4f
                        c.line(sd * 16f, headY + 14f, 31f, sd * (16f + 18f * k), headY + 14f + curl * k,
                            33f, 1.4f * k, k, YELLOW_ARGB)
                        c.line(sd * (16f + 18f * k), headY + 14f + curl * k, 33f, sd * (16f + 32f * k),
                            headY + 14f - 9f * k, 26f, k, 0.24f * k, YELLOW_ARGB)
                    }
                }
                if (form.crest > 0f) {
                    val k = form.crest
                    for (s in -1..1 step 2) {
                        for (i in 0..2) {
                            val x = s * (9f + i * 5f)
                            val y = headY - 21f - i * 1.4f
                            val z = 28f - 3f * i
                            val size = k * (2.9f + 1.9f * form.train)
                            c.jewel(x, y, z, size, size * 1.46f, if (i == 1) GOLD_ARGB else bodyHi)
                        }
                        val tuft = k * (0.74f + form.bond * 0.74f)
                        for (i in 0..2) {
                            val y = headY - 14f + i * 6f
                            c.featherBlade(s * 31f, y, 4f, s * (33f + (21f - i * 3f) * tuft),
                                y - (21f - i * 4f) * tuft, 1f, 6f * tuft, bodyHi, WHITE_ARGB)
                        }
                        if (form.radiance > 0f) {
                            val size = form.radiance * (3f + form.study * 2f)
                            c.jewel(s * 13f, headY - 37f, 17f, size, size * 1.7f, SKY_ARGB)
                            c.glowSph(s * 13f, headY - 37f, 17f, size * 2.2f, SKY_ARGB)
                        }
                    }
                }
                c.jewel(0f, headY - 16f, 32f, 5.2f, 8.4f, GOLD_ARGB)
                c.jewel(0f, headY - 16f, 33.6f, 3.1f, 5f, SKY_ARGB)
                c.ellip(0f, headY + 14.5f, 26f, 19f, 11f, 10f, bodyHi)
            }
            "tiger" -> {
                for (sd in -1..1 step 2) {
                    c.part = sd.toByte()
                    val pin = max(pose.rest, max(pose.compress, pose.depth))
                    val x = sd * (29f + 3f * pin) + lag * 0.4f + c.headRig.bend(sd, pose) * 0.42f
                    val y = headY - 24f + sd * pose.balanceX * 3f + pin * 5f - c.headRig.lift(sd) * 0.46f
                    val z = -2f - pin * 6f
                    c.sph(x, y, z, 12.2f + 3f * form.softness, body)
                    c.sph(x + sd * pin * 3f, y, z + 7.5f, 6.8f, belly)
                    c.anchors.place(c, if (sd < 0) "earL" else "earR", x, y, z + 7.5f)
                    c.part = 0
                }
                // 额纹贴着眉弓向耳根后弯。
                for (k in 0..2) {
                    val y = headY - 22f + k * 6f
                    val z = 25.5f + 4.2f * k
                    for (sd in -1..1 step 2) {
                        c.line(0f, y, z, sd * (if (k == 1) 7f else 10f), y - 0.4f, z - 1.8f, 1.7f, 1.1f, stripe, flat = true)
                    }
                }
                c.line(0f, headY - 22f, 25.5f, 0f, headY - 10f, 33.8f, 1.8f, 1.5f, stripe, flat = true)
            }
            "lion" -> {
                for (sd in -1..1 step 2) {
                    c.part = sd.toByte()
                    val x = sd * 27f + c.headRig.bend(sd, pose) * 0.38f
                    val y = headY - 24f - c.headRig.lift(sd) * 0.42f + sd * pose.balanceX * 2f
                    c.sph(x, y, 4f, 10.5f, body)
                    c.sph(x, y, 10f, 5.2f, accent)
                    c.anchors.place(c, if (sd < 0) "earL" else "earR", x, y, 10f)
                    c.part = 0
                }
                SculptFur.forelock(c, ch, pose, headY)
            }
            "cat", "fox" -> {
                SculptFur.ears(c, ch, pose, headY)
                if (id == "cat") for (k in -1..1) {
                    c.tri(k * 10f - 3f, headY - 24f, 25f, stripe, k * 10f + 3f, headY - 24f, 25f, stripe,
                        k * 6f, headY - 10f - abs(k) * 3f, 33f, stripe, flat = true)
                }
            }
            "dog" -> SculptFur.dogEars(c, ch, pose, headY)
        }
        if (form.maturity > 0f) {
            val k = form.crest
            for (s in -1..1 step 2) {
                if (isRobot || isBunny) {
                    val y = headY - 4f
                    val x = s * (if (isRobot) 42f else 36f)
                    c.featherBlade(x, y, 4f, x + s * 17f * form.reach, y - 22f * form.reach, 2f,
                        6f * form.strength, visor, MINT_ARGB)
                    if (k > 0f) c.jewel(x, headY + 2f, 15f, 4f * k, 8f * k, MINT_ARGB)
                } else if (k > 0f) {
                    val count = if (id == "lion" || id == "dragon") 3 else 2
                    for (i in 0 until count) {
                        val y = headY + 7f + i * 6f
                        val length = k * (17f + form.softness * 8f - i * 3f)
                        c.featherBlade(s * 31f, y, 12f, s * (31f + length), y + (i - 1) * k * 9f,
                            10f, k * (5f + form.strength), body, if (furry) belly else accent)
                    }
                }
            }
            if (k > 0f && furry) {
                c.jewel(0f, headY - 18f, 32f, 4.8f * k, 7f * k, GOLD_ARGB)
                c.jewel(0f, headY - 18f, 33.4f, 3f * k, 4.6f * k, if (form.bond > 0.5f) HEART_ARGB else SKY_ARGB)
            }
        }
        if (furry) SculptFur.brows(c, ch, pose, headY)

        // 眼睛追随视线，鼻口固定在面部中线。
        val gx = pose.gazeX * 3.6f
        val gz = -pose.gazeZ * 2.6f
        val eyeY = headY + 1.5f + gz
        val eyeZ = if (isRobot || isBunny) 36.2f else if (furry) 33f else 35.4f
        val eyeCol = if (isRobot || isBunny) ch.eyeArgb else PUPIL_DARK_ARGB
        val facingFront = c.m22 > 0.17f
        val eyeBias = if (furry || isBunny) 2f else 14f
        val mouthZ = if (furry) SculptFur.snoutDepth(id) else eyeZ + 1.6f
        val mouthX = gx * if (furry) 0.15f else 0.8f
        val mouthY = if (furry) headY + 16f else eyeY + 16f
        c.anchors.face(c, gx, eyeY, eyeZ, if (id == "dog") 16f else 14f, mouthX, mouthY, mouthZ)

        if (facingFront) {
            for (sd in intArrayOf(-1, 1)) {
                if (furry && c.m22 + sd * c.m20 * 0.48f < 0.1f) continue
                val ex = sd * (if (id == "dog") 16f else 14f) + gx
                when {
                    pose.blink || pose.mood == "stopped" -> {
                        c.line(ex - 5.5f, eyeY, eyeZ, ex + 5.5f, eyeY, eyeZ, 2.0f, 2.0f, eyeCol, flat = true, zBias = eyeBias)
                    }
                    pose.mood == "done" -> {
                        c.line(ex - 5f, eyeY + 1f, eyeZ, ex, eyeY - 3f, eyeZ, 1.8f, 2f, eyeCol, flat = true, zBias = eyeBias)
                        c.line(ex, eyeY - 3f, eyeZ, ex + 5f, eyeY + 1f, eyeZ, 2f, 1.8f, eyeCol, flat = true, zBias = eyeBias)
                    }
                    pose.loveEyes -> {
                        c.sph(ex - 2.8f, eyeY - 2f, eyeZ, 4.0f, HEART_ARGB, flat = true, outlineTag = false, zBias = eyeBias)
                        c.sph(ex + 2.8f, eyeY - 2f, eyeZ, 4.0f, HEART_ARGB, flat = true, outlineTag = false, zBias = eyeBias)
                        c.sph(ex, eyeY + 2.2f, eyeZ, 4.2f, HEART_ARGB, flat = true, outlineTag = false, zBias = eyeBias)
                    }
                    pose.cryEyes -> {
                        c.ellip(ex, eyeY, eyeZ, 5.8f, 5.8f, 2.4f, SKY_ARGB, flat = true, outlineTag = false, zBias = eyeBias)
                        c.line(ex, eyeY + 5f, eyeZ, ex + sd * 3f, eyeY + 16f, eyeZ, 2.2f, 1.5f, SKY_ARGB, flat = true, zBias = eyeBias)
                    }
                    pose.dizzy -> {
                        c.line(ex - 4.5f, eyeY - 4.5f, eyeZ, ex + 4.5f, eyeY + 4.5f, eyeZ, 1.8f, 1.8f, WHITE_ARGB, flat = true, zBias = eyeBias)
                        c.line(ex + 4.5f, eyeY - 4.5f, eyeZ, ex - 4.5f, eyeY + 4.5f, eyeZ, 1.8f, 1.8f, WHITE_ARGB, flat = true, zBias = eyeBias)
                    }
                    else -> {
                        val eR = when (id) { "robot", "bunny", "dog" -> 6.5f; "fox" -> 5.4f; else -> 6.0f }
                        val h = eR * (1.12f - 0.23f * pose.focus)
                        val tint = when (id) {
                            "cat", "dino" -> MINT_ARGB
                            "robot", "bunny" -> WHITE_ARGB
                            "dragon" -> SKY_ARGB
                            else -> GOLD_ARGB
                        }
                        // 虹膜和瞳孔共用眼球中心，缩眼时保持上下眼缘内的月牙形反光。
                        c.ellip(ex, eyeY, eyeZ, eR, h, 2.6f, eyeCol, flat = true, outlineTag = false, zBias = eyeBias)
                        c.ellip(ex, eyeY + h * 0.20f, eyeZ + 1f, eR * 0.79f, h * 0.71f, 2f,
                            mix(eyeCol, tint, 0.78f), flat = true, outlineTag = false, zBias = eyeBias + 0.6f)
                        c.ellip(ex, eyeY - h * 0.12f, eyeZ + 1.5f, eR * 0.69f, h * 0.69f, 2f,
                            eyeCol, flat = true, outlineTag = false, zBias = eyeBias + 1.3f)
                        c.sph(ex - 0.35f * eR, eyeY - 0.38f * h, eyeZ + 2f, 0.37f * eR,
                            WHITE_ARGB, flat = true, outlineTag = false, zBias = eyeBias + 2.5f)
                        c.sph(ex + 0.39f * eR, eyeY + 0.33f * h, eyeZ + 2f, 0.18f * eR,
                            WHITE_ARGB, flat = true, outlineTag = false, zBias = eyeBias + 2.5f)
                    }
                }
                if (pose.angryEyes) {
                    c.line(ex - sd * 6.5f, eyeY - 8.5f, eyeZ + 1.5f, ex + sd * 4.5f, eyeY - 4.8f, eyeZ + 1.5f, 2.2f, 1.8f, OUTLINE_ARGB, flat = true, zBias = eyeBias + 3f)
                }
                val blushR = if (pose.blushBoost) 6.2f else 4.5f
                if (isBunny) {
                    // 腮红也是屏幕的一部分，转身后应沿着显示面收窄。
                    c.faceRect(sd * 20f + gx * 0.3f, eyeY + 10f, 35f, blushR * 0.86f, 1.9f, SculptCanvas.BLUSH_ARGB)
                } else {
                    val cheekZ = when {
                        furry -> 27f
                        isRobot -> 31.5f
                        else -> 27.5f
                    }
                    c.ellip(sd * 23f + gx * 0.4f, eyeY + 11f, cheekZ,
                        blushR, blushR * 0.62f, 2f, SculptCanvas.BLUSH_ARGB, flat = true, outlineTag = false,
                        zBias = if (furry) 2f else 6f)
                }
            }
        }

        if (facingFront && furry) {
            SculptFur.muzzle(c, ch, pose, mouthX, mouthY, mouthZ)
        } else if (facingFront && !isRobot && !isBunny) {
            for (s in -1..1 step 2) {
                val x = mouthX + s * 4f
                c.ellip(x, eyeY + 9f, mouthZ, 1.36f, 1.88f, 1f, nose,
                    flat = true, outlineTag = false, zBias = eyeBias)
            }
            if (pose.surprisedMouth) {
                if (id == "dragon" || id == "dino") {
                    c.breath(pose, gx * 0.8f, eyeY + 16f, mouthZ, -0.52f, 0.28f, 1f, bias = 16f)
                }
                c.ellip(gx * 0.8f, eyeY + 16.0f, mouthZ, 4.2f, 5.0f, 2f, DARK_MOUTH_ARGB, flat = true, outlineTag = false, zBias = eyeBias)
            } else {
                // 对称甜美微笑嘴
                c.line(gx * 0.8f - 6.0f, eyeY + 14.5f, mouthZ + 0.4f, gx * 0.8f - 2.2f, eyeY + 16.5f, mouthZ + 0.6f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = eyeBias + 1f)
                c.line(gx * 0.8f - 2.2f, eyeY + 16.5f, mouthZ + 0.6f, gx * 0.8f, eyeY + 14.0f, mouthZ + 0.6f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = eyeBias + 1f)
                c.line(gx * 0.8f, eyeY + 14.0f, mouthZ + 0.6f, gx * 0.8f + 2.2f, eyeY + 16.5f, mouthZ + 0.6f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = eyeBias + 1f)
                c.line(gx * 0.8f + 2.2f, eyeY + 16.5f, mouthZ + 0.6f, gx * 0.8f + 6.0f, eyeY + 14.5f, mouthZ + 0.4f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = eyeBias + 1f)
            }
        }

        c.turnHead(-neck)
        for (sd in -1..1 step 2) {
            if (isRobot || furry || isBunny) {
                val sleeve = when { isRobot -> visor; id == "fox" -> stripe; else -> bodyHi }
                c.dollArm(ch, pose, sd, by, sleeve)
                continue
            }
            val lift = if (sd < 0) pawL else pawR
            val sx0 = sd * 24f; val sy0 = 18f + by
            val px = sd * (30f - pawIn); val py = 33f + by - lift
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", px, py, 17f)
            c.line(sx0, sy0, 4f, px, py, 16f, 8.2f, 7.4f, bodyHi)
            c.sph((sx0 + px) * 0.5f, (sy0 + py) * 0.5f, 10f, 7.2f, mix(bodyHi, body, 0.45f))
            c.sph(px, py, 17f, 8.6f, ch.pawArgb)
        }

        // 8. 工作笔记本
        if (pose.laptop) {
            c.ellip(0f, 38f + by, 29f, 25f, 12.5f, 5f, SCREEN_BG_ARGB)
            c.ellip(0f, 44f + by, 33f, 27f, 4f, 8.5f, headBack)
            c.line(-15f, 35f + by, 34f, 13f, 35f + by, 34f, 1.5f, 1.5f, MINT_ARGB, flat = true)
            c.line(-15f, 40f + by, 34f, 7f, 40f + by, 34f, 1.5f, 1.5f, YELLOW_ARGB, flat = true)
        }
    }
}
