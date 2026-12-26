package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.SculptCanvas.CREAM_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.Canvas
import dev.ddgrcf.sidekick.motion.SculptCanvas.GOLD_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.HEART_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.MINT_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.OUTLINE_ARGB
import dev.ddgrcf.sidekick.motion.SculptCanvas.SCREEN_BG_ARGB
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

    // -------------------------------------------------------------------------
    // 1. 方块机甲（cube_bot）：经典复古薄荷蓝方头方脑机器人
    // -------------------------------------------------------------------------
    private fun drawCubeBot(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val head = pal[3]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = pose.compress * 3.2f - abs(pose.stride) * 1.2f
        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 15f, 54f, bob, 9f, visor) { x, y, z ->
                c.box(x, y, z, 11.5f, 8f, 15.5f, visor)
                c.faceRect(x, y, z + 16f, 6.2f, 2.2f, eye)
            }
        }
        // 厚重装甲躯干 + 胸口发光能量核
        c.box(0f, 29f + bob, 0f, 29f, 23f, 24f, body, topCol = hi)
        c.box(0f, 28f + bob, 24.4f, 16f, 12f, 2.4f, SCREEN_BG_ARGB)
        for (s in -1..1 step 2) for (i in -1..1) {
            c.faceRect(s * 22f, 29f + bob + i * 4f, 24.3f, 3.1f, 1.1f, visor)
        }
        val pulse = 0.7f + 0.3f * sin(t * 6f)
        c.faceRect(-6f, 28f + bob, 27.6f, 4.4f, 4.4f, mix(eye, WHITE_ARGB, pulse * 0.4f))
        c.faceRect(5f, 25f + bob, 27.6f, 4.0f, 2.2f, YELLOW_ARGB)
        c.faceRect(5f, 31f + bob, 27.6f, 4.0f, 2.2f, accent)

        // 肩甲留在原位，肘向外折，抬手时亮出掌心的传感器。
        for (sd in -1..1 step 2) {
            val lift = pose.handLift(sd)
            val tx = sd * (39f + lift * 1.7f - pose.pawIn * 7f - pose.reach * 3f)
            val tz = 10f + lift * 3.6f + pose.reach * 10f - sd * pose.stride * 7f
            val plate = ch.form.strength
            if (plate > 0f) {
                c.box(sd * (35f + 6f * plate), 17f + bob, 0f, 9f * plate, 12f * plate, 12f, hi)
                c.rivet(sd * (35f + 6f * plate), 17f + bob, 12.4f, 3f * plate, accent)
            }
            c.box(sd * 35f, 17f + bob, 0f, 8.2f, 8f, 11.5f, visor)
            c.blockArm(sd, sd * 34f, 18f + bob, 3f, tx, 45f + bob - lift * 5.2f, tz, 31f, 7.5f, body, hi) { x, y, z ->
                c.box(x, y, z, 8.2f, 7.3f, 8f, visor)
                c.faceRect(x, y, z + 8.5f, 4.2f, 2.6f, if (sd < 0) eye else accent)
            }
        }

        // 粗颈环 + 沉稳厚方块大头 + 双侧重耳罩
        c.box(0f, 6f + bob, 0f, 14f, 5.2f, 13f, visor)
        c.blockHead(pose, 0.62f) {
            val hy = -22f + bob
            c.bevel.draw(c, 0f, hy, 0f, 38f, 29f, 32f, head, topCol = WHITE_ARGB, bevel = 2.3f)
            for (s in -1..1 step 2) for (v in -1..1 step 2) {
                c.rivet(s * 32f, hy + v * 22f, 32f, 2.1f, hi)
            }
            c.glass(0f, hy + 1f, 32.4f, 28f, 19f, 2.6f, SCREEN_BG_ARGB, bevel = 1.25f)
            for (sd in -1..1 step 2) {
                c.box(sd * 43f, hy + 2f, 0f, 7.2f, 13f, 15f, visor)
                c.box(sd * 50.5f, hy + 2f, 0f, 2.6f, 6f, 6f, eye, flat = true)
            }
            for (sd in -1..1 step 2) {
                c.headRig.antenna(c, pose, sd, hy + 3f, visor, if (sd < 0) eye else accent, tv = false, form = ch.form)
            }
            c.blockEyes(pose, hy, 35.8f, eye, spread = 12.5f, sz = 5.4f)
            c.screenMouth(pose, pose.gazeX * 1.2f, hy + 11f, 35.8f, 7f, eye)
        }
    }

    // -------------------------------------------------------------------------
    // 2. 显像管君（cube_tv）：复古 CRT 电视机头小机器人
    // -------------------------------------------------------------------------
    private fun drawCubeTv(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val head = pal[3]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = pose.compress * 3f - abs(pose.stride) * 1.8f
        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 13f, 54f, bob, 11f, visor) { x, y, z ->
                c.box(x, y, z, 9.8f, 7.2f, 13f, visor)
            }
        }
        // 厚实复古机箱身体
        c.box(0f, 32f + bob, 0f, 24f, 20f, 21f, accent, topCol = mix(accent, WHITE_ARGB, 0.2f))
        c.box(0f, 30f + bob, 21.4f, 14f, 9f, 2.0f, CREAM_ARGB)
        c.faceRect(-6f, 30f + bob, 24.2f, 2.4f, 2.4f, accent)
        c.faceRect(0f, 30f + bob, 24.2f, 2.4f, 2.4f, eye)
        c.faceRect(6f, 30f + bob, 24.2f, 2.4f, 2.4f, YELLOW_ARGB)
        // 跳舞时摆臂向两侧打开，收手时肘关节藏在机箱下面。
        for (sd in -1..1 step 2) {
            val lift = pose.handLift(sd)
            val tx = sd * (31f + lift * 2.7f - pose.pawIn * 4f)
            val tz = 8f + lift * 2.4f + pose.reach * 9f - sd * pose.stride * 6f
            c.blockArm(sd, sd * 24f, 23f + bob, 3f, tx, 38f + bob - lift * 3.9f, tz, 23f, 5.9f, visor, body) { x, y, z ->
                c.box(x, y, z, 7.5f, 7.5f, 7.5f, hi, topCol = head)
            }
        }

        // 深机身复古 CRT 电视机头（右侧旋钮面板 + 兔耳 V 天线）
        c.blockHead(pose, 0.82f) {
            val hy = -18f + bob
            c.bevel.draw(c, 0f, hy, 0f, 42f, 31f, 32f, head, topCol = CREAM_ARGB, bevel = 2.3f)
            // 内嵌电视荧幕（微偏左留出右侧旋钮区）
            c.glass(-5f, hy, 32.4f, 28f, 21f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            for (i in -2..2) c.faceRect(i * 5f - 6f, hy + 26f, 32.4f, 1.5f, 0.9f, visor)
            // 复古扫描线光泽
            val scanY = hy - 14f + ((t * 28f) % 28f)
            c.faceRect(-5f, scanY, 35.4f, 24f, 1.2f, mix(SCREEN_BG_ARGB, WHITE_ARGB, 0.22f))
            // 右侧复古旋钮 + 扬声器槽
            c.box(32f, hy - 8f, 33.0f, 5.2f, 5.2f, 2.8f, accent)
            c.box(32f, hy + 4f, 33.0f, 5.2f, 5.2f, 2.8f, visor)
            c.faceRect(32f, hy + 14f, 33.4f, 5.5f, 1.3f, OUTLINE_ARGB)
            c.faceRect(32f, hy + 18f, 33.4f, 5.5f, 1.3f, OUTLINE_ARGB)

            for (sd in -1..1 step 2) {
                c.headRig.antenna(c, pose, sd, hy, visor, if (sd < 0) accent else YELLOW_ARGB, tv = true, form = ch.form)
            }
            c.blockEyes(pose, hy - 1f, 35.8f, eye, spread = 11f, sz = 5.2f, cx = -5f)
            c.screenMouth(pose, -5f + pose.gazeX, hy + 10f, 35.8f, 7.8f, eye)
        }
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
            else -> coil * 4.5f - lunge * 2.0f - abs(pose.stride) * 2.6f
        }
        val leanX = lunge * 9f - coil * 5f
        // 镜头随突刺向剑尖偏移，收剑后回到原位。
        if (lunge > 0f) {
            c.ox -= c.m00 * c.sx * lunge * 18f
            c.anchors.reset(c)
        }

        for (sd in -1..1 step 2) {
            val footShift = if (sd > 0) lunge * 6f else -lunge * 4f
            c.blockStep(pose, sd, 14f, 54f, bob, 10f, visor, shift = footShift) { x, y, z ->
                c.box(x, y, z, 10.5f, 8.2f, 14f, visor)
            }
        }
        // 重装胸铠 + 随突刺甩起的披风
        c.box(-leanX * 0.6f, 30f + bob, -23f, 26f, 24f, 4.5f, plume, rotZ = lunge * 0.22f - coil * 0.08f)
        c.box(leanX * 0.5f, 29f + bob, 0f, 28f, 22f, 22f, armor, topCol = hi, rotZ = lunge * 0.10f - coil * 0.08f)
        c.jewel(leanX * 0.5f, 24f + bob, 23.4f, 5.6f, 6.4f, eye)
        c.faceRect(leanX * 0.5f, 27f + bob, 22.8f, 4.5f, 15f, gold)
        c.faceRect(leanX * 0.5f, 24f + bob, 22.8f, 18f, 3.8f, gold)
        for (sd in -1..1 step 2) {
            c.box(leanX * 0.5f + sd * 35f, 16f + bob, 0f, 12f, 10.5f, 15f, hi, topCol = gold)
        }

        // 迎面受力时抬盾，突刺时收盾让出剑路。
        val guard = pose.reach * 8f + pose.handLift(-1) * 1.5f
        val shieldX = -42f + coil * 6f - lunge * 4f + pose.pawIn * 3f
        val shieldZ = 9f + coil * 8f - lunge * 4f + guard
        c.blockArm(-1, leanX * 0.5f - 34f, 17f + bob, 0f, shieldX, 32f + bob - guard * 0.74f,
            shieldZ, 28f, 6f, visor, hi) { x, y, z ->
            c.box(x, y, z + 5f, 14.5f + 4f * ch.form.strength, 18.5f + 5f * ch.form.strength, 6.2f, armor)
            for (s in -1..1 step 2) for (v in -1..1 step 2) {
                c.rivet(x + 11f * s, y + 15f * v, z + 11.2f, 2.1f, hi)
            }
            if (ch.form.crest > 0f) {
                val h = 8f * ch.form.crest
                c.box(x, y + 17f, z + 6f, h, h, 5f, gold, rotZ = 0.785f)
            }
            c.faceRect(x, y, z + 12f, 10f, 14f, gold)
            c.faceRect(x, y, z + 12.6f, 5.5f, 9.5f, armor)
            c.faceRect(x, y, z + 13.2f, 3f, 5.4f, eye)
            c.faceRect(x, y - 2f, z + 13.6f, 1.5f, 1.8f, WHITE_ARGB)
        }

        val wristX = 43f - coil * 10f + lunge * 13f
        val wristY = pose.resting(26f + coil * 4f - lunge * 2f - pose.handLift(1) * 1.3f, 14f) + bob
        val wristZ = 16f + lunge * 6f + pose.reach * 10f
        c.blockArm(1, leanX * 0.5f + 34f, 17f + bob, 0f, wristX, wristY, wristZ, 29f, 6f, visor, armor) { hx, hyHand, hzHand ->
            val sinR = sin(swordRot)
            val cosR = cos(swordRot)
            // 护手与剑身沿 (sinR, -cosR) 方向平滑连续伸展！
            c.box(hx, hyHand, hzHand, 6.2f, 6.2f, 7.2f, gold)
            c.box(hx + sinR * 10f, hyHand - cosR * 10f, hzHand, 10.0f, 3.2f, 3.8f, gold, rotZ = swordRot)
            val bladeLen = pose.resting(22f, 20f) + 4f * ch.form.reach
            val bx = hx + sinR * (10f + bladeLen)
            val by = hyHand - cosR * (10f + bladeLen)
            c.box(bx, by, hzHand + 2.8f, 0.77f, bladeLen, 0.34f, WHITE_ARGB, rotZ = swordRot)
            c.box(bx, by, hzHand, 4.6f, bladeLen, 2.8f, if (sleeping) mix(eye, armor, 0.35f) else eye, topCol = WHITE_ARGB, flat = !sleeping, rotZ = swordRot)
            if (lunge > 0.35f) {
                val tipX = hx + sinR * (10f + bladeLen * 2f)
                val tipY = hyHand - cosR * (10f + bladeLen * 2f)
                c.glowSph(tipX, tipY, hzHand + 2f, 15f * lunge, eye, 0.45f * lunge)
                c.faceRect(tipX - 8f, tipY, hzHand + 4f, 15f * lunge, 1.8f, WHITE_ARGB)
            }
        }

        // T 字重装头盔 + 羽冠
        c.blockHead(pose, 0.46f) {
            val hy = -22f + bob + if (sleeping) 3f else 0f
            c.bevel.draw(c, leanX * 0.6f, hy, 0f, 33f, 28f, 30f, armor, topCol = hi, bevel = 2.3f)
            c.glass(leanX * 0.6f, hy - 2f, 30.4f, 25f, 7.5f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            c.box(leanX * 0.6f, hy + 12.6f, 30.2f, 6f, 7.8f, 2.4f, SCREEN_BG_ARGB)
            c.box(leanX * 0.6f, hy - 21f, 29.2f, 34f, 4.5f, 5.2f, gold)
            c.jewel(leanX * 0.6f, hy - 21f, 34.6f, 6f, 5.2f, eye)
            for (s in -1..1 step 2) {
                val k = ch.form.crest
                val x = leanX * 0.6f + 32f * s
                if (k > 0f) {
                    for (i in 0..2) {
                        val span = k * (15f - i * 3f)
                        c.box(x + s * (span + 1f), hy - 16f + 7f * i - span * 0.42f, 21f,
                            span * 1.4f, 4.5f * k, 3f * k, if (i == 1) hi else gold, rotZ = -s * 0.56f)
                    }
                    c.jewel(x, hy - 11f, 31f, 5.6f * k, 8f * k, eye)
                }
                c.rivet(leanX * 0.6f + 28f * s, hy - 21f, 34.4f, 2.2f, gold)
                for (i in 0..2) c.faceRect(leanX * 0.6f + s * (12f + i * 5f),
                    hy + 14f, 30.4f, 1.25f, 4.6f - i * 0.81f, visor)
            }
            c.box(leanX * 0.6f, hy - 35f, 2f, 6.5f, 8.5f, 18f, plume)
            c.box(leanX * 0.6f, hy - 44f - 6f * ch.form.reach, -6f, 5.8f, 6.5f + 6f * ch.form.reach, 14f, mix(plume, YELLOW_ARGB, 0.25f))
            c.blockEyes(pose, hy - 2f, 34.4f, eye, spread = 12.5f, sz = 4.8f, cx = leanX * 0.6f, vertical = 1.6f)
        }
    }

    // -------------------------------------------------------------------------
    // 4. 方块宇航（cube_astro）：失重漂浮金色面罩太空方宝
    // -------------------------------------------------------------------------
    private fun drawCubeAstro(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val suit = pal[1]; val trim = pal[7]; val pack = pal[6]; val visor = pal[8]
        val eye = ch.eyeArgb
        val bob = sin(t * 1.8f) * 2.8f - 4f
        val roll = sin(t * 1.4f) * 0.08f

        // 背后厚重喷射氧气方包 + 推进器微光
        c.box(0f, 28f + bob, -25f, 25f, 24f, 14f, pack, topCol = suit)
        for (sd in -1..1 step 2) {
            val thrust = (pose.reach - sd * pose.balanceX).coerceIn(-1f, 1f)
            val fl = pose.resting(8f + sin(t * 14f + sd) * 2f + thrust * 4f, 2f)
            c.box(sd * 12f, 52f + bob, -25f, 7.2f, 4.8f, 7.5f, trim)
            c.glowSph(sd * 12f, 58f + bob + fl * 0.5f, -25f, 12f, MINT_ARGB, 0.55f)
            c.box(sd * 12f, 58f + bob + fl * 0.4f, -25f, 4.2f, fl * 0.5f, 4.2f, MINT_ARGB, flat = true)
            // 厚重宇航靴
            val drift = sd * sin(t * 1.8f - 0.8f) * 3f - pose.reach * 5f
            c.blockStep(pose, sd, 14f, 54f, bob, 9f, pack, floatZ = drift) { x, y, z ->
                c.box(x, y, z, 10.5f, 7.8f, 13f, suit, topCol = trim)
                c.box(x, y + 6f, z, 10.8f, 2.3f, 13.5f, pack)
            }
        }
        // 太空服厚实方身 + 徽章肩章
        c.box(0f, 29f + bob, 0f, 27f, 22f, 22f, suit, topCol = WHITE_ARGB, rotZ = roll * 0.4f)
        c.box(0f, 27f + bob, 22.5f, 12f, 9f, 2.4f, pack)
        for (s in -1..1 step 2) {
            c.rivet(s * 17f, 42f + bob, 23f, 2.1f, trim)
            for (i in 0..2) c.faceRect(s * 19f, 24f + bob + 4f * i, 22.4f, 3.2f, 0.72f, pack)
        }
        c.faceRect(-4.5f, 27f + bob, 25.8f, 3.2f, 2.8f, trim)
        c.faceRect(4.5f, 27f + bob, 25.8f, 3.2f, 2.8f, MINT_ARGB)
        c.faceRect(0f, 42f + bob, 22.8f, 20f, 2.6f, pack)
        for (sd in -1..1 step 2) {
            val lift = pose.handLift(sd)
            val drift = sin(t * 1.8f + sd) * pose.resting(3.5f, 0f)
            val tx = sd * (39f + drift + lift * 2.1f - pose.pawIn * 5f)
            val tz = 9f + lift * 3.2f + pose.reach * 12f - sd * pose.stride * 5f
            c.box(sd * 31f, 19f + bob, 3f, 9f, 8f, 10f, suit, topCol = trim)
            c.faceRect(sd * 32f, 20f + bob, 13.5f, 4.4f, 2.2f, if (sd < 0) trim else eye)
            c.blockArm(sd, sd * 30f, 19f + bob, 4f, tx, 42f + bob - lift * 4.8f, tz, 29f, 7f, suit, suit) { x, y, z ->
                c.box(x, y, z, 8.3f, 6.2f, 8f, trim)
                c.box(x, y + 2.5f, z + 4f, 7f, 5.4f, 6f, suit)
            }
        }
        // 宽厚方块头盔 + 深邃金琥珀玻璃面罩
        c.blockHead(pose, 0.64f, nod = roll * 0.4f) {
            val hy = -22f + bob
            c.bevel.draw(c, 0f, hy, 0f, 38f, 31f, 34f, suit, topCol = WHITE_ARGB, bevel = 2.3f)
            c.glass(0f, hy + 1f, 34.4f, 28f, 20f, 2.8f, shade(visor, 0.62f), bevel = 1.25f)
            // 玻璃斜向高光方带
            c.faceRect(-14f, hy - 10f, 37.6f, 7f, 2.8f, WHITE_ARGB)
            c.faceRect(-6f, hy - 10f, 37.6f, 3f, 2.8f, WHITE_ARGB)
            // 侧边耳机环
            for (sd in -1..1 step 2) {
                val span = 12f * ch.form.reach
                if (span > 0f) {
                    c.box(sd * (44f + span * 0.5f), hy + 2f, 0f, span * 0.5f, 2.4f, 2.4f, trim)
                    c.box(sd * (44f + span), hy + 2f, 0f, 4.5f * ch.form.strength, span, span, pack)
                    for (i in -1..1) c.faceRect(sd * (44f + span), hy + 2f + i * span * 0.51f,
                        span + 0.4f, 3f * ch.form.strength, span * 0.1f, eye)
                }
                c.box(sd * 42f, hy + 2f, 0f, 5.8f, 10.5f, 12f, trim)
            }
            c.blockEyes(pose, hy + 2f, 38.2f, eye, spread = 11.5f, sz = 5.0f)
            // 绕身小像素星
            val sa = pose.orbitSec * 1.8f
            c.box(cos(sa) * 52f, hy - 12f + sin(sa * 2f) * 10f, sin(sa) * 24f, 4.2f, 4.2f, 4.2f, YELLOW_ARGB, rotX = sa, rotY = sa * 1.3f, flat = true)
        }
    }

    // -------------------------------------------------------------------------
    // 5. 街机小子（cube_arcade）：复古紫金街机柜机身小精灵
    // -------------------------------------------------------------------------
    private fun drawCubeArcade(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val cab = pal[1]; val side = pal[2]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = pose.compress * 3.2f
        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 15f, 54f, bob, 8.5f, visor) { x, y, z ->
                c.box(x, y, z, 10.5f, 7.8f, 14f, visor)
            }
        }
        c.blockHead(pose, 0.40f) {
            // 厚重街机主柜体
            c.bevel.draw(c, 0f, 12f + bob, -2f, 34f, 37f, 29f, cab, topCol = side, bevel = 2.3f)
            // 顶部发光 Marquee 招牌灯箱
            c.box(0f, -33f + bob, 8f, 35f, 9.5f, 24f, accent, topCol = YELLOW_ARGB)
            c.faceRect(0f, -33f + bob, 32.8f, 27f, 5.5f, WHITE_ARGB)
            for (i in -3..3) {
                val height = ch.form.reach * (5f + 6f * abs(sin(t * 3.6f + i)))
                if (height > 0f) c.box(i * 8.5f, -42f + bob - height, 8f, 3f, height, 4f, if (i % 2 == 0) eye else accent)
            }
            val marqueePulse = ((t * 4f).toInt() % 3)
            for (i in -2..2) {
                val mc = when ((i + marqueePulse + 3) % 3) {
                    0 -> accent
                    1 -> eye
                    else -> YELLOW_ARGB
                }
                c.bevel.draw(c, i * 10f, -33f + bob, 32.2f, 4.4f, 4.2f, 0.8f, SCREEN_BG_ARGB, bevel = 0.65f)
                c.faceRect(i * 10f - 1.2f, -34.2f + bob, 33.6f, 1f, 1f, WHITE_ARGB)
                c.faceRect(i * 10f, -33f + bob, 33.2f, 3.4f, 3.2f, mc)
            }
            // 屏幕区
            c.glass(0f, -6f + bob, 27.5f, 26f, 19f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            c.blockEyes(pose, -10f + bob, 30.8f, eye, spread = 11.5f, sz = 5.2f, vertical = 2.5f)
            c.screenMouth(pose, pose.gazeX, 1f + bob, 30.8f, 6.5f, YELLOW_ARGB)

            // 摇杆跟随注视和偏转，左右按键分别响应双手的按压。
            c.box(0f, 20f + bob, 29f, 32f, 7.2f, 13f, visor)
            val stick = (pose.gazeX * 0.17f + pose.balanceX * 0.36f + pose.neck + pose.stride * 0.34f).coerceIn(-0.7f, 0.7f)
            val knobX = -21f + sin(stick) * 9f
            val knobY = 15f + bob - cos(stick) * 9f
            c.box((knobX - 21f) * 0.5f, (knobY + 15f + bob) * 0.5f, 36f, 2.2f, 5f, 2.2f, WHITE_ARGB, rotZ = stick)
            c.box(knobX, knobY, 36f, 4.5f, 4.5f, 4.5f, HEART_ARGB)
            for (sd in -1..1 step 2) {
                val press = minOf(1f, pose.handLift(sd) * 0.24f + pose.reach * 0.3f)
                val ink = if (sd < 0) eye else YELLOW_ARGB
                val buttonY = 10.5f + bob + 3.2f * press
                c.box(10f + sd * 6f, buttonY, 36f, 4.6f, 2.8f, 4.6f,
                    mix(ink, WHITE_ARGB, press * 0.6f), flat = true)
                if (sd > 0) c.anchors.place(c, "pawR", 16f, buttonY, 36f)
            }
            c.anchors.place(c, "pawL", knobX, knobY, 36f)
            // 投币口发光槽
            c.faceRect(0f, 36f + bob, 27.8f, 8.5f, 6.0f, visor)
            c.faceRect(-3f, 36f + bob, 28.6f, 2.0f, 3.8f, accent)
            c.faceRect(3f, 36f + bob, 28.6f, 2.0f, 3.8f, accent)
        }
    }

    // -------------------------------------------------------------------------
    // 6. 方块猫机（cube_cat）：干脆几何楔形耳 + LED ^w^ 猫脸 + 分节方块尾
    // -------------------------------------------------------------------------
    private fun drawCubeCat(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val trim = pal[5]; val visor = pal[6]
        val accent = pal[7]; val eye = ch.eyeArgb
        val bob = pose.compress * 3.2f - abs(pose.stride) * 2.8f

        // 尾节顺次跟随，尾根始终接在躯干。前扑时上翘，休息时收拢。
        var tailX = -22f
        var tailY = 40f + bob
        var tailZ = -16f
        for (i in 0..4) {
            val angle = -1.24f + i * 0.27f + sin(t * 2.8f - i * 0.60f) * 0.27f * pose.motionScale +
                pose.reach * 0.22f + pose.earLag * 0.20f
            val r = 5.6f - i * 0.32f + 3f * ch.form.softness
            c.box(tailX, tailY, tailZ, r, 5.6f, r, if (i % 2 == 0) body else hi, rotZ = angle)
            tailX += sin(angle) * 9.4f
            tailY -= cos(angle) * 9.4f
            tailZ -= 2f + pose.rest * 3f
        }
        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 13f, 52f, bob, 12f, hi) { x, y, z ->
                c.box(x, y, z, 9.2f, 7.2f, 12f, WHITE_ARGB)
            }
            val lift = pose.handLift(sd)
            val tx = sd * (32f + lift * 1.8f - pose.pawIn * 6f - pose.reach * 6f)
            val tz = 12f + lift * 3f + pose.reach * 12f - sd * pose.stride * 8f
            c.blockArm(sd, sd * 24f, 20f + bob, 7f, tx, 37f + bob - lift * 4.5f, tz, 25f, 6.5f, hi, WHITE_ARGB) { x, y, z ->
                c.box(x, y, z, 8f, 7.5f, 8.2f, WHITE_ARGB)
                c.faceRect(x, y + 1f, z + 8.5f, 4.3f, 3.5f, trim)
            }
        }
        c.box(0f, 31f + bob, 0f, 25f, 20f, 21f, body, topCol = hi)
        c.box(0f, 12f + bob, 19f, 21f, 3.6f, 4.5f, accent)
        c.box(0f, 17f + bob, 24f, 5.6f, 5.6f, 5.2f, GOLD_ARGB)

        c.faceRect(0f, 18f + bob, 29.5f, 1.6f, 1.6f, OUTLINE_ARGB)
        c.faceRect(0f, 21f + bob, 29.5f, 0.65f, 1.6f, OUTLINE_ARGB)
        c.faceRect(0f, 37f + bob, 21.6f, 5f, 3.3f, trim)
        for (i in -1..1) c.faceRect(i * 5.4f, 29f + bob + abs(i) * 2f, 21.6f, 1.9f, 1.9f, trim)

        // 方猫头 + 阶梯尖方块耳
        c.blockHead(pose, 1.12f) {
            val hy = -18f + bob
            c.bevel.draw(c, 0f, hy, 0f, 34f, 26f, 29f, body, topCol = WHITE_ARGB, bevel = 2.3f)
            c.glass(0f, hy + 1f, 29.4f, 25f, 17f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            for (sd in -1..1 step 2) {
                val listen = if (sd < 0) pose.earLeft else pose.earRight
                val tilt = sd * (0.12f + pose.rest * 0.52f + pose.reach * 0.22f - listen * 0.44f) + pose.earLag * 0.25f
                val x = sd * 21f
                val y = hy - 24f
                val sn = sin(tilt); val cs = cos(tilt)
                val half = 8f + 4.5f * ch.form.reach
                val tip = half * 2f + 3f
                c.box(x + half * sn, y - half * cs, 0f, 11f, half + 1f, 10.5f, body, rotZ = tilt)
                c.box(x + tip * sn, y - tip * cs, 0f, 7f, 6.2f, 8f, body, rotZ = tilt)
                c.box(x + 9f * sn, y - 9f * cs, 9.8f, 6f, 5.2f, 2f, trim, rotZ = tilt)
                c.anchors.place(c, if (sd < 0) "earL" else "earR", x + tip * sn, y - tip * cs, 0f)
                // 侧面方块胡须
                c.faceRect(sd * 37f, hy + 2f, 22f, 5.2f, 1.5f, OUTLINE_ARGB)
                c.faceRect(sd * 37f, hy + 8f, 22f, 5.2f, 1.5f, OUTLINE_ARGB)
            }
            c.blockEyes(pose, hy - 1f, 32.8f, eye, spread = 11.5f, sz = 4.8f)
            c.anchors.place(c, "mouth", 0f, hy + 9f, 32.8f)
            if (pose.surprisedMouth) {
                c.screenMouth(pose, 0f, hy + 10.5f, 32.8f, 6f, trim)
            } else {
                c.faceRect(-3.8f, hy + 9f, 32.8f, 2.3f, 2.3f, trim)
                c.faceRect(3.8f, hy + 9f, 32.8f, 2.3f, 2.3f, trim)
                c.faceRect(0f, hy + 6.5f, 33.2f, 2.3f, 1.7f, accent)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 7. 方块霸龙（cube_dino）：硬派体素霸王龙机甲 + 阶梯背棘
    // -------------------------------------------------------------------------
    private fun drawCubeDino(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val belly = pal[9]
        val accent = pal[7]; val eye = ch.eyeArgb
        val stomp = -abs(pose.stride) * 2.6f + pose.compress * 3f
        val tail = sin(t * 1.7f) * 1.6f + pose.reach * 4f - pose.compress * 3f
        val sway = pose.stride * 4f + pose.earLag * 6f

        c.box(-26f, 34f + stomp, -6f, 13f, 10f, 11f, body)
        c.box(-44f, 32f + stomp - tail, -8f + sway, 10f, 8f, 9f, body)
        c.box(-58f, 28f + stomp - tail * 1.6f, -10f + sway * 1.7f, 7f, 6f, 7f, hi)
        c.box(-26f, 21f + stomp, -6f, 4.5f, 4.5f, 4.5f, accent)
        c.box(-44f, 21f + stomp - tail, -8f + sway, 3.8f, 3.8f, 3.8f, accent)

        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 15f, 52f, stomp, 12f, body) { x, y, z ->
                c.box(x, y, z, 11.8f, 10f, 16f, body)
                for (toe in -1..1) c.box(x + toe * 7.8f, y + 6f, z + 16f, 3.1f, 3.8f, 5f, WHITE_ARGB)
            }
        }
        // 厚重方正身躯 + 橘色肚皮护甲横纹
        c.box(0f, 28f + stomp, 0f, 26f, 23f, 24f, body, topCol = hi)
        c.box(0f, 31f + stomp, 24.4f, 17f, 16f, 2.4f, belly)
        for (row in 0..2) {
            c.faceRect(0f, 23f + stomp + row * 8f, 27.2f, 12f, 1.5f, mix(belly, body, 0.35f))
        }
        for (sd in -1..1 step 2) {
            val lift = pose.handLift(sd)
            val tx = sd * (32f + lift * 0.9f - pose.pawIn * 2.8f)
            val tz = 18f + pose.reach * 8f - sd * pose.stride * 5f
            c.blockArm(sd, sd * 25f, 22f + stomp, 8f, tx, 30f + stomp - lift * 2.8f, tz, 18f, 4.7f, body, hi) { x, y, z ->
                c.box(x, y, z, 6.5f, 5.8f, 6f, hi)
                c.box(x + sd * 2f, y + 3f, z + 6f, 3.4f, 2.4f, 3f, WHITE_ARGB)
            }
        }

        // 方颅、上吻和下颌分开建模，让牙齿与口腔在侧面也可见。
        val open = (pose.excitement * 0.65f + pose.reach * 0.34f +
            if (pose.surprisedMouth) 0.7f else 0f).coerceAtMost(1f)
        c.blockHead(pose, 0.78f, nod = open * 0.10f) {
            val hy = -16f + stomp
            c.bevel.draw(c, -4f, hy, 4f, 26f, 23f, 28f, body, topCol = hi, bevel = 2.3f)
            c.bevel.draw(c, 24f, hy - 6f, 4f, 16f, 15f, 26f, body, topCol = hi, bevel = 2.3f)
            c.bevel.draw(c, 31f, hy + 2f, 7f, 17f, 8f, 27f, hi, bevel = 2.3f)
            for (i in -1..1) c.box(i * 14f - 2f, hy - 28f - 6f * ch.form.reach, 2f, 6.2f,
                7.2f + 6f * ch.form.reach, 8.2f + 3f * ch.form.strength, accent, rotZ = i * 0.26f * ch.form.crest)
            for (i in -1..1) c.faceRect(-22f + i * 3f, hy - 4f + i * 6f, 32.5f, 2f, 2f, hi)
            val gap = 3.4f + open * 8f + pose.resting(0.8f * sin(t * 2f), 0f)
            val jaw = atan2(gap, 36f)
            val mouthY = hy + 10f + gap * 0.5f
            val gx = 3f + (pose.gazeX * 2f).coerceIn(-4f, 4f)
            val gy = hy - 6f - pose.gazeZ.coerceIn(-1.5f, 1.5f)
            c.anchors.face(c, gx, gy, 36.2f, 0f, 47f, mouthY, 29f)
            c.box(32f, mouthY, 8f, 13f, gap * 0.5f, 23f, pal[6])
            c.box(28f, mouthY + 4.8f, 7f, 19f, 5f, 26f, belly, rotZ = jaw)
            for (tx in 0..2) c.box(23f + tx * 9f, hy + 12f, 32f, 2.8f, 3.1f, 2.4f, WHITE_ARGB)
            c.glass(-1f, hy - 6f, 33f, 15f, 8f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            c.blockEye(pose, gx, gy, 36.2f, 5.6f, eye, 1)
            c.faceRect(40f, hy + 1f, 34.8f, 2.8f, 2.8f, OUTLINE_ARGB)
            c.faceRect(-9f, hy + 8f, 32.8f, 5f, 2.4f, HEART_ARGB)
            c.breath(pose, 47f, mouthY, 29f, 1f, 0.12f, 0f)
        }
    }

    // -------------------------------------------------------------------------
    // 8. 方块木枭（cube_owl）：黄铜发条猫头鹰方块机器人
    // -------------------------------------------------------------------------
    private fun drawCubeOwl(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val body = pal[1]; val hi = pal[2]; val brass = pal[7]; val belly = pal[9]
        val eye = ch.eyeArgb
        val bob = pose.resting(pose.compress * 2.8f, 4f + sin(t * 1.4f) * 1.5f)
        for (sd in -1..1 step 2) {
            c.blockStep(pose, sd, 11f, 52f, bob, 8f, brass) { x, y, z ->
                c.box(x, y, z, 7f, 4.5f, 10f, brass)
            }
            // 收拢时翼尖贴腹，失去平衡时对侧翼向外展开。
            val lift = pose.handLift(sd) * 0.15f + pose.reach * (1.1f + 0.37f * sin(t * 8f))
            val flap = pose.resting(0.31f + sin(t * 2.3f) * 0.09f + lift, 0.06f)
            val tx = sd * (28f + 34f * sin(flap))
            val ty = 5f + bob + 34f * cos(flap)
            val tz = pose.resting(-4f + pose.reach * 20f, 18f)
            c.blockArm(sd, sd * 28f, 5f + bob, 2f, tx, ty, tz, 38f, 8f, body, hi) { x, y, z ->
                c.box(x, y, z, 7.8f, 6.5f, 6f, brass, rotZ = -sd * flap * 0.6f)
            }
        }
        // 圆方体躯 + 腹部齿轮纹
        c.box(0f, 22f + bob, 0f, 30f, 28f, 27f, body, topCol = hi)
        c.box(0f, 28f + bob, 27.4f, 19f, 16f, 2.2f, belly)
        for (i in 0..2) for (s in -1..1 step 2) {
            c.box(s * 6f, 21f + bob + i * 7f, 30f, 6.8f, 1.6f, 0.85f, brass, rotZ = -s * 0.35f)
        }

        c.blockHead(pose, 1.42f) {
            val hy = -20f + bob
            c.bevel.draw(c, 0f, hy, 0f, 34f, 24f, 30f, body, topCol = hi, bevel = 2.3f)
            for (sd in -1..1 step 2) {
                val listen = if (sd < 0) pose.earLeft else pose.earRight
                val tilt = sd * (0.25f - listen * 0.42f + pose.rest * 0.50f) + pose.earLag * 0.26f
                val length = 10f + ch.form.reach * 6f
                val earX = sd * 24f + sin(tilt) * length
                val earY = hy - 18f - cos(tilt) * length
                c.box(earX, earY, 0f, 9.5f, length - 0.8f, 10.5f, brass, rotZ = tilt)
                c.anchors.place(c, if (sd < 0) "earL" else "earR", earX, earY, 0f)
                c.box(sd * 13.5f, hy + 1f, 30.8f, 11.8f, 12f, 3.6f, brass)
                c.glass(sd * 13.5f, hy + 1f, 34.8f, 8.5f, 8.5f, 1.6f, SCREEN_BG_ARGB, bevel = 1.25f)
            }
            c.blockEyes(pose, hy + 1f, 37f, eye, spread = 13.5f, sz = 5f, gazeLimit = 2.7f, vertical = 2f)
            val beak = hy + 13f + pose.excitement * 2f
            c.box(0f, beak, 34f, 5.8f, 6.5f, 6.4f, GOLD_ARGB, rotX = 0.28f)
            c.anchors.place(c, "mouth", 0f, beak, 40f)
        }
    }

    // -------------------------------------------------------------------------
    // 9. 量子魔方（cube_core）：悬浮核心方块 + 8 颗轨道自旋子方块
    // -------------------------------------------------------------------------
    private fun drawCubeCore(c: Canvas, ch: PixelCharacter, pose: StackPose, t: Float) {
        val pal = ch.paletteArgb
        val core = pal[1]; val hi = pal[2]; val edge = pal[7]; val pink = pal[5]
        val eye = ch.eyeArgb
        val bob = sin(t * 1.7f) * 3f - 2f
        val spin = pose.orbitSec * 1.35f

        // 用连续曲线抬高经过正面的角块，避免越过屏幕边缘时突然跳位。
        for (k in 0 until 8) {
            val sy0 = if (k and 2 == 0) -1f else 1f
            val sz0 = if (k and 4 == 0) -1f else 1f
            val a = spin * 0.65f + k * (PI.toFloat() / 4f)
            val rx = 58f + 8f * ch.form.reach + sin(t * 2.2f + k * 0.6f) * 4f - pose.rest * 9f + pose.reach * 5f
            val px = cos(a) * rx + pose.earLag * 4f
            val pz = sin(a) * 26f + sz0 * 8f - 10f + pose.reach * 9f
            val clear = (1f - abs(px) / 38f).coerceAtLeast(0f) * ((pz + 12f) / 16f).coerceIn(0f, 1f)
            val py = bob + sy0 * (34f + sin(t * 2.8f + k) * 4f + clear * 15f + pose.excitement * 4f) -
                pose.balanceX * px * 0.20f
            val col = when (k % 3) {
                0 -> eye
                1 -> pink
                else -> edge
            }
            val half = 7.6f + 2.8f * ch.form.strength
            if (ch.form.crest > 0f) c.jewel(px, py, pz + half, 4f * ch.form.crest, 6f * ch.form.crest, WHITE_ARGB)
            c.box(px, py, pz, half, half, half, col, rotX = spin + k, rotY = spin * 0.8f)
            c.glowSph(px, py, pz, 12f, col, 0.20f)
        }

        // 核心和屏幕共用转轴，转动时不会互相穿插。
        c.blockHead(pose, 1f, nod = sin(t * 1.6f) * 0.10f) {
            c.turnHead(cos(t * 1.2f) * 0.13f)
            c.glowSph(0f, bob, 0f, 40f, eye, 0.22f)
            c.bevel.draw(c, 0f, bob, 0f, 29f, 29f, 29f, core, topCol = hi, bevel = 2.3f)
            for (s in -1..1 step 2) for (i in -2..2) {
                c.faceRect(s * 26.1f, bob + 6f * i, 29.6f, 0.9f, 1.5f, if (i < 0) eye else pink)
            }
            c.glass(0f, bob, 29.4f, 24f, 24f, 2.4f, SCREEN_BG_ARGB, bevel = 1.25f)
            c.faceRect(0f, bob - 22.5f, 32.2f, 24f, 2.2f, eye)
            c.faceRect(0f, bob + 22.5f, 32.2f, 24f, 2.2f, pink)
            c.blockEyes(pose, bob - 3f, 32.8f, eye, spread = 10f, sz = 5.4f)
            c.screenMouth(pose, pose.gazeX, bob + 9.5f, 32.8f, 8f, edge)
        }
    }
}
