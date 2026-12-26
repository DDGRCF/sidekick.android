package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class AvatarBehaviorTest {
    @Test fun workPaceChangesContinuouslyAcrossSessionsAndMoodChanges() {
        for (ch in PixelStack.characters) for (seed in 0..31) {
            val track = MotionTrack(seed)
            var last = track.sample(ch, "working", 3_600_000)
            repeat(80) { i ->
                val action = if (i in 10..39) "thinking" else "working"
                val pose = track.sample(ch, action, 3_600_000 + i * 33L,
                    StackInteraction(streamRate = if (i % 2 == 0) 1f else 0f))
                assertTrue(pose.animSec - last.animSec in 0f..0.065f)
                assertTrue(kotlin.math.abs(pose.yaw - last.yaw) < 0.13f,
                    "${ch.id} seed=$seed frame=$i yaw=${last.yaw} → ${pose.yaw}")
                last = pose
            }
        }
    }

    @Test fun eachSpeciesHasAVisibleGrowthPathAndStableReducedFrames() {
        val initial = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        val g = Growth(292).experience(Activity.STUDY).experience(Activity.TRAIN).experience(Activity.BOND)
        for ((slot, ch) in PixelStack.characters.withIndex()) {
            PixelStack.render(ch, StackPose(), initial)
            val player = AvatarPlayer(slot, 0, g.encode())
            val first = player.frame("idle", 123, true).copyOf()
            assertTrue(initial.indices.count { initial[it] != first[it] } > 100, ch.id)
            assertTrue(first.contentEquals(player.frame("idle", 99999, true)))
        }
    }

    @Test fun roomRespondsInPairsWhileThirdMemberKeepsWorking() {
        val group = listOf(Growth(1), Growth(2), Growth(3).experience(Activity.STUDY))
        val chat = SharedRoom.perform(Scene.AUTO, LocalCues.prompt("报错了"), group, 0)
        assertEquals(Line.STUCK, chat[0].line)
        assertEquals(Line.HELP, SharedRoom.perform(Scene.AUTO, Cue.SETBACK, group, 1)[1].line)
        assertEquals("read", chat[2].action)
        val duel = SharedRoom.perform(Scene.AUTO, Cue.CHALLENGE, group, 0)
        assertTrue(duel[0].approach > 0f)
        assertTrue(SharedRoom.perform(Scene.SPAR, Cue.NEUTRAL, group, 1)[1].approach < 0f)
        assertTrue(SharedRoom.perform(Scene.SOLO, Cue.NEUTRAL, group, 0).all { it.line == null })
    }
}
