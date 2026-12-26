package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.*
import kotlin.random.Random
import kotlin.test.*

class TemperamentTest {
    @Test fun sameModelHasIndividualTraitsBeforeTrainingAndKeepsThemAfterReload() {
        val initial = Growth(152)
        val trained = initial.experience(Activity.TRAIN)
        val first = PixelStack.character(27, initial)
        val second = PixelStack.character(27, Growth(153))
        assertNotEquals(first.temperament.energy, second.temperament.energy)
        assertEquals(first.temperament.curiosity, trained.temperament.curiosity)
        assertTrue(first.temperament.energy < trained.temperament.energy)
        assertEquals(trained.temperament.energy, Growth.decode(trained.encode(), 0).temperament.energy)
        val a = MotionTrack(1)
        val b = MotionTrack(1)
        assertNotEquals(a.sample(first, "idle", 0), b.sample(second, "idle", 0))
    }

    @Test fun idleVariesWithoutJitterOrFrameBasedRandomness() {
        val actor = PixelStack.character(28, Growth(61))
        val first = MotionTrack(13)
        val replay = MotionTrack(13)
        val other = MotionTrack(9)
        var different = 0
        var last = first.sample(actor, "idle", 0)
        replay.sample(actor, "idle", 0)
        other.sample(actor, "idle", 0)
        for (i in 1..900) {
            val now = i * 32L
            val pose = first.sample(actor, "idle", now)
            assertEquals(pose, replay.sample(actor, "idle", now))
            if (kotlin.math.abs(pose.yaw - other.sample(actor, "idle", now).yaw) > 0.12f) different++
            assertTrue(kotlin.math.abs(pose.yaw - last.yaw) < 0.15f)
            assertTrue(pose.squash in 0.83f..1.16f)
            last = pose
        }
        assertTrue(different > 150)
    }

    @Test fun repeatedClipsChangeTheirTimingWithoutMissingTheLanding() {
        val motion = GestureVariation(Random(1))
        val traits = Growth(10).temperament
        val duration = PixelStack.clipDurationMs("jump")
        val midpoints = mutableSetOf<Long>()
        repeat(20) {
            motion.begin("jump", 0)
            assertEquals(0L, motion.timing(0, traits))
            midpoints += motion.timing(duration / 2, traits)
            assertEquals(duration, motion.timing(duration, traits))
        }
        assertTrue(midpoints.size > 10)
    }

    @Test fun recentMovesStayOnCooldownAndExhaustionRestrictsChoices() {
        val mind = CompanionMind(Random(17))
        val traits = Growth(61).temperament
        val recent = mutableListOf<String>()
        repeat(160) {
            val move = mind.idle(it.toLong(), null, "dance", traits)
            assertFalse(move in recent.takeLast(3))
            recent.add(move)
        }
        assertTrue(recent.distinct().size > 14)
        mind.work(true, 200)
        repeat(30) {
            assertTrue(mind.idle(130_000, Activity.TRAIN, "jump", traits) in
                setOf("sleep_yawn", "stretch", "coffee", "stopped"))
        }
    }
}
