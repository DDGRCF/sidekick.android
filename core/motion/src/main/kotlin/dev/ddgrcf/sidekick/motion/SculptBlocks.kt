package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SKY_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.WHITE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.YELLOW_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.mix
import dev.ddgrcf.sidekick.motion.SculptCanvas.shade
import kotlin.math.*

/**
 * 第三批：9 只干脆利落的 3D 方块风 / 体素机甲角色（槽位 18..26）：
 * 方块机甲、显像管君、方块骑士、方块宇航、街机小子、方块猫机、方块霸龙、方块木枭、量子魔方。
 *
 * 每一只均使用原生 6 面平直切面 3D 方块（[Canvas.box]）精雕，配合各自机械/几何专属动作律动。
 */
internal object SculptBlocks {

    fun draw(c: Canvas, ch: PixelCharacter, pose: StackPose) {
        val id = ch.id
        val t = pose.animSec
        when (id) {
            "cube_bot" -> drawCubeBot(c, ch, pose, t)
            "cube_tv" -> drawCubeTv(c, ch, pose, t)
            "cube_knight" -> drawCubeKnight(c, ch, pose, t)
            "cube_astro" -> drawCubeAstro(c, ch, pose, t)
            "cube_arcade" -> drawCubeArcade(c, ch, pose, t)
            "cube_cat" -> drawCubeCat(c, ch, pose, t)
            "cube_dino" -> drawCubeDino(c, ch, pose, t)
            "cube_owl" -> drawCubeOwl(c, ch, pose, t)
            "cube_core" -> drawCubeCore(c, ch, pose, t)
            else -> drawCubeBot(c, ch, pose, t)
        }
    }

    /** 通用 LED 方块像素表情绘制（在正面玻璃面板上干脆渲染）。 */
    private fun drawLedEyes(c: Canvas, pose: StackPose, ey: Float, ez: Float, eyeCol: Int, spread: Float = 13f, sz: Float = 5.2f) {
        val gx = pose.gazeX * 2.8f
        val gz = -pose.gazeZ * 2.0f
        val y = ey + gz
        c.anchors.face(c, gx, y, ez, spread, 0f, ey + 14f)
        for (sd in intArrayOf(-1, 1)) {
            val ex = sd * spread + gx
            when {
                pose.blink || pose.mood == "stopped" -> {
                    c.faceRect(ex, y, ez, sz * 1.15f, 1.8f, eyeCol)
                }
                pose.loveEyes -> {
                    c.faceRect(ex - 2.4f, y - 1.5f, ez, 2.5f, 2.5f, HEART_ARGB)
                    c.faceRect(ex + 2.4f, y - 1.5f, ez, 2.5f, 2.5f, HEART_ARGB)
                    c.faceRect(ex, y + 1.5f, ez, 3.0f, 2.6f, HEART_ARGB)
                }
                pose.dizzy -> {
                    c.faceRect(ex - 2.8f, y - 2.8f, ez, 2.0f, 2.0f, WHITE_ARGB)
                    c.faceRect(ex + 2.8f, y + 2.8f, ez, 2.0f, 2.0f, WHITE_ARGB)
                    c.faceRect(ex + 2.8f, y - 2.8f, ez, 2.0f, 2.0f, WHITE_ARGB)
                    c.faceRect(ex - 2.8f, y + 2.8f, ez, 2.0f, 2.0f, WHITE_ARGB)
                }
                pose.cryEyes -> {
                    c.faceRect(ex, y, ez, sz, sz, SKY_ARGB)
                    c.faceRect(ex, y + sz + 5f, ez, 2.2f, 5f, SKY_ARGB)
                }
                else -> {
                    c.displayEye(pose, ex, y, ez, sz, eyeCol, sd)
                }
            }
            if (pose.blushBoost) {
                c.faceRect(sd * (spread + 8f), y + 8f, ez, 3.5f, 2.0f, HEART_ARGB)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. 方块机甲（cube_bot）：经典复古薄荷蓝方头方脑机器人
    // -------------------------------------------------------------------------
    private fun drawCubeBot(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val head = pal[3]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = round(sin(t * 4.2f) * 2.5f)
        val armSwing = sin(t * 4.2f) * 0.30f
        val lag = pose.earLag * 0.25f

        // 双脚重型履带底座
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 15f, 54f + bob, 2f, 11.5f, 8.0f, 15.5f, visor)
            c.faceRect(sd * 15f, 54f + bob, 18.0f, 6.2f, 2.2f, eye)
        }
        // 厚重装甲躯干 + 胸口发光能量核
        c.box(0f, 29f + bob, 0f, 29f, 23f, 24f, body, topCol = hi)
        c.box(0f, 28f + bob, 24.4f, 16f, 12f, 2.4f, SCREEN_BG_ARGB)
        val pulse = 0.7f + 0.3f * sin(t * 6f)
        c.faceRect(-6f, 28f + bob, 27.6f, 4.4f, 4.4f, mix(eye, WHITE_ARGB, pulse * 0.4f))
        c.faceRect(5f, 25f + bob, 27.6f, 4.0f, 2.2f, YELLOW_ARGB)
        c.faceRect(5f, 31f + bob, 27.6f, 4.0f, 2.2f, accent)

        // 厚实方块重甲臂（独立前后摆动）
        for (sd in intArrayOf(-1, 1)) {
            val lift = (if (sd < 0) pose.pawL else pose.pawR) * 4.2f
            val rot = if (sd < 0) armSwing else -armSwing
            c.box(sd * 36f, 17f + bob, 0f, 8.2f, 8.0f, 11.5f, visor)
            c.box(sd * 40f, 32f + bob - lift, 4f, 9.2f, 14f, 11.5f, hi, rotX = rot)
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", sd * 40f, 47f + bob - lift, 6f)
            c.box(sd * 40f, 47f + bob - lift, 6f, 8.0f, 6.2f, 9.0f, visor)
        }

        // 粗颈环 + 沉稳厚方块大头 + 双侧重耳罩
        c.box(0f, 6f + bob, 0f, 14f, 5.2f, 13f, visor)
        val hy = -22f + bob
        c.box(0f, hy, 0f, 38f, 29f, 32f, head, topCol = WHITE_ARGB)
        c.box(0f, hy + 1f, 32.4f, 28f, 19f, 2.6f, SCREEN_BG_ARGB)
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 43f, hy + 2f, 0f, 7.2f, 13f, 15f, visor)
            c.box(sd * 50.5f, hy + 2f, 0f, 2.6f, 6f, 6f, eye, flat = true)
        }
        // 双天线（随惯性微摆）
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 17f, hy - 39f, 0f, 3.0f, 11f, 3.0f, visor, rotZ = lag * sd)
            c.box(sd * 17f + lag * 8f, hy - 53f, 0f, 6.5f, 6.5f, 6.5f, if (sd < 0) eye else accent)
            c.glowSph(sd * 17f + lag * 8f, hy - 53f, 4f, 12f, if (sd < 0) eye else accent, 0.35f)
        }
        drawLedEyes(c, pose, hy + 0f, 35.8f, eye, spread = 12.5f, sz = 5.4f)
        if (!pose.surprisedMouth) {
            c.faceRect(pose.gazeX * 2f, hy + 11f, 35.8f, 7.0f, 2.0f, eye)
        } else {
            c.faceRect(pose.gazeX * 2f, hy + 11f, 35.8f, 4.8f, 4.5f, eye)
        }
    }

    // -------------------------------------------------------------------------
    // 2. 显像管君（cube_tv）：复古 CRT 电视机头小机器人
    // -------------------------------------------------------------------------
    private fun drawCubeTv(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val head = pal[3]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = sin(t * 3.8f) * 3.2f

        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 13f, 54f + bob, 2f, 9.8f, 7.2f, 13f, visor)
        }
        // 厚实复古机箱身体
        c.box(0f, 32f + bob, 0f, 24f, 20f, 21f, accent, topCol = mix(accent, WHITE_ARGB, 0.2f))
        c.box(0f, 30f + bob, 21.4f, 14f, 9f, 2.0f, CREAM_ARGB)
        c.faceRect(-6f, 30f + bob, 24.2f, 2.4f, 2.4f, accent)
        c.faceRect(0f, 30f + bob, 24.2f, 2.4f, 2.4f, eye)
        c.faceRect(6f, 30f + bob, 24.2f, 2.4f, 2.4f, YELLOW_ARGB)
        // 厚实小短手
        for (sd in intArrayOf(-1, 1)) {
            val lift = (if (sd < 0) pose.pawL else pose.pawR) * 4.5f
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", sd * 31f, 32f + bob - lift, 2f)
            c.box(sd * 31f, 32f + bob - lift, 2f, 7.5f, 11.5f, 9.5f, body)
        }

        // 深机身复古 CRT 电视机头（右侧旋钮面板 + 兔耳 V 天线）
        val hy = -18f + bob
        c.box(0f, hy, 0f, 42f, 31f, 32f, head, topCol = CREAM_ARGB)
        // 内嵌电视荧幕（微偏左留出右侧旋钮区）
        c.box(-5f, hy, 32.4f, 28f, 21f, 2.4f, SCREEN_BG_ARGB)
        // 复古扫描线光泽
        val scanY = hy - 14f + ((t * 28f) % 28f)
        c.faceRect(-5f, scanY, 35.4f, 24f, 1.2f, mix(SCREEN_BG_ARGB, WHITE_ARGB, 0.22f))
        // 右侧复古旋钮 + 扬声器槽
        c.box(32f, hy - 8f, 33.0f, 5.2f, 5.2f, 2.8f, accent)
        c.box(32f, hy + 4f, 33.0f, 5.2f, 5.2f, 2.8f, visor)
        c.faceRect(32f, hy + 14f, 33.4f, 5.5f, 1.3f, OUTLINE_ARGB)
        c.faceRect(32f, hy + 18f, 33.4f, 5.5f, 1.3f, OUTLINE_ARGB)

        // 顶部 V 型兔耳金属天线
        val sw = sin(t * 4.5f) * 0.12f + pose.earLag * 0.25f
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 14f, hy - 45f, 0f, 2.4f, 18f, 2.4f, visor, rotZ = sd * 0.42f + sw)
            c.box(sd * 22f, hy - 61f, 0f, 4.4f, 4.4f, 4.4f, if (sd < 0) accent else YELLOW_ARGB)
        }
        drawLedEyes(c, pose, hy - 1f, 35.8f, eye, spread = 11f, sz = 5.2f)
        c.faceRect(-5f + pose.gazeX * 2f, hy + 10f, 35.8f, 7.8f, 2.0f, eye)
    }

    // -------------------------------------------------------------------------
    // 3. 方块骑士（cube_knight）：金冠 T 字面甲盾剑方骑
    // -------------------------------------------------------------------------
    private fun drawCubeKnight(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val armor = pal[1]; val hi = pal[2]; val visor = pal[6]
        val gold = pal[7]; val plume = pal[8]; val eye = ch.eyeArgb
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"

        // 连续五段式击剑突刺节奏（蓄力后拉 → 爆发前弓步刺剑 → 剑气停留 → 平滑收剑回架），零生硬瞬切！
        val cyc = when (pose.mood) {
            "salute", "pounce", "roar" -> (pose.elapsedSec / 1.02f).coerceIn(0f, 1f)
            else -> 0f
        }
        val coil: Float // 蓄力后仰 [0..1]
        val lunge: Float // 突刺前伸 [0..1]
        val swordRot: Float // 连续剑身角度 (0=竖持, -0.35=后蓄, +1.57=横刺)
        when {
            sleeping -> {
                coil = 0f; lunge = 0f; swordRot = PI.toFloat() * pose.rest
            }
            cyc < 0.36f -> { // 持剑守卫
                coil = 0f; lunge = 0f; swordRot = PI.toFloat() * pose.rest
            }
            cyc < 0.52f -> { // 蓄力后拉 + 微蹲压低重心
                val u = (cyc - 0.36f) / 0.16f
                val e = u * u * (3f - 2f * u)
                coil = e; lunge = 0f; swordRot = -0.45f * e
            }
            cyc < 0.64f -> { // 爆发突刺！身体前弓、剑身平滑抡至水平前刺
                val u = (cyc - 0.52f) / 0.12f
                val e = 1f - (1f - u) * (1f - u) * (1f - u)
                coil = 1f - e; lunge = e; swordRot = -0.45f + (1.57f + 0.45f) * e
            }
            cyc < 0.78f -> { // 破空突刺定格 + 剑气微颤
                coil = 0f; lunge = 1f; swordRot = 1.57f + sin(t * 22f) * 0.03f
            }
            else -> { // 优雅顺弧回收至守卫姿态
                val u = (cyc - 0.78f) / 0.22f
                val e = u * u * (3f - 2f * u)
                coil = 0f; lunge = 1f - e; swordRot = 1.57f * (1f - e)
            }
        }
        val bob = when {
            sleeping -> 2.5f + sin(t * 1.6f) * 1.4f
            else -> coil * 4.5f - lunge * 2.0f - abs(sin(t * 3.2f)) * 2.6f
        }
        val leanX = lunge * 9f - coil * 5f
        // 镜头随突刺向剑尖偏移，收剑后回到原位。
        if (lunge > 0f) {
            c.ox -= c.m00 * c.sx * lunge * 18f
            c.anchors.reset(c)
        }

        for (sd in intArrayOf(-1, 1)) {
            val footShift = if (sd > 0) lunge * 6f else -lunge * 4f
            c.box(sd * 14f + footShift, 54f + bob, 2f, 10.5f, 8.2f, 14f, visor)
        }
        // 重装胸铠 + 随突刺甩起的披风
        c.box(-leanX * 0.6f, 30f + bob, -23f, 26f, 24f, 4.5f, plume, rotZ = lunge * 0.22f - coil * 0.08f)
        c.box(leanX * 0.5f, 29f + bob, 0f, 28f, 22f, 22f, armor, topCol = hi, rotZ = lunge * 0.10f - coil * 0.08f)
        c.faceRect(leanX * 0.5f, 27f + bob, 22.8f, 4.5f, 15f, gold)
        c.faceRect(leanX * 0.5f, 24f + bob, 22.8f, 18f, 3.8f, gold)
        for (sd in intArrayOf(-1, 1)) {
            c.box(leanX * 0.5f + sd * 35f, 16f + bob, 0f, 12f, 10.5f, 15f, hi, topCol = gold)
        }

        // 左手：盾牌（突刺时略向后护侧收稳平衡）
        val shX = -42f + coil * 6f - lunge * 4f
        val shZ = 14f + coil * 8f - lunge * 4f
        c.box(shX, 32f + bob, shZ, 14.5f, 18.5f, 6.2f, armor)
        c.faceRect(shX, 32f + bob, shZ + 7.0f, 10f, 14f, gold)
        c.faceRect(shX, 32f + bob, shZ + 7.6f, 5.5f, 9.5f, armor)
        c.faceRect(shX, 32f + bob, shZ + 8.2f, 2.8f, 5.2f, eye)

        // 右手：平滑连续旋转重剑（手腕支点实时随蓄力/突刺平滑移动！）
        val hx = 40f - coil * 10f + lunge * 16f
        val hyHand = pose.resting(24f + coil * 4f - lunge * 2f, 14f) + bob
        val hzHand = 14f + lunge * 8f
        c.anchors.place(c, "pawL", shX, 32f + bob, shZ)
        c.anchors.place(c, "pawR", hx, hyHand, hzHand)
        val sinR = sin(swordRot)
        val cosR = cos(swordRot)
        // 护手与剑身沿 (sinR, -cosR) 方向平滑连续伸展！
        c.box(hx, hyHand, hzHand, 6.2f, 6.2f, 7.2f, gold)
        c.box(hx + sinR * 10f, hyHand - cosR * 10f, hzHand, 10.0f, 3.2f, 3.8f, gold, rotZ = swordRot)
        val bladeLen = pose.resting(22f, 20f)
        val bx = hx + sinR * (10f + bladeLen)
        val by = hyHand - cosR * (10f + bladeLen)
        c.box(bx, by, hzHand, 4.6f, bladeLen, 2.8f, if (sleeping) mix(eye, armor, 0.35f) else eye, topCol = WHITE_ARGB, flat = !sleeping, rotZ = swordRot)
        if (lunge > 0.35f) {
            val tipX = hx + sinR * (10f + bladeLen * 2f)
            val tipY = hyHand - cosR * (10f + bladeLen * 2f)
            c.glowSph(tipX, tipY, hzHand + 2f, 15f * lunge, eye, 0.45f * lunge)
            c.faceRect(tipX - 8f, tipY, hzHand + 4f, 15f * lunge, 1.8f, WHITE_ARGB)
        }

        // T 字重装头盔 + 羽冠
        val hy = -22f + bob + if (sleeping) 3f else 0f
        if (sleeping) c.anchors.face(c, 0f, hy - 2f, 34.4f, 12.5f)
        c.box(leanX * 0.6f, hy, 0f, 33f, 28f, 30f, armor, topCol = hi)
        c.box(leanX * 0.6f, hy - 2f, 30.4f, 25f, 7.5f, 2.4f, SCREEN_BG_ARGB)
        c.box(leanX * 0.6f, hy + 9f, 30.4f, 6.0f, 11.5f, 2.4f, SCREEN_BG_ARGB)
        c.box(leanX * 0.6f, hy - 21f, 29.2f, 34f, 4.5f, 5.2f, gold)
        c.box(leanX * 0.6f, hy - 35f, 2f, 6.5f, 8.5f, 18f, plume)
        c.box(leanX * 0.6f, hy - 44f, -6f, 5.8f, 6.5f, 14f, mix(plume, YELLOW_ARGB, 0.25f))
        if (sleeping) {
            for (sd in intArrayOf(-1, 1)) c.faceRect(leanX * 0.6f + sd * 12.5f, hy - 1f, 34.4f, 5.2f, 1.8f, mix(eye, WHITE_ARGB, 0.25f))
        } else {
            drawLedEyes(c, pose, hy - 2f, 34.4f, eye, spread = 12.5f, sz = 4.8f)
        }
    }

    // -------------------------------------------------------------------------
    // 4. 方块宇航（cube_astro）：失重漂浮金色面罩太空方宝
    // -------------------------------------------------------------------------
    private fun drawCubeAstro(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val suit = pal[1]; val trim = pal[7]; val pack = pal[6]; val visor = pal[8]
        val eye = ch.eyeArgb
        val bob = sin(t * 2.6f) * 6.5f - 4f
        val roll = sin(t * 1.4f) * 0.08f

        // 背后厚重喷射氧气方包 + 推进器微光
        c.box(0f, 28f + bob, -25f, 25f, 24f, 14f, pack, topCol = suit)
        for (sd in intArrayOf(-1, 1)) {
            val fl = 8f + sin(t * 14f + sd) * 3f
            c.box(sd * 12f, 52f + bob, -25f, 7.2f, 4.8f, 7.5f, trim)
            c.glowSph(sd * 12f, 58f + bob + fl * 0.5f, -25f, 12f, MINT_ARGB, 0.55f)
            c.box(sd * 12f, 58f + bob + fl * 0.4f, -25f, 4.2f, fl * 0.5f, 4.2f, MINT_ARGB, flat = true)
            // 厚重宇航靴
            c.box(sd * 14f, 54f + bob, 4f, 10.5f, 7.8f, 13f, suit, topCol = trim)
        }
        // 太空服厚实方身
        c.box(0f, 29f + bob, 0f, 27f, 22f, 22f, suit, topCol = WHITE_ARGB, rotZ = roll * 0.4f)
        c.box(0f, 27f + bob, 22.5f, 12f, 9f, 2.4f, pack)
        c.faceRect(-4.5f, 27f + bob, 25.8f, 3.2f, 2.8f, trim)
        c.faceRect(4.5f, 27f + bob, 25.8f, 3.2f, 2.8f, MINT_ARGB)
        // 厚实手臂
        for (sd in intArrayOf(-1, 1)) {
            val lift = (if (sd < 0) pose.pawL else pose.pawR) * 4f
            c.box(sd * 35f, 29f + bob - lift, 4f, 8.8f, 14f, 11f, suit, rotZ = sd * -0.18f)
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", sd * 37f, 42f + bob - lift, 6f)
            c.box(sd * 37f, 42f + bob - lift, 6f, 7.8f, 6.2f, 9f, trim)
        }
        // 宽厚方块头盔 + 深邃金琥珀玻璃面罩
        val hy = -22f + bob
        c.box(0f, hy, 0f, 38f, 31f, 34f, suit, topCol = WHITE_ARGB, rotZ = roll)
        c.box(0f, hy + 1f, 34.4f, 28f, 20f, 2.8f, shade(visor, 0.62f))
        // 玻璃斜向高光方带
        c.faceRect(-14f, hy - 10f, 37.6f, 7f, 2.8f, WHITE_ARGB)
        c.faceRect(-6f, hy - 10f, 37.6f, 3f, 2.8f, WHITE_ARGB)
        // 侧边耳机环
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 42f, hy + 2f, 0f, 5.8f, 10.5f, 12f, trim)
        }
        drawLedEyes(c, pose, hy + 2f, 38.2f, eye, spread = 11.5f, sz = 5.0f)
        // 绕身小像素星
        val sa = t * 1.8f
        c.box(cos(sa) * 52f, hy - 12f + sin(sa * 2f) * 10f, sin(sa) * 24f, 4.2f, 4.2f, 4.2f, YELLOW_ARGB, rotX = sa, rotY = sa * 1.3f, flat = true)
    }

    // -------------------------------------------------------------------------
    // 5. 街机小子（cube_arcade）：复古紫金街机柜机身小精灵
    // -------------------------------------------------------------------------
    private fun drawCubeArcade(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val cab = pal[1]; val side = pal[2]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = -abs(sin(t * 5.2f)) * 4.5f

        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 15f, 54f + bob, 2f, 10.5f, 7.8f, 14f, visor)
        }
        // 厚重街机主柜体
        c.box(0f, 12f + bob, -2f, 34f, 37f, 29f, cab, topCol = side)
        // 顶部发光 Marquee 招牌灯箱
        c.box(0f, -33f + bob, 8f, 35f, 9.5f, 24f, accent, topCol = YELLOW_ARGB)
        c.faceRect(0f, -33f + bob, 32.8f, 27f, 5.5f, WHITE_ARGB)
        val marqueePulse = ((t * 4f).toInt() % 3)
        for (i in -2..2) {
            val mc = when ((i + marqueePulse + 3) % 3) {
                0 -> accent
                1 -> eye
                else -> YELLOW_ARGB
            }
            c.faceRect(i * 10f, -33f + bob, 33.2f, 3.4f, 3.2f, mc)
        }
        // 屏幕区
        c.box(0f, -6f + bob, 27.5f, 26f, 19f, 2.4f, SCREEN_BG_ARGB)
        drawLedEyes(c, pose, -7f + bob, 30.8f, eye, spread = 11.5f, sz = 5.4f)
        c.faceRect(pose.gazeX * 2f, 4f + bob, 30.8f, 6.5f, 2.0f, YELLOW_ARGB)

        // 操控台外凸厚平台 + 摇杆与按键
        c.box(0f, 20f + bob, 29f, 32f, 7.2f, 13f, visor)
        c.box(-14f, 10f + bob, 34f, 2.2f, 5.8f, 2.2f, WHITE_ARGB)
        c.box(-14f, 5f + bob, 34f, 5.2f, 5.2f, 5.2f, HEART_ARGB)
        c.box(4f, 13f + bob, 34f, 4.0f, 2.2f, 4.0f, eye, flat = true)
        c.box(14f, 13f + bob, 34f, 4.0f, 2.2f, 4.0f, YELLOW_ARGB, flat = true)
        // 投币口发光槽
        c.faceRect(0f, 36f + bob, 27.8f, 8.5f, 6.0f, visor)
        c.faceRect(-3f, 36f + bob, 28.6f, 2.0f, 3.8f, accent)
        c.faceRect(3f, 36f + bob, 28.6f, 2.0f, 3.8f, accent)
    }

    // -------------------------------------------------------------------------
    // 6. 方块猫机（cube_cat）：干脆几何楔形耳 + LED ^w^ 猫脸 + 分节方块尾
    // -------------------------------------------------------------------------
    private fun drawCubeCat(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val trim = pal[5]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = sin(t * 3.4f) * 2.8f
        val sway = sin(t * 4.4f) * 8f

        // 4 节方块尾巴（阶梯波动摆动）
        for (i in 0..3) {
            val u = i / 3f
            c.box(22f + i * 7.5f + sway * u, 36f + bob - i * 10f, -16f, 5.0f - u * 0.5f, 5.0f, 5.0f, if (i % 2 == 0) body else hi)
        }
        // 厚实方猫身 + 小铃铛项圈
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 13f, 52f + bob, 4f, 9.2f, 7.2f, 12f, WHITE_ARGB)
            val lift = (if (sd < 0) pose.pawL else pose.pawR) * 4f
            c.anchors.place(c, if (sd < 0) "pawL" else "pawR", sd * 31f, 32f + bob - lift, 4f)
            c.box(sd * 31f, 32f + bob - lift, 4f, 7.8f, 11.5f, 9.5f, WHITE_ARGB)
        }
        c.box(0f, 31f + bob, 0f, 25f, 20f, 21f, body, topCol = hi)
        c.box(0f, 12f + bob, 19f, 21f, 3.6f, 4.5f, accent)
        c.box(0f, 17f + bob, 24f, 5.6f, 5.6f, 5.2f, GOLD_ARGB)

        // 方猫头 + 阶梯尖方块耳
        val hy = -18f + bob
        c.box(0f, hy, 0f, 34f, 26f, 29f, body, topCol = WHITE_ARGB)
        c.box(0f, hy + 1f, 29.4f, 25f, 17f, 2.4f, SCREEN_BG_ARGB)
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 21f, hy - 32f, 0f, 11f, 8f, 10.5f, body)
            c.box(sd * 23f, hy - 43f, 0f, 7.0f, 6.2f, 8.0f, body)
            c.box(sd * 21f, hy - 33f, 9.8f, 6.0f, 5.2f, 2.0f, trim)
            // 侧面方块胡须
            c.faceRect(sd * 37f, hy + 2f, 22f, 5.2f, 1.5f, OUTLINE_ARGB)
            c.faceRect(sd * 37f, hy + 8f, 22f, 5.2f, 1.5f, OUTLINE_ARGB)
        }
        drawLedEyes(c, pose, hy - 1f, 32.8f, eye, spread = 11.5f, sz = 4.8f)
        // 猫嘴小像素 w
        c.faceRect(-3.8f, hy + 9f, 32.8f, 2.3f, 2.3f, trim)
        c.faceRect(3.8f, hy + 9f, 32.8f, 2.3f, 2.3f, trim)
        c.faceRect(0f, hy + 6.5f, 32.8f, 2.3f, 1.7f, accent)
    }

    // -------------------------------------------------------------------------
    // 7. 方块霸龙（cube_dino）：硬派体素霸王龙机甲 + 阶梯背棘
    // -------------------------------------------------------------------------
    private fun drawCubeDino(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val belly = pal[9]
        val accent = pal[7]; val eye = ch.eyeArgb
        val stomp = -abs(sin(t * 3.6f)) * 5.0f
        val jaw = if (pose.surprisedMouth) 5f else abs(sin(t * 1.8f)) * 2.5f

        // 厚重阶梯尾巴（3 节大块逐渐收细）
        c.box(-26f, 34f + stomp, -6f, 13f, 10f, 11f, body)
        c.box(-44f, 32f + stomp, -8f, 10f, 8f, 9f, body)
        c.box(-58f, 28f + stomp, -10f, 7f, 6f, 7f, hi)
        c.box(-26f, 21f + stomp, -6f, 4.5f, 4.5f, 4.5f, accent)
        c.box(-44f, 21f + stomp, -8f, 3.8f, 3.8f, 3.8f, accent)

        // 粗壮双脚
        for (sd in intArrayOf(-1, 1)) {
            val lOff = if (sd < 0) max(0f, sin(t * 3.6f)) * 6f else max(0f, -sin(t * 3.6f)) * 6f
            c.box(sd * 15f, 52f + stomp - lOff, 2f, 11.8f, 10f, 16f, body)
            c.box(sd * 15f, 58f + stomp - lOff, 17f, 11.8f, 4.0f, 4.8f, WHITE_ARGB)
        }
        // 厚重方正身躯 + 橘色肚皮护甲
        c.box(0f, 28f + stomp, 0f, 26f, 23f, 24f, body, topCol = hi)
        c.box(0f, 31f + stomp, 24.4f, 17f, 16f, 2.4f, belly)
        // 小短机械手
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 31f, 27f + stomp, 12f, 6.8f, 6.8f, 11f, hi)
        }
        // 霸王龙厚重大方头 + 可动下颌 + 白块牙
        val hy = -16f + stomp
        val jawY = hy + 13f + jaw * 0.3f
        c.anchors.face(c, 20f + pose.gazeX * 1.8f, hy - 5f, 35.6f, 0f, 41f, jawY, 15f)
        c.breath(pose, 41f, jawY, 15f, 1f, 0.12f, 0f)
        c.box(6f, hy, 4f, 35f, 23f, 28f, body, topCol = hi)
        c.box(24f, hy + 2f, 4f, 19f, 13f, 23f, hi)
        // 背部橙色体素脊刺
        for (i in -1..1) {
            c.box(i * 14f - 2f, hy - 28f, 2f, 6.2f, 7.2f, 8.2f, accent)
        }
        // 下颌与白方牙
        c.box(20f, hy + 20f + jaw, 4f, 21f, 7.8f, 20f, belly)
        for (tx in 0..2) {
            c.box(16f + tx * 9f, hy + 13f + jaw * 0.3f, 25f, 3.0f, 3.4f, 2.8f, WHITE_ARGB)
        }
        // 发光目带
        c.box(16f, hy - 5f, 32.8f, 14f, 6.0f, 2.0f, SCREEN_BG_ARGB)
        c.faceRect(20f + pose.gazeX * 1.8f, hy - 5f, 35.6f, 5.8f, 3.8f, eye)
        c.faceRect(22f, hy - 6.5f, 36.0f, 2.0f, 2.0f, WHITE_ARGB)
    }

    // -------------------------------------------------------------------------
    // 8. 方块木枭（cube_owl）：黄铜发条猫头鹰方块机器人
    // -------------------------------------------------------------------------
    private fun drawCubeOwl(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val brass = pal[7]; val belly = pal[9]
        val eye = ch.eyeArgb
        val bob = if (pose.mood == "stopped" || pose.mood == "sleep_yawn") 4f + sin(t * 1.4f) * 1.5f else sin(t * 2.8f) * 3.0f
        val sleeping = pose.mood == "stopped" || pose.mood == "sleep_yawn"
        val flap = pose.resting(sin(t * 4.8f) * 0.42f, 0.16f)

        // 铜爪
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 11f, 52f + bob, 4f, 7.0f, 4.5f, 10f, brass)
        }
        // 关节方块翼（安睡时紧收怀抱，清醒时扇动开合！）
        for (sd in intArrayOf(-1, 1)) {
            val wx = sd * pose.resting(36f, 31f)
            c.box(wx, 18f + bob, pose.resting(-2f, 6f), 11f, 22f, 7f, hi, topCol = brass, rotZ = sd * (-0.35f + flap))
            c.box(wx + (pose.resting(sd * 6f, 0f)), 29f + bob, pose.resting(-4f, 4f), 7f, 14f, 5f, brass, rotZ = sd * (-0.45f + flap * 1.2f))
        }
        // 圆方体躯 + 腹部齿轮纹
        c.box(0f, 22f + bob, 0f, 30f, 28f, 27f, body, topCol = hi)
        c.box(0f, 28f + bob, 27.4f, 19f, 16f, 2.2f, belly)
        c.faceRect(0f, 24f + bob, 30.2f, 13f, 2.4f, brass)
        c.faceRect(0f, 32f + bob, 30.2f, 8.5f, 2.4f, brass)

        // 方头 + 两侧耳簇
        val hy = -20f + bob
        c.anchors.face(c, pose.gazeX * 1.5f, hy + 1f, 37f, 13.5f)
        c.box(0f, hy, 0f, 34f, 24f, 30f, body, topCol = hi)
        for (sd in intArrayOf(-1, 1)) {
            c.box(sd * 27f, hy - 27f, 0f, 9.5f, 9.2f, 10.5f, brass, rotZ = sd * 0.25f)
            // 金色方形护目镜框 + 琥珀大眼
            c.box(sd * 13.5f, hy + 1f, 30.8f, 11.2f, 11.2f, 3.6f, brass)
            c.box(sd * 13.5f, hy + 1f, 34.8f, 7.6f, 7.6f, 1.6f, SCREEN_BG_ARGB)
            if (sleeping) {
                c.faceRect(sd * 13.5f, hy + 2f, 37.2f, 5.2f, 1.6f, eye)
            } else {
                c.faceRect(sd * 13.5f + pose.gazeX * 1.5f, hy + 1f, 37.0f, 4.6f, 4.6f, eye)
                c.faceRect(sd * 13.5f - 1.5f, hy - 1f, 37.4f, 1.9f, 1.9f, WHITE_ARGB)
            }
        }
        // 金色方块小尖喙
        c.box(0f, hy + 11.5f, 34.0f, 5.8f, 6.5f, 6.4f, GOLD_ARGB, rotX = 0.28f)
    }

    // -------------------------------------------------------------------------
    // 9. 量子魔方（cube_core）：悬浮核心方块 + 8 颗轨道自旋子方块
    // -------------------------------------------------------------------------
    private fun drawCubeCore(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val core = pal[1]; val hi = pal[2]; val edge = pal[7]; val pink = pal[5]
        val eye = ch.eyeArgb
        val bob = sin(t * 2.5f) * 6.5f - 2f
        val spin = t * 1.35f

        // 8 颗绕核心 3D 公转自旋的小角块（量子魔方感）
        for (k in 0 until 8) {
            val sx0 = if (k and 1 == 0) -1f else 1f
            val sy0 = if (k and 2 == 0) -1f else 1f
            val sz0 = if (k and 4 == 0) -1f else 1f
            val breathe = 48f + sin(t * 2.5f + k * 0.6f) * 6f
            val px = sx0 * breathe * cos(spin * 0.7f) - sz0 * breathe * sin(spin * 0.7f)
            val pz = sx0 * breathe * sin(spin * 0.7f) + sz0 * breathe * cos(spin * 0.7f)
            val py = bob + sy0 * (34f + sin(t * 3.0f + k) * 5f)
            val col = when (k % 3) {
                0 -> eye
                1 -> pink
                else -> edge
            }
            c.box(px, py, pz, 8.2f, 8.2f, 8.2f, col, rotX = spin + k, rotY = spin * 0.8f)
            c.glowSph(px, py, pz, 13f, col, 0.20f)
        }

        // 中央厚重量子主核
        c.glowSph(0f, bob, 0f, 40f, eye, 0.22f)
        c.box(0f, bob, 0f, 29f, 29f, 29f, core, topCol = hi, rotX = sin(t * 1.6f) * 0.14f, rotY = cos(t * 1.2f) * 0.18f)
        // 外框霓虹边带
        c.box(0f, bob, 29.4f, 24f, 24f, 2.4f, SCREEN_BG_ARGB)
        c.faceRect(0f, bob - 22.5f, 32.2f, 24f, 2.2f, eye)
        c.faceRect(0f, bob + 22.5f, 32.2f, 24f, 2.2f, pink)
        drawLedEyes(c, pose, bob - 3f, 32.8f, eye, spread = 10f, sz = 5.4f)
        c.faceRect(pose.gazeX * 2f, bob + 9.5f, 32.8f, 8.0f, 2.2f, edge)
    }
}
