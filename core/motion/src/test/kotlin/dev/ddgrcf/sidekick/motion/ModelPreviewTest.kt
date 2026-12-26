package dev.ddgrcf.sidekick.motion

import kotlin.test.*

class ModelPreviewTest {
    @Test fun zoomKeepsThePointUnderTheFingersAndClampsBounds() {
        val home = ModelView.DEFAULT
        val camera = home.transform(0.25f, 0.75f, 2f)
        assertEquals(0.25f, camera.panX)
        assertEquals(-0.25f, camera.panY)
        assertEquals(2.5f, camera.transform(0f, 0f, 8f).zoom)
        assertEquals(0f, camera.transform(0f, 0f, 0.2f).panX)
        assertEquals(home, home.orbit(1f, 0f))
        assertEquals(home, home.transform(0f, 0f, Float.NaN))
        assertTrue(home.orbit(0f, -2f).pitch < 1.1f)
    }

    @Test fun allModelsTurnAndTiltWithoutChangingNormalFrames() {
        val preview = ModelPreview()
        val home = ModelView.DEFAULT
        val normal = IntArray(PixelStack.RESOLUTION * PixelStack.RESOLUTION)
        val pose = StackPose()
        for (actor in PixelStack.characters) {
            PixelStack.render(actor, pose, normal)
            assertContentEquals(normal, PixelStack.renderFrame(actor, pose), actor.id)
            val first = preview.render(actor, pose, home)
            val initial = first.copyOf()
            assertContentEquals(normal, initial, actor.id)
            assertEquals(384 * 384, first.size)
            val tilted = preview.render(actor, pose, home.orbit(0f, 0.15f))
            assertSame(first, tilted)
            assertFalse(initial.contentEquals(tilted), actor.id)
            val back = preview.render(actor, pose, home.orbit(0.5f, 0f))
            assertTrue(back.count { it != 0 } > 1000, actor.id)
            assertContentEquals(initial, preview.render(actor, pose, home))
            val next = IntArray(normal.size)
            PixelStack.render(actor, pose, next)
            assertContentEquals(normal, next)
        }
    }

    @Test fun depthPickingIgnoresTransparentPixelsAndFollowsTheCamera() {
        val preview = ModelPreview()
        val ch = PixelStack.character(36)
        val home = ModelView.DEFAULT
        assertNull(preview.hit(0.5f, 0.5f))
        preview.render(ch, StackPose(), home)
        assertNull(preview.hit(0.01f, 0.02f))
        assertEquals(TouchZone.CENTER, preview.hit(0.5f, 0.5f))
        val zones = mutableSetOf<TouchZone>()
        for (x in 0..100) for (y in 0..100) preview.hit(x / 100f, y / 100f)?.let(zones::add)
        assertEquals(TouchZone.entries.toSet(), zones)
        preview.render(ch, StackPose(), home.orbit(0.5f, 0f).transform(0.5f, 0.5f, 2f))
        assertEquals(TouchZone.CENTER, preview.hit(0.5f, 0.5f))
    }
}
