package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PINK_PAD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/**
 * 第四批：9 只超大号「方块大头」纯头颅玩偶（槽位 27..35）：
 * 方头机宝、方头猫猫、方头电视、方头柴犬、方头青蛙、方头熊猫、方头极客、方头果冻、方头小王。
 *
 * 没有繁琐躯干与细小四肢，整幅 256×256 画布全给一颗厚重圆润棱角的大方块脑袋与超大发光表情，
 * 在手机顶栏 42–44dp 下辨识度拉满、Q 弹可爱！统一采用全局单调时钟 `pose.animSec`。
 */
internal object SculptCubeHeads {

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val t = pose.animSec
        when (ch.id) {
            "head_bot" -> drawHeadBot(c, ch, pose, t)
            "head_kitty" -> drawHeadKitty(c, ch, pose, t)
            "head_tv" -> drawHeadTv(c, ch, pose, t)
            "head_shiba" -> drawHeadShiba(c, ch, pose, t)
            "head_frog" -> drawHeadFrog(c, ch, pose, t)
            "head_panda" -> drawHeadPanda(c, ch, pose, t)
            "head_dev" -> drawHeadDev(c, ch, pose, t)
            "head_slime" -> drawHeadSlime(c, ch, pose, t)
            "head_king" -> drawHeadKing(c, ch, pose, t)
            else -> drawHeadBot(c, ch, pose, t)
        }
    }

    /** 超大号清晰像素眼（保证在小尺寸下依然一眼可读、绝无深度遮挡）。 */
    private fun bigEyes(
        c: Canvas, pose: StackPose,
        ey: Float, ez: Float, eyeCol: Int,
        spread: Float = 17f, sz: Float = 7.4f, blush: Boolean = true,
    ) {
        val gx = pose.gazeX * 3.8f
        val gz = -pose.gazeZ * 2.8f
        val y = ey + gz
        for (sd in intArrayOf(-1, 1)) {
            val ex = sd * spread + gx
            when {
                pose.blink || pose.mood == "stopped" -> {
                    c.faceRect(ex, y, ez, sz * 1.15f, 2.4f, eyeCol)
                }
                pose.loveEyes -> {
                    c.faceRect(ex - 3.4f, y - 2.2f, ez, 3.6f, 3.6f, HEART_ARGB)
                    c.faceRect(ex + 3.4f, y - 2.2f, ez, 3.6f, 3.6f, HEART_ARGB)
                    c.faceRect(ex, y + 2.2f, ez, 4.4f, 3.8f, HEART_ARGB)
                }
                pose.dizzy -> {
                    c.faceRect(ex - 3.8f, y - 3.8f, ez, 2.8f, 2.8f, WHITE_ARGB)
                    c.faceRect(ex + 3.8f, y + 3.8f, ez, 2.8f, 2.8f, WHITE_ARGB)
                    c.faceRect(ex + 3.8f, y - 3.8f, ez, 2.8f, 2.8f, WHITE_ARGB)
                    c.faceRect(ex - 3.8f, y + 3.8f, ez, 2.8f, 2.8f, WHITE_ARGB)
                }
                pose.cryEyes -> {
                    c.faceRect(ex, y, ez, sz, sz, SKY_ARGB)
                    c.faceRect(ex, y + sz + 7f, ez, 3.0f, 7f, SKY_ARGB)
                }
                else -> {
                    c.faceRect(ex, y, ez, sz, sz * 1.06f, eyeCol)
                    c.faceRect(ex - 2.4f, y - 2.8f, ez + 0.5f, 2.6f, 2.6f, WHITE_ARGB)
                }
            }
            if (blush || pose.blushBoost) {
                val br = if (pose.blushBoost) 5.8f else 4.2f
                c.faceRect(sd * (spread + 11f), y + 11.5f, ez, br, 2.6f, if (pose.blushBoost) HEART_ARGB else PINK_PAD_ARGB)
            }
        }
    }

    // 1. 方头机宝（head_bot）
    private fun drawHeadBot(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 3.0f) * 3.5f
        val lag = pose.earLag * 0.25f

        c.box(0f, 4f + bob, 0f, 44f, 38f, 38f, head, topCol = hi)
        c.box(0f, 5f + bob, 38.4f, 35f, 26f, 2.8f, SCREEN_BG_ARGB)
        // 厚重双侧耳罩
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 49f, 6f + bob, 0f, 8.2f, 16f, 18f, visor)
            c.box(sd * 57.5f, 6f + bob, 0f, 2.8f, 7.5f, 7.5f, eye, flat = true)
        }
        // 双发光短天线
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 19f, -43f + bob, 0f, 3.6f, 11f, 3.6f, visor, rotZ = lag * sd)
            c.box(sd * 19f + lag * 8f, -57f + bob, 0f, 7.8f, 7.8f, 7.8f, if (sd < 0) eye else accent)
            c.glowSph(sd * 19f + lag * 8f, -57f + bob, 4f, 14f, if (sd < 0) eye else accent, 0.36f)
        }
        bigEyes(c, pose, 2f + bob, 42.2f, eye, spread = 16.5f, sz = 7.4f, blush = true)
        c.faceRect(pose.gazeX * 2.5f, 17f + bob, 42.2f, 9.5f, 2.6f, if (pose.surprisedMouth) YELLOW_ARGB else eye)
    }

    // 2. 方头猫猫（head_kitty）
    private fun drawHeadKitty(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val trim = ch.paletteArgb[5]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 3.2f) * 3.0f
        val tw = sin(t * 4.8f) * 0.08f

        c.box(0f, 6f + bob, 0f, 44f, 36f, 36f, body, topCol = hi)
        c.box(0f, 7f + bob, 36.4f, 34f, 24f, 2.4f, SCREEN_BG_ARGB)
        // 阶梯厚重三角猫耳
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 27f, -38f + bob, 0f, 13.5f, 10f, 13f, body, rotZ = if (sd < 0) tw else 0f)
            c.box(sd * 29f, -50f + bob, 0f, 8.2f, 7.2f, 9.5f, body)
            c.box(sd * 27f, -39f + bob, 12.2f, 7.5f, 6.2f, 2.4f, trim)
            // 侧面方块胡须
            c.faceRect(sd * 48f, 8f + bob, 26f, 6.5f, 2.0f, OUTLINE_ARGB)
            c.faceRect(sd * 48f, 16f + bob, 26f, 6.5f, 2.0f, OUTLINE_ARGB)
        }
        bigEyes(c, pose, 3f + bob, 40.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        // 粉鼻 + w 猫嘴
        c.faceRect(0f, 12f + bob, 40.2f, 3.2f, 2.2f, accent)
        c.faceRect(-5f, 16.5f + bob, 40.2f, 3.0f, 2.6f, trim)
        c.faceRect(5f, 16.5f + bob, 40.2f, 3.0f, 2.6f, trim)
    }

    // 3. 方头电视（head_tv）
    private fun drawHeadTv(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 2.8f) * 3.0f
        val sw = sin(t * 4.2f) * 0.12f + pose.earLag * 0.2f

        c.box(0f, 6f + bob, 0f, 47f, 37f, 38f, head, topCol = hi)
        c.box(-6f, 6f + bob, 38.4f, 31f, 25f, 2.8f, SCREEN_BG_ARGB)
        // 扫描线
        val scanY = -12f + bob + ((t * 32f) % 34f)
        c.faceRect(-6f, scanY, 41.8f, 28f, 1.5f, mix(SCREEN_BG_ARGB, WHITE_ARGB, 0.24f))
        // 右侧厚实旋钮
        c.box(35f, -6f + bob, 39.2f, 6.2f, 6.2f, 3.2f, accent)
        c.box(35f, 9f + bob, 39.2f, 6.2f, 6.2f, 3.2f, visor)
        c.faceRect(35f, 22f + bob, 39.6f, 6.5f, 1.8f, OUTLINE_ARGB)
        c.faceRect(35f, 27f + bob, 39.6f, 6.5f, 1.8f, OUTLINE_ARGB)
        // V 型兔耳天线
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 16f, -45f + bob, 0f, 2.8f, 19f, 2.8f, visor, rotZ = sd * 0.42f + sw)
            c.box(sd * 25f, -62f + bob, 0f, 5.2f, 5.2f, 5.2f, if (sd < 0) accent else YELLOW_ARGB)
        }
        bigEyes(c, pose, 3f + bob, 42.4f, eye, spread = 14f, sz = 6.8f, blush = false)
        c.faceRect(-6f + pose.gazeX * 2f, 17f + bob, 42.4f, 9.5f, 2.4f, eye)
    }

    // 4. 方头柴犬（head_shiba）
    private fun drawHeadShiba(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val fur = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val cream = ch.paletteArgb[9]
        val dark = ch.paletteArgb[8]; val eye = PUPIL_DARK_ARGB
        val bob = -abs(sin(t * 4.2f)) * 4.2f

        c.box(0f, 6f + bob, 0f, 44f, 37f, 37f, fur, topCol = hi)
        // 下半部奶油脸颊
        c.box(0f, 20f + bob, 34f, 38f, 19f, 6f, cream)
        c.box(0f, 16f + bob, 39.5f, 15f, 11f, 5.5f, cream)
        // 折角三角柴耳
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 29f, -38f + bob, 0f, 13f, 10f, 12f, fur)
            c.box(sd * 31f, -49f + bob, 0f, 7.5f, 6.5f, 8.5f, fur)
            c.box(sd * 29f, -39f + bob, 11.4f, 7f, 5.8f, 2.2f, cream)
            // 可爱圆形白眉豆
            c.faceRect(sd * 16f, -13f + bob, 38.2f, 4.8f, 3.2f, cream)
        }
        bigEyes(c, pose, 0f + bob, 38.6f, eye, spread = 17f, sz = 6.2f, blush = true)
        // 黑鼻 + 吐出的粉舌头
        c.box(0f, 13f + bob, 45.2f, 6.2f, 4.4f, 3.5f, dark)
        val tongueLen = 5.5f + sin(t * 6f) * 1.5f
        c.faceRect(0f, 22f + bob, 45.5f, 5.2f, tongueLen, TONGUE_ARGB)
    }

    // 5. 方头青蛙（head_frog）：超强弹跳派 + 扁趴困觉
    private fun drawHeadFrog(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val belly = ch.paletteArgb[9]
        val eye = PUPIL_DARK_ARGB
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"
        val bob = if (sleeping) 8f + sin(t * 1.5f) * 1.8f else -abs(sin(t * 3.8f)).pow(0.72f) * 10.5f

        c.box(0f, 12f + bob, 0f, 48f, if (sleeping) 26f else 32f, 38f, body, topCol = hi)
        c.box(0f, (if (sleeping) 24f else 28f) + bob, 36.2f, 38f, if (sleeping) 10f else 12f, 4.2f, belly)
        // 顶上两颗巨大呆萌鼓眼方块
        for (sd in intArrayOf(-1, 1)) {
            val eyOff = if (sleeping) -22f else -30f
            c.box(sd * 25f, eyOff + bob, 10f, 16f, if (sleeping) 11f else 15f, 16f, body, topCol = hi)
            c.box(sd * 25f, eyOff + bob, 26.4f, 11.5f, if (sleeping) 8f else 11.5f, 2.2f, WHITE_ARGB)
            val gx = pose.gazeX * 3.0f
            val gz = -pose.gazeZ * 2.2f
            if (pose.blink || sleeping) {
                c.faceRect(sd * 25f + gx, eyOff + bob + gz, 29.2f, 7.8f, 2.2f, eye)
            } else {
                c.faceRect(sd * 25f + gx, eyOff + bob + gz, 29.2f, 6.2f, 6.2f, eye)
                c.faceRect(sd * 25f + gx - 2.2f, eyOff - 2.2f + bob + gz, 29.6f, 2.2f, 2.2f, WHITE_ARGB)
            }
            // 饱满粉红腮红块
            c.faceRect(sd * 32f, 12f + bob, 40.6f, 7.5f, 4.2f, PINK_PAD_ARGB)
        }
        // 超治愈宽青蛙嘴
        c.faceRect(0f, 14f + bob, 40.8f, 18f, 2.6f, OUTLINE_ARGB)
        c.faceRect(-18f, 11f + bob, 40.8f, 3.0f, 3.0f, OUTLINE_ARGB)
        c.faceRect(18f, 11f + bob, 40.8f, 3.0f, 3.0f, OUTLINE_ARGB)
    }

    // 6. 方头熊猫（head_panda）：安静瞌睡派（打盹点头斜靠！）
    private fun drawHeadPanda(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val white = ch.paletteArgb[1]; val dark = ch.paletteArgb[8]; val leaf = ch.paletteArgb[7]
        val eye = ch.eyeArgb
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"
        val nod = if (sleeping) 0.14f + sin(t * 1.3f) * 0.08f else 0f
        val bob = if (sleeping) 6f + sin(t * 1.3f) * 2.4f else sin(t * 2.4f) * 2.8f

        c.box(0f, 6f + bob, 0f, 45f, 37f, 37f, white, topCol = WHITE_ARGB, rotZ = nod)
        // 黑耳朵方块
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 34f, -36f + bob, 0f, 13.5f, 12f, 13f, dark, rotZ = nod)
            // 标志性大黑眼圈
            c.box(sd * 18f, 2f + bob, 37.4f, 12f, 11f, 2.2f, dark)
        }
        // 头顶小嫩竹叶
        c.box(0f, -36f + bob, 0f, 2.6f, 9f, 2.6f, leaf, rotZ = nod)
        c.box(8f, -45f + bob, 0f, 9f, 3.2f, 4.2f, leaf, rotZ = -0.35f + nod)
        if (sleeping) {
            for (sd in intArrayOf(-1, 1)) {
                c.faceRect(sd * 18f, 3f + bob, 40.8f, 6.2f, 1.8f, eye)
            }
        } else {
            bigEyes(c, pose, 2f + bob, 40.8f, eye, spread = 18f, sz = 5.6f, blush = true)
        }
        c.box(0f, 17f + bob, 39.2f, 6.2f, 4.0f, 2.8f, dark)
        c.faceRect(-6f, 24f + bob, 39.6f, 3.2f, 2.2f, dark)
        c.faceRect(6f, 24f + bob, 39.6f, 3.2f, 2.2f, dark)
    }

    // 7. 方头极客（head_dev）
    private fun drawHeadDev(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val frame = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = round(sin(t * 4.0f) * 2.5f)

        c.box(0f, 5f + bob, 0f, 44f, 37f, 36f, body, topCol = hi)
        c.box(0f, 5f + bob, 36.4f, 34f, 25f, 2.4f, SCREEN_BG_ARGB)
        // 发光耳机罩
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 49f, 4f + bob, 0f, 7.5f, 17f, 17f, visor)
            c.faceRect(sd * 57f, 4f + bob, 0f, 2.2f, 6f, eye)
        }
        c.box(0f, -35f + bob, 0f, 45f, 5.5f, 12f, visor)
        // 超厚潮酷黑框像素眼镜
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 17f, 0f + bob, 39.6f, 13.5f, 11.5f, 2.6f, frame)
            c.box(sd * 17f, 0f + bob, 42.6f, 9.8f, 7.8f, 1.4f, SCREEN_BG_ARGB)
        }
        c.box(0f, -1f + bob, 40.2f, 5.5f, 3.0f, 2.2f, frame)
        bigEyes(c, pose, 0f + bob, 44.6f, eye, spread = 17f, sz = 5.4f, blush = false)
        // 极客闪烁光标小嘴 `_`
        val blinkCursor = ((t * 3.0f).toInt() % 2 == 0)
        if (blinkCursor) c.faceRect(4f, 18f + bob, 40.2f, 8.5f, 2.4f, MINT_ARGB)
        c.faceRect(-7f, 16f + bob, 40.2f, 3.0f, 2.0f, eye)
        c.faceRect(-4f, 18f + bob, 40.2f, 3.0f, 2.0f, eye)
    }

    // 8. 方头果冻（head_slime）：超弹力果冻方块，打盹时融化成软软小布丁！
    private fun drawHeadSlime(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val jelly = ch.paletteArgb[1]; val core = ch.paletteArgb[7]; val glow = ch.eyeArgb
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"
        val sq = if (sleeping) 1.18f + sin(t * 1.5f) * 0.04f else 1f + sin(t * 4.4f) * 0.12f
        val bob = if (sleeping) 12f else -abs(sin(t * 4.4f)) * 9.0f

        // 内部发光爱心核心（先画，透出果冻！）
        c.glowSph(0f, 6f + bob, 0f, 32f, core, 0.56f)
        c.box(0f, 6f + bob, 0f, 15f, 15f, 15f, core, topCol = WHITE_ARGB, flat = true)

        // 半透明 Q 弹大果冻方块外壳
        c.alphaEllip(0f, 6f + bob, 0f, 46f * sq, 40f / sq, 40f, jelly, rimCol = glow, alpha = 0.52f, rimBoost = 0.36f)
        c.box(0f, 6f + bob, 0f, 41f * sq, 35f / sq, 35f, mix(jelly, glow, 0.25f), topCol = WHITE_ARGB, outlineTag = true)
        // 透明顶部高光条
        c.faceRect(-18f, -18f + bob, 37.8f, 12f, 3.2f, WHITE_ARGB)
        c.faceRect(-2f, -18f + bob, 37.8f, 4f, 3.2f, WHITE_ARGB)
        // 萌芽小嫩叶
        c.box(0f, -38f + bob, 0f, 3.0f, 8f, 3.0f, MINT_ARGB)
        c.box(8f, -45f + bob, 0f, 8f, 4.0f, 4.0f, MINT_ARGB, rotZ = -0.3f)
        bigEyes(c, pose, 4f + bob, 38.6f, PUPIL_DARK_ARGB, spread = 16f, sz = 6.8f, blush = true)
        c.faceRect(0f, 19f + bob, 38.6f, 6.5f, 2.4f, OUTLINE_ARGB)
    }

    // 9. 方头小王（head_king）：皇冠宝石方头 + 绕身金星块
    private fun drawHeadKing(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val crown = ch.paletteArgb[7]
        val gem = ch.paletteArgb[5]; val eye = ch.eyeArgb
        val bob = sin(t * 2.6f) * 3.6f

        c.box(0f, 8f + bob, 0f, 44f, 36f, 37f, body, topCol = hi)
        c.box(0f, 9f + bob, 37.4f, 34f, 24f, 2.6f, SCREEN_BG_ARGB)
        // 厚重皇家金色阶梯大皇冠 + 宝石
        c.box(0f, -34f + bob, 2f, 32f, 9.5f, 26f, crown, topCol = YELLOW_ARGB)
        for (i in -1..1) {
            c.box(i * 22f, -49f + bob, 4f, 7.8f, 8.2f, 8.2f, crown, topCol = YELLOW_ARGB)
            c.faceRect(i * 22f, -34f + bob, 28.8f, 4.2f, 4.2f, if (i == 0) gem else eye)
        }
        // 环绕旋转小金星块
        for (k in 0..1) {
            val a = t * 2.0f + k * PI.toFloat()
            c.box(cos(a) * 58f, 4f + bob + sin(a * 2f) * 14f, sin(a) * 30f, 5.5f, 5.5f, 5.5f, YELLOW_ARGB, rotX = a, rotY = a * 1.2f, flat = true)
        }
        bigEyes(c, pose, 6f + bob, 41.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        c.faceRect(0f, 21f + bob, 41.2f, 9.5f, 2.4f, YELLOW_ARGB)
    }
}
