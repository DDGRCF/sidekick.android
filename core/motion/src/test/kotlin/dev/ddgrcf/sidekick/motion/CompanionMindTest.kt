package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.behavior.*
import dev.ddgrcf.sidekick.motion.growth.Activity
import kotlin.test.*

class CompanionMindTest {
    @Test fun oneCharacterTakesDifferentPathsWithoutSharingMemory() {
        val mind = CompanionMind()
        val curious = mind.preview(100)
        curious.learn(Activity.STUDY, 100)
        assertEquals(Feeling.CURIOUS, curious.feeling(100))
        assertEquals("search", curious.idle(100, null, "dance"))
        assertEquals("dance", mind.idle(100, null, "dance"))
        curious.record(Experience.EXPLORE, 200)
        assertEquals(Feeling.CALM, curious.feeling(200))
        assertEquals(Feeling.CALM, mind.feeling(200))
        mind.record(Experience.FAIL, 200)
        assertEquals(Feeling.WORRIED, mind.feeling(200))
        mind.record(Experience.RECOVER, 300)
        assertEquals(Feeling.HAPPY, mind.feeling(300))
        assertEquals(Feeling.CALM, mind.feeling(300 + CompanionMind.MEMORY_MS))
    }

    @Test fun savingOnlyAddsNewPreviewEventsOnce() {
        val live = CompanionMind()
        live.record(Experience.FAIL, 10)
        val draft = live.preview(20)
        draft.learn(Activity.BOND, 30)
        live.work(true, 35)
        live.record(Experience.PASS, 40)
        repeat(2) { draft.applyTo(live, 50) }
        assertEquals(1, live.recent(Experience.COMPANY, 50))
        assertEquals(1, live.recent(Experience.FAIL, 50))
        assertEquals(1, live.recent(Experience.PASS, 50))
        assertEquals(Feeling.TIRED, live.feeling(120_000))
        live.reset()
        assertEquals(Feeling.CALM, live.feeling(120_000))
    }

    @Test fun memoryIsFiniteAndWorkUsesElapsedTimeEvenWithoutFrames() {
        val mind = CompanionMind()
        repeat(100) { mind.record(Experience.FAIL, it.toLong()) }
        assertEquals(8, mind.recent(Experience.FAIL, 100))
        assertEquals(-100f, mind.mood(100))
        assertEquals(0, mind.recent(Experience.FAIL, 150_000))
        assertEquals(0f, mind.fatigue(350_000))
        mind.work(true, 350_000)
        repeat(1000) { mind.feeling(350_000 + it.toLong()) }
        assertEquals(Feeling.TIRED, mind.feeling(470_000))
        mind.work(false, 470_000)
        assertEquals("sleep_yawn", mind.idle(470_000, Activity.TRAIN, "jump"))
        assertEquals(0f, mind.fatigue(770_000))
        assertEquals(Feeling.CALM, mind.feeling(770_000))
    }

    @Test fun postureAndTempoChangeEvenWhenTheActionStaysTheSame() {
        val ch = PixelStack.character(5)
        fun sample(feeling: Feeling): StackPose {
            val track = MotionTrack()
            track.feeling = feeling
            repeat(60) { track.sample(ch, "idle", it * 32L) }
            return track.sample(ch, "idle", 1920)
        }
        val tired = sample(Feeling.TIRED)
        val curious = sample(Feeling.CURIOUS)
        assertTrue(tired.rest > curious.rest)
        assertTrue(tired.focus < curious.focus)
        assertTrue(tired.animSec < curious.animSec)
        val track = MotionTrack()
        val before = track.sample(ch, "idle", 10, reduced = true)
        track.feeling = Feeling.TIRED
        assertEquals(before, track.sample(ch, "idle", 1000, reduced = true))
    }
}
