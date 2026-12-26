package dev.ddgrcf.sidekick

import dev.ddgrcf.sidekick.motion.behavior.Temperament
import dev.ddgrcf.sidekick.ui.AvatarDirector
import dev.ddgrcf.sidekick.ui.AvatarRest
import dev.ddgrcf.sidekick.ui.AvatarPriority
import dev.ddgrcf.sidekick.ui.AvatarReactionStep
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AvatarRestTest {
    @Test fun anIdlePartnerLooksAroundDozesAndWakesWithoutParticlesOrStunts() {
        val director = AvatarDirector()
        val quiet = setOf("peek", "peek_right", "stretch", "nod", "read", "coffee")
        val actions = mutableListOf<String>()
        for (ms in 1_000L..130_000L step 100L) {
            val action = director.resolveAndStep("idle", ms, 14)
            if (action != actions.lastOrNull()) actions += action
            assertTrue(action in quiet || action in setOf("idle", "sleep_yawn", "stopped"))
            assertFalse(director.hasParticles())
        }
        val gestures = actions.filter { it in quiet }
        assertTrue(gestures.size >= 2)
        assertTrue(gestures.zipWithNext().all { (a, b) -> a != b })
        val sleep = actions.indexOf("stopped")
        assertTrue(sleep > 0)
        assertEquals("sleep_yawn", actions[sleep - 1])
        assertEquals("idle", actions[sleep + 1])
    }

    @Test fun restDependsOnTimeEnergyAndFatigue() {
        fun fallsAsleep(night: Boolean, fatigue: Float, traits: Temperament): Long {
            val rest = AvatarRest(Random(4))
            return (1_000L..120_000L step 100L).first {
                rest.sample(it, night, fatigue, traits) == "stopped"
            }
        }
        val partners = List(16) { Temperament(it) }
        val slow = partners.minBy { it.energy }
        val lively = partners.maxBy { it.energy }
        val day = fallsAsleep(false, 0f, lively)
        assertTrue(fallsAsleep(true, 0f, lively) < day)
        assertTrue(fallsAsleep(false, 100f, lively) < day)
        assertTrue(fallsAsleep(false, 0f, slow) < day)
    }

    @Test fun workWaitingAndTouchInterruptEvenDuringANavigationFrame() {
        for (incoming in protectedPhases + listOf("working", "thinking", "summarizing", "touch")) {
            val director = AvatarDirector()
            val ms = (1_000L..40_000L step 100L).first {
                director.resolveAndStep("idle", it, 23) == "stopped"
            }
            director.onForegroundReturn(ms + 100L)
            assertEquals("stopped", director.resolveAndStep("idle", ms + 100L, 23))
            if (incoming == "touch") {
                director.touch(ms + 101L)
            } else {
                assertEquals(incoming, director.resolveAndStep(incoming, ms + 101L, 23))
            }
            assertEquals("idle", director.resolveAndStep("idle", ms + 102L, 23))
            assertFalse(director.hasRunningSequence())
        }
    }

    @Test fun unfinishedGesturesAreCanceledAndMissedEventsDoNotReplay() {
        val director = AvatarDirector()
        val ms = (1_000L..24_000L step 100L).first {
            director.resolveAndStep("idle", it, 14) != "idle"
        }
        assertTrue(director.hasRunningSequence())
        assertEquals("working", director.resolveAndStep("working", ms + 1L, 14))
        assertFalse(director.hasRunningSequence())
        assertEquals("idle", director.resolveAndStep("idle", ms + 100L, 14))
        assertEquals("idle", director.resolveAndStep("idle", ms + 400_000L, 14))
        assertFalse(director.hasRunningSequence())
        assertFalse(director.hasParticles())
    }

    private val protectedPhases = listOf(
        "approval", "question", "failed", "monitoring", "disconnected", "interrupting", "connecting",
    )

    @Test fun protectedStatesRejectOldAndIncomingEffectsUntilReleased() {
        for (phase in protectedPhases) {
            val director = AvatarDirector()
            director.onDoubleTap(1_000L)
            director.emitBurst("confetti", 12, 1_000L)
            director.emitBurst("plane", 1, 1_000L)
            assertTrue(director.hasParticles())
            assertFalse(director.permitsEffects(phase))
            assertEquals(phase, director.resolveAndStep(phase, 1_001L, 0))
            assertFalse(director.hasParticles())
            director.onDoubleTap(1_002L)
            director.onShake(1_003L)
            director.onToolCall("edit", 1_004L)
            director.onReconnected(1_005L)
            director.onTurnFinished(20_000L, 1_006L)
            director.emitBurst("spark", 2, 1_007L)
            assertEquals(phase, director.resolveAndStep(phase, 1_008L, 0))
            assertFalse(director.hasRunningSequence())
            assertFalse(director.hasParticles())
            assertEquals(phase, director.resolveAndStep(phase, 100_000L, 0))
            assertEquals("idle", director.resolveAndStep("idle", 100_001L, 0))
            director.onDoubleTap(100_002L)
            assertTrue(director.hasRunningSequence())
            assertTrue(director.hasParticles())
        }
    }

    @Test fun leavingWorkDropsToolGesturesAndTheirParticlesButNotTrueCompletion() {
        val director = AvatarDirector()
        director.resolveAndStep("working", 1_000L)
        director.onToolCall("grep_search", 1_010L)
        director.onToolCall("read_file", 1_020L)
        assertTrue(director.hasRunningSequence())
        assertEquals("idle", director.resolveAndStep("idle", 1_030L))
        assertFalse(director.hasRunningSequence())

        director.resolveAndStep("thinking", 2_000L)
        director.onToolResult(true, 2_010L)
        assertTrue(director.hasParticles())
        director.onToolResult(false, 2_030L, verified = true)
        assertEquals("jump", director.resolveAndStep("thinking", 2_040L))
        assertEquals("idle", director.resolveAndStep("idle", 2_041L))
        assertFalse(director.hasParticles())

        director.resolveAndStep("working", 3_000L)
        director.onTurnFinished(900L, 3_010L)
        assertEquals("done", director.resolveAndStep("idle", 3_011L))
        assertTrue(director.hasParticles())
        assertEquals("working", director.resolveAndStep("working", 3_012L))
        assertFalse(director.hasParticles())
        director.onInterrupted(3_020L)
        assertEquals("nod", director.resolveAndStep("idle", 3_021L))
        assertFalse(director.hasParticles())
    }

    @Test fun aUserGestureCanOutliveATaskButWorkParticlesCannot() {
        val director = AvatarDirector()
        director.resolveAndStep("working", 1_000L)
        director.onToolResult(true, 1_010L)
        val workParticles = director.particles.toList()
        assertTrue(workParticles.isNotEmpty())
        director.enqueue(listOf(AvatarReactionStep("read", 2_000L)), AvatarPriority.USER, 1_020L)
        assertEquals("read", director.resolveAndStep("idle", 1_021L))
        assertTrue(director.particles.none { it in workParticles })
    }
}
