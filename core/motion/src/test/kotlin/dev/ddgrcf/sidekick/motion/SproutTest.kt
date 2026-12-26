package dev.ddgrcf.sidekick.motion

import dev.ddgrcf.sidekick.motion.growth.Activity
import dev.ddgrcf.sidekick.motion.growth.Growth
import kotlin.test.*

class SproutTest {
    private val slot = PixelStack.characters.indexOfFirst { it.id == "sprout" }

    @Test fun habitsAreBoundedAndReversible() {
        var g = Growth(85)
        repeat(2000) { g = g.experience(Activity.TRAIN) }
        assertEquals(Activity.TRAIN, g.preference)
        repeat(20) { g = g.experience(Activity.STUDY) }
        assertEquals(Activity.STUDY, g.preference)
        assertEquals(g, Growth.decode(g.encode(), 0))
        assertEquals(Growth(85), Growth.decode("1:2:3:4000:5:6", 85))
    }

    @Test fun silhouettesChangeWithoutMutatingBase() {
        val base = Growth(85)
        val pose = StackPose()
        val n = PixelStack.RESOLUTION
        fun frame(g: Growth, yaw: Float = 0f): IntArray = IntArray(n * n).also {
            PixelStack.render(PixelStack.character(slot, g), pose.copy(yaw = yaw), it)
        }
        val before = frame(base)
        for (action in Activity.entries) {
            var g = base
            repeat(35) { g = g.experience(action) }
            val grown = frame(g)
            assertTrue(before.indices.count { (before[it] == 0) != (grown[it] == 0) } > 60, action.name)
            for (angle in 0..15) {
                val rotated = frame(g, angle * 0.3926991f)
                assertTrue(rotated.count { it != 0 } > 6000)
                assertTrue(rotated.indices.none { (it % n !in 3 until n - 3 || it / n !in 3 until n - 3) && rotated[it] != 0 })
            }
        }
        assertContentEquals(before, frame(base))
        assertFalse(before.contentEquals(frame(Growth(300))))
    }
}
