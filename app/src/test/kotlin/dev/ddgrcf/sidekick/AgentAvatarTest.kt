package dev.ddgrcf.sidekick

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.ddgrcf.sidekick.service.NotificationVisuals
import dev.ddgrcf.sidekick.ui.AgentAvatarController
import dev.ddgrcf.sidekick.ui.AvatarBinding
import dev.ddgrcf.sidekick.ui.AvatarSession
import dev.ddgrcf.sidekick.ui.particlePosition
import dev.ddgrcf.sidekick.ui.supportsGrip
import dev.ddgrcf.sidekick.ui.AgentIdentities
import dev.ddgrcf.sidekick.ui.AgentIdentity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AgentAvatarTest {
    @Test fun previewsStartQuietAndParticlesStayInsideTheirOwnFrame() {
        val controller = AgentAvatarController(preview = true)
        assertEquals(1f, controller.sample(controller.birthMs).enterProgress, 0f)
        assertFalse(controller.director.hasParticles())
        assertTrue(supportsGrip("cat"))
        for (id in listOf("dragon", "azure_dragon", "koi_fish", "head_kitty", "cube_core")) {
            assertFalse(supportsGrip(id))
        }
        for (origin in listOf(0.12f, 0.5f, 0.88f)) {
            assertEquals(origin, particlePosition(origin, 0f, 0.1f), 0f)
            for (delta in listOf(-120f, -10f, 10f, 120f)) {
                val position = particlePosition(origin, delta, 0.1f)
                assertTrue(position in 0.1f..0.9f)
                assertTrue((position - origin) * delta > 0f)
            }
        }
    }

    @Test fun feedbackMatchesTheBodyAndTheEvent() {
        val dir = dev.ddgrcf.sidekick.ui.AvatarDirector()
        dir.speciesId = "dragon"
        dir.onTurnFinished(900L, nowMs = 10000L)
        assertFalse(dir.particles.any { it.kind == "fire" })
        for (id in listOf("koi_fish", "head_bot", "azure_dragon", "star_jellyfish", "cube_core")) {
            dir.speciesId = id
            dir.particles.clear()
            dir.emitBurst("dust")
            assertTrue(dir.particles.all { it.anchor == "body" })
        }
        for (id in listOf("head_bot", "cube_bot", "storm_dragon", "robot", "head_dev")) {
            dir.speciesId = id
            dir.particles.clear()
            dir.emitBurst("bolt")
            assertTrue(dir.particles.any { it.anchor == "eyeL" })
            assertTrue(dir.particles.any { it.anchor == "eyeR" })
        }
    }

    @Test fun unsetStaysDefaultAndAppliesStrictlyPerConversation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(AgentIdentities.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()

        val storeA = AgentIdentities(context, "bridge-a")
        // 未设置时返回 null，保持原工具图标。
        assertNull(storeA.getOrNull("conv-1", "pi"))
        assertNull(storeA.getOrNull("conv-2", "pi"))

        val one = AvatarSession("pi", "conv-1", "sid-1").key
        val two = AvatarSession("pi", "conv-2", "sid-2").key
        // 只给 conv-1 设置，同工具的 conv-2 和其他工作站都不受影响。
        storeA.save(one, AgentIdentity(tool = "pi", portrait = 7, name = "小狐狸", bio = "专属头像"))
        assertEquals(7, storeA.getOrNull(one, "pi")?.portrait)
        assertEquals("小狐狸", storeA.getOrNull(one, "pi")?.name)
        assertNull(storeA.getOrNull(two, "pi"))
        assertNull(AgentIdentities(context, "bridge-b").getOrNull(one, "pi"))

        // 通知栏：未设置的会话复用原工具图标，已设置的会话使用对应状态像素头像。
        val defaultPi = NotificationVisuals.agentAvatarBitmap(context, "pi")
        assertSame(
            defaultPi,
            NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-2", "sid-2", "pi", mood = "done"),
        )
        val customDone = NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "done")
        val customApproval = NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "approval")
        assertNotSame(defaultPi, customDone)
        assertNotSame(customDone, customApproval)
        assertEquals(384, customDone.width)
        assertEquals(384, customDone.height)

        // 清除（恢复默认）后立即回到 null 和原工具图标。
        storeA.clear(one)
        assertNull(storeA.getOrNull(one, "pi"))
        assertSame(
            defaultPi,
            NotificationVisuals.sessionAvatarBitmap(context, "bridge-a", "conv-1", "sid-1", "pi", mood = "done"),
        )

        // 双键迁移与跨实例同步
        val listStore = AgentIdentities(context, "bridge-a")
        val sessionStore = AgentIdentities(context, "bridge-a")
        val pending = AvatarSession("codex", "_pending_sid-temp", "sid-temp")
        val bound = AvatarSession("codex", "conv-new", "sid-temp")
        val binding = AvatarBinding()
        binding.attach(sessionStore, pending)
        sessionStore.save(pending.key, AgentIdentity("codex", 4, "机甲"))
        assertNull(listStore.getOrNull(bound.key, "codex"))
        binding.attach(sessionStore, bound)
        assertEquals(4, listStore.getOrNull(bound.key, "codex")?.portrait)
        sessionStore.save(bound.key, AgentIdentity("codex", 1, "神龙"))
        assertEquals(1, listStore.getOrNull(bound.key, "codex")?.portrait)
        assertNull(listStore.getOrNull(pending.key, "codex"))
        sessionStore.clear(bound.key)
        assertNull(listStore.getOrNull(bound.key, "codex"))
    }

    @Test fun hubSharesSingleControllerAcrossListAndDetailWithoutReplayingIntro() {
        val hub = dev.ddgrcf.sidekick.ui.AgentAvatarHub
        hub.clearForTest()

        // 首次用 sid 进入会话创建一个控制器
        val pending = AvatarSession("pi", "", "sid-1")
        val stable = AvatarSession("pi", "conv-1", "sid-1")
        val created = hub.controller("bridge-a", pending.key)
        hub.promote("bridge-a", pending.key, stable.key)
        // 拿到 convId 后再次获取，以及从外面列表获取，都必须是同一个实例（不重建、不重播入场）
        val upgraded = hub.controller("bridge-a", stable.key)
        val fromList = hub.peek("bridge-a", stable.key)
        assertSame(created, upgraded)
        assertSame(created, fromList)

        // 不同会话与不同工作站严格隔离
        val otherConv = hub.controller("bridge-a", AvatarSession("pi", "conv-2", "sid-1").key)
        val otherBridge = hub.controller("bridge-b", stable.key)
        assertNotSame(created, otherConv)
        assertNotSame(created, otherBridge)

        // 全局连续时钟单调递增，且导航转场 <12ms 内不双倍步进
        val t0 = 50_000L
        created.director.onDoubleTap(nowMs = t0)
        val a1 = created.director.resolveAndStep("idle", nowMs = t0)
        val a2 = created.director.resolveAndStep("idle", nowMs = t0 + 5L)
        assertEquals(a1, a2)
        assertTrue(created.globalElapsedMs(created.birthMs + 1234L) == 1234L)
        hub.clearForTest()
    }

    @Test fun gravityFilterHandlesDeadzoneShakeCooldownAndParticleSlope() {
        val filter = dev.ddgrcf.sidekick.ui.GravityFilter()
        // 竖屏正拿手机（微颤在死区内）-> tiltX 为 0，gravityY≈1 向下
        filter.onGravityOrAccel(0.3f, 9.8f, 3.4f, isAccelFallback = false, nowMs = 1_000L)
        assertEquals(0f, filter.lastSample.tiltX, 0.01f)
        assertTrue(filter.lastSample.gravityY > 0.9f)

        // 向右大幅歪手机（Android rawX 为负）-> 多次滤波后 tiltX > 0 且 gravityX > 0
        repeat(20) { i ->
            filter.onGravityOrAccel(-6.8f, 6.8f, 2.0f, isAccelFallback = false, nowMs = 1_100L + i * 30L)
        }
        assertTrue("tilting right should yield positive tiltX", filter.lastSample.tiltX > 0.3f)
        assertTrue("tilting right should push particles right", filter.lastSample.gravityX > 0.3f)

        // 陀螺仪晃动检测 + 冷却防抖
        assertTrue(filter.onGyro(5.5f, 1.0f, 0.5f, nowMs = 3_000L))
        assertFalse("shake inside cooldown must be ignored", filter.onGyro(6.0f, 1.0f, 0.5f, nowMs = 3_500L))
        assertTrue(filter.onGyro(5.5f, 1.0f, 0.5f, nowMs = 5_500L))

        // 粒子随真实重力向量斜向加速
        val dir = dev.ddgrcf.sidekick.ui.AvatarDirector()
        dir.emitBurst("tear", count = 2, nowMs = 10_000L)
        val tear = dir.particles.first { it.kind == "tear" }
        val vx0 = tear.vx
        dir.resolveAndStep("cry", nowMs = 10_040L, gravityX = 1f, gravityY = 0f)
        assertTrue("gravityX=+1 should accelerate particle right", tear.vx > vx0)
    }

    @Test fun avatarPhysicsHandlesSlideClingSwingAndLanding() {
        val physics = dev.ddgrcf.sidekick.ui.AvatarPhysics()
        var dusts = 0
        var clings = 0
        var lands = 0
        var t = 1_000L

        // 1. 轻倾 -> 保持 GROUNDED 且重心温和右移（收紧不跑偏）
        repeat(25) {
            t += 32L
            physics.step(gravityX = 0.28f, gravityY = 0.96f, tiltX = 0.28f, jerkX = 0.2f, jerkY = 0f, nowMs = t)
        }
        assertEquals(dev.ddgrcf.sidekick.ui.AvatarPhysicsState.GROUNDED, physics.state)
        assertTrue("light tilt should shift gently: ${physics.lastOutput.offsetXdp}", physics.lastOutput.offsetXdp in 1.0f..7.5f)

        // 2. 大倾 -> SLIDING 滑出并触发摩擦尘土（限幅在 ±11dp 内）
        repeat(30) {
            t += 32L
            physics.step(
                gravityX = 0.62f, gravityY = 0.78f, tiltX = 0.62f, jerkX = 1.0f, jerkY = 0f, nowMs = t,
                onSlideDust = { dusts++ },
            )
        }
        assertEquals(dev.ddgrcf.sidekick.ui.AvatarPhysicsState.SLIDING, physics.state)
        assertTrue("sliding should move visibly yet stay bounded: ${physics.lastOutput.offsetXdp}", physics.lastOutput.offsetXdp in 5f..11f)
        assertTrue("sliding should emit dust", dusts > 0)

        // 3. 突然倒置 -> CLINGING 扒住顶边围栏、支点移到爪子处、可单摆摇晃（限幅在 -10dp 内）
        repeat(25) { i ->
            t += 32L
            physics.step(
                gravityX = if (i % 2 == 0) 0.25f else -0.25f,
                gravityY = -0.95f, tiltX = 0.2f, jerkX = if (i < 3) 2.5f else 0f, jerkY = -2.0f, nowMs = t,
                onClingStart = { clings++ },
            )
        }
        assertEquals(dev.ddgrcf.sidekick.ui.AvatarPhysicsState.CLINGING, physics.state)
        assertEquals(dev.ddgrcf.sidekick.ui.AvatarClingMode.TOP, physics.lastOutput.clingMode)
        assertEquals(1, physics.lastOutput.clingPaws)
        assertTrue("clinging pivot should move to raised paws", physics.lastOutput.pivotY < 0.25f)
        assertTrue("clinging should rise toward top edge within bounds: ${physics.lastOutput.offsetYdp}", physics.lastOutput.offsetYdp in -10f..-4.5f)
        assertEquals(1, clings)

        // 4. 翻正 -> FALLING 松手落回并触发落地缓冲与尘土
        repeat(60) {
            t += 32L
            physics.step(
                gravityX = 0f, gravityY = 1f, tiltX = 0f, jerkX = 0f, jerkY = 0f, nowMs = t,
                onLand = { lands++ },
            )
        }
        assertEquals(dev.ddgrcf.sidekick.ui.AvatarPhysicsState.GROUNDED, physics.state)
        assertTrue("flipping upright should trigger landing", lands >= 1)
    }

    @Test fun settledGazeDoesNotKeepTheTypingFrameRate() {
        val controller = AgentAvatarController(preview = true)
        controller.onType(5, "hello", 5)
        val now = android.os.SystemClock.uptimeMillis()
        repeat(12) { controller.sample(now + 33L * it) }
        assertTrue(controller.isActiveNow(now + 1800L))
        repeat(64) { controller.sample(now + 1800L + 33L * it) }
        assertFalse(controller.isActiveNow(now + 4000L))
    }

    @Test fun controllerTracksGazeTypingAndComboTap() {
        val controller = AgentAvatarController()
        controller.onType(delta = 5, text = "hello world", cursor = 11)
        val rightSample = controller.sample()
        assertTrue("cursor at end should look right", rightSample.lookX > 0f)
        assertTrue("typing raises energy", rightSample.typingEnergy > 0.5f)

        controller.onType(delta = -4, text = "hello", cursor = 5)
        assertTrue("big delete triggers surprise", controller.sample().surprised)

        controller.onType(delta = 1, text = "hi @", cursor = 4)
        assertTrue("typing @ triggers idea badge", controller.sample().triggerIdea)

        assertFalse(controller.tap())
        assertFalse(controller.tap())
        assertTrue("3rd quick tap triggers dizzy combo", controller.tap())
        val dizzySample = controller.sample()
        assertTrue(dizzySample.dizzy)
        assertTrue(dizzySample.enterProgress in 0f..1f)
    }

    @Test fun directorChoreographsCodeProgressTimeAndDoubleTap() {
        val dir = dev.ddgrcf.sidekick.ui.AvatarDirector()
        var t = 1_000L

        // 时段问候：清晨伸懒腰 -> 招手（按闭环时长衔接）
        dir.onEnter(nowMs = t, hourOfDay = 7)
        assertEquals("stretch", dir.resolveAndStep("idle", nowMs = t, hourOfDay = 7, minuteOfHour = 10))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("stretch") + 10L
        assertEquals("wave", dir.resolveAndStep("idle", nowMs = t, hourOfDay = 7, minuteOfHour = 10))

        // 工具调用不再千篇一律敲键盘：同级普通动作遵守安全退出窗口，不会在半圈时硬切
        t += 2_000L
        dir.onToolCall("read_file", nowMs = t)
        assertEquals("read", dir.resolveAndStep("working", nowMs = t))
        t += 2_000L
        dir.onToolCall("grep_search", nowMs = t)
        val searchAction = dir.resolveAndStep("working", nowMs = t)
        assertEquals("search", searchAction)
        // 同级新工具到来时，必须等当前一次性闭环动作播完再切
        t += 200L
        dir.onToolCall("bash", nowMs = t)
        assertEquals(searchAction, dir.resolveAndStep("working", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs(searchAction) + 20L
        assertTrue(dir.resolveAndStep("working", nowMs = t) in setOf("working", "thinking"))

        // 单次报错 -> surprised -> angry；连续报错 -> scared -> cry；修复 -> jump -> clap -> proud
        // 动作时长已对齐闭环周期（不再用任意硬切毫秒）
        t += 2_000L
        dir.onToolResult(isError = true, nowMs = t)
        assertEquals("surprised", dir.resolveAndStep("thinking", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("surprised") + 10L
        assertEquals("angry", dir.resolveAndStep("thinking", nowMs = t))

        t += 2_000L
        dir.onToolResult(isError = true, nowMs = t)
        assertEquals("surprised", dir.resolveAndStep("thinking", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("surprised") + 10L
        assertEquals("scared", dir.resolveAndStep("thinking", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("scared") + 10L
        assertEquals("cry", dir.resolveAndStep("thinking", nowMs = t))

        t += 2_000L
        dir.onToolResult(isError = false, nowMs = t, verified = true)
        assertEquals("jump", dir.resolveAndStep("thinking", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("jump") + 10L
        assertEquals("clap", dir.resolveAndStep("thinking", nowMs = t))
        t += dev.ddgrcf.sidekick.motion.PixelStack.clipDurationMs("clap") + 10L
        assertEquals("proud", dir.resolveAndStep("thinking", nowMs = t))

        // 长轮完成触发专属招牌动作并产生破界粒子
        t += 2_000L
        dir.speciesId = "dragon"
        dir.onTurnFinished(turnDurationMs = 20_000L, nowMs = t)
        assertEquals("fire_breath", dir.resolveAndStep("idle", nowMs = t))
        assertTrue(dir.hasParticles())

        // 不同物种双击触发各自独一无二的专属招牌动作与专属粒子
        val expected = mapOf(
            "dino" to ("roar" to "fire"),
            "dragon" to ("fire_breath" to "fire"),
            "tiger" to ("pounce" to "claw"),
            "robot" to ("laser_scan" to "bolt"),
            "cat" to ("purr_knead" to "heart"),
            "dog" to ("tail_wag" to "bone"),
            "bunny" to ("hyper_hop" to "bolt"),
            "fox" to ("foxfire" to "foxfire"),
        )
        for ((species, pair) in expected) {
            t += 500L
            dir.particles.clear()
            dir.speciesId = species
            dir.onDoubleTap(nowMs = t)
            assertEquals(pair.first, dir.resolveAndStep("idle", nowMs = t))
            assertTrue("expected particles for $species", dir.hasParticles())
            assertTrue(
                "expected ${pair.second} burst for $species",
                dir.particles.any { it.kind == pair.second },
            )
            assertTrue("expected dp-scaled big particles for $species", dir.particles.all { it.sizeDp >= 6f })
        }
    }

    @Test fun noAmbientStuntsAtTheHourOnReturnOrAfterLongIdle() {
        for (id in listOf("dog", "bunny", "head_slime", "spirit_deer", "lion")) {
            val director = dev.ddgrcf.sidekick.ui.AvatarDirector()
            director.speciesId = id
            director.startPreview(1_000L)
            for (ms in listOf(6_000L, 35_000L, 190_000L, 450_000L)) {
                assertEquals("idle", director.resolveAndStep("idle", ms, 12, 59))
                assertFalse(director.hasRunningSequence())
                assertFalse(director.hasParticles())
            }
            director.onForegroundReturn(480_000L)
            assertTrue(director.activeAction in setOf("peek", "wave", "nod"))
        }
    }

    @Test fun returningAfterTheSequenceDoesNotReplayExpiredStepsOrParticles() {
        val director = dev.ddgrcf.sidekick.ui.AvatarDirector()
        director.enqueue(listOf(
            dev.ddgrcf.sidekick.ui.AvatarReactionStep("wave", 1100L),
            dev.ddgrcf.sidekick.ui.AvatarReactionStep("jump", 840L, burst = "star", burstCount = 6),
        ), nowMs = 1000L)
        assertEquals("wave", director.resolveAndStep("idle", 1100L, 15, 10))
        assertEquals("idle", director.resolveAndStep("idle", 30_000L, 15, 11))
        assertFalse(director.hasRunningSequence())
        assertFalse(director.hasParticles())
    }
}
