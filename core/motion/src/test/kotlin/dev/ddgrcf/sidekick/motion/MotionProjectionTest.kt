package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class MotionProjectionTest {
    private val neutral = StackInteraction()
    private val tilt = StackInteraction(tiltX = 0.65f, tiltY = -0.35f, depth = -0.63f, driftX = 0.48f, catchReach = 0.7f)

    @Test fun statesAndMotionInputsMatchAcrossViewsForEveryCharacter() {
        for (actor in PixelStack.characters) {
            val list = MotionTrack(17)
            val chat = MotionTrack(17)
            val actions = listOf("idle", "stopped", "working", "spin", "signature", "monitoring", "disconnected")
            var now = 0L
            for (action in actions) repeat(12) {
                val a = list.sample(actor, action, now, context = MotionContext.LIST)
                val b = chat.sample(actor, action, now, context = MotionContext.CHAT)
                val row = PixelStack.sessionProjection(actor, a, tilt)
                val header = PixelStack.sessionProjection(actor, b, tilt)
                assertEquals(header, row, "$action ${actor.id}")
                val still = PixelStack.sessionProjection(actor, a, neutral)
                assertEquals(a.animSec, row.animSec)
                assertEquals(a.elapsedSec, row.elapsedSec)
                assertEquals(a.badge, row.badge)
                assertEquals(a.fxMark, row.fxMark)
                assertTrue(row.balanceX > 0.2f && row.depth < -0.2f && row.yaw > still.yaw)
                if (action == "stopped") assertTrue(row.blink)
                now += if (action == "stopped") 320L else 65L
            }
        }
    }

    @Test fun autonomousMotionSettlesButTheSameTiltStillMovesEveryState() {
        val actor = PixelStack.character(5)
        val source = StackPose(oriented = true, shakeX = 1f, bobY = 1f, pawL = 2f, animSec = 0.3f)
        val sleeping = source.copy(mood = "stopped", rest = 1f)
        val working = source.copy(mood = "working")
        val idle = PixelStack.sessionProjection(actor, source, neutral)
        val rest = PixelStack.sessionProjection(actor, sleeping, neutral)
        assertTrue(rest.blink && rest.pawL < idle.pawL && idle.pawL < working.pawL)
        assertTrue(rest.bobY < idle.bobY && idle.bobY < working.bobY)
        assertSame(working, PixelStack.sessionProjection(actor, working, neutral))
        val force = PixelStack.sessionProjection(actor, working, tilt)
        for (pose in listOf(sleeping, source)) {
            val before = PixelStack.sessionProjection(actor, pose, neutral)
            val moved = PixelStack.sessionProjection(actor, pose, tilt)
            assertEquals(force.yaw - working.yaw, moved.yaw - before.yaw, 0.0001f)
            assertEquals(force.shakeX - working.shakeX, moved.shakeX - before.shakeX, 0.0001f)
            assertEquals(force.depth, moved.depth)
        }
        val grip = tilt.copy(clingPaws = 2, physicsScared = true, physicsEarLag = 0.19f)
        val held = PixelStack.sessionProjection(actor, working, grip)
        assertEquals(5f, held.pawL)
        assertTrue(held.pawR in 1.61f..3f)
        assertTrue(held.surprisedMouth && held.earLag > force.earLag)
        assertEquals(0f, held.reach)
    }

    @Test fun connectionAndSubtaskStatesObserveWithoutTypingCelebratingOrSleeping() {
        val actor = PixelStack.character(4)
        for (action in listOf("monitoring", "disconnected", "connecting", "interrupting")) {
            assertEquals(action, PixelStack.resolveAction(action))
            assertTrue(PixelStack.isLoopingAction(action))
            val pose = MotionTrack(1).sample(actor, action, 1200, StackInteraction(sleepy = true))
            assertEquals(action, pose.mood)
            assertEquals(0f, pose.rest)
            assertEquals(0f, pose.excitement)
            assertFalse(pose.laptop)
            assertNull(pose.badge)
            assertEquals(0f, pose.pawL)
            assertEquals(0f, pose.pawR)
        }
    }

    @Test fun wakingFromALongFrameDoesNotAccelerateTheLastSecondOfSleep() {
        val dragon = PixelStack.character(9)
        fun wake(next: String): StackPose {
            val track = MotionTrack(3)
            track.sample(dragon, "stopped", 0)
            return track.sample(dragon, next, 1000L)
        }
        val sleep = wake("stopped")
        val work = wake("working")
        assertEquals(sleep.orbitSec, work.orbitSec)
        assertEquals(sleep.animSec, work.animSec)
        assertTrue(sleep.blink)
        assertTrue(work.laptop)
    }

    @Test fun lowFrameRateDoesNotSlowSleepAndTheOrbitContinuesThroughWakeUp() {
        val dragon = PixelStack.character(9)
        fun sample(step: Long): StackPose {
            val track = MotionTrack(17)
            var pose = track.sample(dragon, "stopped", 0)
            for (now in step..6000L step step) pose = track.sample(dragon, "stopped", now)
            val awake = track.sample(dragon, "working", 6016)
            assertTrue(awake.orbitSec > pose.orbitSec && awake.orbitSec - pose.orbitSec < 0.04f)
            return pose
        }
        val fast = sample(20L)
        for (step in listOf(240L, 500L, 1000L)) {
            val slow = sample(step)
            assertTrue(abs(fast.animSec - slow.animSec) < 0.002f)
            assertEquals(fast.orbitSec, slow.orbitSec, 0.002f)
        }
    }
}
