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
}
