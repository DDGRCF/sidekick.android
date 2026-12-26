package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.DARK_MOUTH_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PINK_PAD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/**
 * 第一批 9 只 256×256 精雕玩偶风角色：
 * 恐龙、小神龙、老虎、狮子、机器人、小猫、小狗、机器兔、小狐。
 *
 * 彻底告别"同一只雪人换耳朵"与"脸侧黏白棉花球"的粗糙造型：
 * - 每只角色拥有独立的头部比例、胸腰轮廓、融合颊绒、饰品（项圈铃铛/红领巾/喷射背包/声波胸屏）；
 * - 各自具备专属的物理运动步态（重踏恐龙步、小龙扑翼、虎猫摇尾偏头、犬类欢快狂摇尾、兔耳弹性双跳、机甲伺服微振）。
 */
internal object SculptFigurines {

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val pal = ch.paletteArgb
        val body = pal[1]
        val bodyHi = pal[2]
        val headMain = pal[3]
        val headBack = pal[4]
        val headTrim = pal[5]
        val visor = pal[6]
        val accent = pal[7]
        val stripe = pal[8]
        val belly = pal[9]
        val nose = pal[10]
        val t = pose.animSec
        val id = ch.id
        val isRobot = id == "robot"
        val isBunny = id == "bunny"
        val lag = pose.earLag * 12f

        // 物种专属轻快自然步态偏移（绝非千篇一律！）
        val gaitBob: Float
        val gaitTilt: Float
        when (id) {
            "dino" -> { gaitBob = -abs(sin(t * 2.8f)) * 4.5f; gaitTilt = sin(t * 1.4f) * 0.05f }
            "dragon" -> { gaitBob = sin(t * 3.6f) * 5.8f - 4f; gaitTilt = sin(t * 1.8f) * 0.06f }
            "tiger" -> { gaitBob = sin(t * 2.4f) * 2.6f; gaitTilt = sin(t * 1.2f) * 0.07f }
            "lion" -> { gaitBob = sin(t * 2.0f) * 2.8f; gaitTilt = sin(t * 1.0f) * 0.04f }
            "robot" -> { gaitBob = round(sin(t * 4.0f) * 2f); gaitTilt = sin(t * 2.0f) * 0.03f }
            "bunny" -> { gaitBob = -abs(sin(t * 4.2f)).pow(0.65f) * 10.5f; gaitTilt = sin(t * 2.1f) * 0.06f }
            "cat" -> {
                gaitBob = pose.resting(sin(t * 3.0f) * 2.2f, 6.5f + sin(t * 1.5f) * 1.4f)
                gaitTilt = pose.resting(sin(t * 1.5f) * 0.09f, 0.10f)
            }
            "dog" -> { gaitBob = -abs(sin(t * 5.2f)) * 6.2f; gaitTilt = sin(t * 2.6f) * 0.08f }
            "fox" -> { gaitBob = sin(t * 3.2f) * 3.0f; gaitTilt = sin(t * 1.6f) * 0.08f }
            else -> { gaitBob = 0f; gaitTilt = 0f }
        }
        val by = gaitBob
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
            "tiger" -> {
                val sw = sin(t * 3.6f) * 9f
                val tx1 = 36f; val ty1 = 30f + by + sw * 0.3f
                val tx2 = 52f; val ty2 = 8f + by + sw
                c.line(14f, 38f + by, -16f, tx1, ty1, -20f, 8.2f, 6.2f, body)
                c.line(tx1, ty1, -20f, tx2, ty2, -22f, 6.2f, 4.8f, body)
                c.sph(26f, 34f + by, -18f, 6.8f, stripe)
                c.sph(43f, 20f + by + sw * 0.6f, -21f, 5.6f, stripe)
                c.sph(tx2, ty2, -22f, 5.0f, stripe)
            }
            "lion" -> {
                val sw = sin(t * 3.0f) * 8f
                c.line(12f, 36f + by, -16f, 42f, 26f + by, -22f, 4.2f, 3.4f, body)
                c.line(42f, 26f + by, -22f, 52f, 12f + by + sw, -24f, 3.4f, 2.8f, body)
                c.featherBlade(51f, 13f + by + sw, -24f, 62f, 0f + by + sw, -24f, 7.6f, stripe, accent)
            }
            "cat" -> {
                val sw = sin(t * 4.0f) * 10f
                val pts = 7
                val rxs = FloatArray(pts); val rys = FloatArray(pts); val rzs = FloatArray(pts)
                for (i in 0 until pts) {
                    val u = i / (pts - 1f)
                    rxs[i] = 14f + sin(u * PI.toFloat() * 0.9f) * 34f + sw * u * u
                    rys[i] = 36f + by - u * 46f
                    rzs[i] = -18f - u * 4f
                }
                c.ribbon(rxs, rys, rzs, pts, 5.8f, 4.4f, body, headMain)
                c.sph(rxs[pts - 1], rys[pts - 1], rzs[pts - 1], 4.8f, CREAM_ARGB)
            }
            "dog" -> {
                val wag = sin(t * 8.5f) * (10f + pose.excitement * 8f)
                c.line(12f, 36f + by, -16f, 28f + wag, 12f + by, -22f, 7.2f, 5.8f, bodyHi)
                c.featherBlade(26f + wag * 0.8f, 14f + by, -22f, 34f + wag * 1.2f, -2f + by, -22f, 6.4f, bodyHi, CREAM_ARGB)
            }
            "bunny" -> {
                // 太空小背包 + 圆茸茸尾巴
                c.ellip(0f, 26f + by, -22f, 20f, 18f, 10f, headBack)
                c.sph(0f, 42f + by, -26f, 11.5f, WHITE_ARGB)
            }
            "fox" -> {
                val sw = sin(t * 3.2f) * 8f
                c.line(10f, 36f + by, -16f, 44f, 22f + by, -22f, 10.5f, 14.5f, body)
                c.line(44f, 22f + by, -22f, 56f + sw * 0.5f, 2f + by + sw * 0.4f, -22f, 14f, 11f, body)
                c.featherBlade(54f + sw * 0.4f, 5f + by + sw * 0.3f, -22f, 66f + sw, -16f + by + sw * 0.5f, -22f, 11.5f, WHITE_ARGB, CREAM_ARGB)
            }
        }

        // 2. 身体差异化轮廓 + 专属胸饰/领巾/铃铛/声波屏
        val headY = -20f + by + pose.focus * 3.8f - pose.excitement * 2.5f
        when {
            isRobot -> {
                // 倒梯形精致机甲躯干 + 发光声波胸屏
                c.ellip(0f, 28f + by, 0f, 27f, 24f, 21f, body)
                c.ellip(0f, 28f + by, 14f, 19f, 14f, 9f, SCREEN_BG_ARGB)
                // 实时动态音频律动柱
                for (b in -2..2) {
                    val h = 2.8f + abs(sin(t * 6.5f + b * 1.1f)) * 5.2f
                    val col = when {
                        b == 0 -> MINT_ARGB
                        abs(b) == 1 -> SKY_ARGB
                        else -> HEART_ARGB
                    }
                    c.line(b * 5.6f, 32f + by - h, 22.5f, b * 5.6f, 32f + by + h, 22.5f, 1.8f, 1.8f, col, flat = true)
                }
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 14f, 54f + by, 4f, 10.5f, 6.8f, 10.5f, visor)
                    c.sph(sd * 14f, 55f + by, 12f, 2.5f, MINT_ARGB, flat = true)
                }
            }
            id == "dino" -> {
                // 憨态上窄下宽梨形恐龙身 + 温暖淡黄肚纹
                c.ellip(0f, 31f + by, 0f, 32f, 26f, 24f, body, bellyCol = belly)
                c.ellip(0f, 33f + by, 14f, 19f, 18f, 12f, belly)
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 16f, 54f + by, 6f, 12f, 7.5f, 11f, bodyHi)
                    c.sph(sd * 16f - 4f, 56f + by, 15.5f, 2.2f, WHITE_ARGB, flat = true)
                    c.sph(sd * 16f + 4f, 56f + by, 15.5f, 2.2f, WHITE_ARGB, flat = true)
                }
            }
            isBunny -> {
                c.ellip(0f, 29f + by, 0f, 26f, 24f, 20f, body)
                c.ellip(0f, 28f + by, 14f, 15f, 13f, 8f, headBack)
                c.sph(0f, 26f + by, 21f, 4.2f, MINT_ARGB, flat = true)
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 13f, 53f + by, 4f, 9.5f, 7.2f, 10f, headMain)
                }
            }
            else -> {
                c.ellip(0f, 30f + by, 0f, 29f, 25f, 22f, body, bellyCol = belly)
                c.ellip(0f, 32f + by, 14f, 17f, 17f, 11f, belly)
                // 精致物种专属腿部
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 14f, 54f + by, 5f, 10f, 7f, 9.5f, if (id == "fox") stripe else bodyHi)
                }
                // 精致颈饰：猫金铃铛 / 狗红领巾 / 狐绯红缎带 / 虎肩斑纹
                when (id) {
                    "cat" -> {
                        c.line(-18f, 10f + by, 16f, 18f, 10f + by, 16f, 3.2f, 3.2f, HEART_ARGB)
                        c.sph(0f, 15f + by, 21f, 5.2f, GOLD_ARGB)
                        c.sph(-1.5f, 13.5f + by, 24.5f, 1.6f, WHITE_ARGB, flat = true)
                    }
                    "dog" -> {
                        c.tri(-20f, 10f + by, 17f, 0xFFE64D58.toInt(), 20f, 10f + by, 17f, 0xFFE64D58.toInt(), 0f, 28f + by, 23f, 0xFFFF7A6A.toInt())
                        c.sph(0f, 15f + by, 22f, 3.8f, GOLD_ARGB)
                    }
                    "fox" -> {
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

        // 3. 后景装饰（狮子圆润蓬松波浪鬃毛 / 小神龙弧形翼膜）
        if (id == "lion") {
            // 12 簇饱满圆润的立体鬃毛卷（蓬松云朵波浪感，绝非尖刺！）
            for (k in 0 until 12) {
                val a = (k / 12f) * PI.toFloat() * 2f
                val r = if (k % 2 == 0) 45f else 41f
                val mx = cos(a) * r + lag * 0.14f
                val my = headY + sin(a) * (r * 0.90f)
                c.sph(mx, my, -13f, if (k % 2 == 0) 17.5f else 15.5f, if (k % 2 == 0) stripe else accent)
                c.sph(cos(a) * (r + 4f) + lag * 0.14f, headY + sin(a) * ((r + 4f) * 0.88f), -16f, 10.5f, mix(stripe, GOLD_ARGB, 0.22f))
            }
        } else if (id == "dragon") {
            // 真正弧形舒展小龙翅膜（后移高位环绕双肩，肩→腕→指骨→半透明金膜）
            val fl = sin(t * 7.2f) * (8f + 6f * pose.excitement) + pose.rest * 12f
            for (sd in intArrayOf(-1, 1)) {
                val shx = sd * 18f; val shy = 6f + by; val shz = -18f
                val wrx = sd * 46f; val wry = -16f + by + fl; val wrz = -24f
                val tx1 = sd * 62f; val ty1 = -4f + by + fl * 0.8f; val tz1 = -26f
                val tx2 = sd * 52f; val ty2 = 16f + by + fl * 0.5f; val tz2 = -22f
                val tx3 = sd * 32f; val ty3 = 22f + by + fl * 0.3f; val tz3 = -20f
                c.quad(shx, shy, shz, bodyHi, wrx, wry, wrz, accent, tx1, ty1, tz1, YELLOW_ARGB, tx2, ty2, tz2, accent, alpha = 0.92f)
                c.tri(shx, shy, shz, bodyHi, tx2, ty2, tz2, accent, tx3, ty3, tz3, bodyHi, alpha = 0.92f)
                c.line(shx, shy, shz, wrx, wry, wrz, 4.4f, 3.0f, bodyHi)
                c.line(wrx, wry, wrz, tx1, ty1, tz1, 3.0f, 1.4f, accent)
            }
        }

        // 4. 精致融合头部轮廓（彻底消除人脸两侧"白棉花球"！）
        when {
            isRobot -> {
                c.ellip(0f, headY, 2f, 41f, 34f, 30f, headMain)
                c.ellip(0f, headY + 2f, 22f, 32f, 22f, 12f, SCREEN_BG_ARGB, zBias = 4f)
                // 极细角落玻璃微光（退到眼睛后方且远离瞳孔区，绝不遮盖眼睛！）
                c.sph(-19f, headY - 11f, 34f, 1.5f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                c.sph(-14.5f, headY - 12.5f, 34f, 1.0f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                for (sd in intArrayOf(-1, 1)) {
                    c.ellip(sd * 42f, headY + 2f, 0f, 6.2f, 14.5f, 14f, visor)
                    c.sph(sd * 46.5f, headY + 2f, 4f, 4.2f, MINT_ARGB, flat = true)
                }
                // 双弹簧弹性天线
                val sway = sin(t * 4.5f) * 3f + lag * 0.8f
                c.line(-15f, headY - 32f, 0f, -19f + sway, headY - 56f, 0f, 2.8f, 2.2f, visor)
                c.glowSph(-19f + sway, headY - 60f, 0f, 12f, MINT_ARGB, 0.45f)
                c.sph(-19f + sway, headY - 60f, 0f, 6.8f, MINT_ARGB)
                c.sph(-21f + sway, headY - 63f, 4f, 2.2f, WHITE_ARGB, flat = true)
                c.line(15f, headY - 32f, 0f, 19f + sway, headY - 52f, 0f, 2.8f, 2.2f, visor)
                c.glowSph(19f + sway, headY - 56f, 0f, 11f, HEART_ARGB, 0.42f)
                c.sph(19f + sway, headY - 56f, 0f, 6.2f, HEART_ARGB)
            }
            isBunny -> {
                c.ellip(0f, headY, 2f, 39f, 33f, 32f, headBack)
                c.ellip(0f, headY + 2f, 23f, 29f, 21f, 12f, SCREEN_BG_ARGB, zBias = 4f)
                // 极细角落玻璃微光（远离眼睛区且置于瞳孔之后，倾斜时绝不会泛白遮盖眼睛！）
                c.sph(-17f, headY - 10f, 35f, 1.4f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                c.sph(-13f, headY - 11.5f, 35f, 0.9f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 5.5f)
                // 优雅弧形长兔耳（双耳轻微错拍滞后）
                for (sd in intArrayOf(-1, 1)) {
                    val tilt = sd * (18f + 12f * pose.rest - 5f * pose.focus) + lag * 0.85f + sin(t * 3.4f + sd * 0.8f) * 3f
                    c.line(sd * 15f, headY - 26f, -2f, tilt, headY - 74f, -2f, 10.2f, 7.6f, WHITE_ARGB)
                    c.line(sd * 15f, headY - 30f, 4.5f, tilt, headY - 68f, 3f, 5.0f, 3.2f, PINK_PAD_ARGB)
                }
            }
            else -> {
                // 微微上窄下丰的软萌婴儿肥颊轮廓（自然融合，无需白棉花球！）
                c.tiltedEllip(0f, headY, 2f, if (id == "fox") 36f else 39f, if (id == "dino") 35f else 32f, 32f, gaitTilt * 0.5f, body)
                if (id in setOf("cat", "fox", "tiger")) {
                    for (sd in intArrayOf(-1, 1)) {
                        c.featherBlade(sd * 24f, headY + 6f, 4f, sd * 46f, headY + 12f, 0f, 7.8f, body, belly)
                    }
                }
            }
        }

        // 5. 物种专属耳朵 / 角 / 斑纹（极度精细！）
        when (id) {
            "dino" -> {
                for (i in -1..1) {
                    c.featherBlade(
                        i * 12f, headY - 24f, -2f,
                        i * 15f + lag * 0.35f, headY - 46f + abs(i) * 5f, -4f,
                        width = 7.4f - abs(i) * 1.2f,
                        baseCol = accent, tipCol = YELLOW_ARGB,
                    )
                }
                c.ellip(0f, headY + 15.5f, 21f, 20f, 10.5f, 9.5f, bodyHi)
            }
            "dragon" -> {
                for (sd in intArrayOf(-1, 1)) {
                    val ax = sd * 24f + lag * 0.6f
                    c.line(sd * 16f, headY - 24f, -3f, ax, headY - 54f, -6f, 5.0f, 2.5f, accent)
                    c.line(ax, headY - 54f, -6f, ax + sd * 10f, headY - 68f, -4f, 2.5f, 1.2f, YELLOW_ARGB)
                    c.line(sd * 18f, headY - 38f, -4f, sd * 33f, headY - 44f, -2f, 2.6f, 1.2f, accent)
                }
                c.ellip(0f, headY + 15.0f, 21f, 19f, 10.5f, 9.0f, bodyHi)
            }
            "tiger" -> {
                for (sd in intArrayOf(-1, 1)) {
                    c.sph(sd * 29f + lag * 0.4f, headY - 24f, -2f, 12.2f, body)
                    c.sph(sd * 29f + lag * 0.4f, headY - 24f, 5.5f, 6.8f, belly)
                }
                // 清晰书法感「王」字额纹（三横一竖精准贴合额头前表，外移防止深度冲突）
                c.line(-9.5f, headY - 22f, 35.2f, 9.5f, headY - 22f, 35.2f, 1.6f, 1.6f, stripe, flat = true)
                c.line(-7.0f, headY - 16f, 36.2f, 7.0f, headY - 16f, 36.2f, 1.5f, 1.5f, stripe, flat = true)
                c.line(-10.5f, headY - 10f, 36.8f, 10.5f, headY - 10f, 36.8f, 1.6f, 1.6f, stripe, flat = true)
                c.line(0f, headY - 22.5f, 35.8f, 0f, headY - 9.5f, 36.8f, 1.6f, 1.6f, stripe, flat = true)
                c.ellip(0f, headY + 15.5f, 21f, 19f, 10.5f, 9.5f, belly)
            }
            "lion" -> {
                for (sd in intArrayOf(-1, 1)) {
                    c.sph(sd * 26f, headY - 22f, 2f, 10.5f, body)
                    c.sph(sd * 26f, headY - 22f, 8f, 5.2f, accent)
                }
                c.ellip(0f, headY + 15.5f, 21f, 19f, 10.5f, 9.5f, belly)
            }
            "cat" -> {
                for (sd in intArrayOf(-1, 1)) {
                    val tw = sd * (8f * pose.rest - 5f * pose.focus) + sin(t * 4.6f + sd * 2.1f) * (if (sd < 0) 2.5f else 0.8f)
                    c.featherBlade(sd * 16f, headY - 16f, -1f, sd * 33f + lag * 0.7f + tw, headY - 54f, -3f, 13f, body, body)
                    c.featherBlade(sd * 17f, headY - 18f, 5f, sd * 30f + lag * 0.7f + tw, headY - 45f, 3f, 7.6f, PINK_PAD_ARGB, PINK_PAD_ARGB)
                }
                // 精致三道虎斑额纹
                for (k in -1..1) {
                    c.line(k * 7.5f, headY - 25f, 32f, k * 6.5f, headY - 13f, 35.8f, 1.8f, 1.4f, stripe, flat = true)
                }
                c.ellip(0f, headY + 15.5f, 21f, 17f, 10.0f, 9.0f, belly)
            }
            "dog" -> {
                for (sd in intArrayOf(-1, 1)) {
                    val esw = sd * (5f * pose.excitement + 3f * pose.focus) + sin(t * 4.8f + sd * 0.5f) * 3.5f + lag * 0.6f
                    c.line(sd * 32f, headY - 14f, 2f, sd * 44f + esw, headY + 14f, 4f, 11.5f, 11.0f, stripe)
                    c.featherBlade(sd * 43f + esw, headY + 12f, 4f, sd * 48f + esw * 1.2f, headY + 32f, 5f, 10.5f, stripe, mix(stripe, headTrim, 0.2f))
                }
                c.ellip(0f, headY + 15.5f, 21f, 19.5f, 10.5f, 9.5f, belly)
            }
            "fox" -> {
                for (sd in intArrayOf(-1, 1)) {
                    val tw = sd * (6f * pose.rest - 4f * pose.focus) + sin(t * 4.4f + sd * 2.4f) * 2.2f
                    c.featherBlade(sd * 16f, headY - 16f, -1f, sd * 38f + lag * 0.8f + tw, headY - 58f, -4f, 14f, body, stripe)
                    c.featherBlade(sd * 17f, headY - 18f, 5f, sd * 32f + lag * 0.7f + tw, headY - 46f, 2f, 8.2f, CREAM_ARGB, WHITE_ARGB)
                }
                c.ellip(0f, headY + 16.0f, 21f, 19.5f, 10.5f, 9.5f, belly)
            }
        }

        // 6. 高精度晶亮灵动五官（zBias = 14~18 强保障，任何倾斜角度下头颅/白边/高光绝不可能盖住眼睛！）
        val gx = pose.gazeX * 3.6f
        val gz = -pose.gazeZ * 2.6f
        val eyeY = headY + 1.5f + gz
        val eyeZ = if (isRobot || isBunny) 36.2f else 35.4f
        val eyeCol = if (isRobot || isBunny) ch.eyeArgb else PUPIL_DARK_ARGB
        val facingFront = c.m22 > 0.17f
        c.anchors.face(c, gx, eyeY, eyeZ, if (id == "dog") 16f else 14f, gx * 0.8f, eyeY + 16f, eyeZ + 1.6f)

        if (facingFront) {
            for (sd in intArrayOf(-1, 1)) {
                val ex = sd * (if (id == "dog") 16f else 14f) + gx
                when {
                    pose.blink || pose.mood == "stopped" -> {
                        c.line(ex - 5.5f, eyeY, eyeZ, ex + 5.5f, eyeY, eyeZ, 2.0f, 2.0f, eyeCol, flat = true, zBias = 14f)
                    }
                    pose.mood == "done" -> {
                        c.line(ex - 5f, eyeY + 1f, eyeZ, ex, eyeY - 3f, eyeZ, 1.8f, 2f, eyeCol, flat = true, zBias = 14f)
                        c.line(ex, eyeY - 3f, eyeZ, ex + 5f, eyeY + 1f, eyeZ, 2f, 1.8f, eyeCol, flat = true, zBias = 14f)
                    }
                    pose.loveEyes -> {
                        c.sph(ex - 2.8f, eyeY - 2f, eyeZ, 4.0f, HEART_ARGB, flat = true, outlineTag = false, zBias = 14f)
                        c.sph(ex + 2.8f, eyeY - 2f, eyeZ, 4.0f, HEART_ARGB, flat = true, outlineTag = false, zBias = 14f)
                        c.sph(ex, eyeY + 2.2f, eyeZ, 4.2f, HEART_ARGB, flat = true, outlineTag = false, zBias = 14f)
                    }
                    pose.cryEyes -> {
                        c.ellip(ex, eyeY, eyeZ, 5.8f, 5.8f, 2.4f, SKY_ARGB, flat = true, outlineTag = false, zBias = 14f)
                        c.line(ex, eyeY + 5f, eyeZ, ex + sd * 3f, eyeY + 16f, eyeZ, 2.2f, 1.5f, SKY_ARGB, flat = true, zBias = 14f)
                    }
                    pose.dizzy -> {
                        c.line(ex - 4.5f, eyeY - 4.5f, eyeZ, ex + 4.5f, eyeY + 4.5f, eyeZ, 1.8f, 1.8f, WHITE_ARGB, flat = true, zBias = 14f)
                        c.line(ex + 4.5f, eyeY - 4.5f, eyeZ, ex - 4.5f, eyeY + 4.5f, eyeZ, 1.8f, 1.8f, WHITE_ARGB, flat = true, zBias = 14f)
                    }
                    else -> {
                        val eR = when (id) { "robot", "bunny", "dog" -> 6.1f; "fox" -> 4.9f; else -> 5.5f }
                        c.ellip(ex, eyeY, eyeZ, eR, eR * (1.12f - 0.23f * pose.focus), 2.6f, eyeCol, flat = true, outlineTag = false, zBias = 14f)
                        c.sph(ex - 2.0f, eyeY - 2.4f, eyeZ + 1.4f, 2.2f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 17f)
                        c.sph(ex + 1.8f, eyeY + 2.0f, eyeZ + 1.2f, 1.0f, WHITE_ARGB, flat = true, outlineTag = false, zBias = 17f)
                    }
                }
                if (pose.angryEyes) {
                    c.line(ex - sd * 6.5f, eyeY - 8.5f, eyeZ + 1.5f, ex + sd * 4.5f, eyeY - 4.8f, eyeZ + 1.5f, 2.2f, 1.8f, OUTLINE_ARGB, flat = true, zBias = 18f)
                }
                val blushR = if (pose.blushBoost) 6.2f else 4.5f
                c.ellip(sd * 23f + gx * 0.4f, eyeY + 11.0f, eyeZ - 1.2f, blushR, blushR * 0.62f, 2f, SculptCanvas.BLUSH_ARGB, flat = true, outlineTag = false, zBias = 11f)
            }
        }

        if (facingFront && !isRobot && !isBunny) {
            c.ellip(gx * 0.8f, eyeY + 9.0f, eyeZ + 1.8f, 4.0f, 2.8f, 2.4f, nose, flat = true, outlineTag = false, zBias = 15f)
            if (pose.surprisedMouth) {
                if (id == "dragon" || id == "dino") {
                    c.breath(pose, gx * 0.8f, eyeY + 16f, eyeZ + 1.6f, -0.52f, 0.28f, 1f, bias = 16f)
                }
                c.ellip(gx * 0.8f, eyeY + 16.0f, eyeZ + 1.6f, 4.2f, 5.0f, 2f, DARK_MOUTH_ARGB, flat = true, outlineTag = false, zBias = 14f)
            } else {
                // 对称甜美微笑嘴
                c.line(gx * 0.8f - 6.0f, eyeY + 14.5f, eyeZ + 2.0f, gx * 0.8f - 2.2f, eyeY + 16.5f, eyeZ + 2.2f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = 15f)
                c.line(gx * 0.8f - 2.2f, eyeY + 16.5f, eyeZ + 2.2f, gx * 0.8f, eyeY + 14.0f, eyeZ + 2.2f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = 15f)
                c.line(gx * 0.8f, eyeY + 14.0f, eyeZ + 2.2f, gx * 0.8f + 2.2f, eyeY + 16.5f, eyeZ + 2.2f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = 15f)
                c.line(gx * 0.8f + 2.2f, eyeY + 16.5f, eyeZ + 2.2f, gx * 0.8f + 6.0f, eyeY + 14.5f, eyeZ + 2.0f, 1.4f, 1.4f, OUTLINE_ARGB, flat = true, zBias = 15f)
            }
            if (id in setOf("cat", "tiger", "fox")) {
                for (sd in intArrayOf(-1, 1)) {
                    c.line(sd * 20f, eyeY + 9f, eyeZ - 3f, sd * 39f, eyeY + 6.5f, eyeZ - 9f, 1.0f, 0.75f, OUTLINE_ARGB, flat = true)
                    c.line(sd * 20f, eyeY + 13f, eyeZ - 3f, sd * 38f, eyeY + 15f, eyeZ - 9f, 1.0f, 0.75f, OUTLINE_ARGB, flat = true)
                }
            }
        }

        // 7. 自然下垂微抱双臂（绝非 90° 硬直贴圆球！）
        for (sd in intArrayOf(-1, 1)) {
            val lift = if (sd < 0) pawL else pawR
            val sx0 = sd * 24f; val sy0 = 18f + by
            val px = sd * (30f - pawIn); val py = 33f + by - lift
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", px, py, 17f)
            if (isRobot) {
                c.line(sx0, sy0, 4f, px, py, 14f, 5.2f, 4.4f, visor)
                c.sph(px, py, 15f, 7.6f, visor)
                c.sph(px, py, 20.5f, 3.2f, MINT_ARGB, flat = true)
            } else {
                c.line(sx0, sy0, 4f, px, py, 16f, 8.2f, 7.8f, if (id == "fox") stripe else bodyHi)
                c.sph(px, py, 17f, 8.6f, ch.pawArgb)
                if (id in setOf("cat", "dog", "fox", "tiger", "lion")) {
                    c.sph(px, py + 1.2f, 24f, 3.3f, PINK_PAD_ARGB, flat = true)
                }
            }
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
