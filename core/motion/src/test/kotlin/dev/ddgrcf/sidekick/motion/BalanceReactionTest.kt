package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class BalanceReactionTest {
    @Test fun sessionViewsShareTheSameInertiaAndBalance() {
        val actor = PixelStack.character(15)
        val input = StackInteraction(tiltX = 0.7f, depth = -0.8f, catchReach = 0.7f)
        val row = PixelStack.sessionProjection(actor, StackPose(), input)
        val chat = MotionTrack(21).sample(actor, "idle", 0L, input)
        assertTrue(row.balanceX > 0.4f)
        assertEquals(chat.balanceX, row.balanceX)
        assertTrue(row.depth < -0.4f && row.reach > 0.3f)
        assertTrue(row.pawL > 0f && row.earLag > 0f)
        assertEquals(0f, row.airborne)
        assertEquals(row, PixelStack.sessionProjection(actor, StackPose(), input))
        assertNotEquals(row.depth, PixelStack.sessionProjection(PixelStack.character(3), StackPose(), input).depth)
    }

    @Test fun tiltReachesTheJointsWithoutDampingTheUsersIntentAtIdle() {
        val actor = PixelStack.character(5)
        fun frame(x: Float) = MotionTrack(21).sample(actor, "idle", 0L, StackInteraction(tiltX = x))
        val left = frame(-0.6f)
        val right = frame(0.6f)
        assertTrue(right.yaw - left.yaw > 0.45f)
        assertTrue(right.roll - left.roll > 0.35f)
        assertTrue(right.neck < left.neck && right.earLag > left.earLag)
        assertTrue(right.pawL > left.pawL && left.pawR > right.pawR)
        assertEquals(0f, PixelStack.lerpPose(left, right, 0.5f).balanceX, 0.001f)
    }

    @Test fun recoilChangesTheModelAndItsAnchorsThenBothPawsReachForward() {
        val input = StackInteraction(depth = -1f, catchReach = 0.3f)
        val actor = PixelStack.character(5)
        val normal = PixelStack.pose("idle", 0)
        val back = PixelStack.pose("idle", 0, interaction = input)
        val front = PixelStack.pose("idle", 0, interaction = input.copy(depth = 0.9f, catchReach = 1f))
        val preview = ModelPreview()
        fun height(pose: StackPose): Float {
            preview.render(actor, pose, ModelView.DEFAULT)
            return preview.anchors.y("feet") - preview.anchors.y("head")
        }
        val standing = height(normal)
        assertTrue(height(back) < 0.8f * standing)
        assertTrue(height(front) > standing)
        assertTrue(front.reach > back.reach && front.pawL > 4f && front.pawR > 4f)
        assertEquals(0f, PixelStack.pose("idle", 0, reduced = true, interaction = input).depth)
        val cling = PixelStack.pose("idle", 0, interaction = input.copy(catchReach = 1f, clingPaws = 1))
        assertEquals(5.2f, cling.pawL)
        assertEquals(0f, cling.reach)
    }

    @Test fun quietMomentsIncludeIndependentEarPawAndWholeBodyGestures() {
        val actor = PixelStack.character(5)
        val track = MotionTrack(23)
        val poses = (0L..120_000L step 50L).map {
            track.sample(actor, "idle", it, context = MotionContext.INSPECTOR)
        }
        assertTrue(poses.any { it.earLeft + it.earRight > 0.45f })
        assertTrue(poses.any { it.reach > 0.55f && it.pawL > 2.4f && it.pawR > 2.4f })
        assertTrue(poses.any { it.compress > 0.6f })
        assertTrue(poses.any { kotlin.math.abs(it.pawL - it.pawR) > 2f })
    }

    @Test fun changingGoalsKeepsTheHandsMomentumWhileEyesFindTheNextTarget() {
        val spring = PixelStack.StackPoseSpring()
        spring.reset(StackPose())
        val stretch = StackPose(pawL = 4f, reach = 1f, gazeX = 1f)
        val moving = spring.step(stretch, 0.04f)
        assertTrue(moving.gazeX > moving.reach)
        val interrupted = spring.step(StackPose(gazeX = -1f), 0.005f)
        assertTrue(interrupted.reach > moving.reach)
        assertTrue(interrupted.pawL > moving.pawL)
        var rest = interrupted
        repeat(18) { rest = spring.step(StackPose(), 0.033f) }
        assertEquals(0f, rest.reach, 0.001f)
        assertEquals(0f, rest.pawL, 0.001f)
    }

    @Test fun interruptionKeepsTheJumpAndTurnContinuousAndLetsTheFeetSettle() {
        for (action in listOf("jump", "spin", "cartwheel")) {
            val actor = PixelStack.character(15)
            val track = MotionTrack(18)
            var frame = track.sample(actor, action, 0)
            val cut = PixelStack.clipDurationMs(action) / 2
            for (t in 10L..cut step 10) frame = track.sample(actor, action, t)
            if (action == "jump") assertTrue(frame.airborne > 0.65f)
            val interrupted = track.sample(actor, "working", cut + 5)
            assertEquals(frame.reach, interrupted.reach, 0.03f)
            assertEquals(frame.airborne, interrupted.airborne, 0.04f)
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(interrupted.yaw - frame.yaw)) < 0.12f)
            assertTrue(kotlin.math.abs(PixelStack.wrapAngle(interrupted.roll - frame.roll)) < 0.12f)
            assertTrue(interrupted.animSec >= frame.animSec)
            for (t in 1..24) frame = track.sample(actor, "working", cut + 5 + t * 33L)
            assertEquals(0f, frame.airborne, 0.001f)
        }
        // 同一表情的动作不能都被解释成跳跃。
        val bow = PixelStack.pose("bow", PixelStack.clipDurationMs("bow") / 2)
        assertEquals("done", bow.mood)
        assertEquals(0f, bow.airborne)
    }

    @Test fun earsCanBeGrabbedOnAllFurModelsAndReturnToRest() {
        val preview = ModelPreview()
        val pose = StackPose()
        for (slot in listOf(2, 3, 5, 6, 7, 8, 16)) {
            val actor = PixelStack.character(slot)
            val before = preview.render(actor, pose, ModelView.DEFAULT).copyOf()
            assertTrue(ModelPreview.hasJoints(actor.id))
            val grabbed = (4..50).any { y -> (8..49).any { x -> preview.beginDrag(x / 100f, y / 100f) } }
            assertTrue(grabbed, actor.id)
            preview.dragBy(-0.13f, 0.09f)
            assertFalse(before.contentEquals(preview.render(actor, pose, ModelView.DEFAULT)), actor.id)
            preview.endDrag(false)
            assertContentEquals(before, preview.render(actor, pose, ModelView.DEFAULT))
        }
    }

    @Test fun ordinaryIdleNeverRequestsFlightAndUsesOneGesturePolicy() {
        for (slot in listOf(3, 5, 6, 7, 15, 22, 24, 31, 34)) {
            val actor = PixelStack.character(slot)
            val list = MotionTrack(12)
            val chat = MotionTrack(12)
            for (ms in 0L..30_000L step 80L) {
                val row = list.sample(actor, "idle", ms, context = MotionContext.LIST)
                val quiet = chat.sample(actor, "idle", ms)
                assertEquals(quiet, row, actor.id)
                assertEquals(0f, quiet.airborne)
                assertTrue(quiet.bobY in -1.5f..1.8f, actor.id)
            }
        }
    }

    @Test fun sameImpulseHasDifferentInertiaForSturdyAndAlertBodies() {
        fun reactions(slot: Int): StackPose {
            val input = StackInteraction(tiltX = 0.55f, depth = -0.7f, catchReach = 0.7f)
            return MotionTrack(1).sample(PixelStack.character(slot), "idle", 0, input)
        }
        val lion = reactions(3)
        val deer = reactions(15)
        assertTrue(lion.depth > deer.depth)
        assertTrue(lion.balanceX < deer.balanceX)
    }

    @Test fun soloDoesNotAutoLaunchTheBallOrPlayTricks() {
        val member = RoomMember("single", dev.ddgrcf.sidekick.motion.growth.Growth(1))
        val play = Playroom(listOf(member))
        val session = RoomSession(listOf(member))
        val forbidden = setOf("jump", "bounce", "pounce", "run", "cartwheel", "signature", "flip")
        for (i in 0 until 200) {
            assertFalse(session.step(Scene.SOLO, Cue.NEUTRAL, i, i * SharedRoom.BEAT_MS).single().action in forbidden)
            play.advance(100L, Scene.AUTO, Cue.NEUTRAL, i * 100L)
            assertEquals(-1, play.catcher)
            assertEquals(0f, play.actors.single().jump)
        }
    }
}
