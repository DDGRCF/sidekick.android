package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.data.*
import dev.ddgrcf.sidekick.motion.MotionContext
import dev.ddgrcf.sidekick.motion.PixelStack
import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.proto.v1.SessionTask
import dev.ddgrcf.sidekick.ui.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarTimelineTest {
    @Test fun activityIsIndependentOfSurfaceAndChildTasksAreDistinct() {
        val active = SessionLiveActivity(SessionActivityState.WORKING)
        val waiting = SessionLiveActivity(SessionActivityState.INPUT, running = true)
        assertEquals("working", avatarPhase(active))
        assertEquals("question", avatarPhase(waiting, compacting = true))
        assertEquals("approval", avatarPhase(waiting, approval = true))
        assertEquals("working", avatarPhase(waiting.copy(blocking = false)))
        assertEquals("thinking", avatarPhase(active.copy(phase = SessionWorkPhase.THINKING)))
        assertEquals("working", avatarPhase(active.copy(phase = SessionWorkPhase.OUTPUT)))
        assertEquals("summarizing", avatarPhase(active.copy(phase = SessionWorkPhase.COMPACTING)))
        assertEquals("interrupting", avatarPhase(active, interrupting = true, thinking = true))
        assertEquals("failed", avatarPhase(SessionLiveActivity(SessionActivityState.ERROR), children = true))
        assertEquals("disconnected", avatarPhase(active, online = false))
        assertEquals("connecting", avatarPhase(null, restore = RestoreStatus.RETRYING))
        for (state in listOf("starting", "running", "previous", "dispatched", "stopped", "completed", "failed")) {
            val tasks = SessionTasks("pi", "c", listOf(SessionTask(id = "t", state = state)))
            val parent = SessionLiveActivity(SessionActivityState.IDLE, tasks = tasks)
            assertEquals(if (state == "starting" || state == "running") "monitoring" else "idle", avatarPhase(parent))
        }
    }

    @Test fun navigationSharesPoseAndDoesNotRestartOrDelayApproval() {
        val ctrl = AgentAvatarHub.controller("test-motion", "session", greet = false)
        val actor = PixelStack.character(1)
        val clock = ctrl.birthMs + 3000
        val tilt = GravitySample(tiltX = .42f, depth = -.3f)
        fun frame(phase: String, elapsed: Long, context: MotionContext) =
            ctrl.timeline.frame(actor, phase, clock + elapsed, 0, context, tilt, true)
        val list = frame("idle", 0, MotionContext.LIST)
        assertFalse(ctrl.director.hasRunningSequence())
        assertSame(list, frame("idle", 3, MotionContext.CHAT))
        assertTrue(list.pose.balanceX > 0f && list.pose.depth < 0f)
        val next = frame("idle", 170, MotionContext.CHAT)
        assertTrue(next.pose.animSec > list.pose.animSec)
        val wait = frame("approval", 171, MotionContext.LIST)
        assertEquals("approval", ctrl.director.activeAction)
        assertSame(wait, frame("approval", 172, MotionContext.CHAT))
        assertEquals(list.pose.balanceX, wait.pose.balanceX, .001f)
        assertFalse(ctrl.director.hasParticles())
    }

    @Test fun onlyFreshConfirmedResultsGrowAndNeverTwice() {
        val ctrl = AgentAvatarController(greet = false)
        val turn = ctrl.turn
        val call = UiPart.ToolCall("call", "read_file", "{}", "")
        val result = UiPart.ToolResult("call", "", false, false)
        val answer = listOf(UiPart.Text("OK"))
        assertNull(turn.observe(ctrl, "idle", 1, answer, true))
        assertNull(turn.observe(ctrl, "working", 2, listOf(call)))
        assertNull(turn.observe(ctrl, "approval"))
        assertNull(turn.observe(ctrl, "working", 3, listOf(result)))
        assertEquals(Activity.STUDY, turn.observe(ctrl, "idle", 4, answer, true))
        assertNull(turn.observe(ctrl, "idle", 4, answer, true))
        assertNull(turn.observe(ctrl, "working", 5, listOf(call.copy(callId = "next"))))
        assertNull(turn.observe(ctrl, "working", 6, listOf(result.copy(callId = "next"))))
        assertNull(turn.observe(ctrl, "disconnected"))
        assertNull(turn.observe(ctrl, "idle", 7, answer, true))
    }
}
