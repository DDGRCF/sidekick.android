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
        assertEquals(96, PixelStack.RESOLUTION)
        assertEquals(9, PixelStack.characters.size)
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
                assertTrue(lit > 1200, "${character.id} at $angle rendered too few pixels: $lit")
            }
            val working = PixelStack.pose("working", 500, reduced = false)
            assertTrue(working.laptop)
            assertEquals("keys", working.badge)
            PixelStack.render(character, working, out, mask)
            assertTrue(out.count { it != 0 } > 1400)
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

        // 40 个动作全部可安全采样与渲染
        assertEquals(40, PixelStack.actions.size)
        for (act in PixelStack.actions) {
            assertEquals(act, PixelStack.resolveAction(act))
            val p = PixelStack.pose(act, 450)
            PixelStack.render(PixelStack.character(0), p, out, mask)
            assertTrue(out.count { it != 0 } > 1100, "$act rendered too few pixels")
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
    }
}
