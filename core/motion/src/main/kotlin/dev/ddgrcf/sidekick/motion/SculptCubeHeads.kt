package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PINK_PAD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.PUPIL_DARK_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.TONGUE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import kotlin.math.*

/**
 * 第四批：9 只超大号「方块大头」纯头颅玩偶（槽位 27..35）：
 * 方头机宝、方头猫猫、方头电视、方头柴犬、方头青蛙、方头熊猫、方头极客、方头果冻、方头小王。
 *
 * 没有繁琐躯干与细小四肢，整幅 384×384 画布全给一颗厚重圆润棱角的大方块脑袋与超大发光表情，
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

    /** 竹叶和果冻芽从各自的头顶生长，叶柄与叶片始终相连。 */
    private fun drawSprig(c: Canvas, pose: StackPose, baseY: Float, color: Int, flex: Float, ch: PixelCharacter) {
        val angle = (pose.earLag - pose.neck + pose.reach * 0.35f + sin(pose.animSec * 2.7f) * 0.14f) * flex
        val length = 17f + 13f * ch.form.reach
        val x = length * sin(angle)
        val y = baseY - length * cos(angle)
        c.box(x * 0.5f, (baseY + y) * 0.5f, 0f, 2.8f, 1f + length * 0.5f, 2.8f, color, rotZ = angle)
        val k = ch.form.crest
        if (k > 0f) {
            c.box(x - 8f * k, y + 3f, 0f, 10f * k, 5f * k, 4f * k, color, rotZ = angle + 0.44f)
            c.jewel(x, y - 4f, 4f, 5f * k, 7f * k, HEART_ARGB)
        }
        val blade = -0.35f + angle * 0.75f
        c.box(x + 7f * cos(blade), y + 7f * sin(blade), 0f, 9f, 4f, 4.2f, color, rotZ = blade)
    }

    // 1. 方头机宝（head_bot）
    private fun drawHeadBot(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.76f)
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 2.0f) * 1.1f

        c.bevel.draw(c, 0f, 4f + bob, 0f, 44f, 38f, 38f, head, topCol = hi)
        c.glass(0f, 5f + bob, 38.4f, 35f, 26f, 2.8f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (s in -1..1 step 2) for (v in -1..1 step 2) {
            c.rivet(s * 38f, 4f + bob + 31f * v, 38f, 2.4f, hi)
        }
        // 厚重双侧耳罩
        for (sd in -1..1 step 2) {
            c.box(sd * 49f, 6f + bob, 0f, 8.2f, 16f, 18f, visor)
            for (i in -1..1) c.faceRect(sd * 49f, 6f + bob + i * 5f, 18.4f, 3f, 1f, eye)
            c.box(sd * 57.5f, 6f + bob, 0f, 2.8f, 7.5f, 7.5f, eye, flat = true)
        }
        // 双发光短天线
        for (sd in -1..1 step 2) {
            c.headRig.antenna(c, pose, sd, bob, visor, if (sd < 0) eye else accent, tv = false, form = ch.form)
        }
        c.blockEyes(pose, 2f + bob, 42.2f, eye, spread = 16.5f, sz = 7.4f, blush = true)
        c.screenMouth(pose, pose.gazeX * 1.5f, 18f + bob, 42.2f, 9f, if (pose.surprisedMouth) YELLOW_ARGB else eye)
    }

    // 2. 方头猫猫（head_kitty）
    private fun drawHeadKitty(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 1.10f)
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val trim = ch.paletteArgb[5]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 2.2f) * 1.2f

        c.bevel.draw(c, 0f, 6f + bob, 0f, 44f, 36f, 36f, body, topCol = hi)
        c.glass(0f, 7f + bob, 36.4f, 34f, 24f, 2.4f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (i in -1..1) c.faceRect(i * 6.4f, -24f + bob, 36.5f, 1.7f, 3.8f - kotlin.math.abs(i) * 1.4f, trim)
        // 阶梯厚重三角猫耳
        for (sd in -1..1 step 2) {
            c.headRig.ear(c, pose, sd, bob, body, trim, cat = true, form = ch.form)
            val whisker = 8f + bob - pose.handLift(sd) * 0.8f
            val flare = 0.12f + pose.reach * 0.20f
            c.box(sd * 48f, whisker, 26f, 7f, 1.7f, 1.7f, OUTLINE_ARGB, rotZ = -sd * flare)
            c.box(sd * 48f, whisker + 8f, 26f, 7f, 1.7f, 1.7f, OUTLINE_ARGB, rotZ = sd * flare)
        }
        c.blockEyes(pose, 3f + bob, 40.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        c.anchors.place(c, "mouth", 0f, 17f + bob, 40.2f)
        if (pose.surprisedMouth) {
            c.screenMouth(pose, 0f, 19f + bob, 40.2f, 7.5f, trim)
        } else {
            c.faceRect(-5f, 16.5f + bob, 40.2f, 3f, 2.6f, trim)
            c.faceRect(5f, 16.5f + bob, 40.2f, 3f, 2.6f, trim)
        }
        c.faceRect(0f, 12f + bob, 40.8f, 3.2f, 2.2f, accent)
    }

    // 3. 方头电视（head_tv）
    private fun drawHeadTv(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.70f)
        val head = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val accent = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 1.8f) * 0.8f

        c.bevel.draw(c, 0f, 6f + bob, 0f, 47f, 37f, 38f, head, topCol = hi)
        c.glass(-6f, 6f + bob, 38.4f, 31f, 25f, 2.8f, SCREEN_BG_ARGB, bevel = 1.55f)
        for (i in -1..1) c.faceRect(35f + i * 5f, -19f + bob, 38.4f, 1.4f, 1.4f, if (i == 1) eye else visor)
        for (s in -1..1 step 2) c.rivet(-41f, 6f + bob + s * 30f, 38f, 2.3f, hi)
        // 扫描线
        val scanY = -12f + bob + ((t * 32f) % 34f)
        c.faceRect(-6f, scanY, 41.8f, 28f, 1.5f, mix(SCREEN_BG_ARGB, WHITE_ARGB, 0.24f))
        // 右侧厚实旋钮
        c.box(35f, -6f + bob, 39.2f, 6.2f, 6.2f, 3.2f, accent)
        c.box(35f, 9f + bob, 39.2f, 6.2f, 6.2f, 3.2f, visor)
        val dial = (pose.gazeX * 0.5f + pose.neck * 1.5f).coerceIn(-1.2f, 1.2f)
        c.box(35f, -6f + bob, 42.6f, 1.5f, 4.3f, 0.7f, WHITE_ARGB, rotZ = dial)
        c.faceRect(35f, 9f + bob, 42.8f, 3.2f, 1.6f, eye)
        c.faceRect(35f, 22f + bob, 39.6f, 6.5f, 1.8f, OUTLINE_ARGB)
        c.faceRect(35f, 27f + bob, 39.6f, 6.5f, 1.8f, OUTLINE_ARGB)
        // V 型兔耳天线
        for (sd in -1..1 step 2) {
            c.headRig.antenna(c, pose, sd, bob, visor, if (sd < 0) accent else YELLOW_ARGB, tv = true, form = ch.form)
        }
        c.blockEyes(pose, 3f + bob, 42.4f, eye, spread = 14f, sz = 6.8f, cx = -6f, cheek = 23.5f)
        c.screenMouth(pose, -6f + pose.gazeX, 18f + bob, 42.4f, 9f, eye)
    }

    // 4. 方头柴犬（head_shiba）
    private fun drawHeadShiba(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 1.14f)
        val fur = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val cream = ch.paletteArgb[9]
        val dark = ch.paletteArgb[8]; val eye = PUPIL_DARK_ARGB
        val bob = -pose.airborne * 4.2f + sin(t * 2.3f) * 0.85f

        c.bevel.draw(c, 0f, 6f + bob, 0f, 44f, 37f, 37f, fur, topCol = hi)
        // 下眼睑和眉豆之间留出视线上下移动的空间，腮红落在奶油面颊上。
        c.box(0f, 23f + bob, 34f, 38f, 15f, 6f, cream)
        val muzzle = 45f + pose.reach * 4f + pose.focus * 1.5f
        c.bevel.draw(c, 0f, 18f + bob, muzzle - 6f, 15f, 10f, 6f, cream, bevel = 2.3f)
        for (s in -1..1 step 2) for (i in 0..1) {
            c.faceRect(s * (7.5f + i * 3.6f), 18f + bob - i * 2f, muzzle + 0.4f, 0.84f, 0.84f, fur)
        }
        for (sd in -1..1 step 2) {
            c.headRig.ear(c, pose, sd, bob, fur, cream, cat = false, form = ch.form)
            val brow = -17f + bob - pose.handLift(sd) * 0.6f - pose.gazeZ
            c.faceRect(sd * 17f, brow, 38.2f, 5f, 3f, cream)
        }
        c.blockEyes(pose, bob - 4f, 38.6f, eye, spread = 17f, sz = 6.4f, blush = true,
            gazeLimit = 5f, cheek = 26f, cheekY = 14f + bob, cheekZ = 40.8f)
        c.box(0f, 13f + bob, muzzle, 6.2f, 4.4f, 3.5f, dark)
        c.anchors.place(c, "mouth", 0f, 20f + bob, muzzle + 1f)
        c.faceRect(0f, 20f + bob, muzzle + 1f, 8.4f, 2.1f, dark)
        val tongue = pose.resting(4.4f + sin(t * 6f) * 0.8f + pose.excitement * 1.8f + pose.reach * 1.2f, 0f)
        if (tongue > 0.2f) {
            c.box(0f, 20f + bob + tongue, muzzle + 1.8f, 5.2f, tongue, 1.6f, TONGUE_ARGB)
        }
    }

    // 5. 方头青蛙（head_frog）：超强弹跳派 + 扁趴困觉
    private fun drawHeadFrog(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.82f)
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val belly = ch.paletteArgb[9]
        val eye = PUPIL_DARK_ARGB
        val bob = pose.resting(pose.compress * 4f - pose.airborne * 4f, 8f + sin(t * 1.5f) * 1.8f)
        val height = pose.resting(32f, 26f)
        c.bevel.draw(c, 0f, 12f + bob, 0f, 48f, height, 38f, body, topCol = hi)
        c.box(0f, pose.resting(28f, 24f) + bob, 36.2f, 38f, pose.resting(12f, 10f), 4.2f, belly)
        for (s in -1..1 step 2) for (i in 0..2) {
            c.faceRect(s * (30f + i * 5f), bob - 6f + (i % 2) * 6f, 38.5f, 2.2f, 2.2f, hi)
        }
        // 眼座向前探出时抬高，落地时收进头壳，两侧独立跟随侧倾。
        val gx = (pose.gazeX * 3f).coerceIn(-4.2f, 4.2f)
        val gz = (pose.gazeZ * 2.2f).coerceIn(-3.6f, 3.6f)
        val baseY = pose.resting(-30f, -22f) - 7f * ch.form.reach + bob + pose.compress * 3f - pose.airborne * 2.6f
        val baseZ = 10f + pose.reach * 6f
        c.anchors.face(c, gx, baseY - gz, baseZ + 19.2f, 25f, 0f, 14f + bob, 40.8f)
        for (sd in -1..1 step 2) {
            val y = baseY - sd * pose.balanceX * 2f
            val x = sd * 25f
            c.box(x, y + 3.5f * ch.form.reach, baseZ, 16f + 2f * ch.form.softness,
                pose.resting(15f, 11f) + 3.5f * ch.form.reach, 16f, body, topCol = hi)
            if (ch.form.crest > 0f) {
                val k = ch.form.crest
                c.box(x + sd * 13f, y - 9f, baseZ, 4f * k, 10f * k, 5f * k, hi, rotZ = sd * 0.46f)
            }
            c.box(x, y, baseZ + 16.4f, 11.5f, pose.resting(11.5f, 8f), 2.2f, WHITE_ARGB)
            c.blockEye(pose, x + gx, y - gz, baseZ + 19.2f, 6.4f, eye, sd)
            c.anchors.place(c, if (sd < 0) "eyeL" else "eyeR", x + gx, y - gz, baseZ + 19.2f)
            c.faceRect(sd * 32f, 12f + bob, 40.6f, 7.5f, 4.2f, if (pose.blushBoost) HEART_ARGB else PINK_PAD_ARGB)
        }
        // 超治愈宽青蛙嘴 + 精致小鼻孔
        c.faceRect(-6f, 4f + bob, 40.8f, 2.0f, 1.8f, OUTLINE_ARGB)
        c.faceRect(6f, 4f + bob, 40.8f, 2.0f, 1.8f, OUTLINE_ARGB)
        val jaw = if (pose.surprisedMouth) 5.5f else pose.excitement * 3f + pose.airborne * 2f
        val width = pose.resting(18f, 11f) - jaw
        c.faceRect(0f, 14f + bob + jaw * 0.55f, 40.8f, width, 2.6f + jaw, OUTLINE_ARGB)
        if (jaw > 1f) c.faceRect(0f, 15f + bob + jaw, 41.2f, 6f, jaw * 0.54f, TONGUE_ARGB)
        for (sd in -1..1 step 2) c.faceRect(sd * width, 11f + bob, 40.8f, 3f, 3f, OUTLINE_ARGB)
    }

    // 6. 方头熊猫（head_panda）：安静瞌睡派（打盹点头斜靠！）
    private fun drawHeadPanda(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.74f, nod = -pose.rest * (0.08f + sin(t * 1.3f) * 0.07f))
        val white = ch.paletteArgb[1]; val dark = ch.paletteArgb[8]; val leaf = ch.paletteArgb[7]
        val eye = ch.eyeArgb
        val bob = pose.resting(sin(t * 1.6f) * 0.8f, 6f + sin(t * 1.3f) * 2.4f)

        c.bevel.draw(c, 0f, 6f + bob, 0f, 45f, 37f, 37f, white, topCol = WHITE_ARGB)
        for (sd in -1..1 step 2) {
            val listen = if (sd < 0) pose.earLeft else pose.earRight
            val earY = -36f + bob + pose.rest * 5f - listen * 5.5f
            c.bevel.draw(c, sd * 34f, earY, 0f, 13.5f + ch.form.softness * 4f, 12f + ch.form.softness * 3f, 13f, dark, bevel = 4.5f,
                rotZ = sd * (0.16f + pose.reach * 0.24f))
            c.bevel.draw(c, sd * 34f, earY, 12f, 7.4f, 6f, 1.8f, mix(dark, HEART_ARGB, 0.54f),
                bevel = 1.7f, rotZ = sd * (0.16f + pose.reach * 0.24f))
            c.anchors.place(c, if (sd < 0) "earL" else "earR", sd * 34f, earY, 0f)
            c.bevel.draw(c, sd * 18f, bob, 37.4f, 12.5f, 11.5f, 2.8f, dark, bevel = 2.2f, rotZ = sd * 0.15f)
        }
        drawSprig(c, pose, bob - 29f, leaf, 0.42f, ch)
        c.blockEyes(pose, bob, 41f, eye, spread = 18f, sz = 5.8f, blush = true, gazeLimit = 4f,
            cheek = 33f, cheekY = 15f + bob, cheekZ = 38f)
        c.box(0f, 14f + bob, 39.2f, 5.6f, 3.8f, 2.8f, dark)
        c.anchors.place(c, "mouth", 0f, 21f + bob, 39f)
        if (pose.surprisedMouth) c.faceRect(0f, 23f + bob, 39f, 4f, 4.5f, dark)
        for (sd in -1..1 step 2) {
            c.faceRect(sd * 4f, 21f + bob, 39f, 3.5f, 2.3f, dark)
            c.faceRect(sd * 8.4f, 19f + bob, 39f, 1.8f, 1.8f, dark)
        }
    }

    // 7. 方头极客（head_dev）
    private fun drawHeadDev(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.65f)
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val visor = ch.paletteArgb[6]
        val frame = ch.paletteArgb[7]; val eye = ch.eyeArgb
        val bob = sin(t * 2.1f) * 0.65f

        c.bevel.draw(c, 0f, 5f + bob, 0f, 44f, 37f, 36f, body, topCol = hi)
        c.glass(0f, 5f + bob, 36.4f, 34f, 25f, 2.4f, SCREEN_BG_ARGB, bevel = 1.55f)
        // 发光耳机罩
        for (sd in -1..1 step 2) {
            val listen = if (sd < 0) pose.earLeft else pose.earRight
            val earY = 4f + bob - 5f * listen
            c.box(sd * 44f, -20f + bob, 0f, 3.2f, 16f, 7f, visor)
            c.box(sd * 49f, earY, 0f, 7.5f + ch.form.strength * 4f, 17f + 6f * ch.form.softness, 17f, visor)
            val mast = ch.form.reach * 14f
            if (mast > 0f) {
                c.box(sd * 40f, -34f + bob - mast * 0.5f, 0f, 2.6f, mast * 0.55f, 3f, visor)
                c.box(sd * 40f, -34f + bob - mast, 0f, 4f, 3f, 4f, eye)
            }
            c.rivet(sd * 49f, earY - 10f, 17f, 2.5f, hi)
            for (i in 0..2) c.faceRect(sd * 49f, earY + 1f + i * 4f, 17.5f, 3.4f, 1f, eye)
            c.box(sd * 57f, earY, 0f, 2.2f, 6f, 6f, eye, flat = true)
            c.anchors.place(c, if (sd < 0) "earL" else "earR", sd * 49f, earY, 0f)
        }
        c.box(0f, -35f + bob, 0f, 45f, 5.5f, 12f, visor)
        // 头梁中央小状态指示灯
        c.glowSph(0f, -35f + bob, 13f, 6.5f, MINT_ARGB, 0.45f)
        c.faceRect(0f, -35f + bob, 13.4f, 6.5f, 2.4f, MINT_ARGB)
        // 镜框在专注时上推，困倦或前探时下滑，镜片与眼睛保持同一中心。
        val frameY = bob - pose.focus * 1.8f + pose.rest * 3.6f + pose.reach * 2.2f
        for (sd in -1..1 step 2) {
            c.box(sd * 17f, frameY, 39.6f, 13.5f, 11.5f, 2.6f, frame)
            c.glass(sd * 17f, frameY, 42.6f, 10.4f, 8.8f, 1.4f, SCREEN_BG_ARGB, bevel = 1.2f)
        }
        c.box(0f, frameY - 1f, 40.2f, 5.5f, 3f, 2.2f, frame)
        c.blockEyes(pose, frameY, 44.6f, eye, spread = 17f, sz = 5.2f, gazeLimit = 3.5f, vertical = 1.7f)
        // 命令行光标在观察时闪烁，合眼时停下。
        val mouthY = 20f + bob
        if (pose.surprisedMouth || pose.mood == "done" || pose.mood == "stopped") {
            c.screenMouth(pose, 0f, mouthY, 40.2f, 8.4f, eye)
        } else {
            c.anchors.place(c, "mouth", 0f, mouthY, 40.2f)
            if ((t * 2.4f).toInt() % 2 == 0) c.faceRect(6f, mouthY + 1f, 40.2f, 6f, 2.1f, MINT_ARGB)
            c.faceRect(-9f, mouthY - 3f, 40.2f, 2.6f, 1.8f, eye)
            c.faceRect(-5f, mouthY, 40.2f, 2.6f, 1.8f, eye)
            c.faceRect(-9f, mouthY + 3f, 40.2f, 2.6f, 1.8f, eye)
        }
    }

    // 8. 方头果冻（head_slime）：超弹力果冻方块，打盹时融化成软软小布丁！
    private fun drawHeadSlime(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.94f)
        val jelly = ch.paletteArgb[1]; val core = ch.paletteArgb[7]; val glow = ch.eyeArgb
        val sq = pose.resting(1f + sin(t * 2.2f) * 0.025f + pose.compress * 0.11f - pose.airborne * 0.06f, 1.18f + sin(t * 1.5f) * 0.04f)
        val bob = pose.resting(40f - 40f / sq - pose.airborne * 6f, 12f)

        // 内部发光爱心核心（先画，透出果冻！）
        c.glowSph(0f, 6f + bob, 0f, 32f, core, 0.56f)
        c.box(0f, 6f + bob, 0f, 15f, 15f, 15f, core, topCol = WHITE_ARGB, flat = true)

        // 半透明 Q 弹大果冻方块外壳 + 晶莹果冻光泽气泡
        c.alphaEllip(0f, 6f + bob, 0f, 46f * sq, 40f / sq, 40f, jelly, rimCol = glow, alpha = 0.52f, rimBoost = 0.36f)
        c.bevel.draw(c, 0f, 6f + bob, 0f, 41f * sq, 35f / sq, 35f, mix(jelly, glow, 0.25f), topCol = WHITE_ARGB)
        c.glowSph(-22f, -12f + bob, 32f, 11f, WHITE_ARGB, 0.35f)
        for (i in 0..2) {
            val x = (23f + i * 5f) * sq
            val y = bob - (19f - i * 5f + sin(t * 2.5f + i)) / sq
            val r = 3.4f - i * 0.84f
            c.sph(x, y, 35f, r, mix(jelly, WHITE_ARGB, 0.52f))
            c.sph(x - r * 0.3f, y - r * 0.3f, 35f + r, r * 0.34f, WHITE_ARGB, flat = true)
        }
        val glintY = 6f + bob - 23f / sq
        val glintX = -18f * sq - pose.earLag * 4f
        c.faceRect(glintX, glintY, 37.8f, 12f, 3.2f, WHITE_ARGB)
        c.faceRect(glintX + 18f, glintY, 37.8f, 3.2f, 3.2f, WHITE_ARGB)
        val bubbleY = 6f + bob + 17f / sq + sin(t * 2.4f) * 1.4f
        c.faceRect(26f * sq, bubbleY, 37.8f, 3.7f, 3.7f, mix(jelly, WHITE_ARGB, 0.65f))
        c.faceRect(20f * sq, bubbleY + 5f, 37.8f, 2.6f, 2.6f, WHITE_ARGB)
        drawSprig(c, pose, 8f + bob - 35f / sq, MINT_ARGB, 0.65f, ch)
        c.blockEyes(pose, 3f + bob, 38.6f, PUPIL_DARK_ARGB, spread = 16f * sq, sz = 6.8f, blush = true)
        c.screenMouth(pose, 0f, 18f + bob, 38.6f, 7.4f, OUTLINE_ARGB, TONGUE_ARGB)
    }

    // 9. 方头小王（head_king）：皇冠宝石方头 + 绕身金星块
    private fun drawHeadKing(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        c.turnBlockHead(pose, 0.48f, nod = pose.excitement * 0.08f)
        val body = ch.paletteArgb[1]; val hi = ch.paletteArgb[2]; val crown = ch.paletteArgb[7]
        val gem = ch.paletteArgb[5]; val eye = ch.eyeArgb
        val bob = sin(t * 1.7f) * 0.7f

        c.bevel.draw(c, 0f, 8f + bob, 0f, 44f, 36f, 37f, body, topCol = hi)
        c.glass(0f, 9f + bob, 37.4f, 34f, 24f, 2.6f, SCREEN_BG_ARGB, bevel = 1.55f)
        // 较高的中央冠齿与突出的红宝石在小尺寸下保留轮廓。
        val crownX = pose.earLag * 3f
        val crownY = -34f + bob + pose.compress * 2.5f - pose.reach * 1.8f
        c.box(crownX, crownY, 2f, 32f, 9.5f, 26f, crown, topCol = YELLOW_ARGB)
        for (i in -1..1) {
            val high = if (i == 0) 3.6f + ch.form.reach * 5f else ch.form.strength * 3f
            val k = ch.form.crest
            if (k > 0f) c.jewel(crownX + i * 23f, crownY - 18f - high, 12.4f,
                4.6f * k, 6f * k, gem)
            c.box(crownX + i * 23f, crownY - 14f - high, 4f, 7.8f, 8.2f + high, 8.2f, crown, topCol = YELLOW_ARGB)
            if (i == 0) {
                c.box(crownX, crownY - 1f, 28.6f, 5.6f, 5.6f, 1f, YELLOW_ARGB, rotZ = 0.785f)
                c.jewel(crownX, crownY - 1f, 29.8f, 6f, 6.6f, gem)
            } else {
                c.jewel(crownX + i * 22f, crownY, 28.4f, 3.8f, 4.6f, YELLOW_ARGB)
                c.box(crownX + i * 15f, crownY + 6f, 28.5f, 14.8f, 1f, 0.8f, YELLOW_ARGB)
            }
        }
        for (k in 0..1) {
            val a = pose.orbitSec * 2f + k * PI.toFloat()
            val radius = 58f + pose.reach * 5f - pose.rest * 7f
            c.box(cos(a) * radius, 4f + bob + sin(a * 2f) * 14f, sin(a) * 30f, 5.5f, 5.5f, 5.5f,
                YELLOW_ARGB, rotX = a, rotY = a * 1.2f, flat = true)
        }
        c.blockEyes(pose, 6f + bob, 41.2f, eye, spread = 16.5f, sz = 7.0f, blush = true)
        c.screenMouth(pose, 0f, 21f + bob, 41.2f, 9f, YELLOW_ARGB)
    }
}
