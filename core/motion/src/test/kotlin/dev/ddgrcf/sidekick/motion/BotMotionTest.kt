package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class BotMotionTest {
    @Test fun actionsAreBoundedAndRespectReducedMotion() {
        assertEquals(12, BotMotion.actions.size)
        assertEquals("dispatch", BotMotion.action("starting"))
        assertEquals("done", BotMotion.action("finished"))
        assertEquals("still", BotMotion.action("unknown"))
        for (action in BotMotion.actions) {
            for (time in 0L..4400L step 40) {
                val frame = BotMotion.sample(action, time)
                assertTrue(frame.pose in 0..2 && frame.angle in -10f..10f)
                frame.badge?.let { assertTrue(it in BotMotion.sprites) }
                for (layer in frame.layers()) {
                    val sprite = BotMotion.sprites.getValue(layer.sprite)
                    assertTrue(layer.x >= 0 && layer.y >= 0 && layer.x + sprite.width <= 32 && layer.y + sprite.height <= 32)
                }
            }
            val still = BotMotion.sample(action, 0, true)
            assertTrue(still.finished)
            assertEquals(still, BotMotion.sample(action, Long.MAX_VALUE, true))
        }
        assertEquals(BotMotion.sample("working", 0), BotMotion.sample("working", 2160))
        assertTrue(BotMotion.sample("approval", 1000).finished)
        assertEquals(BotMotion.sample("still", 0), BotMotion.sample("unknown", 93))
        assertEquals(BotMotion.sample("dispatch", 300), BotMotion.sample("starting", 300))
    }

    @Test fun pixelStackCharactersRenderCrispFrames() {
        assertEquals(256, PixelStack.RESOLUTION)
        assertEquals(36, PixelStack.characters.size)
        assertEquals(5, PixelStack.defaultSlot("pi"))      // cat
        assertEquals(4, PixelStack.defaultSlot("codex"))   // robot
        assertEquals(3, PixelStack.defaultSlot("claude"))  // lion
        assertEquals(1, PixelStack.defaultSlot("agy"))     // dragon
        assertEquals(1, PixelStack.defaultSlot("antigravity"))
        val out = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        val mask = BooleanArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        for (character in PixelStack.characters) {
            for (angle in floatArrayOf(0f, 0.78f, 1.92f, 3.14f)) {
                PixelStack.render(character, StackPose(yaw = angle, mood = "idle"), out, mask)
                val lit = out.count { it != 0 }
                assertTrue(lit > 3800, "${character.id} at $angle rendered too few pixels: $lit")
            }
            val working = PixelStack.pose("working", 500, reduced = false)
            assertTrue(working.laptop)
            assertEquals("keys", working.badge)
            PixelStack.render(character, working, out, mask)
            assertTrue(out.count { it != 0 } > 3800)
        }
        val reduced = PixelStack.pose("working", 500, reduced = true)
        assertEquals(0f, reduced.yaw)
        assertEquals(0f, reduced.bobY)
        assertEquals(0f, reduced.elapsedSec)

        // 交互层：光标右看、点击特效粒子、连击晕眩与发送纸飞机
        val lookRight = PixelStack.pose("idle", 0, interaction = StackInteraction(lookX = 1f, typingEnergy = 0.8f))
        assertTrue(lookRight.yaw > 0.35f)
        assertTrue(lookRight.gazeX > 1.2f)
        val tapFx = PixelStack.pose("idle", 0, interaction = StackInteraction(tapProgress = 0.35f, burstKind = "heart"))
        assertTrue(tapFx.blushBoost)
        assertEquals("heart", tapFx.burstKind)
        assertTrue(tapFx.burstProgress > 0.3f)
        PixelStack.render(PixelStack.character(0), tapFx, out, mask)
        assertTrue(out.count { it != 0 } > 1400)
        val dizzyFx = PixelStack.pose("idle", 0, interaction = StackInteraction(tapProgress = 0.4f, dizzy = true))
        assertTrue(dizzyFx.dizzy)
        PixelStack.render(PixelStack.character(1), dizzyFx, out, mask)
        assertTrue(out.count { it != 0 } > 1400)
        val sendFx = PixelStack.pose("idle", 0, interaction = StackInteraction(sendProgress = 0.45f))
        assertEquals("send", sendFx.burstKind)
        PixelStack.render(PixelStack.character(2), sendFx, out, mask)
        assertTrue(out.count { it != 0 } > 1400)

        // 阶段 3：配饰二级弹簧滞后、深夜打盹与 180° 转正入场
        val lagPose = PixelStack.pose("idle", 0, interaction = StackInteraction(earLag = 0.9f))
        assertEquals(0.9f, lagPose.earLag)
        PixelStack.render(PixelStack.character(0), lagPose, out, mask)
        assertTrue(out.count { it != 0 } > 1200)
        val sleepyPose = PixelStack.pose("idle", 0, interaction = StackInteraction(sleepy = true))
        assertEquals("stopped", sleepyPose.mood)
        assertEquals("rest", sleepyPose.badge)
        val enterStart = PixelStack.pose("idle", 0, interaction = StackInteraction(enterProgress = 0f))
        assertTrue(kotlin.math.abs(enterStart.yaw) > 2.5f)

        // 45 个入口（44 个通用动作 + 1 个专属招牌入口）及 9 种独立物种招牌动作全部可安全渲染
        assertEquals(45, PixelStack.actions.size)
        for (act in PixelStack.actions) {
            assertEquals(act, PixelStack.resolveAction(act))
            val p = PixelStack.pose(act, 450)
            PixelStack.render(PixelStack.character(0), p, out, mask)
            assertTrue(out.count { it != 0 } > 2000, "$act rendered too few pixels")
        }
        val sigActions = mutableSetOf<String>()
        for (ch in PixelStack.characters.take(9)) {
            val sig = PixelStack.signatureAction(ch.id)
            val burst = PixelStack.signatureBurst(ch.id)
            assertTrue(sigActions.add(sig), "duplicate signature action $sig for ${ch.id}")
            assertTrue(burst.isNotBlank())
            val p = PixelStack.pose(sig, 450)
            PixelStack.render(ch, p, out, mask)
            assertTrue(out.count { it != 0 } > 3800, "${ch.id}:$sig rendered too few pixels")
        }
        assertEquals(9, sigActions.size)
        // 纯神兽批次（9..17）全部可安全渲染并有专属动作与特效
        for (ch in PixelStack.characters.drop(9)) {
            val sig = PixelStack.signatureAction(ch.id)
            val burst = PixelStack.signatureBurst(ch.id)
            assertTrue(sig.isNotBlank() && burst.isNotBlank())
            val p = PixelStack.pose(sig, 450)
            PixelStack.render(ch, p, out, mask)
            assertTrue(out.count { it != 0 } > 3800, "${ch.id}:$sig rendered too few pixels")
        }
        // 重力倾斜视差：向右倾应产生正向 yaw / roll 与配饰垂摆，且受安全限幅
        val neutral = PixelStack.pose("idle", 0L, localElapsedMs = 0L)
        val tilted = PixelStack.pose("idle", 0L, interaction = StackInteraction(tiltX = 1f, tiltY = 1f), localElapsedMs = 0L)
        assertTrue(tilted.yaw > neutral.yaw + 0.15f)
        assertTrue(tilted.roll > neutral.roll + 0.10f)
        assertTrue(tilted.earLag > 0.4f)
        assertTrue(tilted.pitch in 0.14f..0.52f)
        // 物理抓边/打滑姿态渲染无异常
        val clingPose = PixelStack.pose("idle", 0L, interaction = StackInteraction(clingPaws = 1, physicsSquash = 1.14f, physicsScared = true), localElapsedMs = 0L)
        assertTrue(clingPose.surprisedMouth)
        assertTrue(clingPose.pawL >= 5f && clingPose.pawR >= 5f)
        PixelStack.render(PixelStack.character(0), clingPose, out, mask)
        assertTrue(out.count { it != 0 } > 2000)
        // 所有破界粒子精灵与器官发射锚点均同源于 PixelStack
        for (kind in listOf("heart", "star", "note", "spark", "mini_star", "exclaim", "qmark", "zzz", "tear", "fire", "claw", "bolt", "bone", "foxfire", "plane", "dust", "pixel")) {
            val rows = PixelStack.fxSpriteRows(kind)
            assertNotNull(rows, "missing pixel sprite $kind")
            assertTrue(rows.isNotEmpty())
        }
        val head = PixelStack.emitAnchorPx("bunny", "head")
        val mouth = PixelStack.emitAnchorPx("dragon", "mouth")
        val eyeL = PixelStack.emitAnchorPx("robot", "eyeL")
        val eyeR = PixelStack.emitAnchorPx("robot", "eyeR")
        val feet = PixelStack.emitAnchorPx("dino", "feet")
        assertTrue(head.second < mouth.second)
        assertTrue(eyeL.first < eyeR.first)
        assertTrue(feet.second > 30f)
        // 侧手翻允许 360° 大旋转 roll，小跑/深蹲/弹跳均可产生大幅度运动
        assertTrue(kotlin.math.abs(PixelStack.pose("cartwheel", 800, localElapsedMs = 300L).roll) > 0.5f)
        assertTrue(PixelStack.pose("run", 200, localElapsedMs = 160L).bobY < -0.5f)
        assertTrue(PixelStack.pose("bounce", 200, localElapsedMs = 280L).bobY < -2f)
        assertTrue(PixelStack.pose("squat", 500, localElapsedMs = 450L).squash != 1f)

        // 最短圆弧插值：从 +3.0 到 -3.0 应当跨过 ±π，绝不倒转回 0
        val midAngle = PixelStack.lerpAngle(3.0f, -3.0f, 0.5f)
        assertTrue(kotlin.math.abs(kotlin.math.abs(midAngle) - kotlin.math.PI.toFloat()) < 0.05f, "midAngle=$midAngle")

        // 所有一次性闭环 Clip 在 u=0 和 u=1 严格收敛回中性站姿（零首尾硬切）
        for (act in PixelStack.actions + PixelStack.characters.map { PixelStack.signatureAction(it.id) }) {
            if (PixelStack.isLoopingAction(act)) continue
            val dur = PixelStack.clipDurationMs(act)
            val startP = PixelStack.pose(act, 0L, localElapsedMs = 0L)
            val endP = PixelStack.pose(act, dur, localElapsedMs = dur)
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(startP.yaw)) < 0.08f, "$act start yaw=${startP.yaw}")
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(endP.yaw)) < 0.08f, "$act end yaw=${endP.yaw}")
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(startP.roll)) < 0.08f, "$act start roll=${startP.roll}")
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(endP.roll)) < 0.08f, "$act end roll=${endP.roll}")
            assertTrue(kotlin.math.abs(startP.bobY) < 0.25f, "$act start bobY=${startP.bobY}")
            assertTrue(kotlin.math.abs(endP.bobY) < 0.25f, "$act end bobY=${endP.bobY}")
            assertTrue(kotlin.math.abs(startP.squash - 1f) < 0.04f, "$act start squash=${startP.squash}")
            assertTrue(kotlin.math.abs(endP.squash - 1f) < 0.04f, "$act end squash=${endP.squash}")
        }

        // 逐帧连贯性验证（33ms 步长）：连续播放完整运动剧本时无任何疯转或瞬移跳变
        val spring = PixelStack.StackPoseSpring()
        val sequence = listOf("idle", "search", "spin", "cartwheel", "run", "bounce", "squat", "flip", "roar", "done", "idle")
        var prev: StackPose? = null
        var globalMs = 0L
        var lastSeq = ""
        var blendFrom: StackPose? = null
        var blendStartMs = 0L
        for (act in sequence) {
            val dur = if (PixelStack.isLoopingAction(act)) 700L else PixelStack.clipDurationMs(act)
            var local = 0L
            while (local <= dur) {
                val raw = PixelStack.pose(act, globalMs, localElapsedMs = local)
                if (act != lastSeq) {
                    blendFrom = prev
                    blendStartMs = globalMs
                    lastSeq = act
                }
                val bt = ((globalMs - blendStartMs).toFloat() / 240f).coerceIn(0f, 1f)
                val mixed = if (blendFrom != null && bt < 0.99f) PixelStack.lerpPose(blendFrom, raw, bt) else raw
                val cur = if (act in setOf("spin", "flip", "cartwheel", "foxfire")) {
                    spring.syncAngles(mixed.yaw, mixed.roll)
                    spring.step(mixed, 0.033f, stiffness = 18f).copy(yaw = mixed.yaw, roll = mixed.roll)
                } else {
                    spring.step(mixed, 0.033f, stiffness = 18f)
                }
                prev?.let { p ->
                    val dyaw = kotlin.math.abs(PixelStack.wrapAngle(cur.yaw - p.yaw))
                    val droll = kotlin.math.abs(PixelStack.wrapAngle(cur.roll - p.roll))
                    val dbob = kotlin.math.abs(cur.bobY - p.bobY)
                    val dsq = kotlin.math.abs(cur.squash - p.squash)
                    assertTrue(dyaw < 0.65f, "yaw jump $dyaw during $act@$local")
                    assertTrue(droll < 0.65f, "roll jump $droll during $act@$local")
                    assertTrue(dbob < 3.2f, "bobY jump $dbob during $act@$local")
                    assertTrue(dsq < 0.16f, "squash jump $dsq during $act@$local")
                }
                prev = cur
                local += 33L
                globalMs += 33L
            }
        }
        assertEquals("anger", PixelStack.pose("angry", 200).fxMark)
        assertTrue(PixelStack.pose("angry", 200).angryEyes)
        assertTrue(PixelStack.pose("cry", 200).cryEyes)
        assertTrue(PixelStack.pose("love", 200).loveEyes)
        assertEquals("cup", PixelStack.pose("coffee", 200).fxMark)
        assertEquals("book", PixelStack.pose("read", 200).fxMark)
        assertEquals("confetti", PixelStack.pose("celebrate", 200).fxMark)
        assertEquals("snack", PixelStack.pose("eat", 200).fxMark)
        assertEquals("note", PixelStack.pose("dance", 200).fxMark)

        // 全局单调 animSec 校验：切入/切出任何一次性动作时，物种自身游动/行波时钟绝不归零跳帧！
        val seqActs = listOf("idle", "working", "fire_breath", "thinking", "spin", "roar", "done", "idle")
        var lastAnimSec = -1f
        var gMs = 12_000L
        for (act in seqActs) {
            for (local in 0L..600L step 100L) {
                val p = PixelStack.pose(act, gMs, localElapsedMs = local)
                assertTrue(p.animSec >= lastAnimSec, "animSec jumped backward during $act@$local: $lastAnimSec -> ${p.animSec}")
                lastAnimSec = p.animSec
                gMs += 100L
            }
        }
    }
}
