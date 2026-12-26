package dev.ddgrcf.sidekick.motion

import kotlin.math.abs
import kotlin.test.*

class AvatarProjectionTest {
    private val n = PixelStack.RESOLUTION
    private val pixels = IntArray(n * n)
    private val anchors = AvatarAnchors()

    @Test fun marksScaleWithThePortraitInsteadOfStayingAtDesignCoordinates() {
        fun checkCenter(pose: StackPose, x: Float, y: Float) {
            pixels.fill(0)
            PixelStack.drawMarks("cat", pose, pixels, n, anchors)
            val lit = pixels.indices.filter { pixels[it] != 0 }
            assertTrue(lit.isNotEmpty())
            val cx = (lit.minOf { it % n } + lit.maxOf { it % n }) / (2f * n)
            val cy = (lit.minOf { it / n } + lit.maxOf { it / n }) / (2f * n)
            assertEquals(x, cx, 0.03f)
            assertEquals(y, cy, 0.03f)
        }
        checkCenter(StackPose(badge = "keys"), 0.805f, 0.18f)
        checkCenter(StackPose(fxMark = "crown"), 0.5f, 0.102f)
    }

    @Test fun landmarksFollowTheCameraAcrossAllModels() {
        val preview = ModelPreview()
        val camera = ModelView.DEFAULT.transform(0.5f, 0.5f, 1.4f, 0.1f, -0.1f)
        val pose = StackPose(yaw = -0.31f, roll = 0.21f, bobY = -2f)
        for (actor in PixelStack.characters) {
            preview.render(actor, pose, ModelView.DEFAULT)
            anchors.copyFrom(preview.anchors)
            preview.render(actor, pose, camera)
            for (part in listOf("head", "eyeL", "eyeR", "mouth", "pawL", "pawR", "body", "feet")) {
                assertEquals(0.6f + (anchors.x(part) - 0.5f) * 1.4f, preview.anchors.x(part), 0.0001f, actor.id)
                assertEquals(0.4f + (anchors.y(part) - 0.5f) * 1.4f, preview.anchors.y(part), 0.0001f, actor.id)
            }
        }
    }

    @Test fun breathTouchesTheMovingJawAndStopsAtRest() {
        val plain = IntArray(n * n)
        for (actor in PixelStack.characters.filter { PixelStack.signatureBurst(it.id) == "fire" && it.id != "phoenix" }) {
            val action = PixelStack.signatureAction(actor.id)
            val duration = PixelStack.clipDurationMs(action)
            var visible = 0
            for (i in 0..8) {
                val time = duration * i / 8
                val pose = PixelStack.pose(action, time, interaction = StackInteraction(tiltX = (i - 4) / 4f),
                    localElapsedMs = time)
                PixelStack.render(actor, pose, pixels, null, anchors)
                PixelStack.render(actor, pose.copy(fxMark = null), plain)
                if (i == 0 || i == 8) assertContentEquals(plain, pixels, actor.id)
                val x = (anchors.x("mouth") * n).toInt()
                val y = (anchors.y("mouth") * n).toInt()
                if (pixels.indices.any { pixels[it] != plain[it] && abs(it % n - x) <= 9 && abs(it / n - y) <= 9 }) visible++
            }
            assertTrue(visible >= 3, actor.id)
        }
    }

    @Test fun defaultFramingLeavesRoomForJumpsTurnsAndSignatures() {
        for (actor in PixelStack.characters) {
            for (action in listOf("jump", "cartwheel", "spin", PixelStack.signatureAction(actor.id))) {
                for (i in 1..5) {
                    val ms = PixelStack.clipDurationMs(action) * i / 6
                    val pose = PixelStack.pose(action, ms, interaction = StackInteraction(tiltX = i % 3 - 1f), localElapsedMs = ms)
                    PixelStack.render(actor, pose, pixels)
                    for (line in 0 until n) {
                        val a = line * n
                        if (pixels[a + 2] != 0 || pixels[a + n - 3] != 0 ||
                            pixels[line + 2 * n] != 0 || pixels[line + (n - 3) * n] != 0) {
                            fail("${actor.id} $action $ms")
                        }
                    }
                }
            }
        }
    }
}
